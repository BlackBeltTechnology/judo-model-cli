package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.mutation.UiCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Command to validate JUDO models.
 */
@Command(
    name = "validate",
    description = "Validate JUDO models",
    mixinStandardHelpOptions = true
)
public class ValidateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        ValidateCommand.class
    );

    @Option(
        names = { "--model" },
        description = "Model(s) to validate (esm, psm, asm, rdbms, ui). Can specify multiple. Default: esm",
        split = ","
    )
    private String[] models;

    @Option(
        names = { "--all", "-a" },
        description = "Validate all loaded models"
    )
    private boolean all;

    // Validation type option removed - Zeta framework not available
    // See JNG-6354 for details
    // @Option(
    //     names = { "--type", "-t" },
    //     description = "Validation type: epsilon, zeta, or both. Default: epsilon",
    //     defaultValue = "epsilon"
    // )
    // private String validationTypeStr;

    @Option(
        names = { "--skip" },
        description = "Skip expensive steps: esm2ui (esm2ui + UI EVL), transform (in-memory ESM->PSM->ASM->RDBMS dry-run)",
        split = ","
    )
    private List<String> skip;

    @Option(
        names = { "--strict" },
        description = "Deprecated: validation errors always give a non-zero exit (field report 0004)"
    )
    private boolean strict;

    @Override
    public Integer call() {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            LOG.error("Server not initialized");
            return 1;
        }

        ModelSchemaRegistry registry = server.getModelSchemaRegistry();
        if (registry == null) {
            LOG.error("Schema registry not available");
            return 1;
        }

        // Determine which models to validate
        String[] modelsToValidate;
        if (all) {
            modelsToValidate = registry
                .getRegisteredModelTypes()
                .toArray(new String[0]);
        } else if (models == null || models.length == 0) {
            // Default: ESM EVL + esm2ui/UI EVL, both on the in-memory (dirty) model.
            modelsToValidate = new String[] { "esm", "ui" };
        } else {
            modelsToValidate = models;
        }

        // Validate each model and collect results
        List<String> failedModels = new ArrayList<>();
        int totalIssues = 0;

        for (String modelType : modelsToValidate) {
            String normalized = modelType.toLowerCase(Locale.ROOT);

            if ("ui".equals(normalized)) {
                if (skip != null && skip.contains("esm2ui")) {
                    continue;
                }
                int errors = validateUiInMemory(server);
                if (errors > 0) {
                    totalIssues += errors;
                    failedModels.add("UI");
                }
                continue;
            }

            if (!registry.hasSchema(normalized)) {
                LOG.error(
                    "Unknown model: {}. Available: {}",
                    modelType,
                    registry.getRegisteredModelTypes()
                );
                continue;
            }

            // Ensure model is loaded before validation
            registry.ensureLoaded(normalized);

            var schemaOpt = registry.get(normalized);
            if (schemaOpt.isEmpty() || !schemaOpt.get().isBound()) {
                LOG.warn(
                    "{} model not available",
                    normalized.toUpperCase(Locale.ROOT)
                );
                continue;
            }

            LOG.info(
                "Validating {} model with EVL validator...",
                normalized.toUpperCase(Locale.ROOT)
            );
            try {
                schemaOpt.get().validate(LOG);
                LOG.info(
                    "{} model validation passed",
                    normalized.toUpperCase(Locale.ROOT)
                );
            } catch (CliValidationException e) {
                int issueCount = e.getErrors().size();
                totalIssues += issueCount;
                failedModels.add(normalized.toUpperCase(Locale.ROOT));

                for (String error : e.getErrors()) {
                    LOG.error("  {}", error);
                }
            }
        }

        // validate = EVL + in-memory transform dry-run (DECISIONS [44]): nothing is saved; the
        // failing stage is named. Runs only for the default/--all set, never per mutation.
        boolean defaultSet = all || models == null || models.length == 0;
        if (defaultSet && (skip == null || !skip.contains("transform")) && server.getLoadedEsmModel() != null) {
            LOG.info("Transform dry-run (ESM -> PSM -> ASM -> RDBMS) on the in-memory model...");
            try {
                TransformCommand.runPipeline(server.getLoadedEsmModel(), server.getModelPath(),
                    server.getDbProvider(), Set.of("keycloak", "liquibase"), true, false);
                LOG.info("Transform dry-run passed");
            } catch (TransformCommand.PipelineFailure f) {
                LOG.error("  error {}", f.getMessage());
                totalIssues++;
                failedModels.add("TRANSFORM");
            }
        }

        // Honest exit code: any validation error is a failure, strict or not.
        if (failedModels.isEmpty()) {
            return 0;
        }
        LOG.error(
            "{} model(s) failed with {} issue(s): {}",
            failedModels.size(),
            totalIssues,
            failedModels
        );
        return 1;
    }

    /**
     * esm2ui + UI EVL on the in-memory ESM model (not the generated -ui.model on disk).
     * Prints one line per finding naming stage, constraint and element; returns the error count.
     */
    private int validateUiInMemory(JudoModelServer server) {
        if (server.getLoadedEsmModel() == null) {
            LOG.warn("ESM model not loaded; UI check skipped");
            return 0;
        }
        LOG.info("Validating UI: esm2ui + UI EVL on the in-memory ESM model...");
        List<UiCheck.Finding> findings = UiCheck.run(server.getLoadedEsmModel().getResource());
        int errors = 0;
        for (UiCheck.Finding f : findings) {
            if ("error".equals(f.severity())) {
                errors++;
                LOG.error("  {}", f.line());
            } else {
                LOG.warn("  {}", f.line());
            }
        }
        if (errors == 0) {
            LOG.info("UI validation passed ({} warning(s))", findings.size());
        }
        return errors;
    }
}
