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
 * Command for updating existing ESM elements.
 */
@Command(
    name = "update",
    description = "Update an existing ESM element by FQN",
    mixinStandardHelpOptions = true
)
public class UpdateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        UpdateCommand.class
    );

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--fqn", "-f" },
        required = true,
        description = "Fully Qualified Name of the element to update (e.g., demo::types::Person)"
    )
    private String fqn;

    @Option(
        names = { "--set", "-s" },
        description = "Attributes to update (format: key=value). Can be specified multiple times.",
        split = ","
    )
    private Map<String, String> attributes;

    @Option(
        names = { "--name", "-n" },
        description = "New name for the element (shorthand for --set name=...)"
    )
    private String newName;

    @Option(
        names = { "--description", "-d" },
        description = "New description for the element"
    )
    private String description;

    @Option(
        names = { "--unset", "-u" },
        description = "Attributes to unset/clear. Can be specified multiple times.",
        split = ","
    )
    private String[] unsetAttributes;

    @Option(
        names = { "--dry-run" },
        description = "Validate the operation without actually updating the element"
    )
    private boolean dryRun;

    @Option(
        names = { "--brief" },
        description = "Only output the FQN of the updated element (or error)"
    )
    private boolean brief;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
            // Validate inputs
            if (fqn == null || fqn.isBlank()) {
                LOG.error("FQN is required");
                return 1;
            }

            // Check that at least one update is specified
            boolean hasUpdates =
                (attributes != null && !attributes.isEmpty()) ||
                (newName != null && !newName.isBlank()) ||
                (description != null) ||
                (unsetAttributes != null && unsetAttributes.length > 0);

            if (!hasUpdates) {
                LOG.error(
                    "No updates specified. Use --set, --name, --description, or --unset to specify changes."
                );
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

            if (newName != null && !newName.isBlank()) {
                input.put("name", newName);
            }

            if (description != null) {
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

            // Add attributes to unset (null values)
            if (unsetAttributes != null) {
                for (String attr : unsetAttributes) {
                    input.put(attr, null);
                }
            }

            // Build the GraphQL mutation
            String mutation = buildUpdateMutation(input);

            // Print GraphQL mutation (unless in brief mode)
            if (!brief) {
                spec.commandLine().getOut().println("# GraphQL: " + mutation);
            }

            if (dryRun) {
                LOG.info("Dry run - would update:");
                LOG.info("  FQN: {}", fqn);
                if (!input.isEmpty()) {
                    LOG.info("  Set attributes: {}", input);
                }
                if (unsetAttributes != null && unsetAttributes.length > 0) {
                    LOG.info(
                        "  Unset attributes: {}",
                        String.join(", ", unsetAttributes)
                    );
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
                if (data != null && data.has("update")) {
                    var fqnNode = data.get("update").get("fqn");
                    if (fqnNode != null) {
                        spec.commandLine().getOut().println(fqnNode.asText());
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
            if (data != null && data.has("update")) {
                var success = data.get("update").get("success");
                if (success != null && !success.asBoolean()) {
                    return 1;
                }
            }

            return 0;
        } catch (Exception e) {
            LOG.error("Update failed: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Builds the GraphQL update mutation. Since the typed {@code EsmUpdateInput}
     * is a discriminated union by EClass, the mutation must wrap the user's
     * properties inside a {@code <type>: { ... }} slot. The slot name is
     * derived from the resolved element's EClass via a one-shot
     * {@code esm { resolve(fqn) { _type } }} query.
     */
    private String buildUpdateMutation(Map<String, Object> input)
        throws Exception {
        String slotName = resolveSlotNameFromFqn();

        StringBuilder mutation = new StringBuilder();
        mutation
            .append("mutation { update(fqn: \"")
            .append(escapeGraphQL(fqn))
            .append("\", input: { ")
            .append(slotName)
            .append(": {");

        boolean first = true;
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            if (!first) {
                mutation.append(", ");
            }
            first = false;

            Object value = entry.getValue();
            if (value == null) {
                mutation.append(entry.getKey()).append(": null");
            } else if (value instanceof Boolean) {
                mutation.append(entry.getKey()).append(": ").append(value);
            } else if (value instanceof Number) {
                mutation.append(entry.getKey()).append(": ").append(value);
            } else {
                mutation
                    .append(entry.getKey())
                    .append(": \"")
                    .append(escapeGraphQL(value.toString()))
                    .append("\"");
            }
        }

        mutation.append("} }) { success fqn type message } }");
        return mutation.toString();
    }

    /**
     * Resolves the FQN to its EClass name via a quick GraphQL query, then
     * converts to camelCase to match the {@code EsmUpdateInput} slot key.
     *
     * <p>If the resolve fails, returns a placeholder which will cause the
     * subsequent update mutation to fail with a clear server-side error.
     */
    private String resolveSlotNameFromFqn() throws Exception {
        String probe =
            "{ esm { resolve(fqn: \"" +
            escapeGraphQL(fqn) +
            "\") { _type } } }";
        JudoModelServer server = getServer();
        CrossModelSchema schema = server.getCrossModelSchema();
        String response = schema.execute(probe);
        var json = objectMapper.readTree(response);
        var data = json.get("data");
        if (
            data != null &&
            data.has("esm") &&
            data.get("esm").has("resolve") &&
            !data.get("esm").get("resolve").isNull() &&
            data.get("esm").get("resolve").has("_type")
        ) {
            String type = data.get("esm").get("resolve").get("_type").asText();
            return toCamelCase(type);
        }
        // Fallback: caller will see the server's "Element not found" message.
        return "unknownType";
    }

    private String toCamelCase(String pascalCase) {
        if (pascalCase == null || pascalCase.isEmpty()) return pascalCase;
        return (
            Character.toLowerCase(pascalCase.charAt(0)) + pascalCase.substring(1)
        );
    }

    /**
     * Gets the FQN of the element to update.
     *
     * @return the FQN
     */
    public String getFqn() {
        return fqn;
    }

    /**
     * Gets the new name.
     *
     * @return the new name, or null if not changing
     */
    public String getNewName() {
        return newName;
    }

    /**
     * Gets the additional attributes to set.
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
     * Gets the attributes to unset.
     *
     * @return the unset attributes array
     */
    public String[] getUnsetAttributes() {
        return unsetAttributes;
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
     * Checks if quiet mode is enabled.
     *
     * @return true if brief
     */
    public boolean isBrief() {
        return brief;
    }
}
