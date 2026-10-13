package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.mutation.ModelSnapshots;
import hu.blackbelt.judo.cli.mutation.UiCheck;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.ui.runtime.UiModel;
import org.eclipse.emf.ecore.resource.Resource;
import hu.blackbelt.judo.tatami.core.workflow.work.WorkReport;
import hu.blackbelt.judo.tatami.core.workflow.work.WorkStatus;
import hu.blackbelt.judo.tatami.workflow.DefaultWorkflowSave;
import hu.blackbelt.judo.tatami.workflow.DefaultWorkflowSetupParameters;
import hu.blackbelt.judo.tatami.workflow.EsmDefaultWorkflow;
import java.io.File;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for executing model transformations.
 * <p>
 * Runs the ESM transformation pipeline to generate derived models
 * (PSM, ASM, RDBMS, etc.) without requiring a full Maven build.
 */
@Command(
    name = "transform",
    description = "Execute model transformations (ESM -> PSM -> ASM -> RDBMS)",
    mixinStandardHelpOptions = true,
    footer = {
        "",
        "Skip Transformations:",
        "  esm2psm         - ESM to PSM transformation",
        "  psm2asm         - PSM to ASM transformation",
        "  psm2measure     - PSM to Measure transformation",
        "  asm2expression  - ASM to Expression transformation",
        "  asm2script      - ASM to Script transformation",
        "  script2operation - Script to Operation transformation",
        "  rdbms           - ASM to RDBMS transformation",
        "  keycloak        - ASM to Keycloak transformation",
        "  liquibase       - RDBMS to Liquibase transformation",
        "",
        "Examples:",
        "  # Full transformation pipeline",
        "  transform",
        "",
        "  # Skip RDBMS generation",
        "  transform --skip rdbms",
        "",
        "  # Skip multiple transformations (comma-separated)",
        "  transform --skip rdbms,keycloak,liquibase",
        "",
        "  # Skip multiple transformations (multiple flags)",
        "  transform --skip rdbms --skip keycloak",
        "",
        "  # Custom output directory",
        "  transform -o /tmp/my-output",
        "",
        "  # Custom model directory for derived models",
        "  transform --model-dir /tmp/models",
        "",
        "  # Run sequentially instead of parallel",
        "  transform --sequential",
        "",
        "  # Transform and load models into memory",
        "  transform --load",
        "",
        "  # Transform to custom directory and load",
        "  transform -o /tmp/my-output --load",
    }
)
public class TransformCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        TransformCommand.class
    );

    @Spec
    CommandSpec spec;

    @Option(
        names = { "-o", "--output-dir" },
        description = "Output directory for generated models (default: projectRoot/application/model/target/cli-generated/)"
    )
    private File outputDir;

    @Option(
        names = { "--model-dir" },
        description = "Output directory for generated derived models (default: application/model/target/cli-generated/)"
    )
    private File modelDir;

    @Option(
        names = { "--skip" },
        split = ",",
        description = "Skip transformation step(s)",
        completionCandidates = SkipCandidates.class
    )
    private List<String> skip;

    @Option(
        names = { "--sequential" },
        description = "Run transformations sequentially (default: parallel)"
    )
    private boolean sequential;

    @Option(
        names = { "--validate" },
        description = "Validate models after transformation"
    )
    private boolean validate;

    @Option(
        names = { "-l", "--load" },
        description = "Load transformed models into memory after successful transformation"
    )
    private boolean load;

    /**
     * All skippable transformation steps - provides tab-completion.
     */
    static class SkipCandidates implements Iterable<String> {

        static final List<String> TRANSFORMATIONS = List.of(
            "esm2psm",
            "psm2asm",
            "psm2measure",
            "asm2expression",
            "asm2script",
            "script2operation",
            "rdbms",
            "keycloak",
            "liquibase",
            "esm2ui"
        );

        @Override
        public Iterator<String> iterator() {
            return TRANSFORMATIONS.iterator();
        }
    }

    @Override
    public Integer call() {
        try {
            // Get server instance and model path
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                LOG.error(
                    "Server not initialized. Please ensure the server is running."
                );
                return 1;
            }

            Path modelPath = server.getModelPath();
            if (modelPath == null || !modelPath.toFile().exists()) {
                LOG.error(
                    "No model path specified. Use -m/--model-path to specify the ESM model."
                );
                return 1;
            }

            // Get db provider from parent command (inherited --db option)
            String dbProvider = server.getDbProvider();

            // Determine output directory
            File dest = resolveOutputDirectory(modelPath);
            if (!dest.exists()) {
                dest.mkdirs();
                LOG.info(
                    "Created output directory: {}",
                    dest.getAbsolutePath()
                );
            }

            // Get skip set
            Set<String> skipped = skip != null ? new HashSet<>(skip) : Set.of();
            if (!skipped.isEmpty()) {
                LOG.info(
                    "Skipping transformations: {}",
                    String.join(", ", skipped)
                );
            }

            LOG.info("Starting transformation pipeline...");
            LOG.info("  Source model: {}", modelPath);
            LOG.info("  Output directory: {}", dest.getAbsolutePath());
            LOG.info("  Database dialect: {}", dbProvider);
            LOG.info("  Parallel execution: {}", !sequential);

            EsmModel live = server.getLoadedEsmModel();
            long startTime = System.currentTimeMillis();
            EsmDefaultWorkflow workflow;
            try {
                workflow = runPipeline(live, modelPath, dbProvider, skipped, validate, sequential);
            } catch (PipelineFailure f) {
                LOG.error("error {}", f.getMessage());
                LOG.debug("Stack trace:", f.getCause());
                return 1;
            }
            long duration = System.currentTimeMillis() - startTime;

            // Save models to output directory
            LOG.info("Saving generated models...");
            DefaultWorkflowSave.saveModels(
                workflow.getTransformationContext(),
                dest,
                List.of(dbProvider)
            );

            // esm2ui (+ UI EVL with --validate) on the same in-memory state.
            if (!skipped.contains("esm2ui")) {
                int uiErrors = runEsm2Ui(live, dest);
                if (uiErrors > 0) {
                    return 1;
                }
            }

            LOG.info(
                "Transformation completed successfully in {} ms",
                duration
            );
            LOG.info("Generated models saved to: {}", dest.getAbsolutePath());

            // Print summary of generated files
            printGeneratedFiles(dest);

            // Load transformed models into memory if --load flag is set
            if (load) {
                LOG.info("Loading transformed models into memory...");
                server.loadExperimentalDerivedModels(dest.toPath());
                LOG.info("Derived models loaded from: {}", dest.getAbsolutePath());
            }

            return 0;
        } catch (Exception e) {
            LOG.error("Transformation error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /** The tatami pipeline failed; the message names the stage and, when known, the element. */
    public static final class PipelineFailure extends Exception {
        PipelineFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Runs the ESM -> PSM -> ASM -> RDBMS pipeline on a snapshot of the in-memory (dirty)
     * ESM state, never the file on disk (field report 0002). Shared by {@code transform} and
     * {@code validate} (dry-run: nothing saved). Expensive: never called by mutations.
     */
    public static EsmDefaultWorkflow runPipeline(EsmModel live, Path modelPath, String dbProvider,
            Set<String> skipped, boolean validate, boolean sequential) throws PipelineFailure {
        Resource snapshot = ModelSnapshots.copy(live.getResource());
        EsmModel esmState = EsmModel.buildEsmModel()
            .resourceSet(snapshot.getResourceSet())
            .uri(snapshot.getURI())
            .build();
        DefaultWorkflowSetupParameters params =
            DefaultWorkflowSetupParameters.defaultWorkflowSetupParameters()
                .esmModel(esmState)
                .esmModelSourceURI(modelPath.toUri())
                .dialectList(List.of(dbProvider))
                .runInParallel(!sequential)
                .validateModels(validate)
                .ignoreEsm2Psm(skipped.contains("esm2psm"))
                .ignorePsm2Asm(skipped.contains("psm2asm"))
                .ignorePsm2Measure(skipped.contains("psm2measure"))
                .ignoreAsm2Expression(skipped.contains("asm2expression"))
                .ignoreAsm2Script(skipped.contains("asm2script"))
                .ignoreScript2Operation(skipped.contains("script2operation"))
                .ignoreAsm2Rdbms(skipped.contains("rdbms"))
                .ignoreAsm2Keycloak(skipped.contains("keycloak"))
                .ignoreRdbms2Liquibase(skipped.contains("liquibase"))
                .generateSdk(false) // Don't generate SDK in CLI mode
                .compileSdk(false)
                .createSdkJar(false)
                .build();
        EsmDefaultWorkflow workflow = new EsmDefaultWorkflow(params);
        WorkReport report;
        try {
            report = workflow.startDefaultWorkflow();
        } catch (Exception e) {
            throw new PipelineFailure(stageMessage(e), e);
        }
        if (report.getStatus() == WorkStatus.FAILED) {
            Throwable e = report.getError();
            throw new PipelineFailure(e == null ? "transform failed" : stageMessage(e), e);
        }
        return workflow;
    }

    /**
     * "transform <stage>: <message>" — the stage is the tatami Work class closest to the
     * failure (e.g. Esm2PsmWork -> esm2psm), the message the root cause's first line.
     */
    static String stageMessage(Throwable e) {
        String stage = "pipeline";
        Throwable root = e;
        for (Throwable c = e; c != null; c = c.getCause() == c ? null : c.getCause()) {
            root = c;
            for (StackTraceElement st : c.getStackTrace()) {
                String cls = st.getClassName();
                int i = cls.lastIndexOf('.');
                String simple = cls.substring(i + 1);
                if (cls.startsWith("hu.blackbelt.judo.tatami.") && simple.endsWith("Work")
                        && !simple.startsWith("Abstract")) {
                    stage = simple.substring(0, simple.length() - 4).toLowerCase(java.util.Locale.ROOT);
                    break;
                }
            }
        }
        String msg = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return "transform " + stage + ": " + msg.lines().findFirst().orElse(msg);
    }

    /** Runs esm2ui, saves {@code <name>-ui.model}, validates with --validate; returns the error count. */
    private int runEsm2Ui(EsmModel live, File dest) {
        String name = live.getName();
        UiModel ui;
        try {
            ui = UiCheck.transform(live.getResource(), name);
        } catch (Exception e) {
            LOG.error("error esm2ui transformation: {}", UiCheck.describe(e));
            return 1;
        }
        try {
            ui.saveUiModel(UiModel.SaveArguments.uiSaveArgumentsBuilder()
                .file(new File(dest, name + "-ui.model"))
                .validateModel(false));
        } catch (Exception e) {
            LOG.error("error esm2ui save: {}", UiCheck.describe(e));
            return 1;
        }
        if (!validate) {
            return 0;
        }
        int errors = 0;
        for (UiCheck.Finding f : UiCheck.validateUi(ui)) {
            if ("error".equals(f.severity())) {
                errors++;
                LOG.error("  {}", f.line());
            } else {
                LOG.warn("  {}", f.line());
            }
        }
        return errors;
    }

    /**
     * Resolves the output directory for generated models.
     * Default: projectRoot/application/model/target/cli-generated/
     */
    private File resolveOutputDirectory(Path modelPath) {
        // Priority: modelDir > outputDir > default
        if (modelDir != null) {
            return modelDir;
        }
        if (outputDir != null) {
            return outputDir;
        }

        // Use same pattern as model loading:
        // modelPath = ~/rackinspect/model/rackinspect.model
        // projectRoot = modelPath.getParent().getParent() = ~/rackinspect/
        // Output = projectRoot/application/model/target/cli-generated/
        Path projectRoot = modelPath.getParent().getParent();
        return projectRoot
            .resolve("application/model/target/cli-generated")
            .toFile();
    }

    /**
     * Prints a summary of generated files.
     */
    private void printGeneratedFiles(File dir) {
        File[] files = dir.listFiles(
            (d, name) ->
                name.endsWith(".model") ||
                name.endsWith(".xml") ||
                name.endsWith(".jar")
        );
        if (files != null && files.length > 0) {
            LOG.info("Generated files:");
            for (File file : files) {
                LOG.info(
                    "  - {} ({} KB)",
                    file.getName(),
                    file.length() / 1024
                );
            }
        }
    }

    /**
     * Gets the output directory.
     */
    public File getOutputDir() {
        return outputDir;
    }

    /**
     * Gets the skip list.
     */
    public List<String> getSkip() {
        return skip;
    }

    /**
     * Returns whether sequential execution is enabled.
     */
    public boolean isSequential() {
        return sequential;
    }

    /**
     * Returns whether validation is enabled.
     */
    public boolean isValidate() {
        return validate;
    }
}
