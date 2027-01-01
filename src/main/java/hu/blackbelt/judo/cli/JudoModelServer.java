package hu.blackbelt.judo.cli;

import ch.qos.logback.classic.Level;
import graphql.schema.idl.SchemaPrinter;
import hu.blackbelt.judo.cli.commands.*;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.graphql.ModelTransformationTracer;
import hu.blackbelt.judo.cli.server.DerivedModelWatcher;
import hu.blackbelt.judo.cli.server.FileWatcher;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import hu.blackbelt.judo.cli.server.ServerManager;
import hu.blackbelt.judo.cli.util.RequestLogging;
import hu.blackbelt.judo.cli.util.RequestOptions;
import hu.blackbelt.judo.cli.util.SessionMetadata;
import hu.blackbelt.judo.meta.asm.cli.AsmFqnResolverImpl;
import hu.blackbelt.judo.meta.asm.cli.AsmValidatorImpl;
import hu.blackbelt.judo.meta.asm.runtime.AsmModel;
import hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl;
import hu.blackbelt.judo.meta.esm.cli.EsmValidatorImpl;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.psm.PsmPackage;
import hu.blackbelt.judo.meta.psm.accesspoint.AccesspointPackage;
import hu.blackbelt.judo.meta.psm.cli.PsmFqnResolverImpl;
import hu.blackbelt.judo.meta.psm.cli.PsmValidatorImpl;
import hu.blackbelt.judo.meta.psm.constraint.ConstraintPackage;
import hu.blackbelt.judo.meta.psm.data.DataPackage;
import hu.blackbelt.judo.meta.psm.derived.DerivedPackage;
import hu.blackbelt.judo.meta.psm.measure.MeasurePackage;
import hu.blackbelt.judo.meta.psm.namespace.NamespacePackage;
import hu.blackbelt.judo.meta.psm.runtime.PsmModel;
import hu.blackbelt.judo.meta.psm.script.ScriptPackage;
import hu.blackbelt.judo.meta.psm.service.ServicePackage;
import hu.blackbelt.judo.meta.psm.type.TypePackage;
import hu.blackbelt.judo.meta.rdbms.RdbmsPackage;
import hu.blackbelt.judo.meta.rdbms.cli.RdbmsFqnResolverImpl;
import hu.blackbelt.judo.meta.rdbms.cli.RdbmsValidatorImpl;
import hu.blackbelt.judo.meta.rdbms.runtime.RdbmsModel;
import hu.blackbelt.judo.meta.ui.UiPackage;
import hu.blackbelt.judo.meta.ui.cli.UiFqnResolverImpl;
import hu.blackbelt.judo.meta.ui.cli.UiValidatorImpl;
import hu.blackbelt.judo.meta.ui.runtime.UiModel;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.eclipse.emf.ecore.EcorePackage;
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
    versionProvider = hu.blackbelt.judo.cli.util.ManifestVersion.class,
    description = "JUDO Model CLI - unified interface for model operations",
    subcommands = {
        QueryCommand.class,
        GraphqlCommand.class,
        CreateCommand.class,
        UpdateCommand.class,
        DeleteCommand.class,
        MoveCommand.class,
        RelocateCommand.class,
        FillCommand.class,
        hu.blackbelt.judo.cli.commands.SplitCommand.class,
        hu.blackbelt.judo.cli.commands.StatusCommand.class,
        hu.blackbelt.judo.cli.commands.IconsCommand.class,
        hu.blackbelt.judo.cli.commands.MermaidCommand.class,
        SaveCommand.class,
        hu.blackbelt.judo.cli.commands.MergeCommand.class,
        DiscardCommand.class,
        ValidateCommand.class,
        TransformCommand.class,
        ServerCommand.class,
        CommandLine.HelpCommand.class,
    }
)
public class JudoModelServer implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        JudoModelServer.class
    );

    private static final int ACCEPT_TIMEOUT_MS = 1000;
    private static final int CLIENT_TIMEOUT_MS = 30000;
    private static final int MAX_CLIENTS = 10;

    @Option(
        names = { "--model-path", "-m" },
        description = "Path to ESM model file"
    )
    private Path modelPath;

    /**
     * Custom directory to load derived models from.
     * Set at runtime via `discard --all --from <path>`.
     */
    private Path customDerivedModelPath = null;

    @Option(
        names = { "--db" },
        scope = ScopeType.INHERIT,
        description = "Database provider for RDBMS model (e.g., postgresql, hsqldb)",
        completionCandidates = DbProviderCandidates.class
    )
    private String dbProvider = "postgresql";

    @Option(
        names = { "--idle-timeout" },
        description = "Server idle timeout in minutes (0 = disabled, default: 15)"
    )
    private int idleTimeoutMinutes = 15;

    @Option(
        names = { "-v", "--verbose" },
        scope = ScopeType.INHERIT,
        description = "DEBUG log lines from the CLI (libraries stay at INFO); logs go to stderr"
    )
    boolean verbose;

    @Option(
        names = { "-q", "--quiet" },
        scope = ScopeType.INHERIT,
        description = "Only warnings and errors in the log (logs go to stderr)"
    )
    boolean quiet;

    @Option(
        names = { "--no-check" },
        scope = ScopeType.INHERIT,
        description = "Edits: skip the validation after the edit (bulk edits on large models; run validate at the end)"
    )
    boolean noCheck;

    @Option(
        names = { "--mermaid" },
        scope = ScopeType.INHERIT,
        description = "query/graphql: also print the result as a Mermaid classDiagram (-q: only the diagram). Whole model: see 'mermaid model'"
    )
    boolean mermaid;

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

    // Server state
    private ServerSocket serverSocket;
    private int actualPort;
    private ExecutorService clientExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private volatile long lastActivityTime = System.currentTimeMillis();

    // Model loading synchronization (eager socket, lazy models)
    private final CountDownLatch modelsReady = new CountDownLatch(1);
    private final AtomicBoolean modelsLoading = new AtomicBoolean(false);
    private volatile Throwable modelLoadError = null;

    // Model state
    private final ModelSchemaRegistry modelSchemaRegistry =
        new ModelSchemaRegistry();
    private final ReentrantLock modelLock = new ReentrantLock();
    private EsmModel loadedEsmModel;
    private EsmTransaction esmTransaction;
    private ResourceSet resourceSet;
    private CrossModelSchema crossModelSchema;
    private final AtomicBoolean schemaExported = new AtomicBoolean(false);

    // Generic model schemas - created once, models loaded lazily
    private GenericModelSchema esmSchema;
    private GenericModelSchema psmSchema;
    private GenericModelSchema asmSchema;
    private GenericModelSchema rdbmsSchema;
    private GenericModelSchema uiSchema;

    // Daemon infrastructure
    private FileWatcher fileWatcher;
    private PersistenceThread persistenceThread;
    private DerivedModelWatcher derivedModelWatcher;

    // Singleton for subcommands to access
    private static JudoModelServer instance;

    public static void main(String[] args) {
        JudoModelServer app = new JudoModelServer();
        CommandLine cmd = new CommandLine(app)
            .setCaseInsensitiveEnumValuesAllowed(true)
            .setExecutionStrategy(
                new CommandLine.RunLast() {
                    @Override
                    public int execute(ParseResult parseResult) {
                        // Configure logging based on verbosity flags before command runs
                        RequestLogging.applyProcessLevel(app.getLogLevel());
                        return super.execute(parseResult);
                    }
                }
            );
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
            RequestLogging.applyProcessLevel(getLogLevel());
            LOG.info("Starting JUDO Model Server for: {}", modelPath);

            // EAGER SOCKET: Start server socket BEFORE loading models
            // This allows clients to connect immediately
            serverSocket = new ServerSocket(0); // Auto-select port
            serverSocket.setSoTimeout(ACCEPT_TIMEOUT_MS);
            actualPort = serverSocket.getLocalPort();

            // Write session files immediately so clients can discover us
            writeSessionFiles();

            // Start client executor
            clientExecutor = Executors.newFixedThreadPool(MAX_CLIENTS);

            running.set(true);
            LOG.debug("Server listening on port {}", actualPort);

            // LAZY MODELS: Load models in background thread
            // Commands will wait for modelsReady latch before executing
            modelsLoading.set(true);
            CompletableFuture.runAsync(() -> {
                try {
                    loadModels();
                    // Start daemon components after models are loaded
                    startDaemonComponents();
                    modelsReady.countDown();
                    LOG.debug("Models loaded, server ready for commands");
                } catch (Throwable t) {
                    modelLoadError = t;
                    modelsReady.countDown(); // Unblock waiting commands
                    LOG.error("Failed to load models: {}", t.getMessage());
                    LOG.debug("Model load error:", t);
                } finally {
                    modelsLoading.set(false);
                }
            });

            // Main loop - accept connections immediately
            while (running.get() && !shuttingDown.get()) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    clientSocket.setSoTimeout(CLIENT_TIMEOUT_MS);
                    lastActivityTime = System.currentTimeMillis();
                    clientExecutor.submit(() -> handleClient(clientSocket));
                } catch (SocketTimeoutException e) {
                    // Check idle timeout
                    if (idleTimeoutMinutes > 0) {
                        long idleMs =
                            System.currentTimeMillis() - lastActivityTime;
                        if (idleMs > idleTimeoutMinutes * 60 * 1000L) {
                            LOG.info(
                                "Server idle for {} minutes, shutting down",
                                idleTimeoutMinutes
                            );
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
     * In-process session without a socket (in-process tests): the same model load,
     * daemon components and {@link #executeCommand} path as a started daemon.
     */
    public static JudoModelServer openInProcess(Path modelPath) {
        JudoModelServer server = new JudoModelServer();
        server.modelPath = modelPath;
        instance = server;
        server.loadModels();
        server.startDaemonComponents();
        server.modelsReady.countDown();
        return server;
    }

    /** Runs one command line exactly as the daemon runs an {@code EXEC} request. */
    public int executeInProcess(String line, OutputStream out) {
        return executeCommand(parseArgs(line), out);
    }

    /** Runs a command line plus one trailing argument (e.g. a multi-line GraphQL document). */
    public int executeInProcess(String line, String trailingArg, OutputStream out) {
        String[] head = parseArgs(line);
        String[] args = java.util.Arrays.copyOf(head, head.length + 1);
        args[head.length] = trailingArg;
        return executeCommand(args, out);
    }

    /** Stops the in-process session (watchers, persistence) like a daemon shutdown. */
    public void closeInProcess() {
        cleanup();
        if (instance == this) instance = null;
    }

    /** Thrown when the .dirty overlay was made on a different model file (field report 0001). */
    public static final class StaleOverlayException extends RuntimeException {
        final Path modelPath;

        StaleOverlayException(String message, Path modelPath) {
            super(message);
            this.modelPath = modelPath;
        }
    }

    private static StaleOverlayException staleOverlay(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause() == c ? null : c.getCause()) {
            if (c instanceof StaleOverlayException s) return s;
        }
        return null;
    }

    /** discard and server management stay usable so the user can recover. */
    private static boolean allowedOnStaleOverlay(String[] args) {
        for (String a : args) {
            if (a.startsWith("-")) continue;
            return "discard".equals(a) || "server".equals(a);
        }
        return false;
    }

    /**
     * Handles a client connection.
     * Logs (LOG: prefixed) and command output share the socket; the client splits them.
     */
    private void handleClient(Socket socket) {
        try (
            BufferedReader in = new BufferedReader(
                new InputStreamReader(
                    socket.getInputStream(),
                    StandardCharsets.UTF_8
                )
            );
            OutputStream outStream = socket.getOutputStream();
            PrintWriter out = new PrintWriter(
                new OutputStreamWriter(outStream, StandardCharsets.UTF_8),
                true
            )
        ) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("EXEC ")) {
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
            try {
                socket.close();
            } catch (IOException e) {
                /* ignore */
            }
        }
    }

    /**
     * Checks if a command requires models to be loaded.
     * Commands like 'server status', '--help' can run without waiting for models.
     */
    private boolean requiresModels(String[] args) {
        if (args == null || args.length == 0) {
            return false;
        }
        String firstArg = args[0];
        // These commands don't need models
        return !java.util.Set.of("server", "--help", "-h", "-V", "--version", "help")
            .contains(firstArg);
    }

    /**
     * Executes a Picocli command.
     * Log lines go out prefixed LOG: (the client prints them to stderr); the result is unprefixed.
     *
     * @param args         the command arguments
     * @param outputStream the output stream
     * @return the exit code
     */
    private int executeCommand(String[] args, OutputStream outputStream) {
        // -v/-q may appear anywhere (picocli ScopeType.INHERIT). The level applies to this
        // request only; log lines go out prefixed LOG: and the client prints them to stderr.
        java.util.List<String> argList = java.util.Arrays.asList(args);
        PrintWriter writer = new PrintWriter(outputStream, true, StandardCharsets.UTF_8);
        String conflict = RequestLogging.conflict(argList);
        if (conflict != null) {
            writer.println("error " + conflict);
            writer.println("fix drop -q to see debug lines, or drop -v to keep only warnings");
            writer.flush();
            return 2;
        }
        RequestLogging requestLogging = RequestLogging.open(
            writer,
            RequestLogging.levelFor(RequestLogging.verbose(argList), RequestLogging.quiet(argList))
        );
        // -q / --mermaid per request: picocli writes them into this shared object (racy)
        RequestOptions requestOptions = RequestOptions.open(argList);

        try {
            // Wait for models if this command needs them
            if (requiresModels(args)) {
                try {
                    modelsReady.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOG.error("Interrupted while waiting for models to load");
                    return 1;
                }

                // Check if model loading failed
                StaleOverlayException stale = staleOverlay(modelLoadError);
                if (stale != null && !allowedOnStaleOverlay(args)) {
                    writer.println("error " + stale.getMessage());
                    writer.println("fix judo-cli -m " + stale.modelPath + " discard --force   # drop the unsaved edits");
                    writer.println("fix restore the model file the edits were made on, then save (save-and-rebase)");
                    return 2;
                }
                if (stale == null && modelLoadError != null) {
                    LOG.error("Models failed to load: {}", modelLoadError.getMessage());
                    return 1;
                }
            }

            // Reset per-request flags before parsing new args
            // (picocli doesn't reset boolean fields when absent)
            this.mermaid = false;
            this.noCheck = false;
            this.quiet = false;
            this.verbose = false;

            // Create CommandLine with all output to same stream
            CommandLine cmd = new CommandLine(this)
                .setOut(writer)
                .setErr(writer);

            // one command at a time under the model lock: the persistence thread serializes the model
            // under the same lock, so it never reads a model an open edit transaction is changing (0033)
            modelLock.lock();
            try {
                return cmd.execute(args);
            } finally {
                modelLock.unlock();
            }
        } finally {
            requestOptions.close();
            requestLogging.close();
            writer.flush();
            try {
                outputStream.flush();
            } catch (Exception e) {
                // Ignore flush errors
            }
        }
    }

    /**
     * Parses command line arguments from a string, respecting quoted strings. A backslash escapes the
     * next character; {@code \n} / {@code \r} decode to newline / CR; {@code ""} is an empty argument.
     * Inverse of {@code JudoModelClient.encodeArgs}.
     */
    static String[] parseArgs(String line) {
        java.util.List<String> args = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        char quoteChar = 0;
        boolean escaped = false;
        boolean token = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (escaped) {
                current.append(c == 'n' ? '\n' : c == 'r' ? '\r' : c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
                token = true;
            } else if (!inQuotes && (c == '"' || c == '\'')) {
                inQuotes = true;
                quoteChar = c;
                token = true;
            } else if (inQuotes && c == quoteChar) {
                inQuotes = false;
                quoteChar = 0;
            } else if (!inQuotes && Character.isWhitespace(c)) {
                if (token) {
                    args.add(current.toString());
                    current = new StringBuilder();
                    token = false;
                }
            } else {
                current.append(c);
                token = true;
            }
        }

        if (token) {
            args.add(current.toString());
        }

        return args.toArray(new String[0]);
    }

    /**
     * Loads all models.
     * Progress messages are printed directly to stdout (always visible, not controlled by -v).
     */
    private void loadModels() {
        long startTime = System.currentTimeMillis();
        LOG.info("Loading ESM model...");

        // Create and register schemas using GenericModelSchema
        // ESM - namespace discovery, supports mutations
        esmSchema = GenericModelSchema.builder()
            .modelType("esm")
            .namespaceUriPrefix("http://blackbelt.hu/judo/meta/esm")
            .fqnResolver(new EsmFqnResolverImpl())
            .validator(new EsmValidatorImpl())
            .supportsMutations(true)
            .build();
        modelSchemaRegistry.registerPlainSchema(esmSchema);

        // PSM - all packages (root + subpackages for complete type coverage)
        // Note: We list all packages explicitly because EMF lazy initialization
        // can cause subpackages to be empty if accessed in wrong order
        psmSchema = GenericModelSchema.builder()
            .modelType("psm")
            .packages(
                PsmPackage.eINSTANCE,
                NamespacePackage.eINSTANCE,
                TypePackage.eINSTANCE,
                DataPackage.eINSTANCE,
                ConstraintPackage.eINSTANCE,
                ScriptPackage.eINSTANCE,
                DerivedPackage.eINSTANCE,
                ServicePackage.eINSTANCE,
                AccesspointPackage.eINSTANCE,
                MeasurePackage.eINSTANCE
            )
            .fqnResolver(new PsmFqnResolverImpl())
            .validator(new PsmValidatorImpl())
            .build();
        modelSchemaRegistry.registerPlainSchema(psmSchema);

        // ASM - explicit Ecore package (ASM wraps Ecore for transformation tracing)
        asmSchema = GenericModelSchema.builder()
            .modelType("asm")
            .packages(EcorePackage.eINSTANCE)
            .fqnResolver(new AsmFqnResolverImpl())
            .validator(new AsmValidatorImpl())
            .build();
        modelSchemaRegistry.registerPlainSchema(asmSchema);

        // RDBMS - explicit package (only main rdbms, excludes datatypes/namemapping/rules)
        rdbmsSchema = GenericModelSchema.builder()
            .modelType("rdbms")
            .packages(RdbmsPackage.eINSTANCE)
            .fqnResolver(new RdbmsFqnResolverImpl())
            .validator(new RdbmsValidatorImpl())
            .build();
        modelSchemaRegistry.registerPlainSchema(rdbmsSchema);

        // UI - all packages (root + data subpackage for complete type coverage)
        uiSchema = GenericModelSchema.builder()
            .modelType("ui")
            .packages(
                UiPackage.eINSTANCE,
                hu.blackbelt.judo.meta.ui.data.DataPackage.eINSTANCE
            )
            .fqnResolver(new UiFqnResolverImpl())
            .validator(new UiValidatorImpl())
            .build();
        modelSchemaRegistry.registerPlainSchema(uiSchema);

        // Check for dirty file (crash recovery)
        Path dirtyPath = PersistenceThread.computeDirtyFilePath(modelPath);
        Path loadPath = modelPath;
        if (Files.exists(dirtyPath)) {
            String stale = PersistenceThread.checkOverlayBase(modelPath);
            if (stale != null) {
                // Never apply edits to a different base (field report 0001).
                throw new StaleOverlayException(stale, modelPath);
            }
            LOG.info("Found dirty file - recovering from: {}", dirtyPath);
            loadPath = dirtyPath;
        }

        // Load ESM
        loadEsmModel(loadPath);

        // Set up background loaders for other models (loaded in parallel on first query)
        setupModelLoaders();

        // Create GraphQL schema
        crossModelSchema = new CrossModelSchema(modelSchemaRegistry);
        crossModelSchema.setTransactionSupport(this::getEsmTransaction, () -> {
            markDirty();
            hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl.invalidateCurrentCache();
        });

        // Set up transformation tracer
        setupTracer();

        long elapsed = System.currentTimeMillis() - startTime;
        LOG.debug(
            "Model loaded in {}s",
            String.format("%.1f", elapsed / 1000.0)
        );
    }

    /**
     * Sets up the transformation tracer for cross-model tracing queries.
     */
    private void setupTracer() {
        // Always present: models load when a trace needs them; a missing model is a trace error
        // that says where it was looked for (derivedModelProblem).
        crossModelSchema.setTracer(new ModelTransformationTracer(modelSchemaRegistry, this::derivedModelProblem));
    }

    /**
     * Exports the GraphQL schema to .judo-schema.graphql file for agent documentation.
     * The schema file is written to the model directory next to the model file.
     * <p>
     * This method is idempotent - it only exports once. Subsequent calls are no-ops.
     * <p>
     * NOTE: This method triggers loading of all registered models because
     * building the GraphQL schema requires all models to be available.
     */
    public void exportSchemaFile() {
        // Only export once
        if (!schemaExported.compareAndSet(false, true)) {
            LOG.debug("Schema already exported, skipping");
            return;
        }

        try {
            // Get the model directory (parent of the model file)
            Path schemaFile = modelPath
                .getParent()
                .resolve(".judo-schema.graphql");

            // Use SchemaPrinter to generate SDL
            // NOTE: This waits for all models to finish loading
            SchemaPrinter printer = new SchemaPrinter();
            String schemaText = printer.print(crossModelSchema.getSchema());

            // Add header comments
            StringBuilder output = new StringBuilder();
            output.append("# JUDO Model CLI GraphQL Schema\n");
            output
                .append("# Generated: ")
                .append(java.time.LocalDateTime.now())
                .append("\n");
            output
                .append("# Model: ")
                .append(modelPath.getFileName())
                .append("\n");
            output.append("#\n");
            output.append(
                "# This schema provides type-specific queries for all loaded JUDO models.\n"
            );
            output.append(
                "# Use _modelInfo(model: \"esm\") query for runtime type discovery.\n"
            );
            output.append("#\n");
            output
                .append("# Available models: ")
                .append(
                    String.join(
                        ", ",
                        modelSchemaRegistry.getRegisteredModelTypes()
                    )
                )
                .append("\n");
            output.append("#\n\n");
            output.append(schemaText);

            // Write to file
            Files.writeString(
                schemaFile,
                output.toString(),
                StandardCharsets.UTF_8
            );
            LOG.info("GraphQL schema exported to: {}", schemaFile);
        } catch (Exception e) {
            LOG.warn(
                "Failed to export GraphQL schema file: {}",
                e.getMessage()
            );
            LOG.debug("Schema export error:", e);
            // Reset flag so it can be retried
            schemaExported.set(false);
        }
    }

    /**
     * Exports the GraphQL schema if it hasn't been exported yet.
     * Safe to call repeatedly - only exports once.
     * <p>
     * Typical usage: Call this after GraphQL queries to ensure the schema file
     * exists for agent documentation.
     */
    public void exportSchemaIfNeeded() {
        if (!schemaExported.get()) {
            exportSchemaFile();
        }
    }

    private void loadEsmModel(Path path) {
        try {
            loadedEsmModel = EsmModel.loadEsmModel(
                EsmModel.LoadArguments.esmLoadArgumentsBuilder()
                    .file(path.toFile())
                    .validateModel(false)
                    .build()
            );

            resourceSet = loadedEsmModel.getResourceSet();
            esmSchema.setSharedModel(loadedEsmModel);
            modelSchemaRegistry.bind("esm", resourceSet);
            // Every ESM mutation runs as an EsmEditingSession step (DECISIONS [51]).
            if (esmTransaction != null) {
                esmTransaction.dispose();
            }
            esmTransaction = EsmTransaction.open(loadedEsmModel);
            esmTransaction.setGuard(modelLock);
            esmTransaction.setFqn(o -> esmSchema.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o)));
            // Intent of edits recovered from an overlay stays visible in `status`.
            if (path.getFileName().toString().endsWith(PersistenceThread.DIRTY_FILE_SUFFIX)) {
                esmTransaction.recoverComments(PersistenceThread.readIntent(modelPath));
            }
            // The persistence thread must track the current ResourceSet (field report #2).
            if (persistenceThread != null) {
                persistenceThread.stop();
                persistenceThread = new PersistenceThread(resourceSet, modelPath, modelLock);
                persistenceThread.setIntentSupplier(() -> esmTransaction.allComments());
                persistenceThread.start();
            }
        } catch (Exception e) {
            LOG.error("Failed to load ESM model: {}", e.getMessage());
            throw new RuntimeException("Failed to load ESM model", e);
        }
    }

    /** A derived model file that could not be loaded. It is read again only after it has changed. */
    private record DerivedLoadFailure(File file, long modified, long size, String message) {
        static DerivedLoadFailure of(File file, long modified, long size, Exception e) {
            return new DerivedLoadFailure(file, modified, size, "failed to load " + file + ": " + e.getMessage());
        }

        boolean isFor(File other) {
            return file.equals(other) && modified == other.lastModified() && size == other.length();
        }
    }

    /** Where each derived model was looked for, and why it is missing (for trace/query errors). */
    private final java.util.Map<String, java.util.List<Path>> derivedSearchDirs = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, DerivedLoadFailure> derivedLoadFailures = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, String> derivedSuffixes = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Sets up on-demand loaders for derived models. Each model is taken from the first directory
     * that has a matching file:
     * <ol>
     *   <li>{@code customDerivedModelPath} ({@code transform --load}, {@code discard --derived --from})</li>
     *   <li>{@code application/model/target/generated-resources/model} (Maven build)</li>
     *   <li>{@code application/model/target/cli-generated} ({@code transform} output)</li>
     * </ol>
     * UI first looks in {@code application/frontend-react/model}.
     */
    private void setupModelLoaders() {
        Path projectRoot =
            modelPath.getParent() != null
                ? modelPath.getParent().getParent()
                : null;
        if (projectRoot == null) return;

        java.util.List<Path> dirs = new java.util.ArrayList<>();
        if (customDerivedModelPath != null) {
            LOG.info("Using derived model directory: {}", customDerivedModelPath);
            dirs.add(customDerivedModelPath);
        }
        dirs.add(projectRoot.resolve("application/model/target/generated-resources/model"));
        dirs.add(projectRoot.resolve("application/model/target/cli-generated"));
        java.util.List<Path> uiDirs = new java.util.ArrayList<>();
        uiDirs.add(projectRoot.resolve("application/frontend-react/model"));
        uiDirs.addAll(dirs);

        derivedLoadFailures.clear();
        registerDerivedLoader("psm", "-psm.model", dirs);
        registerDerivedLoader("asm", "-asm.model", dirs);
        registerDerivedLoader("rdbms", "-rdbms_" + dbProvider + ".model", dirs);
        registerDerivedLoader("ui", "-ui.model", uiDirs);
    }

    private void registerDerivedLoader(String type, String suffix, java.util.List<Path> dirs) {
        derivedSearchDirs.put(type, java.util.List.copyOf(dirs));
        derivedSuffixes.put(type, suffix);
        modelSchemaRegistry.setModelLoader(type, () -> {
            LOG.info("Loading {} model...", type.toUpperCase(java.util.Locale.ROOT));
            File file = findDerivedFile(type);
            if (file == null) {
                LOG.debug("No *{} in {}", suffix, dirs);
                return;
            }
            if (currentLoadFailure(type, file) != null) {
                LOG.debug("{} could not be loaded and has not changed since", file);
                return;
            }
            loadDerivedModelFromFile(file, type);
            modelSchemaRegistry.registerFilePath(type, file.toPath());
        });
    }

    /** The file a derived model is read from: the first match in the search directories, or null. */
    private File findDerivedFile(String type) {
        String suffix = derivedSuffixes.get(type);
        for (Path dir : derivedSearchDirs.getOrDefault(type, java.util.List.of())) {
            File[] files = Files.isDirectory(dir) ? dir.toFile().listFiles((d, name) -> name.endsWith(suffix)) : null;
            if (files != null && files.length > 0) {
                return files[0];
            }
        }
        return null;
    }

    /** The failure of the last load, if it was this file and the file has not changed since. */
    private DerivedLoadFailure currentLoadFailure(String type, File file) {
        DerivedLoadFailure failure = derivedLoadFailures.get(type);
        return failure != null && file != null && failure.isFor(file) ? failure : null;
    }

    /**
     * Why a derived model that is not loaded cannot be loaded.
     *
     * @return {@code missing} (no file), {@code failed} (the file could not be read), or null if there is no
     *         known problem: the model is loaded when it is first needed
     */
    public String derivedModelProblemKind(String type) {
        if (!derivedSearchDirs.containsKey(type)) {
            return null;
        }
        File file = findDerivedFile(type);
        if (file == null) {
            return "missing";
        }
        return currentLoadFailure(type, file) != null ? "failed" : null;
    }

    /**
     * Why a derived model is not available: its load error, or the directories searched.
     * Model names are lower case (psm, asm, rdbms, ui).
     */
    public String derivedModelProblem(String type) {
        DerivedLoadFailure failure = currentLoadFailure(type, findDerivedFile(type));
        if (failure != null) {
            return failure.message();
        }
        java.util.List<Path> dirs = derivedSearchDirs.get(type);
        if (dirs == null) {
            return "no " + type + " model is configured for " + modelPath;
        }
        return "no *" + derivedSuffixes.get(type) + " in " + dirs.stream().map(Path::toString)
            .collect(java.util.stream.Collectors.joining(", "))
            + "; run `transform`, or `discard --derived --force --from <dir>` to load another directory";
    }

    private void loadDerivedModelFromFile(File file, String type) {
        LOG.debug("Loading {} model from file: {}", type, file.getAbsolutePath());
        // taken before reading: a file that is still being written counts as changed on the next access
        long modified = file.lastModified();
        long size = file.length();
        try {
            switch (type) {
                case "psm" -> {
                    PsmModel model = PsmModel.loadPsmModel(
                        PsmModel.LoadArguments.psmLoadArgumentsBuilder()
                            .file(file)
                            .validateModel(false)
                            .build()
                    );
                    psmSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("psm", model.getResourceSet());
                }
                case "asm" -> {
                    AsmModel model = AsmModel.loadAsmModel(
                        AsmModel.LoadArguments.asmLoadArgumentsBuilder()
                            .file(file)
                            .validateModel(false)
                            .build()
                    );
                    asmSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("asm", model.getResourceSet());
                }
                case "rdbms" -> {
                    registerRdbmsPackages(); // rdbms models reference namemapping/datatypes/rules
                    RdbmsModel model = RdbmsModel.loadRdbmsModel(
                        RdbmsModel.LoadArguments.rdbmsLoadArgumentsBuilder()
                            .file(file)
                            .validateModel(false)
                            .build()
                    );
                    rdbmsSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("rdbms", model.getResourceSet());
                }
                case "ui" -> {
                    UiModel model = UiModel.loadUiModel(
                        UiModel.LoadArguments.uiLoadArgumentsBuilder()
                            .file(file)
                            .name(file.getName().replace("-ui.model", ""))
                            .validateModel(false)
                            .build()
                    );
                    uiSchema.setSharedModel(model);
                    modelSchemaRegistry.bind("ui", model.getResourceSet());
                }
            }
            derivedLoadFailures.remove(type);
        } catch (Exception e) {
            LOG.warn(
                "Failed to load {} model from {}: {}",
                type,
                file,
                e.getMessage()
            );
            derivedLoadFailures.put(type, DerivedLoadFailure.of(file, modified, size, e));
        }
    }

    private void registerRdbmsPackages() {
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE
        );
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE
        );
        org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
            hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE.getNsURI(),
            hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE
        );
    }

    private void writeSessionFiles() throws IOException {
        long pid = ProcessHandle.current().pid();
        SessionMetadata metadata = SessionMetadata.builder()
            .modelPath(modelPath.toAbsolutePath().toString())
            .port(actualPort)
            .pid(pid)
            .timestamp(System.currentTimeMillis())
            .jar(hu.blackbelt.judo.cli.util.ManifestVersion.jarIdentity())
            .build();

        ServerManager.writeSession(modelPath, metadata);
        LOG.debug(
            "Session written to: {}",
            ServerManager.getSessionDir(modelPath)
        );
    }

    private void startDaemonComponents() {
        // File watcher for ESM model
        fileWatcher = new FileWatcher(modelPath, this::onFileChanged);
        try {
            fileWatcher.start();
        } catch (IOException e) {
            LOG.warn("Failed to start file watcher: {}", e.getMessage());
        }

        // Derived model watcher - watches for regenerated PSM/ASM/RDBMS/UI models
        Path projectRoot =
            modelPath.getParent() != null
                ? modelPath.getParent().getParent()
                : null;
        if (projectRoot != null) {
            Path derivedModelsDir = projectRoot.resolve(
                "application/model/target/generated-resources/model"
            );
            if (Files.isDirectory(derivedModelsDir)) {
                derivedModelWatcher = new DerivedModelWatcher(
                    derivedModelsDir,
                    modelSchemaRegistry
                );
                try {
                    derivedModelWatcher.start();
                } catch (IOException e) {
                    LOG.warn(
                        "Failed to start derived model watcher: {}",
                        e.getMessage()
                    );
                }
            }
        }

        // Persistence thread
        if (resourceSet != null) {
            persistenceThread = new PersistenceThread(
                resourceSet,
                modelPath,
                modelLock
            );
            persistenceThread.setIntentSupplier(() -> esmTransaction == null ? List.of() : esmTransaction.allComments());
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
            try {
                serverSocket.close();
            } catch (IOException e) {
                /* ignore */
            }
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
        if (derivedModelWatcher != null) derivedModelWatcher.stop();
        if (persistenceThread != null) {
            persistenceThread.forcePersist();
            persistenceThread.stop();
        }
        // Only delete session file if it still belongs to this process
        // (prevents race condition when new server starts during our shutdown)
        long myPid = ProcessHandle.current().pid();
        ServerManager.cleanupSessionIfOwned(modelPath, myPid);
        modelSchemaRegistry.unbindAll();

        LOG.info("Server stopped");
    }

    public static JudoModelServer getInstance() {
        return instance;
    }

    public ModelSchemaRegistry getModelSchemaRegistry() {
        return modelSchemaRegistry;
    }

    public EsmModel getLoadedEsmModel() {
        return loadedEsmModel;
    }

    /** The editing session of the loaded ESM model; every mutation step runs through it. */
    public EsmTransaction getEsmTransaction() {
        return esmTransaction;
    }

    public CrossModelSchema getCrossModelSchema() {
        return crossModelSchema;
    }

    public ReentrantLock getModelLock() {
        return modelLock;
    }

    /** The ESM schema (FQN resolver + quick validation) of the loaded model. */
    public GenericModelSchema getEsmSchema() {
        return esmSchema;
    }

    public PersistenceThread getPersistenceThread() {
        return persistenceThread;
    }

    public Path getModelPath() {
        return modelPath;
    }

    public String getDbProvider() {
        return dbProvider;
    }

    public void setCustomDerivedModelPath(Path path) {
        this.customDerivedModelPath = path;
    }

    public Path getCustomDerivedModelPath() {
        return customDerivedModelPath;
    }

    public int getPort() {
        return actualPort;
    }

    /**
     * Returns the log level based on verbosity flags.
     * Default=INFO, -q=WARN, -v=DEBUG
     */
    public Level getLogLevel() {
        if (quiet) {
            return Level.WARN;
        } else if (verbose) {
            return Level.DEBUG;
        } else {
            return Level.INFO;
        }
    }

    /**
     * Returns true if Mermaid diagram output is enabled.
     * When enabled, commands output Mermaid classDiagram syntax instead of JSON.
     */
    public boolean isMermaid() {
        return RequestOptions.mermaid().orElse(mermaid);
    }

    /**
     * Returns true if quiet mode is enabled.
     */
    public boolean isQuiet() {
        return RequestOptions.quiet().orElse(quiet);
    }

    public void markDirty() {
        if (persistenceThread != null) persistenceThread.markDirty();
    }

    public boolean isDirty() {
        return persistenceThread != null && persistenceThread.isDirty();
    }

    /**
     * Returns true if models are currently loading.
     */
    public boolean isModelsLoading() {
        return modelsLoading.get();
    }

    /**
     * Returns true if models have finished loading (successfully or with error).
     */
    public boolean isModelsReady() {
        return modelsReady.getCount() == 0;
    }

    /**
     * Returns the model loading error, or null if no error occurred.
     */
    public Throwable getModelLoadError() {
        return modelLoadError;
    }

    /**
     * {@code discard --force} on a stale overlay: delete the overlay and its base record,
     * then load the model file and start the daemon components as a normal start would.
     */
    public synchronized void recoverFromStaleOverlay() throws Exception {
        if (staleOverlay(modelLoadError) == null) {
            throw new IllegalStateException("no stale overlay");
        }
        Files.deleteIfExists(PersistenceThread.computeBaseHashPath(modelPath));
        Files.deleteIfExists(PersistenceThread.computeDirtyFilePath(modelPath));
        loadModels();
        startDaemonComponents();
        modelLoadError = null;
    }

    /**
     * Reloads the ESM model from the original file.
     */
    public void reloadModel() {
        loadEsmModel(modelPath);
    }

    /**
     * Reloads derived models from the official Maven build output directory.
     * <p>
     * This method:
     * 1. Clears any experimental/custom derived model path
     * 2. Invalidates all derived models (PSM, ASM, RDBMS, UI)
     * 3. Re-configures model loaders to use generated-resources/model/
     * 4. Does NOT reload ESM (preserves in-memory state)
     * <p>
     * Use this to reset derived models to the official Maven build state.
     */
    public void reloadOfficialDerivedModels() {
        LOG.info("Reloading derived models (generated-resources/model/, then cli-generated/)...");

        // Clear any experimental path - use official location only
        customDerivedModelPath = null;

        // Invalidate all derived models
        modelSchemaRegistry.invalidateAll();

        // Re-setup model loaders (will use generated-resources/model/)
        setupModelLoaders();

        LOG.info("Derived models reset.");
    }

    /**
     * Loads derived models from an experimental/custom directory.
     * <p>
     * This method:
     * 1. Sets the custom derived model path to the specified directory
     * 2. Invalidates all derived models (PSM, ASM, RDBMS, UI)
     * 3. Re-configures model loaders to use the custom path
     * 4. Does NOT reload ESM (preserves in-memory state)
     * <p>
     * Use this after running transform with --load to query the transformed models.
     *
     * @param experimentalPath the directory containing transformed models
     */
    public void loadExperimentalDerivedModels(Path experimentalPath) {
        LOG.info("Loading experimental derived models from: {}", experimentalPath);

        // Set custom path for experimental models
        customDerivedModelPath = experimentalPath;

        // Invalidate all derived models
        modelSchemaRegistry.invalidateAll();

        // Re-setup model loaders (will use experimentalPath)
        setupModelLoaders();

        LOG.info("Derived models loaded from: {}", experimentalPath);
    }

    /**
     * Requests a graceful shutdown of the server.
     */
    public void requestShutdown() {
        shuttingDown.set(true);
        running.set(false);
    }
}
