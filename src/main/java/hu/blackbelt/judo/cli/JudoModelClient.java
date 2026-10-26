package hu.blackbelt.judo.cli;

import ch.qos.logback.classic.Level;
import hu.blackbelt.judo.cli.util.RequestLogging;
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
    versionProvider = hu.blackbelt.judo.cli.util.ManifestVersion.class,
    description = "JUDO Model CLI - query and modify JUDO models",
    footer = {
        "",
        "Use -m <model-path> or run from project root to access model commands",
        "(graphql, query, create, update, delete, validate, transform, save, discard)"
    },
    subcommands = {
        JudoModelClient.ClientServerCommand.class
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
        description = "DEBUG log lines from the CLI (libraries stay at INFO); logs go to stderr"
    )
    private boolean verbose;

    @Option(
        names = { "-q", "--quiet" },
        description = "Only warnings and errors in the log (logs go to stderr)"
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
            // -v/-q may follow the command (the server declares them ScopeType.INHERIT); parsing
            // stops at the command name, so pick them up here. They are re-prepended on forward.
            client.verbose |= RequestLogging.verbose(client.remainingArgs);
            client.quiet |= RequestLogging.quiet(client.remainingArgs);
            client.remainingArgs.removeAll(List.of("-v", "--verbose", "-q", "--quiet"));
            if (client.verbose && client.quiet) {
                System.err.println("error " + RequestLogging.conflict(List.of("-v", "-q")));
                System.err.println("fix drop -q to see debug lines, or drop -v to keep only warnings");
                return 2;
            }
            RequestLogging.applyProcessLevel(client.getLogLevel());
            return new CommandLine.RunLast().execute(parseResult);
        });
        int exitCode = cmd.execute(args);
        System.exit(exitCode);
    }

    @Override
    public Integer call() {
        try {
            // `mermaid from <file|->` converts saved JSON: no model, no daemon, client's stdin/cwd.
            if (remainingArgs.size() >= 2 && "mermaid".equals(remainingArgs.get(0)) && "from".equals(remainingArgs.get(1))) {
                return new CommandLine(new hu.blackbelt.judo.cli.commands.MermaidCommand.From())
                    .execute(remainingArgs.subList(2, remainingArgs.size()).toArray(new String[0]));
            }

            // Discover model path if not specified
            Path modelFile = discoverModelPath();

            // Handle help request: forward to server if model path available, else show local help
            if (helpRequested) {
                if (modelFile != null) {
                    // Forward --help to server to show all available commands
                    remainingArgs.add("--help");
                } else {
                    // No model path - show local help (server command only)
                    return showHelp();
                }
            }

            if (modelFile == null) {
                return reportMissingModel();
            }

            // `<command> --help` is answered locally: help must not start the daemon or load
            // the model (field report 12).
            if (remainingArgs.contains("--help") || remainingArgs.contains("-h")) {
                Integer local = localHelp(remainingArgs);
                if (local != null) {
                    return local;
                }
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
            argsToForward.addAll(absoluteDirArgs(remainingArgs));

            // Try to connect to server with retry
            // (handles race condition when server is shutting down)
            int maxRetries = 2;
            for (int attempt = 0; attempt < maxRetries; attempt++) {
                LOG.debug("Checking if server is running... (attempt {})", attempt + 1);
                Optional<SessionMetadata> session = ensureServerRunning(modelFile, recoveryCommand(remainingArgs));
                if (session.isEmpty()) {
                    if (refusedOldBuild) {
                        return 2; // error + fix lines already printed
                    }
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

    /** -m missing or wrong: fail fast with the .model files that could be meant. */
    private Integer reportMissingModel() {
        String what = modelPath != null ? "model file not found: " + modelPath : "no model file found";
        System.err.println("error " + what);
        List<Path> candidates = new ArrayList<>();
        Path base = modelPath != null && Path.of(modelPath).getParent() != null
            ? Path.of(modelPath).getParent() : Path.of("");
        for (Path dir : List.of(base, base.resolve("model"), Path.of("model"))) {
            try (var files = Files.list(dir.toAbsolutePath())) {
                files.filter(p -> p.getFileName().toString().endsWith(".model"))
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .forEach(p -> { if (!candidates.contains(p)) candidates.add(p); });
            } catch (Exception ignored) {
                // directory absent
            }
        }
        if (candidates.isEmpty()) {
            System.err.println("fix judo-cli -m <path/to/app.model> <command>");
        } else {
            candidates.stream().limit(10).forEach(p ->
                System.err.println("fix judo-cli -m " + Path.of("").toAbsolutePath().relativize(p) + " <command>"));
        }
        return 2;
    }

    /**
     * Prints a model command's help from the same command tree the daemon uses, without a
     * daemon. Returns null when the command is unknown locally (the daemon then answers).
     */
    private static Integer localHelp(List<String> args) {
        try {
            CommandLine tree = new CommandLine(new JudoModelServer());
            CommandLine target = tree;
            for (String a : args) {
                if (a.startsWith("-")) continue;
                CommandLine sub = target.getSubcommands().get(a);
                if (sub == null) break;
                target = sub;
            }
            if (target == tree) {
                return null;
            }
            target.usage(System.out);
            return 0;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Shows local help when no model path is available.
     * Only shows basic commands (server). Footer note explains how to access model commands.
     */
    private Integer showHelp() {
        CommandLine cmd = new CommandLine(this);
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
    /** save / discard / server reach an old-build daemon so its unsaved edits can be recovered. */
    private static boolean recoveryCommand(List<String> args) {
        return args.stream().filter(a -> !a.startsWith("-")).findFirst()
            .map(c -> c.equals("save") || c.equals("discard") || c.equals("server")).orElse(false);
    }

    private boolean refusedOldBuild;

    private Optional<SessionMetadata> ensureServerRunning(Path modelFile, boolean recovery) {
        // Check if server is already running and get session in one call
        // (avoids TOCTOU race where server stops between isDaemonRunning and getRunningDaemon)
        Optional<SessionMetadata> existingSession = ServerManager.getRunningDaemon(modelFile);
        if (existingSession.isPresent()) {
            String daemonJar = existingSession.get().getJar();
            String myJar = hu.blackbelt.judo.cli.util.ManifestVersion.jarIdentity();
            if (recovery || (daemonJar != null && daemonJar.equals(myJar))) {
                LOG.debug("Server already running on port {}", existingSession.get().getPort());
                return existingSession;
            }
            // Daemon from another build (or an old one without identity): restart it (field report 12).
            if (ServerManager.hasDirtyFile(modelFile)) {
                System.err.println("error the running server was started from another judo-cli build ("
                    + (daemonJar == null ? "unknown" : daemonJar) + ", this is " + myJar + ") and has unsaved edits");
                System.err.println("fix judo-cli -m " + modelFile + " save   # then rerun; the server restarts on this build");
                System.err.println("fix judo-cli -m " + modelFile + " server stop --force   # keeps unsaved edits in the overlay");
                refusedOldBuild = true;
                return Optional.empty();
            }
            LOG.info("Server runs another judo-cli build; restarting...");
            ServerManager.sendShutdown(modelFile);
            for (int i = 0; i < 100 && ServerManager.isServerAlive(existingSession.get()); i++) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Optional.empty();
                }
            }
            ServerManager.cleanupSession(modelFile);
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
     * {@code EXEC} argument encoding: each argument as {@code " <arg>"} with {@code \\}, {@code "},
     * newline ({@code \n}) and CR ({@code \r}) escaped, so values reach the daemon verbatim
     * (the protocol is one line per request). Decoded by {@code JudoModelServer.parseArgs}.
     */
    static String encodeArgs(List<String> args) {
        StringBuilder command = new StringBuilder();
        for (String arg : args) {
            command.append(" \"");
            for (char c : arg.toCharArray()) {
                switch (c) {
                    case '\\' -> command.append("\\\\");
                    case '"' -> command.append("\\\"");
                    case '\n' -> command.append("\\n");
                    case '\r' -> command.append("\\r");
                    default -> command.append(c);
                }
            }
            command.append('"');
        }
        return command.toString();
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
            String command = "EXEC" + encodeArgs(args);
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
                } else if (line.startsWith(RequestLogging.PREFIX)) {
                    System.err.println(line.substring(RequestLogging.PREFIX.length()));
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
     * The daemon resolves relative paths against its own working directory, not the caller's:
     * make directory arguments ({@code --from}, and for transform {@code -o/--output-dir/--model-dir}) absolute before forwarding.
     */
    static List<String> absoluteDirArgs(List<String> args) {
        List<String> out = new ArrayList<>(args);
        // -o is --output-dir only for transform (graphql: --operation, query: --offset)
        String command = out.isEmpty() ? "" : out.get(0);
        List<String> dirOptions = command.equals("transform")
            ? List.of("--from", "--output-dir", "-o", "--model-dir")
            : command.equals("merge") ? List.of("--from", "--base", "--mine-aird", "--theirs-aird", "--base-aird")
            : List.of("--from");
        // merge <theirs>: the first positional (no leading '-', not an option value) is a file
        boolean mergeFileSeen = !command.equals("merge");
        for (int i = 0; i < out.size(); i++) {
            String a = out.get(i);
            boolean optionValue = i > 0 && out.get(i - 1).startsWith("-") && !out.get(i - 1).contains("=")
                && !List.of("--dry-run", "--json", "--aird").contains(out.get(i - 1));
            if (!mergeFileSeen && i > 0 && !a.startsWith("-") && !optionValue) {
                out.set(i, Path.of(a).toAbsolutePath().normalize().toString());
                mergeFileSeen = true;
            } else if (dirOptions.contains(a) && i + 1 < out.size()) {
                out.set(i + 1, Path.of(out.get(i + 1)).toAbsolutePath().normalize().toString());
            } else {
                for (String opt : dirOptions) {
                    if (opt.startsWith("--") && a.startsWith(opt + "=")) {
                        out.set(i, opt + "=" + Path.of(a.substring(opt.length() + 1)).toAbsolutePath().normalize());
                    }
                }
            }
        }
        return out;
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

        @ParentCommand
        ClientServerCommand parent;

        @Option(names = { "--json" }, description = "Output as JSON")
        boolean json;

        @Override
        public Integer call() {
            Path modelFile = parent.parent.discoverModelPath();
            if (modelFile == null) {
                System.out.println("error no model file found");
                System.out.println("fix judo-cli -m <path/to/app.model> server status");
                return 1;
            }

            if (!ServerManager.isDaemonRunning(modelFile)) {
                System.out.println(json ? "{\"running\": false}" : "Server: Not running");
                return 0;
            }

            // Forward to server to get full status with loaded models
            Optional<SessionMetadata> session = ServerManager.getRunningDaemon(
                modelFile
            );
            if (session.isEmpty()) {
                System.out.println(json ? "{\"running\": false}" : "Server: Not running");
                return 0;
            }

            return parent.parent.forwardToServer(
                session.get(),
                json ? List.of("server", "status", "--json") : List.of("server", "status")
            );
        }
    }

    /**
     * Stops the running server.
     * Handled locally in the client because stopping shouldn't require the server to be started.
     */
    @Command(name = "stop", description = "Stop the running server")
    public static class ServerStopCommand implements Callable<Integer> {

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
                System.out.println("error no model file found");
                System.out.println("fix judo-cli -m <path/to/app.model> server stop");
                return 1;
            }

            if (!ServerManager.isDaemonRunning(modelFile)) {
                System.out.println("No server is running.");
                return 0;
            }

            if (!force && ServerManager.hasDirtyFile(modelFile)) {
                System.out.println("error there are unsaved changes");
                System.out.println("fix judo-cli -m " + modelFile + " save   # or: server stop --force");
                return 1;
            }

            if (ServerManager.sendShutdown(modelFile)) {
                System.out.println("Server stopping...");
                return 0;
            } else {
                System.out.println("error failed to stop server");
                return 1;
            }
        }
    }
}
