package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Command for server management operations.
 */
@Command(
    name = "server",
    description = "Server management commands",
    mixinStandardHelpOptions = true,
    subcommands = {
        ServerCommand.StatusCommand.class,
        ServerCommand.StopCommand.class,
        CommandLine.HelpCommand.class,
    }
)
public class ServerCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        ServerCommand.class
    );

    @Override
    public Integer call() {
        // Show help - picocli will handle this via mixinStandardHelpOptions
        LOG.info("Usage: server <command>");
        LOG.info("Commands: status, stop");
        LOG.info("Run 'server --help' for more information.");
        return 0;
    }

    /**
     * Subcommand to show server and model status.
     */
    @Command(
        name = "status",
        description = "Show server and model status",
        mixinStandardHelpOptions = true
    )
    public static class StatusCommand implements Callable<Integer> {

        private static final Logger LOG = LoggerFactory.getLogger(
            StatusCommand.class
        );

        @Option(names = { "--json" }, description = "Output as JSON")
        private boolean jsonOutput;

        private final ObjectMapper objectMapper = new ObjectMapper().enable(
            SerializationFeature.INDENT_OUTPUT
        );

        @Override
        public Integer call() {
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                if (jsonOutput) {
                    LOG.info("{{\"running\": false}}");
                } else {
                    LOG.info("Server: Not running");
                }
                return 0;
            }

            PersistenceThread persistence = server.getPersistenceThread();
            // Unsaved = pending changes in memory OR changes already written to .dirty file
            boolean hasUnsavedChanges =
                persistence != null &&
                (persistence.isDirty() || persistence.dirtyFileExists());

            // Get model loading status
            ModelSchemaRegistry registry = server.getModelSchemaRegistry();
            Map<String, String> modelStatus = registry != null
                ? registry.getLoadingStatus()
                : Map.of();

            // Get overall model loading state
            boolean modelsLoading = server.isModelsLoading();
            boolean modelsReady = server.isModelsReady();
            Throwable modelError = server.getModelLoadError();
            String modelState = modelError != null ? "error" :
                               modelsLoading ? "loading" :
                               modelsReady ? "ready" : "initializing";

            if (jsonOutput) {
                ObjectNode json = objectMapper.createObjectNode();
                json.put("running", true);
                json.put("port", server.getPort());
                json.put("modelPath", server.getModelPath().toString());
                json.put("isDirty", hasUnsavedChanges);
                json.put("modelState", modelState);
                if (modelError != null) {
                    json.put("modelError", modelError.getMessage());
                }
                if (persistence != null) {
                    json.put(
                        "dirtyFilePath",
                        persistence.getDirtyFilePath().toString()
                    );
                }
                // Add model loading status
                ObjectNode modelsNode = objectMapper.createObjectNode();
                for (Map.Entry<String, String> entry : modelStatus.entrySet()) {
                    modelsNode.put(entry.getKey(), entry.getValue());
                }
                json.set("models", modelsNode);
                try {
                    LOG.info(objectMapper.writeValueAsString(json));
                } catch (Exception e) {
                    LOG.error("Failed to serialize status: {}", e.getMessage());
                    return 1;
                }
            } else {
                LOG.info("Server Status");
                LOG.info("=============");
                LOG.info("");
                LOG.info("Running:      true");
                LOG.info("Port:         {}", server.getPort());
                LOG.info("Model Path:   {}", server.getModelPath());
                LOG.info("Model State:  {}", modelState);
                if (modelError != null) {
                    LOG.info("Model Error:  {}", modelError.getMessage());
                }
                LOG.info("");
                LOG.info(
                    "Unsaved Changes: {}",
                    hasUnsavedChanges ? "YES" : "no"
                );
                if (persistence != null) {
                    LOG.info(
                        "Dirty File:      {}",
                        persistence.getDirtyFilePath()
                    );
                }

                // Show model loading status
                LOG.info("");
                LOG.info("Models:");
                for (Map.Entry<String, String> entry : modelStatus.entrySet()) {
                    String statusIcon = switch (entry.getValue()) {
                        case "loaded" -> "✓";
                        case "loading" -> "⟳";
                        case "pending" -> "○";
                        default -> "?";
                    };
                    LOG.info(
                        "  {} {} ({})",
                        statusIcon,
                        entry.getKey().toUpperCase(),
                        entry.getValue()
                    );
                }
            }

            return 0;
        }
    }

    /**
     * Subcommand to stop the running server.
     */
    @Command(
        name = "stop",
        description = "Stop the running server",
        mixinStandardHelpOptions = true
    )
    public static class StopCommand implements Callable<Integer> {

        private static final Logger LOG = LoggerFactory.getLogger(
            StopCommand.class
        );

        @Option(
            names = { "-f", "--force" },
            description = "Stop even if there are unsaved changes"
        )
        private boolean force;

        @Override
        public Integer call() {
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                LOG.info("No server is running.");
                return 0;
            }

            PersistenceThread persistence = server.getPersistenceThread();
            // Unsaved = pending changes in memory OR changes already written to .dirty file
            boolean hasUnsavedChanges =
                persistence != null &&
                (persistence.isDirty() || persistence.dirtyFileExists());

            // Check for unsaved changes unless --force is used
            if (!force && hasUnsavedChanges) {
                LOG.warn(
                    "There are unsaved changes. Use --force to stop anyway, or 'save' first."
                );
                return 1;
            }

            // Request shutdown
            server.requestShutdown();
            LOG.info("Server stopping...");
            return 0;
        }
    }
}
