package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.util.Map;
import java.util.concurrent.Callable;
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

    @picocli.CommandLine.Spec
    picocli.CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        // Show help - picocli will handle this via mixinStandardHelpOptions
        spec.commandLine().usage(spec.commandLine().getOut());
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

        @Option(names = { "--json" }, description = "Output as JSON")
        private boolean jsonOutput;

        @picocli.CommandLine.Spec
        picocli.CommandLine.Model.CommandSpec spec;

        private final ObjectMapper objectMapper = new ObjectMapper().enable(
            SerializationFeature.INDENT_OUTPUT
        );

        @Override
        public Integer call() {
            java.io.PrintWriter out = spec.commandLine().getOut();
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                if (jsonOutput) {
                    out.println("{\"running\": false}");
                } else {
                    out.println("Server: Not running");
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
            // A model that is not loaded: say whether it can be loaded
            Map<String, String> modelProblems = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, String> entry : modelStatus.entrySet()) {
                String kind = "pending".equals(entry.getValue()) ? server.derivedModelProblemKind(entry.getKey()) : null;
                if (kind != null) {
                    entry.setValue(kind);
                    modelProblems.put(entry.getKey(), server.derivedModelProblem(entry.getKey()));
                }
            }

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
                if (!modelProblems.isEmpty()) {
                    json.set("modelProblems", objectMapper.valueToTree(modelProblems));
                }
                try {
                    out.println(objectMapper.writeValueAsString(json));
                } catch (Exception e) {
                    out.println("error failed to serialize status: " + e.getMessage());
                    return 1;
                }
            } else {
                out.println("Server Status");
                out.println("=============");
                out.println("");
                out.println("Running:      true");
                out.println("Port:         " + server.getPort());
                out.println("Model Path:   " + server.getModelPath());
                out.println("Model State:  " + modelState);
                if (modelError != null) {
                    out.println("Model Error:  " + modelError.getMessage());
                }
                out.println("");
                out.println("Unsaved Changes: " + (hasUnsavedChanges ? "YES" : "no"));
                if (persistence != null) {
                    out.println("Dirty File:      " + persistence.getDirtyFilePath());
                }

                // Show model loading status
                out.println("");
                out.println("Models:");
                for (Map.Entry<String, String> entry : modelStatus.entrySet()) {
                    String statusIcon = switch (entry.getValue()) {
                        case "loaded" -> "✓";
                        case "loading" -> "⟳";
                        case "pending" -> "○";
                        case "missing", "failed" -> "✗";
                        default -> "?";
                    };
                    String problem = modelProblems.get(entry.getKey());
                    out.println("  " + statusIcon + " " + entry.getKey().toUpperCase() + " (" + entry.getValue() + ")"
                        + (problem != null ? ": " + problem : ""));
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

        @Option(
            names = { "-f", "--force" },
            description = "Stop even if there are unsaved changes"
        )
        private boolean force;

        @picocli.CommandLine.Spec
        picocli.CommandLine.Model.CommandSpec spec;

        @Override
        public Integer call() {
            java.io.PrintWriter out = spec.commandLine().getOut();
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                out.println("No server is running.");
                return 0;
            }

            PersistenceThread persistence = server.getPersistenceThread();
            // Unsaved = pending changes in memory OR changes already written to .dirty file
            boolean hasUnsavedChanges =
                persistence != null &&
                (persistence.isDirty() || persistence.dirtyFileExists());

            // Check for unsaved changes unless --force is used
            if (!force && hasUnsavedChanges) {
                out.println("error there are unsaved changes");
                out.println("fix judo-cli -m " + server.getModelPath() + " save   # or: server stop --force");
                return 1;
            }

            // Request shutdown
            server.requestShutdown();
            out.println("Server stopping...");
            return 0;
        }
    }
}
