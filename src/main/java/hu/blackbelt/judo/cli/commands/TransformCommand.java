package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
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
            "liquibase"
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

            // Build workflow parameters
            DefaultWorkflowSetupParameters params =
                DefaultWorkflowSetupParameters.defaultWorkflowSetupParameters()
                    .esmModelSourceURI(modelPath.toUri())
                    .dialectList(List.of(dbProvider))
                    .runInParallel(!sequential)
                    .validateModels(validate)
                    .ignoreEsm2Psm(skipped.contains("esm2psm"))
                    .ignorePsm2Asm(skipped.contains("psm2asm"))
                    .ignorePsm2Measure(skipped.contains("psm2measure"))
                    .ignoreAsm2Expression(skipped.contains("asm2expression"))
                    .ignoreAsm2Script(skipped.contains("asm2script"))
                    .ignoreScript2Operation(
                        skipped.contains("script2operation")
                    )
                    .ignoreAsm2Rdbms(skipped.contains("rdbms"))
                    .ignoreAsm2Keycloak(skipped.contains("keycloak"))
                    .ignoreRdbms2Liquibase(skipped.contains("liquibase"))
                    .generateSdk(false) // Don't generate SDK in CLI mode
                    .compileSdk(false)
                    .createSdkJar(false)
                    .build();

            // Execute workflow
            long startTime = System.currentTimeMillis();
            EsmDefaultWorkflow workflow = new EsmDefaultWorkflow(params);
            WorkReport report = workflow.startDefaultWorkflow();
            long duration = System.currentTimeMillis() - startTime;

            if (report.getStatus() == WorkStatus.FAILED) {
                LOG.error(
                    "Transformation failed: {}",
                    report.getError() != null
                        ? report.getError().getMessage()
                        : "Unknown error"
                );
                if (report.getError() != null) {
                    LOG.debug("Stack trace:", report.getError());
                }
                return 1;
            }

            // Save models to output directory
            LOG.info("Saving generated models...");
            DefaultWorkflowSave.saveModels(
                workflow.getTransformationContext(),
                dest,
                List.of(dbProvider)
            );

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
