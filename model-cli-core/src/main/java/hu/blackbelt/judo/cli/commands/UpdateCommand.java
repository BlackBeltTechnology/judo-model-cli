package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Command for updating existing ESM elements.
 */
@Command(
    name = "update",
    description = "Update an existing ESM element by FQN",
    mixinStandardHelpOptions = true
)
public class UpdateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(UpdateCommand.class);

    @Option(
        names = {"--fqn", "-f"},
        required = true,
        description = "Fully Qualified Name of the element to update (e.g., demo::types::Person)"
    )
    private String fqn;

    @Option(
        names = {"--set", "-s"},
        description = "Attributes to update (format: key=value). Can be specified multiple times.",
        split = ","
    )
    private Map<String, String> attributes;

    @Option(
        names = {"--name", "-n"},
        description = "New name for the element (shorthand for --set name=...)"
    )
    private String newName;

    @Option(
        names = {"--description", "-d"},
        description = "New description for the element"
    )
    private String description;

    @Option(
        names = {"--unset", "-u"},
        description = "Attributes to unset/clear. Can be specified multiple times.",
        split = ","
    )
    private String[] unsetAttributes;

    @Option(
        names = {"--dry-run"},
        description = "Validate the operation without actually updating the element"
    )
    private boolean dryRun;

    @Option(
        names = {"--quiet", "-q"},
        description = "Only output the FQN of the updated element (or error)"
    )
    private boolean quiet;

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
            boolean hasUpdates = (attributes != null && !attributes.isEmpty())
                    || (newName != null && !newName.isBlank())
                    || (description != null)
                    || (unsetAttributes != null && unsetAttributes.length > 0);

            if (!hasUpdates) {
                LOG.error("No updates specified. Use --set, --name, --description, or --unset to specify changes.");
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

            if (newName != null && !newName.isBlank()) {
                input.put("name", newName);
            }

            if (description != null) {
                input.put("description", description);
            }

            // Add additional attributes
            if (attributes != null) {
                for (Map.Entry<String, String> entry : attributes.entrySet()) {
                    input.put(entry.getKey(), parseAttributeValue(entry.getValue()));
                }
            }

            if (dryRun) {
                LOG.info("Dry run - would update:");
                LOG.info("  FQN: {}", fqn);
                if (!input.isEmpty()) {
                    LOG.info("  Set attributes: {}", input);
                }
                if (unsetAttributes != null && unsetAttributes.length > 0) {
                    LOG.info("  Unset attributes: {}", String.join(", ", unsetAttributes));
                }
                return 0;
            }

            // Execute GraphQL mutation
            CrossModelSchema schema = getServer().getCrossModelSchema();
            String mutation = buildUpdateMutation(input);
            String result = schema.execute(mutation);

            // Output the result
            if (quiet) {
                // Parse result to extract FQN
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has("update")) {
                    var fqnNode = data.get("update").get("fqn");
                    if (fqnNode != null) {
                        LOG.info(fqnNode.asText());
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
     * Builds the GraphQL update mutation.
     */
    private String buildUpdateMutation(Map<String, Object> input) {
        StringBuilder mutation = new StringBuilder();
        mutation.append("mutation { update(fqn: \"").append(escapeGraphQL(fqn)).append("\", input: {");

        boolean first = true;
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            if (!first) {
                mutation.append(", ");
            }
            first = false;

            Object value = entry.getValue();
            if (value instanceof Boolean) {
                mutation.append(entry.getKey()).append(": ").append(value);
            } else if (value instanceof Number) {
                mutation.append(entry.getKey()).append(": ").append(value);
            } else {
                mutation.append(entry.getKey()).append(": \"").append(escapeGraphQL(value.toString())).append("\"");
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
     * @return true if quiet
     */
    public boolean isQuiet() {
        return quiet;
    }
}
