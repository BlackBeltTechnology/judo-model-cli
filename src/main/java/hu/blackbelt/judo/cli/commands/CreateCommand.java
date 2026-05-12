package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;
import static hu.blackbelt.judo.cli.util.CommandUtils.parseAttributeValue;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.util.MermaidFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for creating new ESM elements.
 */
@Command(
    name = "create",
    description = "Create a new ESM element",
    mixinStandardHelpOptions = true
)
public class CreateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        CreateCommand.class
    );

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--type", "-t" },
        required = true,
        description = "Type of element to create (e.g., EntityType, DataMember, EnumType)"
    )
    private String type;

    @Option(
        names = { "--name", "-n" },
        required = true,
        description = "Name of the new element"
    )
    private String name;

    @Option(
        names = { "--namespace", "--ns" },
        required = true,
        description = "Namespace FQN where the element will be created (e.g., demo::types)"
    )
    private String namespace;

    @Option(
        names = { "--set", "-s" },
        description = "Additional attributes to set (format: key=value). Can be specified multiple times.",
        split = ","
    )
    private Map<String, String> attributes;

    @Option(
        names = { "--description", "-d" },
        description = "Description for the new element"
    )
    private String description;

    /**
     * Optional positional placement — mutually exclusive group. When none
     * are supplied the element is appended to the end of the parent's
     * containment list (legacy behavior).
     */
    static class PositionGroup {
        @Option(
            names = { "--index" },
            description = "0-based insertion index in the parent's containment list. Mutually exclusive with --before/--after."
        )
        Integer index;

        @Option(
            names = { "--before" },
            description = "FQN of an existing sibling; insert the new element immediately before it. Mutually exclusive with --index/--after."
        )
        String before;

        @Option(
            names = { "--after" },
            description = "FQN of an existing sibling; insert the new element immediately after it. Mutually exclusive with --index/--before."
        )
        String after;
    }

    @picocli.CommandLine.ArgGroup(exclusive = true, multiplicity = "0..1")
    PositionGroup position;

    @Option(
        names = { "--dry-run" },
        description = "Validate the operation without actually creating the element"
    )
    private boolean dryRun;

    @Option(
        names = { "--brief" },
        description = "Only output the FQN of the created element (or error)"
    )
    private boolean brief;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
            // Validate inputs
            if (type == null || type.isBlank()) {
                LOG.error("Element type is required");
                return 1;
            }

            if (name == null || name.isBlank()) {
                LOG.error("Element name is required");
                return 1;
            }

            if (namespace == null || namespace.isBlank()) {
                LOG.error("Namespace is required");
                return 1;
            }

            // Get the schema registry
            ModelSchemaRegistry registry = getSchemaRegistry();
            if (registry == null || !registry.hasSchema("esm")) {
                LOG.error(
                    "ESM model is not loaded. Please ensure the ESM model is available."
                );
                return 1;
            }

            // Build the input map
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("name", name);
            input.put("namespace", namespace);

            if (description != null && !description.isBlank()) {
                input.put("description", description);
            }

            // Add additional attributes
            if (attributes != null) {
                for (Map.Entry<String, String> entry : attributes.entrySet()) {
                    input.put(
                        entry.getKey(),
                        parseAttributeValue(entry.getValue())
                    );
                }
            }

            // Build the GraphQL mutation
            String mutation = buildCreateMutation();

            // Print GraphQL mutation (unless in brief mode)
            if (!brief) {
                spec.commandLine().getOut().println("# GraphQL: " + mutation);
            }

            if (dryRun) {
                LOG.info("Dry run - would create:");
                LOG.info("  Type: {}", type);
                LOG.info("  Name: {}", name);
                LOG.info("  Namespace: {}", namespace);
                if (attributes != null && !attributes.isEmpty()) {
                    LOG.info("  Attributes: {}", attributes);
                }
                return 0;
            }

            // Execute GraphQL mutation
            JudoModelServer server = getServer();
            CrossModelSchema schema = server.getCrossModelSchema();
            String result = schema.execute(mutation);

            // Output the result
            if (brief) {
                // Parse result to extract FQN
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has("create")) {
                    var fqn = data.get("create").get("fqn");
                    if (fqn != null) {
                        spec.commandLine().getOut().println(fqn.asText());
                    }
                }
            } else if (server.isMermaid()) {
                // Format as Mermaid (extract element from result)
                String mermaidOutput = MermaidFormatter.toMermaid(result);
                if (server.isQuiet()) {
                    // Quiet mode: only Mermaid output (no JSON, no marker)
                    spec.commandLine().getOut().println(mermaidOutput);
                } else {
                    // Normal mode: JSON first, then marker, then Mermaid
                    spec.commandLine().getOut().println(result);
                    LOG.info("Mermaid diagram:");
                    spec.commandLine().getOut().println(mermaidOutput);
                }
            } else {
                spec.commandLine().getOut().println(result);
            }

            // Check for errors
            var jsonResult = objectMapper.readTree(result);
            if (jsonResult.has("errors")) {
                return 1;
            }
            var data = jsonResult.get("data");
            if (data != null && data.has("create")) {
                var success = data.get("create").get("success");
                if (success != null && !success.asBoolean()) {
                    return 1;
                }
            }

            return 0;
        } catch (Exception e) {
            LOG.error("Create failed: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Builds the GraphQL create mutation using Input Container Pattern.
     * <p>
     * The mutation uses typed slots where the type name determines the element type:
     * <pre>{@code
     * mutation { create(input: { entityType: { container: "demo", name: "Person" } }) { fqn } }
     * }</pre>
     */
    private String buildCreateMutation() {
        StringBuilder mutation = new StringBuilder();

        // Convert type to camelCase slot name (EntityType -> entityType)
        String slotName = toCamelCase(type);

        mutation.append("mutation { create(input: { ");
        mutation.append(slotName).append(": { ");

        // container is the namespace FQN (required)
        mutation
            .append("container: \"")
            .append(escapeGraphQL(namespace))
            .append("\"");

        // name is required
        mutation.append(", name: \"").append(escapeGraphQL(name)).append("\"");

        if (description != null && !description.isBlank()) {
            mutation
                .append(", description: \"")
                .append(escapeGraphQL(description))
                .append("\"");
        }

        // Positional placement (optional, mutually exclusive via PositionGroup).
        if (position != null) {
            if (position.index != null) {
                mutation.append(", index: ").append(position.index);
            } else if (position.before != null && !position.before.isBlank()) {
                mutation
                    .append(", before: \"")
                    .append(escapeGraphQL(position.before))
                    .append("\"");
            } else if (position.after != null && !position.after.isBlank()) {
                mutation
                    .append(", after: \"")
                    .append(escapeGraphQL(position.after))
                    .append("\"");
            }
        }

        if (attributes != null) {
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                Object value = parseAttributeValue(entry.getValue());
                if (value instanceof Boolean) {
                    mutation
                        .append(", ")
                        .append(entry.getKey())
                        .append(": ")
                        .append(value);
                } else if (value instanceof Number) {
                    mutation
                        .append(", ")
                        .append(entry.getKey())
                        .append(": ")
                        .append(value);
                } else {
                    mutation
                        .append(", ")
                        .append(entry.getKey())
                        .append(": \"")
                        .append(escapeGraphQL(value.toString()))
                        .append("\"");
                }
            }
        }

        mutation.append(" } }) { success fqn type message index } }");
        return mutation.toString();
    }

    /**
     * Converts a PascalCase type name to camelCase slot name.
     * Example: "EntityType" -> "entityType"
     */
    private String toCamelCase(String pascalCase) {
        if (pascalCase == null || pascalCase.isEmpty()) {
            return pascalCase;
        }
        return (
            Character.toLowerCase(pascalCase.charAt(0)) +
            pascalCase.substring(1)
        );
    }

    /**
     * Gets the element type.
     *
     * @return the type
     */
    public String getType() {
        return type;
    }

    /**
     * Gets the element name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the namespace.
     *
     * @return the namespace FQN
     */
    public String getNamespace() {
        return namespace;
    }

    /**
     * Gets the additional attributes.
     *
     * @return the attributes map
     */
    public Map<String, String> getAttributes() {
        return attributes;
    }

    /**
     * Gets the description.
     *
     * @return the description
     */
    public String getDescription() {
        return description;
    }

    /**
     * Checks if dry run mode is enabled.
     *
     * @return true if dry run
     */
    public boolean isDryRun() {
        return dryRun;
    }

    /**
     * Checks if brief mode is enabled.
     *
     * @return true if brief
     */
    public boolean isBrief() {
        return brief;
    }
}
