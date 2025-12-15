package hu.blackbelt.judo.cli;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import hu.blackbelt.judo.cli.commands.*;
import hu.blackbelt.judo.cli.daemon.DaemonManager;
import hu.blackbelt.judo.cli.daemon.FileWatcher;
import hu.blackbelt.judo.cli.daemon.PersistenceThread;
import hu.blackbelt.judo.cli.api.ModelSchema;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.util.SessionMetadata;
import hu.blackbelt.judo.meta.asm.cli.AsmModelSchema;
import hu.blackbelt.judo.meta.asm.runtime.AsmModel;
import hu.blackbelt.judo.meta.esm.cli.EsmModelSchema;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.psm.cli.PsmModelSchema;
import hu.blackbelt.judo.meta.psm.runtime.PsmModel;
import hu.blackbelt.judo.meta.rdbms.cli.RdbmsModelSchema;
import hu.blackbelt.judo.meta.rdbms.runtime.RdbmsModel;
import hu.blackbelt.judo.meta.ui.cli.UiModelSchema;
import hu.blackbelt.judo.meta.ui.runtime.UiModel;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParseResult;
import picocli.CommandLine.ScopeType;

/**
 * Main command for the JUDO Model CLI server.
 * <p>
 * The server:
 * <ul>
 *   <li>Loads and keeps ESM model in memory</li>
 *   <li>Handles CLI commands via Picocli (forwarded from thin client)</li>
 *   <li>Manages dirty state and crash recovery</li>
 *   <li>Watches for external file changes</li>
 * </ul>
 */
@Command(
    name = "judo",
    mixinStandardHelpOptions = true,
    version = "1.0.0",
    description = "JUDO Model CLI - unified interface for model operations",
    subcommands = {
        QueryCommand.class,
        GraphqlCommand.class,
        CreateCommand.class,
        UpdateCommand.class,
        DeleteCommand.class,
        SaveCommand.class,
        DiscardCommand.class,
        ValidateCommand.class,
        ServerCommand.class,
        CommandLine.HelpCommand.class,
    }
)
public class MainCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(MainCommand.class);

    private static final int ACCEPT_TIMEOUT_MS = 1000;
    private static final int CLIENT_TIMEOUT_MS = 30000;
    private static final int MAX_CLIENTS = 10;

    @Option(
        names = {"--model-path", "-m"},
        description = "Path to ESM model file"
    )
    private Path modelPath;

    @Option(
        names = {"--db"},
        description = "Database provider for RDBMS model (e.g., postgresql, hsqldb)",
        completionCandidates = DbProviderCandidates.class
    )
    private String dbProvider = "postgresql";

    @Option(
        names = {"--idle-timeout"},
        description = "Server idle timeout in minutes (0 = disabled, default: 15)"
    )
    private int idleTimeoutMinutes = 15;

    @Option(
        names = {"-v", "--verbose"},
        scope = ScopeType.INHERIT,
        description = "Enable verbose (DEBUG) logging"
    )
    boolean verbose;

    /**
     * Completion candidates for --db option.
     * Dynamically discovers available RDBMS models from the derived models directory.
     */
    static class DbProviderCandidates implements Iterable<String> {
        @Override
        public java.util.Iterator<String> iterator() {
            List<String> providers = new ArrayList<>();
            try {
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

    // Server state
    private ServerSocket serverSocket;
    private int actualPort;
    private ExecutorService clientExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private volatile long lastActivityTime = System.currentTimeMillis();

    // Model state
    private final ModelSchemaRegistry modelSchemaRegistry = new ModelSchemaRegistry();
    private final ReentrantLock modelLock = new ReentrantLock();
    private EsmModel loadedEsmModel;
    private ResourceSet resourceSet;
    private CrossModelSchema crossModelSchema;

    // Daemon infrastructure
    private FileWatcher fileWatcher;
    private PersistenceThread persistenceThread;
    private boolean recoveredFromDirty = false;

    // Singleton for subcommands to access
    private static MainCommand instance;

    public static void main(String[] args) {
        MainCommand app = new MainCommand();
        CommandLine cmd = new CommandLine(app)
            .setCaseInsensitiveEnumValuesAllowed(true)
            .setExecutionStrategy(new CommandLine.RunLast() {
                @Override
                public int execute(ParseResult parseResult) {
                    // Configure logging based on verbose flag before command runs
                    configureLogging(app.verbose);
                    return super.execute(parseResult);
                }
            });
        int exitCode = cmd.execute(args);
        System.exit(exitCode);
    }

    @Override
    public Integer call() {
        instance = this;

        // Model path is required when starting the server directly
        if (modelPath == null) {
            LOG.error("Missing required option: --model-path");
            return 1;
        }

        try {
            configureLogging(verbose);
            LOG.info("Starting JUDO Model Server for: {}", modelPath);

            // Load models
            loadModels();

            // Start server socket
            serverSocket = new ServerSocket(0); // Auto-select port
            serverSocket.setSoTimeout(ACCEPT_TIMEOUT_MS);
            actualPort = serverSocket.getLocalPort();

            // Write session files
            writeSessionFiles();

            // Start daemon components
            startDaemonComponents();

            // Start client executor
            clientExecutor = Executors.newFixedThreadPool(MAX_CLIENTS);

            running.set(true);
            LOG.info("Server listening on port {}", actualPort);

            // Main loop
            while (running.get() && !shuttingDown.get()) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    clientSocket.setSoTimeout(CLIENT_TIMEOUT_MS);
                    lastActivityTime = System.currentTimeMillis();
                    clientExecutor.submit(() -> handleClient(clientSocket));
                } catch (SocketTimeoutException e) {
                    // Check idle timeout
                    if (idleTimeoutMinutes > 0) {
                        long idleMs = System.currentTimeMillis() - lastActivityTime;
                        if (idleMs > idleTimeoutMinutes * 60 * 1000L) {
                            LOG.info("Server idle for {} minutes, shutting down", idleTimeoutMinutes);
                            break;
                        }
                    }
                }
            }

        } catch (Exception e) {
            LOG.error("Server error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        } finally {
            cleanup();
        }

        return 0;
    }

    /**
     * Handles a client connection.
     */
    private void handleClient(Socket socket) {
        try (
            BufferedReader in = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            OutputStream outStream = socket.getOutputStream();
            PrintWriter out = new PrintWriter(
                new OutputStreamWriter(outStream, StandardCharsets.UTF_8), true)
        ) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("EXEC ")) {
                    // Forward to Picocli
                    String[] args = parseArgs(line.substring(5));
                    int exitCode = executeCommand(args, outStream);
                    out.flush();
                    out.println("EXIT:" + exitCode);
                    out.println("END");
                    out.flush();
                } else if (line.equals("PING")) {
                    out.println("PONG");
                    out.println("END");
                } else if (line.equals("SHUTDOWN")) {
                    shuttingDown.set(true);
                    running.set(false);
                    out.println("OK");
                    out.println("END");
                    break;
                } else {
                    out.println("ERROR: Unknown command");
                    out.println("END");
                }

                if (shuttingDown.get()) break;
            }
        } catch (IOException e) {
            LOG.debug("Client disconnected: {}", e.getMessage());
        } finally {
            try { socket.close(); } catch (IOException e) { /* ignore */ }
        }
    }

    /**
     * Executes a Picocli command with output directed to the socket.
     */
    private int executeCommand(String[] args, OutputStream outStream) {

        // Check if -v or --verbose is in the args
        boolean requestVerbose = java.util.Arrays.stream(args)
            .anyMatch(arg -> "-v".equals(arg) || "--verbose".equals(arg));

        // Configure logger to write to socket
        OutputStreamAppender<ILoggingEvent> socketAppender = createSocketAppender(outStream);

        // Save current log level to restore after command
        ch.qos.logback.classic.Logger rootLogger =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Level previousLevel = rootLogger.getLevel();

        PrintWriter printWriter = null;
        try {
            // Add socket appender to capture log output
            rootLogger.addAppender(socketAppender);

            // Configure logging based on -v flag in args
            configureLogging(requestVerbose);

            // Create CommandLine with output directed to socket
            printWriter = new PrintWriter(outStream, true, StandardCharsets.UTF_8);
            CommandLine cmd = new CommandLine(this)
                .setOut(printWriter)
                .setErr(printWriter);

            return cmd.execute(args);

        } finally {
            // Restore previous log level
            rootLogger.setLevel(previousLevel);
            // Remove socket appender (but don't stop it - stopping closes the stream)
            rootLogger.detachAppender(socketAppender);
            // Flush output after detaching appender
            if (printWriter != null) {
                printWriter.flush();
            }
            try {
                outStream.flush();
            } catch (Exception e) {
                // Ignore flush errors
            }
        }
    }

    /**
     * Creates a logback appender that writes to the socket output stream.
     */
    private OutputStreamAppender<ILoggingEvent> createSocketAppender(OutputStream outStream) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern("%msg%n");
        encoder.start();

        OutputStreamAppender<ILoggingEvent> appender = new OutputStreamAppender<>();
        appender.setContext(context);
        appender.setEncoder(encoder);
        appender.setOutputStream(outStream);
        appender.start();

        return appender;
    }

    /**
     * Parses command line arguments from a string, respecting quoted strings.
     */
    private String[] parseArgs(String line) {
        java.util.List<String> args = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        char quoteChar = 0;
        boolean escaped = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (!inQuotes && (c == '"' || c == '\'')) {
                inQuotes = true;
                quoteChar = c;
            } else if (inQuotes && c == quoteChar) {
                inQuotes = false;
                quoteChar = 0;
            } else if (!inQuotes && Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args.toArray(new String[0]);
    }

    /**
     * Loads all models.
     */
    private void loadModels() {
        LOG.info("Loading models...");

        // Register schemas
        modelSchemaRegistry.registerPlainSchema(EsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(PsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(AsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(RdbmsModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(UiModelSchema.getInstance());

        // Check for dirty file (crash recovery)
        Path dirtyPath = PersistenceThread.computeDirtyFilePath(modelPath);
        Path loadPath = modelPath;
        if (Files.exists(dirtyPath)) {
            LOG.info("Found dirty file - recovering from: {}", dirtyPath);
            loadPath = dirtyPath;
            recoveredFromDirty = true;
        }

        // Load ESM
        loadEsmModel(loadPath);

        // Set up lazy loading for other models
        setupLazyLoading();

        // Create GraphQL schema
        crossModelSchema = new CrossModelSchema(modelSchemaRegistry);

        LOG.info("Models loaded. Registered: {}", modelSchemaRegistry.getRegisteredModelTypes());
    }

    private void loadEsmModel(Path path) {
        try {
            LOG.info("Loading ESM model from: {}", path);

            loadedEsmModel = EsmModel.loadEsmModel(
                EsmModel.LoadArguments.esmLoadArgumentsBuilder()
                    .file(path.toFile())
                    .validateModel(false)
                    .build()
            );

            resourceSet = loadedEsmModel.getResourceSet();
            EsmModelSchema.setSharedModel(loadedEsmModel);
            modelSchemaRegistry.bind("esm", resourceSet);

            LOG.info("ESM model loaded");
        } catch (Exception e) {
            LOG.error("Failed to load ESM model: {}", e.getMessage());
            throw new RuntimeException("Failed to load ESM model", e);
        }
    }

    private void setupLazyLoading() {
        // Derived models are in application/model/target/generated-resources/model/
        // relative to project root (where ./model/ directory is)
        Path projectRoot = modelPath.getParent() != null ? modelPath.getParent().getParent() : null;
        if (projectRoot == null) return;

        Path derivedModelsDir = projectRoot.resolve("application/model/target/generated-resources/model");
        Path frontendModelsDir = projectRoot.resolve("application/frontend-react/model");

        modelSchemaRegistry.setLazyLoader("psm", () -> loadDerivedModel(derivedModelsDir, "-psm.model", "psm"));
        modelSchemaRegistry.setLazyLoader("asm", () -> loadDerivedModel(derivedModelsDir, "-asm.model", "asm"));
        modelSchemaRegistry.setLazyLoader("rdbms", () -> loadDerivedModel(derivedModelsDir, "-rdbms_" + dbProvider + ".model", "rdbms"));
        modelSchemaRegistry.setLazyLoader("ui", () -> {
            // UI model can be in frontend-react/model or derived models dir
            if (Files.isDirectory(frontendModelsDir)) {
                loadDerivedModel(frontendModelsDir, "-ui.model", "ui");
            } else {
                loadDerivedModel(derivedModelsDir, "-ui.model", "ui");
            }
        });
    }

    private void loadDerivedModel(Path dir, String suffix, String type) {
        try {
            File[] files = dir.toFile().listFiles((d, name) -> name.contains(suffix) && name.endsWith(".model"));
            if (files == null || files.length == 0) return;

            File file = files[0];
            LOG.info("Loading {} model from: {}", type, file);

            switch (type) {
                case "psm" -> {
                    PsmModel model = PsmModel.loadPsmModel(
                        PsmModel.LoadArguments.psmLoadArgumentsBuilder().file(file).validateModel(false).build());
                    PsmModelSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("psm", model.getResourceSet());
                }
                case "asm" -> {
                    AsmModel model = AsmModel.loadAsmModel(
                        AsmModel.LoadArguments.asmLoadArgumentsBuilder().file(file).validateModel(false).build());
                    AsmModelSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("asm", model.getResourceSet());
                }
                case "rdbms" -> {
                    registerRdbmsPackages();
                    RdbmsModel model = RdbmsModel.loadRdbmsModel(
                        RdbmsModel.LoadArguments.rdbmsLoadArgumentsBuilder().file(file).validateModel(false).build());
                    RdbmsModelSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("rdbms", model.getResourceSet());
                }
                case "ui" -> {
                    String name = file.getName().replace("-ui.model", "");
                    UiModel model = UiModel.loadUiModel(
                        UiModel.LoadArguments.uiLoadArgumentsBuilder().file(file).name(name).validateModel(false).build());
                    UiModelSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("ui", model.getResourceSet());
                }
            }
        } catch (Exception e) {
            LOG.debug("Failed to load {} model: {}", type, e.getMessage());
        }
    }

    private void registerRdbmsPackages() {
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE);
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE);
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE);
    }

    private void writeSessionFiles() throws IOException {
        long pid = ProcessHandle.current().pid();
        SessionMetadata metadata = SessionMetadata.builder()
            .modelPath(modelPath.toAbsolutePath().toString())
            .port(actualPort)
            .pid(pid)
            .timestamp(System.currentTimeMillis())
            .build();

        DaemonManager.writeSession(modelPath, metadata);
        LOG.debug("Session written to: {}", DaemonManager.getSessionDir(modelPath));
    }

    private void startDaemonComponents() {
        // File watcher
        fileWatcher = new FileWatcher(modelPath, this::onFileChanged);
        try {
            fileWatcher.start();
        } catch (IOException e) {
            LOG.warn("Failed to start file watcher: {}", e.getMessage());
        }

        // Persistence thread
        if (resourceSet != null) {
            persistenceThread = new PersistenceThread(resourceSet, modelPath, modelLock);
            persistenceThread.start();
        }
    }

    private void onFileChanged(Path path) {
        LOG.info("External file change detected: {}", path);
        modelLock.lock();
        try {
            if (persistenceThread != null) {
                persistenceThread.clearDirty();
                persistenceThread.deleteDirtyFile();
            }
            loadEsmModel(modelPath);
            LOG.warn("Model reloaded. Unsaved changes were discarded.");
        } finally {
            modelLock.unlock();
        }
    }

    private void cleanup() {
        LOG.info("Shutting down server...");
        running.set(false);

        // Stop accepting new connections
        if (serverSocket != null && !serverSocket.isClosed()) {
            try { serverSocket.close(); } catch (IOException e) { /* ignore */ }
        }

        // Wait for in-flight client requests to complete BEFORE persisting
        // This ensures any mutations in progress are captured in the final persist
        if (clientExecutor != null) {
            clientExecutor.shutdown();
            try {
                clientExecutor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                clientExecutor.shutdownNow();
            }
        }

        // Now safe to persist and stop - all clients have finished
        if (fileWatcher != null) fileWatcher.stop();
        if (persistenceThread != null) {
            persistenceThread.forcePersist();
            persistenceThread.stop();
        }
        DaemonManager.cleanupSession(modelPath);
        modelSchemaRegistry.unbindAll();

        LOG.info("Server stopped");
    }

    private static void configureLogging(boolean verbose) {
        ch.qos.logback.classic.Logger rootLogger =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(verbose ? Level.DEBUG : Level.INFO);
    }

    // Accessors for subcommands
    public static MainCommand getInstance() { return instance; }
    public ModelSchemaRegistry getModelSchemaRegistry() { return modelSchemaRegistry; }
    public EsmModel getLoadedEsmModel() { return loadedEsmModel; }
    public CrossModelSchema getCrossModelSchema() { return crossModelSchema; }
    public ReentrantLock getModelLock() { return modelLock; }
    public PersistenceThread getPersistenceThread() { return persistenceThread; }
    public Path getModelPath() { return modelPath; }
    public int getPort() { return actualPort; }
    public boolean isVerbose() { return verbose; }

    public void markDirty() {
        if (persistenceThread != null) persistenceThread.markDirty();
    }

    public boolean isDirty() {
        return persistenceThread != null && persistenceThread.isDirty();
    }

    /**
     * Reloads the ESM model from the original file.
     */
    public void reloadModel() {
        loadEsmModel(modelPath);
    }

    /**
     * Requests a graceful shutdown of the server.
     */
    public void requestShutdown() {
        shuttingDown.set(true);
        running.set(false);
    }
}
