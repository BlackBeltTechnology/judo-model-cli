package hu.blackbelt.judo.cli;

import ch.qos.logback.classic.Level;
import hu.blackbelt.judo.cli.commands.*;
import hu.blackbelt.judo.cli.api.ModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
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
import java.io.File;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParseResult;
import picocli.CommandLine.ScopeType;

/**
 * Main entry point for the JUDO Model CLI.
 * <p>
 * This CLI provides a unified interface for:
 * <ul>
 *   <li>CRUD operations on ESM (Entity Schema Model)</li>
 *   <li>Read-only queries across all models (ESM, PSM, ASM, RDBMS, UI)</li>
 *   <li>Both simple query syntax and GraphQL interfaces</li>
 * </ul>
 * <p>
 * All operations use FQN-based addressing - users interact with human-readable
 * Fully Qualified Names, never with xmi:id or XML internals.
 * <p>
 * <b>Unified ModelSchema Design (Decision 26)</b>: This CLI uses the unified
 * {@link ModelSchemaRegistry} which combines FQN resolution, validation, and
 * GraphQL schema contribution in a single registry.
 *
 * <h2>Usage Examples</h2>
 * <pre>
 * # Simple query syntax
 * judo-model-cli query esm:structure:EntityType --select fqn,name,createable
 * judo-model-cli query esm:structure:EntityType --select fqn,name --where name=Address
 *
 * # GraphQL interface
 * judo-model-cli graphql "{ entities { fqn name } }"
 * judo-model-cli graphql "{ psm { entities { fqn } } }"
 * judo-model-cli graphql "{ esm { elements(type: \"EntityType\", filter: \"name=Address\") { fqn name } } }"
 *
 * # ESM CRUD operations (convenience commands)
 * judo-model-cli create --type EntityType --name Person --namespace demo::types
 * judo-model-cli update --fqn "demo::types::Person" --set name=User
 * judo-model-cli delete --fqn "demo::types::Person"
 * </pre>
 */
@Command(
    name = "judo-model-cli",
    mixinStandardHelpOptions = true,
    version = "1.0.0",
    description = "Unified CLI for JUDO model operations with cross-model querying",
    subcommands = {
        QueryCommand.class,
        GraphqlCommand.class,
        CreateCommand.class,
        UpdateCommand.class,
        DeleteCommand.class,
        SaveCommand.class,
        DiscardCommand.class,
        ServerCommand.class,
        CommandLine.HelpCommand.class,
    }
)
public class JudoModelCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(JudoModelCommand.class);

    @Option(
        names = {"-v", "--verbose"},
        scope = ScopeType.INHERIT,
        description = "Enable verbose (DEBUG) logging for the CLI"
    )
    boolean verbose;

    @Option(
        names = { "--model-path" },
        description = "Path to model directory (default: ./application/model/target/generated-resources/model)",
        defaultValue = "./application/model/target/generated-resources/model"
    )
    private String modelPath;

    @Option(
        names = { "--esm-path" },
        description = "Path to ESM source model (overrides auto-discovery)"
    )
    private String esmPath;

    // Unified registry (Decision 26)
    private ModelSchemaRegistry modelSchemaRegistry;

    // Loaded models
    private EsmModel loadedEsmModel;
    private PsmModel loadedPsmModel;
    private AsmModel loadedAsmModel;
    private RdbmsModel loadedRdbmsModel;
    private UiModel loadedUiModel;

    /**
     * Main entry point for the CLI.
     *
     * @param args command line arguments
     */
    public static void main(String[] args) {
        JudoModelCommand app = new JudoModelCommand();
        CommandLine cmd = new CommandLine(app)
            .setCaseInsensitiveEnumValuesAllowed(true)
            .setExecutionStrategy(new CommandLine.RunLast() {
                @Override
                public int execute(ParseResult parseResult) {
                    // Configure logging before any command runs
                    configureLogging(app.verbose);
                    return super.execute(parseResult);
                }
            });
        int exitCode = cmd.execute(args);
        System.exit(exitCode);
    }

    /**
     * Configures the logging level based on the verbose flag.
     * When verbose is enabled, sets the root logger to DEBUG level.
     *
     * @param verbose true to enable DEBUG logging
     */
    private static void configureLogging(boolean verbose) {
        try {
            ch.qos.logback.classic.Logger rootLogger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
            if (verbose) {
                rootLogger.setLevel(Level.DEBUG);
                LOG.debug("Verbose logging enabled");
            } else {
                rootLogger.setLevel(Level.INFO);
            }
        } catch (Exception e) {
            // Silently ignore if logback is not available
        }
    }

    /**
     * Called when the command is invoked without subcommands.
     * Shows help by default.
     *
     * @return exit code
     */
    @Override
    public Integer call() {
        // When called without subcommand, show help
        CommandLine.usage(this, System.out);
        return 0;
    }

    /**
     * Gets the configured model path.
     *
     * @return the model directory path
     */
    public String getModelPath() {
        return modelPath;
    }

    /**
     * Gets the configured ESM path.
     *
     * @return the ESM source model path, or null if not specified
     */
    public String getEsmPath() {
        return esmPath;
    }

    /**
     * Returns whether verbose mode is enabled.
     *
     * @return true if verbose mode is enabled
     */
    public boolean isVerbose() {
        return verbose;
    }

    /**
     * Gets the unified model schema registry (initializes if needed).
     * <p>
     * This registry provides access to FQN resolution, validation, and
     * GraphQL schema contribution for all registered models.
     *
     * @return the model schema registry
     */
    public ModelSchemaRegistry getModelSchemaRegistry() {
        if (modelSchemaRegistry == null) {
            initializeRegistry();
        }
        return modelSchemaRegistry;
    }

    /**
     * Gets the loaded ESM model.
     *
     * @return the ESM model, or null if not loaded
     */
    public EsmModel getLoadedEsmModel() {
        return loadedEsmModel;
    }

    /**
     * Initializes the unified registry and loads models.
     * This is called lazily when a subcommand needs access to the registry.
     */
    private void initializeRegistry() {
        LOG.debug("Initializing model schema registry...");

        modelSchemaRegistry = new ModelSchemaRegistry();

        // Direct registration - all model modules are compile-time dependencies
        modelSchemaRegistry.registerPlainSchema(EsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(PsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(AsmModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(RdbmsModelSchema.getInstance());
        modelSchemaRegistry.registerPlainSchema(UiModelSchema.getInstance());

        LOG.debug("Registered model schemas: {}", modelSchemaRegistry.getRegisteredModelTypes());

        // Load all models from the model directory
        loadAllModels();
    }

    /**
     * Loads models lazily - only ESM is loaded upfront.
     * Other models (PSM, ASM, RDBMS) are loaded on first access.
     */
    private void loadAllModels() {
        // Only load ESM upfront - it's the primary model
        loadEsmModel();

        // PSM, ASM, RDBMS are loaded lazily via ModelSchemaRegistry
        setupLazyModelLoading();
    }

    /**
     * Sets up lazy loading for derived models.
     * Models are loaded only when first accessed through the registry.
     */
    private void setupLazyModelLoading() {
        // All schemas are directly registered, so we can set up lazy loaders unconditionally
        modelSchemaRegistry.setLazyLoader("psm", this::loadPsmModel);
        modelSchemaRegistry.setLazyLoader("asm", this::loadAsmModel);
        modelSchemaRegistry.setLazyLoader("rdbms", this::loadRdbmsModel);
        modelSchemaRegistry.setLazyLoader("ui", this::loadUiModel);
    }

    /**
     * Loads the ESM model from the specified path.
     */
    private void loadEsmModel() {
        String pathToLoad = esmPath;

        // Try to find ESM model in model directory if not explicitly specified
        if (pathToLoad == null && modelPath != null) {
            File modelDir = new File(modelPath);
            if (modelDir.isDirectory()) {
                // Look for *-esm.model file
                File[] esmFiles = modelDir.listFiles((dir, name) -> name.endsWith("-esm.model"));
                if (esmFiles != null && esmFiles.length > 0) {
                    pathToLoad = esmFiles[0].getAbsolutePath();
                    LOG.debug("Auto-discovered ESM model: {}", pathToLoad);
                }
            }
        }

        if (pathToLoad == null) {
            LOG.debug("No ESM model path specified");
            return;
        }

        try {
            File esmFile = new File(pathToLoad);
            if (!esmFile.exists()) {
                LOG.warn("ESM model file not found: {}", pathToLoad);
                return;
            }

            LOG.info("Loading ESM model from: {}", pathToLoad);

            loadedEsmModel = EsmModel.loadEsmModel(
                EsmModel.LoadArguments.esmLoadArgumentsBuilder()
                    .file(esmFile)
                    .validateModel(false)  // Skip validation for faster loading
                    .build()
            );

            // Set the shared model in EsmModelSchema so Operations can access it
            EsmModelSchema.setSharedModel(loadedEsmModel);

            // Bind the ModelSchema to the model's resource set
            if (modelSchemaRegistry.hasSchema("esm")) {
                modelSchemaRegistry.bind("esm", loadedEsmModel.getResourceSet());
                LOG.debug("Bound ESM schema to model");
            }

            LOG.info("ESM model loaded successfully");

        } catch (Exception e) {
            LOG.error("Failed to load ESM model: {}", e.getMessage());
            if (LOG.isDebugEnabled()) {
                LOG.debug("Stack trace:", e);
            }
        }
    }

    /**
     * Loads the PSM model from the model directory.
     */
    private void loadPsmModel() {
        if (modelPath == null) {
            return;
        }

        File modelDir = new File(modelPath);
        if (!modelDir.isDirectory()) {
            return;
        }

        // Look for *-psm.model file
        File[] psmFiles = modelDir.listFiles((dir, name) -> name.endsWith("-psm.model"));
        if (psmFiles == null || psmFiles.length == 0) {
            LOG.debug("No PSM model found in: {}", modelPath);
            return;
        }

        try {
            File psmFile = psmFiles[0];
            LOG.info("Loading PSM model from: {}", psmFile.getAbsolutePath());

            loadedPsmModel = PsmModel.loadPsmModel(
                PsmModel.LoadArguments.psmLoadArgumentsBuilder()
                    .file(psmFile)
                    .validateModel(false)
                    .build()
            );

            PsmModelSchema.setSharedModel(loadedPsmModel);

            if (modelSchemaRegistry.hasSchema("psm")) {
                modelSchemaRegistry.bind("psm", loadedPsmModel.getResourceSet());
                LOG.debug("Bound PSM schema to model");
            }

            LOG.info("PSM model loaded successfully");

        } catch (Exception e) {
            LOG.debug("Failed to load PSM model: {}", e.getMessage());
        }
    }

    /**
     * Loads the ASM model from the model directory.
     */
    private void loadAsmModel() {
        if (modelPath == null) {
            return;
        }

        File modelDir = new File(modelPath);
        if (!modelDir.isDirectory()) {
            return;
        }

        File[] asmFiles = modelDir.listFiles((dir, name) -> name.endsWith("-asm.model"));
        if (asmFiles == null || asmFiles.length == 0) {
            LOG.debug("No ASM model found in: {}", modelPath);
            return;
        }

        try {
            File asmFile = asmFiles[0];
            LOG.info("Loading ASM model from: {}", asmFile.getAbsolutePath());

            loadedAsmModel = AsmModel.loadAsmModel(
                AsmModel.LoadArguments.asmLoadArgumentsBuilder()
                    .file(asmFile)
                    .validateModel(false)
                    .build()
            );

            AsmModelSchema.setSharedModel(loadedAsmModel);

            if (modelSchemaRegistry.hasSchema("asm")) {
                modelSchemaRegistry.bind("asm", loadedAsmModel.getResourceSet());
                LOG.debug("Bound ASM schema to model");
            }

            LOG.info("ASM model loaded successfully");

        } catch (Exception e) {
            LOG.debug("Failed to load ASM model: {}", e.getMessage());
        }
    }

    /**
     * Loads the RDBMS model from the model directory.
     */
    private void loadRdbmsModel() {
        if (modelPath == null) {
            return;
        }

        File modelDir = new File(modelPath);
        if (!modelDir.isDirectory()) {
            return;
        }

        // Look for *-rdbms*.model file (could be rdbms_postgresql or rdbms_hsqldb)
        File[] rdbmsFiles = modelDir.listFiles((dir, name) ->
            name.contains("-rdbms") && name.endsWith(".model") && !name.contains("asm2rdbms"));
        if (rdbmsFiles == null || rdbmsFiles.length == 0) {
            LOG.debug("No RDBMS model found in: {}", modelPath);
            return;
        }

        try {
            // Prefer postgresql, fall back to first available
            File rdbmsFile = null;
            for (File f : rdbmsFiles) {
                if (f.getName().contains("postgresql")) {
                    rdbmsFile = f;
                    break;
                }
            }
            if (rdbmsFile == null) {
                rdbmsFile = rdbmsFiles[0];
            }

            LOG.info("Loading RDBMS model from: {}", rdbmsFile.getAbsolutePath());

            // Register additional RDBMS packages globally - needed to parse the XMI file
            // (the file embeds NameMappings, TypeMappings, and Rules alongside the actual schema)
            org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
                hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE.getNsURI(),
                hu.blackbelt.judo.meta.rdbmsNameMapping.RdbmsNameMappingPackage.eINSTANCE);
            org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
                hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE.getNsURI(),
                hu.blackbelt.judo.meta.rdbmsDataTypes.RdbmsDataTypesPackage.eINSTANCE);
            org.eclipse.emf.ecore.EPackage.Registry.INSTANCE.put(
                hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE.getNsURI(),
                hu.blackbelt.judo.meta.rdbmsRules.RdbmsRulesPackage.eINSTANCE);

            loadedRdbmsModel = RdbmsModel.loadRdbmsModel(
                RdbmsModel.LoadArguments.rdbmsLoadArgumentsBuilder()
                    .file(rdbmsFile)
                    .validateModel(false)
                    .build()
            );

            RdbmsModelSchema.setSharedModel(loadedRdbmsModel);

            if (modelSchemaRegistry.hasSchema("rdbms")) {
                modelSchemaRegistry.bind("rdbms", loadedRdbmsModel.getResourceSet());
                LOG.debug("Bound RDBMS schema to model");
            }

            LOG.info("RDBMS model loaded successfully");

        } catch (Exception e) {
            LOG.debug("Failed to load RDBMS model: {}", e.getMessage());
        }
    }

    /**
     * Loads the UI model from the model directory.
     */
    private void loadUiModel() {
        if (modelPath == null) {
            return;
        }

        File modelDir = new File(modelPath);
        if (!modelDir.isDirectory()) {
            return;
        }

        // Look for *-ui.model file
        File[] uiFiles = modelDir.listFiles((dir, name) -> name.endsWith("-ui.model"));
        if (uiFiles == null || uiFiles.length == 0) {
            LOG.debug("No UI model found in: {}", modelPath);
            return;
        }

        try {
            File uiFile = uiFiles[0];
            LOG.info("Loading UI model from: {}", uiFile.getAbsolutePath());

            // Extract model name from filename (e.g., "rackinspect-ui.model" -> "rackinspect")
            String modelName = uiFile.getName().replace("-ui.model", "");

            loadedUiModel = UiModel.loadUiModel(
                UiModel.LoadArguments.uiLoadArgumentsBuilder()
                    .file(uiFile)
                    .name(modelName)
                    .validateModel(false)
                    .build()
            );

            // Set the shared model in UiModelSchema so Operations can access it
            UiModelSchema.setSharedModel(loadedUiModel);

            // Bind the ModelSchema to the model's resource set
            if (modelSchemaRegistry.hasSchema("ui")) {
                modelSchemaRegistry.bind("ui", loadedUiModel.getResourceSet());
                LOG.debug("Bound UI schema to model");
            }

            LOG.info("UI model loaded successfully");

        } catch (Exception e) {
            LOG.debug("Failed to load UI model: {}", e.getMessage());
        }
    }
}
