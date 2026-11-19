package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.mutation.UiCheck;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command to validate JUDO models.
 *
 * <p>stdout (the result): one {@code error|warn <stage> ...} line per finding, {@code passed <stage>}
 * per clean stage, and {@code failed <n> error(s): <stages>} when anything failed (exit 1).
 * Progress ("Validating ...") is logged (stderr).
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

    /** EVL engine log: named outside hu.blackbelt.judo.cli so -v leaves it at INFO. */
    private static final Logger ENGINE = LoggerFactory.getLogger("judo.engine.evl");

    @Spec
    private CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        if (strict) {
            spec.commandLine().getErr().println(
                "warn --strict is deprecated: validation errors always give a non-zero exit");
        }
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            out.println("error server not initialized");
            return 1;
        }

        ModelSchemaRegistry registry = server.getModelSchemaRegistry();
        if (registry == null) {
            out.println("error schema registry not available");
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
                int errors = validateUiInMemory(server, out);
                if (errors > 0) {
                    totalIssues += errors;
                    failedModels.add("UI");
                }
                continue;
            }

            if (!registry.hasSchema(normalized)) {
                out.println("error unknown model '" + modelType + "'");
                out.println("valid " + String.join(" · ", registry.getRegisteredModelTypes()));
                failedModels.add(modelType);
                totalIssues++;
                continue;
            }

            // Ensure model is loaded before validation
            registry.ensureLoaded(normalized);

            var schemaOpt = registry.get(normalized);
            if (schemaOpt.isEmpty() || !schemaOpt.get().isBound()) {
                out.println("warn " + normalized + " skipped: " + server.derivedModelProblem(normalized));
                continue;
            }

            LOG.info(
                "Validating {} model with EVL validator...",
                normalized.toUpperCase(Locale.ROOT)
            );
            try {
                schemaOpt.get().validate(ENGINE);
                out.println("passed " + normalized);
            } catch (CliValidationException e) {
                int issueCount = e.getErrors().size();
                totalIssues += issueCount;
                failedModels.add(normalized.toUpperCase(Locale.ROOT));

                for (String error : e.getErrors()) {
                    out.println("error " + normalized + " " + error.strip());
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
                out.println("passed transform");
            } catch (TransformCommand.PipelineFailure f) {
                out.println("error transform " + f.getMessage());
                totalIssues++;
                failedModels.add("TRANSFORM");
            }
        }

        // Honest exit code: any validation error is a failure, strict or not.
        if (failedModels.isEmpty()) {
            return 0;
        }
        out.println("failed " + totalIssues + " error(s): " + String.join(", ", failedModels).toLowerCase(Locale.ROOT));
        return 1;
    }

    /**
     * esm2ui + UI EVL on the in-memory ESM model (not the generated -ui.model on disk).
     * Prints one line per finding naming stage, constraint and element; returns the error count.
     */
    private int validateUiInMemory(JudoModelServer server, PrintWriter out) {
        if (server.getLoadedEsmModel() == null) {
            out.println("warn ui skipped: ESM model not loaded");
            return 0;
        }
        LOG.info("Validating UI: esm2ui + UI EVL on the in-memory ESM model...");
        List<UiCheck.Finding> findings = UiCheck.run(server.getLoadedEsmModel().getResource());
        int errors = 0;
        for (UiCheck.Finding f : findings) {
            if ("error".equals(f.severity())) {
                errors++;
            }
            out.println(f.line());
        }
        if (errors == 0) {
            out.println("passed ui" + (findings.isEmpty() ? "" : " (" + findings.size() + " warning(s))"));
        }
        return errors;
    }
}
