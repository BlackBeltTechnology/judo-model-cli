package hu.blackbelt.judo.cli;

import ch.qos.logback.classic.Level;
import hu.blackbelt.judo.cli.commands.*;
import hu.blackbelt.judo.cli.server.ServerManager;
import hu.blackbelt.judo.cli.util.SessionMetadata;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Unmatched;

/**
 * Thin CLI client that forwards commands to the JUDO Model Server.
 * <p>
 * This client:
 * <ol>
 *   <li>Parses --model-path (or auto-discovers model file)</li>
 *   <li>Ensures server is running for that model</li>
 *   <li>Forwards remaining arguments to the server</li>
 *   <li>Streams server output back to terminal</li>
 * </ol>
 * <p>
 * The server runs Picocli with all commands (graphql, save, discard, etc.)
 * and handles all actual operations.
 */
@Command(
    name = "judo-model-cli",
    version = "1.0.0",
    description = "JUDO Model CLI - query and modify JUDO models",
    subcommands = {
        JudoModelClient.ClientServerCommand.class,
        CommandLine.HelpCommand.class,
    }
)
public class JudoModelClient implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        JudoModelClient.class
    );

    @Option(
        names = { "-h", "--help" },
        description = "Show this help message and exit."
    )
    private boolean helpRequested;

    @Option(
        names = { "-V", "--version" },
        versionHelp = true,
        description = "Print version information and exit."
    )
    private boolean versionRequested;

    @Option(
        names = { "-m", "--model-path" },
        description = "Path to model file or directory (auto-discovers if not specified)"
    )
    private String modelPath;

    @Option(
        names = { "--db" },
        description = "Database provider for RDBMS model (e.g., postgresql, hsqldb)",
        completionCandidates = DbProviderCandidates.class
    )
    private String dbProvider;

    @Option(
        names = { "--idle-timeout" },
        description = "Server idle timeout in minutes (0 = disabled, default: 15)"
    )
    private Integer idleTimeoutMinutes;

    @Option(
        names = { "-v", "--verbose" },
        description = "Enable verbose (DEBUG) logging"
    )
    private boolean verbose;

    @Option(
        names = { "-q", "--quiet" },
        description = "Suppress log output (WARN only)"
    )
    private boolean quiet;

    /**
     * Completion candidates for --db option.
     * Dynamically discovers available RDBMS models from the derived models directory.
     */
    static class DbProviderCandidates implements Iterable<String> {

        @Override
        public java.util.Iterator<String> iterator() {
            List<String> providers = new ArrayList<>();
            try {
                // Look for derived models in application/model/target/generated-resources/model/
                Path currentDir = Path.of("").toAbsolutePath();
                Path derivedModelsDir = currentDir.resolve(
                    "application/model/target/generated-resources/model"
                );

                if (Files.isDirectory(derivedModelsDir)) {
                    // Pattern: projectname-rdbms_<provider>.model (not asm2rdbms or similar)
                    java.util.regex.Pattern pattern =
                        java.util.regex.Pattern.compile(
                            ".*-rdbms_([^.]+)\\.model$"
                        );
                    Files.list(derivedModelsDir)
                        .map(p -> p.getFileName().toString())
                        .filter(name -> !name.contains("2rdbms")) // Exclude transformation models
                        .forEach(name -> {
                            java.util.regex.Matcher matcher = pattern.matcher(
                                name
                            );
                            if (matcher.matches()) {
                                providers.add(matcher.group(1));
                            }
                        });
                }
            } catch (Exception e) {
                // Ignore errors during completion
            }
            return providers.iterator();
        }
    }

    @Unmatched
    private List<String> remainingArgs = new ArrayList<>();

    /**
     * Main entry point.
     */
    public static void main(String[] args) {
        JudoModelClient client = new JudoModelClient();
        CommandLine cmd = new CommandLine(client);
        // Stop parsing at first unmatched arg (subcommand name), so --help after it goes to server
        cmd.setStopAtUnmatched(true);
        // Configure logging before any command runs
        cmd.setExecutionStrategy(parseResult -> {
            (
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(
                    org.slf4j.Logger.ROOT_LOGGER_NAME
                )
            ).setLevel(client.getLogLevel());
            return new CommandLine.RunLast().execute(parseResult);
        });
        int exitCode = cmd.execute(args);
        System.exit(exitCode);
    }

    @Override
    public Integer call() {
        // Handle help request with conditional subcommands
        if (helpRequested) {
            return showHelp();
        }

        try {
            // Discover model path if not specified
            Path modelFile = discoverModelPath();
            if (modelFile == null) {
                LOG.error(
                    "No model file found. Use -m <path> to specify the model file."
                );
                return 1;
            }
            LOG.debug("Using model file: {}", modelFile);

            // If no command specified, forward --help to server to show available commands
            if (remainingArgs.isEmpty()) {
                remainingArgs.add("--help");
            }

            // Build args to forward, prepending verbosity flags
            List<String> argsToForward = new ArrayList<>();
            if (verbose) {
                argsToForward.add("-v");
            }
            if (quiet) {
                argsToForward.add("-q");
            }
            argsToForward.addAll(remainingArgs);

            // Try to connect to server with retry
            // (handles race condition when server is shutting down)
            int maxRetries = 2;
            for (int attempt = 0; attempt < maxRetries; attempt++) {
                LOG.debug("Checking if server is running... (attempt {})", attempt + 1);
                Optional<SessionMetadata> session = ensureServerRunning(modelFile);
                if (session.isEmpty()) {
                    LOG.error("Failed to start or connect to server.");
                    return 1;
                }
                LOG.debug("Server running on port {}", session.get().getPort());

                LOG.debug("Forwarding command to server: {}", argsToForward);

                // Forward args to server
                int result = forwardToServer(session.get(), argsToForward);

                // If successful, return
                if (result != -1) {
                    return result;
                }

                // Connection failed - server may have died during our check
                // Clean up stale session and retry
                LOG.debug("Server connection failed, cleaning up and retrying...");
                ServerManager.cleanupSession(modelFile);
            }

            LOG.error("Failed to communicate with server after {} attempts.", maxRetries);
            return 1;
        } catch (Exception e) {
            LOG.error("Error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Shows help with subcommands based on server state.
     * When server is NOT running: shows server and help commands.
     * When server IS running: shows all available commands.
     */
    private Integer showHelp() {
        CommandLine cmd = new CommandLine(this);

        // Check if model path is specified and server is running
        Path modelFile = discoverModelPath();
        boolean serverRunning =
            modelFile != null && ServerManager.isDaemonRunning(modelFile);

        // Note: server and help commands are already in @Command subcommands annotation

        if (serverRunning) {
            // Server is running - add all model commands
            cmd.addSubcommand("graphql", new GraphqlCommand());
            cmd.addSubcommand("query", new QueryCommand());
            cmd.addSubcommand("create", new CreateCommand());
            cmd.addSubcommand("update", new UpdateCommand());
            cmd.addSubcommand("delete", new DeleteCommand());
            cmd.addSubcommand("save", new SaveCommand());
            cmd.addSubcommand("discard", new DiscardCommand());
            cmd.addSubcommand("validate", new ValidateCommand());
            cmd.addSubcommand("transform", new TransformCommand());
        }

        cmd.usage(cmd.getOut());
        return 0;
    }

    /**
     * Discovers the model path from current directory or specified path.
     */
    Path discoverModelPath() {
        if (modelPath != null) {
            Path path = Path.of(modelPath);
            if (Files.isRegularFile(path)) {
                return path;
            }
            return null;
        }

        // Auto-discover: look for single .model file in ./model/ directory
        Path currentDir = Path.of("").toAbsolutePath();
        Path modelDir = currentDir.resolve("model");

        if (Files.isDirectory(modelDir)) {
            try {
                List<Path> modelFiles = Files.list(modelDir)
                    .filter(p -> p.getFileName().toString().endsWith(".model"))
                    .toList();

                if (modelFiles.size() == 1) {
                    return modelFiles.get(0);
                }
            } catch (Exception e) {
                // Fall through to error message
            }
        }

        return null;
    }

    /**
     * Ensures server is running for the model, starting it if needed.
     * <p>
     * With eager socket architecture, the server accepts connections immediately
     * and commands wait for models to load. This method just ensures the server
     * process is running and responding to PING.
     */
    private Optional<SessionMetadata> ensureServerRunning(Path modelFile) {
        // Check if server is already running and get session in one call
        // (avoids TOCTOU race where server stops between isDaemonRunning and getRunningDaemon)
        Optional<SessionMetadata> existingSession = ServerManager.getRunningDaemon(modelFile);
        if (existingSession.isPresent()) {
            LOG.debug("Server already running on port {}", existingSession.get().getPort());
            return existingSession;
        }

        // Start server in background
        try {
            LOG.info("Starting server...");
            startServerProcess(modelFile);

            // Simple retry loop - server opens socket immediately now
            // (models load in background, commands wait for them)
            int maxRetries = 300; // 30 seconds max
            for (int i = 0; i < maxRetries; i++) {
                Thread.sleep(100);
                if (ServerManager.isDaemonRunning(modelFile)) {
                    return ServerManager.getRunningDaemon(modelFile);
                }
            }

            LOG.error("Server failed to start within 30 seconds");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.info("Server startup interrupted");
        } catch (Exception e) {
            LOG.error("Failed to start server: {}", e.getMessage());
        }

        return Optional.empty();
    }

    /**
     * Starts the server process as a detached background daemon.
     */
    private void startServerProcess(Path modelFile) throws Exception {
        String javaHome = System.getProperty("java.home");
        String javaBin =
            javaHome + File.separator + "bin" + File.separator + "java";
        String classpath = System.getProperty("java.class.path");

        List<String> command = new ArrayList<>(
            Arrays.asList(
                javaBin,
                "-cp",
                classpath,
                JudoModelServer.class.getName(),
                "--model-path",
                modelFile.toAbsolutePath().toString()
            )
        );

        if (dbProvider != null) {
            command.add("--db");
            command.add(dbProvider);
        }

        if (idleTimeoutMinutes != null) {
            command.add("--idle-timeout");
            command.add(String.valueOf(idleTimeoutMinutes));
        }

        // Pass verbosity flags to server
        if (verbose) {
            command.add("-v");
        }
        if (quiet) {
            command.add("-q");
        }

        ProcessBuilder pb = new ProcessBuilder(command);

        // Redirect output to log file (append mode to preserve history)
        Path logFile = ServerManager.getLogFile(modelFile);
        Files.createDirectories(logFile.getParent());
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        pb.redirectErrorStream(true); // Merge stderr into stdout

        // Detach from parent process - don't inherit parent's stdin
        pb.redirectInput(ProcessBuilder.Redirect.PIPE);

        // Start the process
        Process process = pb.start();

        // Close the process streams from parent side to fully detach
        process.getOutputStream().close();
        process.getInputStream().close();
    }

    /**
     * Forwards arguments to the server and streams output back.
     * All output goes to stdout. Use --quiet to suppress logs for piping.
     *
     * @return exit code from server command, or -1 if connection failed (server may be down)
     */
    int forwardToServer(SessionMetadata session, List<String> args) {
        LOG.debug("Connecting to server on port {}...", session.getPort());
        try (
            Socket socket = new Socket("localhost", session.getPort());
            PrintWriter out = new PrintWriter(
                new OutputStreamWriter(
                    socket.getOutputStream(),
                    StandardCharsets.UTF_8
                ),
                true
            );
            BufferedReader in = new BufferedReader(
                new InputStreamReader(
                    socket.getInputStream(),
                    StandardCharsets.UTF_8
                )
            )
        ) {
            // Send command: EXEC <args>, quoting args with spaces
            StringBuilder command = new StringBuilder("EXEC");
            for (String arg : args) {
                command.append(" ");
                // Normalize newlines - collapse to single space for protocol safety
                // (GraphQL and other commands don't require newlines)
                String normalizedArg = arg
                    .replace("\r\n", " ")
                    .replace("\n", " ")
                    .replace("\r", " ");
                if (
                    normalizedArg.contains(" ") || normalizedArg.contains("'")
                ) {
                    command
                        .append("\"")
                        .append(normalizedArg.replace("\"", "\\\""))
                        .append("\"");
                } else {
                    command.append(normalizedArg);
                }
            }
            out.println(command);

            // Stream output back to terminal
            String line;
            int exitCode = 0;
            while ((line = in.readLine()) != null) {
                if (line.equals("END")) {
                    break;
                }
                if (line.startsWith("EXIT:")) {
                    exitCode = Integer.parseInt(line.substring(5).trim());
                } else {
                    System.out.println(line);
                }
            }

            return exitCode;
        } catch (java.net.ConnectException e) {
            // Connection refused - server is down, return -1 to trigger retry
            LOG.debug("Connection refused - server may be down: {}", e.getMessage());
            return -1;
        } catch (Exception e) {
            LOG.error("Error communicating with server: {}", e.getMessage());
            return 1;
        }
    }

    /**
     * Gets the log level based on verbosity flags.
     * Default = INFO, -q = WARN, -v = DEBUG.
     */
    private Level getLogLevel() {
        if (quiet) {
            return Level.WARN;
        } else if (verbose) {
            return Level.DEBUG;
        } else {
            return Level.INFO;
        }
    }

    // =========================================================================
    // Client-side Server Command (uses Picocli properly)
    // =========================================================================

    /**
     * Client-side server command that handles server management locally.
     * Uses proper Picocli subcommand structure instead of manual string parsing.
     */
    @Command(
        name = "server",
        description = "Server management commands",
        subcommands = {
            ServerStatusCommand.class,
            ServerStopCommand.class,
            CommandLine.HelpCommand.class,
        }
    )
    public static class ClientServerCommand implements Callable<Integer> {

        @ParentCommand
        JudoModelClient parent;

        @Override
        public Integer call() {
            // No subcommand specified - show help
            new CommandLine(this).usage(System.out);
            return 0;
        }
    }

    /**
     * Shows server and model status.
     * If server is running, forwards to server to get full status including loaded models.
     * If server is not running, shows local status.
     */
    @Command(name = "status", description = "Show server and model status")
    public static class ServerStatusCommand implements Callable<Integer> {

        private static final Logger LOG = LoggerFactory.getLogger(
            ServerStatusCommand.class
        );

        @ParentCommand
        ClientServerCommand parent;

        @Override
        public Integer call() {
            Path modelFile = parent.parent.discoverModelPath();
            if (modelFile == null) {
                LOG.error(
                    "No model file found. Use -m <path> to specify the model file."
                );
                return 1;
            }

            if (!ServerManager.isDaemonRunning(modelFile)) {
                LOG.info("Server: Not running");
                return 0;
            }

            // Forward to server to get full status with loaded models
            Optional<SessionMetadata> session = ServerManager.getRunningDaemon(
                modelFile
            );
            if (session.isEmpty()) {
                LOG.info("Server: Not running");
                return 0;
            }

            return parent.parent.forwardToServer(
                session.get(),
                List.of("server", "status")
            );
        }
    }

    /**
     * Stops the running server.
     * Handled locally in the client because stopping shouldn't require the server to be started.
     */
    @Command(name = "stop", description = "Stop the running server")
    public static class ServerStopCommand implements Callable<Integer> {

        private static final Logger LOG = LoggerFactory.getLogger(
            ServerStopCommand.class
        );

        @Option(
            names = { "-f", "--force" },
            description = "Stop even with unsaved changes"
        )
        boolean force;

        @ParentCommand
        ClientServerCommand parent;

        @Override
        public Integer call() {
            Path modelFile = parent.parent.discoverModelPath();
            if (modelFile == null) {
                LOG.error(
                    "No model file found. Use -m <path> to specify the model file."
                );
                return 1;
            }

            if (!ServerManager.isDaemonRunning(modelFile)) {
                LOG.info("No server is running.");
                return 0;
            }

            if (!force && ServerManager.hasDirtyFile(modelFile)) {
                LOG.warn(
                    "There are unsaved changes. Use --force to stop anyway, or 'save' first."
                );
                return 1;
            }

            if (ServerManager.sendShutdown(modelFile)) {
                LOG.info("Server stopping...");
                return 0;
            } else {
                LOG.error("Failed to stop server.");
                return 1;
            }
        }
    }
}
