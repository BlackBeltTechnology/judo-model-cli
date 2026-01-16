package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for deleting ESM elements.
 */
@Command(
    name = "delete",
    description = "Delete an ESM element by FQN",
    mixinStandardHelpOptions = true
)
public class DeleteCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        DeleteCommand.class
    );

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--fqn", "-f" },
        required = true,
        description = "Fully Qualified Name of the element to delete (e.g., demo::types::Person)"
    )
    private String fqn;

    @Option(
        names = { "--force" },
        description = "Force deletion even if the element is referenced by other elements"
    )
    private boolean force;

    @Option(
        names = { "--dry-run" },
        description = "Validate the operation without actually deleting the element"
    )
    private boolean dryRun;

    @Option(
        names = { "--brief" },
        description = "Only output success/failure (no details)"
    )
    private boolean brief;

    @Option(names = { "--yes", "-y" }, description = "Skip confirmation prompt")
    private boolean skipConfirmation;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
            // Validate inputs
            if (fqn == null || fqn.isBlank()) {
                LOG.error("FQN is required");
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

            // Build the GraphQL mutation
            String mutation = buildDeleteMutation();

            // Print GraphQL mutation (unless in brief mode)
            if (!brief) {
                spec.commandLine().getOut().println("# GraphQL: " + mutation);
            }

            if (dryRun) {
                LOG.info("Dry run - would delete:");
                LOG.info("  FQN: {}", fqn);
                LOG.info("  Force: {}", force);
                return 0;
            }

            // Confirm deletion if not skipped
            if (!skipConfirmation && !brief) {
                LOG.warn("Use --yes to confirm deletion of '{}'", fqn);
                return 1;
            }

            // Execute GraphQL mutation
            CrossModelSchema schema = getServer().getCrossModelSchema();
            String result = schema.execute(mutation);

            // Output the result
            if (brief) {
                // Parse result to check success
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has("delete")) {
                    var success = data.get("delete").get("success");
                    if (success != null && success.asBoolean()) {
                        spec.commandLine().getOut().println("OK");
                    }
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
            if (data != null && data.has("delete")) {
                var success = data.get("delete").get("success");
                if (success != null && !success.asBoolean()) {
                    return 1;
                }
            }

            return 0;
        } catch (Exception e) {
            LOG.error("Delete failed: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Builds the GraphQL delete mutation.
     */
    private String buildDeleteMutation() {
        StringBuilder mutation = new StringBuilder();
        mutation
            .append("mutation { delete(fqn: \"")
            .append(escapeGraphQL(fqn))
            .append("\"");
        if (force) {
            mutation.append(", force: true");
        }
        mutation.append(") { success deletedFqn message } }");
        return mutation.toString();
    }

    /**
     * Gets the FQN of the element to delete.
     *
     * @return the FQN
     */
    public String getFqn() {
        return fqn;
    }

    /**
     * Checks if force mode is enabled.
     *
     * @return true if force deletion is enabled
     */
    public boolean isForce() {
        return force;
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

    /**
     * Checks if confirmation should be skipped.
     *
     * @return true if confirmation should be skipped
     */
    public boolean isSkipConfirmation() {
        return skipConfirmation;
    }
}
