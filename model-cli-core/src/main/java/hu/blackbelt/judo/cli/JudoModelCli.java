package hu.blackbelt.judo.cli;

import hu.blackbelt.judo.cli.daemon.DaemonManager;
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
    mixinStandardHelpOptions = true,
    version = "1.0.0",
    description = "JUDO Model CLI - forwards commands to model server"
)
public class JudoModelCli implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(JudoModelCli.class);

    @Option(
        names = {"--model-path", "-m"},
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
        int exitCode = new CommandLine(new JudoModelCli()).execute(args);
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

        try {
            // Discover model path if not specified
            Path modelFile = discoverModelPath();
            if (modelFile == null) {
                System.err.println("Error: No model file found.");
                System.err.println("Run the CLI from your project root (where ./model/ directory exists)");
                System.err.println("or use --model-path (-m) to specify the model file.");
                return 1;
            }

            // Ensure server is running
            Optional<SessionMetadata> session = ensureServerRunning(modelFile);
            if (session.isEmpty()) {
                System.err.println("Error: Failed to start or connect to server.");
                return 1;
            }

            // Build args to forward, prepending -v if verbose
            List<String> argsToForward = new ArrayList<>();
            if (verbose) {
                argsToForward.add("-v");
            }
            argsToForward.addAll(remainingArgs);

            // If no remaining args, show help
            if (remainingArgs.isEmpty()) {
                argsToForward.add("--help");
            }

            // Forward args to server
            return forwardToServer(session.get(), argsToForward);

        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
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
        if (DaemonManager.isDaemonRunning(modelFile)) {
            return DaemonManager.getRunningDaemon(modelFile);
        }

        // Start server in background
        try {
            startServerProcess(modelFile);

            // Wait for server to be ready (poll for session file)
            for (int i = 0; i < 50; i++) { // 5 second timeout
                Thread.sleep(100);
                if (DaemonManager.isDaemonRunning(modelFile)) {
                    return DaemonManager.getRunningDaemon(modelFile);
                }
            }
        } catch (Exception e) {
            System.err.println("Failed to start server: " + e.getMessage());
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
            MainCommand.class.getName(),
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
        Path logFile = DaemonManager.getLogFile(modelFile);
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
     */
    private int forwardToServer(SessionMetadata session, List<String> args) {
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
                    // Quote with double quotes
                    command.append("\"").append(arg.replace("\"", "\\\"")).append("\"");
                } else {
                    command.append(arg);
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

        } catch (Exception e) {
            System.err.println("Error communicating with server: " + e.getMessage());
            return 1;
        }
    }
}
