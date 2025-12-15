package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Command for creating new ESM elements.
 */
@Command(
    name = "create",
    description = "Create a new ESM element",
    mixinStandardHelpOptions = true
)
public class CreateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(CreateCommand.class);

    @Option(
        names = {"--type", "-t"},
        required = true,
        description = "Type of element to create (e.g., EntityType, DataMember, EnumType)"
    )
    private String type;

    @Option(
        names = {"--name", "-n"},
        required = true,
        description = "Name of the new element"
    )
    private String name;

    @Option(
        names = {"--namespace", "--ns"},
        required = true,
        description = "Namespace FQN where the element will be created (e.g., demo::types)"
    )
    private String namespace;

    @Option(
        names = {"--set", "-s"},
        description = "Additional attributes to set (format: key=value). Can be specified multiple times.",
        split = ","
    )
    private Map<String, String> attributes;

    @Option(
        names = {"--description", "-d"},
        description = "Description for the new element"
    )
    private String description;

    @Option(
        names = {"--dry-run"},
        description = "Validate the operation without actually creating the element"
    )
    private boolean dryRun;

    @Option(
        names = {"--quiet", "-q"},
        description = "Only output the FQN of the created element (or error)"
    )
    private boolean quiet;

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
                LOG.error("ESM model is not loaded. Please ensure the ESM model is available.");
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
                    input.put(entry.getKey(), parseAttributeValue(entry.getValue()));
                }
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
            CrossModelSchema schema = getServer().getCrossModelSchema();
            String mutation = buildCreateMutation();
            String result = schema.execute(mutation);

            // Output the result
            if (quiet) {
                // Parse result to extract FQN
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has("create")) {
                    var fqn = data.get("create").get("fqn");
                    if (fqn != null) {
                        LOG.info(fqn.asText());
                    }
                }
            } else {
                LOG.info(result);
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
     * Parses an attribute value, attempting to convert to appropriate types.
     *
     * @param value the string value
     * @return the parsed value (Boolean, Integer, or String)
     */
    private Object parseAttributeValue(String value) {
        if (value == null) {
            return null;
        }

        // Try boolean
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }

        // Try integer
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            // Not an integer
        }

        // Try double
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            // Not a double
        }

        // Return as string
        return value;
    }

    /**
     * Builds the GraphQL create mutation.
     */
    private String buildCreateMutation() {
        StringBuilder mutation = new StringBuilder();
        mutation.append("mutation { create(type: \"").append(type).append("\", input: {");
        mutation.append("name: \"").append(name).append("\"");
        mutation.append(", namespace: \"").append(namespace).append("\"");

        if (description != null && !description.isBlank()) {
            mutation.append(", description: \"").append(escapeGraphQL(description)).append("\"");
        }

        if (attributes != null) {
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                Object value = parseAttributeValue(entry.getValue());
                if (value instanceof Boolean) {
                    mutation.append(", ").append(entry.getKey()).append(": ").append(value);
                } else if (value instanceof Number) {
                    mutation.append(", ").append(entry.getKey()).append(": ").append(value);
                } else {
                    mutation.append(", ").append(entry.getKey()).append(": \"").append(escapeGraphQL(value.toString())).append("\"");
                }
            }
        }

        mutation.append("}) { success fqn type message } }");
        return mutation.toString();
    }

    /**
     * Escapes special characters for GraphQL strings.
     */
    private String escapeGraphQL(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Gets the server instance.
     */
    private MainCommand getServer() {
        MainCommand server = MainCommand.getInstance();
        if (server == null) {
            throw new IllegalStateException("Server not running");
        }
        return server;
    }

    /**
     * Gets the ModelSchemaRegistry from the server.
     */
    private ModelSchemaRegistry getSchemaRegistry() {
        MainCommand server = MainCommand.getInstance();
        if (server != null) {
            return server.getModelSchemaRegistry();
        }
        return new ModelSchemaRegistry();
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
     * Checks if quiet mode is enabled.
     *
     * @return true if quiet
     */
    public boolean isQuiet() {
        return quiet;
    }
}
