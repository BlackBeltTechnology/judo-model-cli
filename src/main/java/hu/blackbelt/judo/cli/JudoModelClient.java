package hu.blackbelt.judo.cli;

import hu.blackbelt.judo.cli.commands.*;
import hu.blackbelt.judo.cli.daemon.ServerManager;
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
    description = "JUDO Model CLI - query and modify JUDO models"
)
public class JudoModelClient implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(JudoModelClient.class);

    @Option(
        names = {"-h", "--help"},
        description = "Show this help message and exit."
    )
    private boolean helpRequested;

    @Option(
        names = {"-V", "--version"},
        versionHelp = true,
        description = "Print version information and exit."
    )
    private boolean versionRequested;

    @Option(
        names = {"-m", "--model-path"},
        description = "Path to model file or directory (auto-discovers if not specified)"
    )
    private String modelPath;

    @Option(
        names = {"--db"},
        description = "Database provider for RDBMS model (e.g., postgresql, hsqldb)",
        completionCandidates = DbProviderCandidates.class
    )
    private String dbProvider;

    @Option(
        names = {"--idle-timeout"},
        description = "Server idle timeout in minutes (0 = disabled, default: 15)"
    )
    private Integer idleTimeoutMinutes;

    @Option(
        names = {"-v", "--verbose"},
        description = "Enable verbose (DEBUG) logging"
    )
    private boolean verbose;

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
                Path derivedModelsDir = currentDir.resolve("application/model/target/generated-resources/model");

                if (Files.isDirectory(derivedModelsDir)) {
                    // Pattern: projectname-rdbms_<provider>.model (not asm2rdbms or similar)
                    java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(".*-rdbms_([^.]+)\\.model$");
                    Files.list(derivedModelsDir)
                        .map(p -> p.getFileName().toString())
                        .filter(name -> !name.contains("2rdbms")) // Exclude transformation models
                        .forEach(name -> {
                            java.util.regex.Matcher matcher = pattern.matcher(name);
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
        CommandLine cmd = new CommandLine(new JudoModelClient());
        // Stop parsing at first unmatched arg (subcommand name), so --help after it goes to server
        cmd.setStopAtUnmatched(true);
        int exitCode = cmd.execute(args);
        System.exit(exitCode);
    }

    @Override
    public Integer call() {
        // Configure logging for thin client
        if (verbose) {
            ch.qos.logback.classic.Logger rootLogger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
            rootLogger.setLevel(ch.qos.logback.classic.Level.DEBUG);
        }

        // Handle help request with conditional subcommands
        if (helpRequested) {
            return showHelp();
        }

        try {
            // Discover model path if not specified
            Path modelFile = discoverModelPath();
            if (modelFile == null) {
                LOG.error("No model file found. Use -m <path> to specify the model file.");
                return 1;
            }

            // If no command specified, forward --help to server to show available commands
            if (remainingArgs.isEmpty()) {
                remainingArgs.add("--help");
            }

            // Ensure server is running
            Optional<SessionMetadata> session = ensureServerRunning(modelFile);
            if (session.isEmpty()) {
                LOG.error("Failed to start or connect to server.");
                return 1;
            }

            // Build args to forward, prepending -v if verbose
            List<String> argsToForward = new ArrayList<>();
            if (verbose) {
                argsToForward.add("-v");
            }
            argsToForward.addAll(remainingArgs);

            // Forward args to server
            return forwardToServer(session.get(), argsToForward);

        } catch (Exception e) {
            LOG.error("Error: {}", e.getMessage());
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
        boolean serverRunning = modelFile != null && ServerManager.isDaemonRunning(modelFile);

        // Always add server and help commands
        cmd.addSubcommand("server", new ServerCommand());
        cmd.addSubcommand("help", new CommandLine.HelpCommand());

        if (serverRunning) {
            // Server is running - add all model commands
            cmd.addSubcommand("graphql", new GraphqlCommand());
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
    private Path discoverModelPath() {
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
     */
    private Optional<SessionMetadata> ensureServerRunning(Path modelFile) {
        // Check if server is already running
        if (ServerManager.isDaemonRunning(modelFile)) {
            return ServerManager.getRunningDaemon(modelFile);
        }

        // Start server in background
        try {
            startServerProcess(modelFile);

            // Wait for server to be ready (poll for session file)
            for (int i = 0; i < 50; i++) { // 5 second timeout
                Thread.sleep(100);
                if (ServerManager.isDaemonRunning(modelFile)) {
                    return ServerManager.getRunningDaemon(modelFile);
                }
            }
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
        String javaBin = javaHome + File.separator + "bin" + File.separator + "java";
        String classpath = System.getProperty("java.class.path");

        List<String> command = new ArrayList<>(Arrays.asList(
            javaBin,
            "-cp", classpath,
            JudoModelServer.class.getName(),
            "--model-path", modelFile.toAbsolutePath().toString()
        ));

        if (dbProvider != null) {
            command.add("--db");
            command.add(dbProvider);
        }

        if (idleTimeoutMinutes != null) {
            command.add("--idle-timeout");
            command.add(String.valueOf(idleTimeoutMinutes));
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
     * Uses two sockets: command socket for logs/control, stdout socket for clean output.
     *
     * Protocol:
     * 1. Client connects to command socket
     * 2. Client sends EXEC command
     * 3. Client connects to stdout socket (server starts accepting after receiving EXEC)
     * 4. Server executes command, sends output to respective sockets
     * 5. Client reads from both until END on command socket
     */
    private int forwardToServer(SessionMetadata session, List<String> args) {
        // Check if server supports two-socket protocol (has stdoutPort)
        int stdoutPort = session.getStdoutPort();
        if (stdoutPort <= 0) {
            // Fall back to legacy single-socket protocol
            return forwardToServerLegacy(session, args);
        }

        Socket commandSocket = null;
        Socket stdoutSocket = null;

        try {
            // 1. Connect to command socket
            commandSocket = new Socket("localhost", session.getPort());
            PrintWriter commandOut = new PrintWriter(
                new OutputStreamWriter(commandSocket.getOutputStream(), StandardCharsets.UTF_8), true);
            BufferedReader commandIn = new BufferedReader(
                new InputStreamReader(commandSocket.getInputStream(), StandardCharsets.UTF_8));

            // 2. Send EXEC command first (server will start waiting for stdout socket)
            StringBuilder command = new StringBuilder("EXEC");
            for (String arg : args) {
                command.append(" ");
                if (arg.contains(" ") || arg.contains("'")) {
                    command.append("\"").append(arg.replace("\"", "\\\"")).append("\"");
                } else {
                    command.append(arg);
                }
            }
            commandOut.println(command);

            // 3. Connect to stdout socket (after sending EXEC so server is ready to accept)
            stdoutSocket = new Socket("localhost", stdoutPort);
            BufferedReader stdoutIn = new BufferedReader(
                new InputStreamReader(stdoutSocket.getInputStream(), StandardCharsets.UTF_8));

            // 4. Start thread to read stdout socket -> System.out
            Thread stdoutThread = new Thread(() -> {
                try {
                    String line;
                    while ((line = stdoutIn.readLine()) != null) {
                        System.out.println(line);
                    }
                } catch (Exception e) {
                    // Socket closed, normal termination
                }
            }, "stdout-reader");
            stdoutThread.start();

            // 5. Read command socket -> System.err (logs)
            String line;
            int exitCode = 0;
            while ((line = commandIn.readLine()) != null) {
                if (line.equals("END")) {
                    break;
                }
                if (line.startsWith("EXIT:")) {
                    exitCode = Integer.parseInt(line.substring(5).trim());
                } else if (!line.isEmpty()) {
                    // Log messages go to stderr
                    System.err.println(line);
                }
            }

            // Wait for stdout thread to finish
            stdoutThread.join(1000);

            return exitCode;

        } catch (Exception e) {
            LOG.error("Error communicating with server: {}", e.getMessage());
            return 1;
        } finally {
            // Close sockets
            if (commandSocket != null) {
                try { commandSocket.close(); } catch (Exception e) { /* ignore */ }
            }
            if (stdoutSocket != null) {
                try { stdoutSocket.close(); } catch (Exception e) { /* ignore */ }
            }
        }
    }

    /**
     * Legacy single-socket protocol for backward compatibility.
     */
    private int forwardToServerLegacy(SessionMetadata session, List<String> args) {
        try (Socket socket = new Socket("localhost", session.getPort());
             PrintWriter out = new PrintWriter(
                 new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader in = new BufferedReader(
                 new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            // Send command: EXEC <args>, quoting args with spaces
            StringBuilder command = new StringBuilder("EXEC");
            for (String arg : args) {
                command.append(" ");
                if (arg.contains(" ") || arg.contains("'")) {
                    command.append("\"").append(arg.replace("\"", "\\\"")).append("\"");
                } else {
                    command.append(arg);
                }
            }
            out.println(command);

            // Stream output back to terminal (legacy format with logger prefix)
            String line;
            int exitCode = 0;
            boolean inCleanOutput = false;

            while ((line = in.readLine()) != null) {
                if (line.equals("END")) {
                    break;
                }
                if (line.startsWith("EXIT:")) {
                    exitCode = Integer.parseInt(line.substring(5).trim());
                } else {
                    int separatorIndex = line.indexOf('|');
                    if (separatorIndex > 0) {
                        String loggerName = line.substring(0, separatorIndex);
                        String message = line.substring(separatorIndex + 1);

                        if ("graphql.output".equals(loggerName)) {
                            System.out.println(message);
                            inCleanOutput = true;
                        } else {
                            System.err.println(message);
                            inCleanOutput = false;
                        }
                    } else if (inCleanOutput) {
                        System.out.println(line);
                    } else {
                        System.err.println(line);
                    }
                }
            }

            return exitCode;

        } catch (Exception e) {
            LOG.error("Error communicating with server: {}", e.getMessage());
            return 1;
        }
    }
}
