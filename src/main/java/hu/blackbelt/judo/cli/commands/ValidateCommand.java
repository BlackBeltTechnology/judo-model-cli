package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.api.ValidationType;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

    @Option(
        names = { "--type", "-t" },
        description = "Validation type: epsilon, zeta, or both. Default: epsilon",
        defaultValue = "epsilon"
    )
    private String validationTypeStr;

    @Option(
        names = { "--strict" },
        description = "Fail on any validation issues"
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

        // Parse validation type
        ValidationType validationType;
        try {
            validationType = ValidationType.valueOf(
                validationTypeStr.toUpperCase(Locale.ROOT)
            );
        } catch (IllegalArgumentException e) {
            LOG.error(
                "Invalid validation type: {}. Valid values: epsilon, zeta, both",
                validationTypeStr
            );
            return 1;
        }

        // Determine which models to validate
        String[] modelsToValidate;
        if (all) {
            modelsToValidate = registry
                .getRegisteredModelTypes()
                .toArray(new String[0]);
        } else if (models == null || models.length == 0) {
            modelsToValidate = new String[] { "esm" };
        } else {
            modelsToValidate = models;
        }

        // Validate each model and collect results
        List<String> failedModels = new ArrayList<>();
        int totalIssues = 0;

        for (String modelType : modelsToValidate) {
            String normalized = modelType.toLowerCase(Locale.ROOT);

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
                "Validating {} model with {} validator...",
                normalized.toUpperCase(Locale.ROOT),
                validationType.name()
            );
            try {
                schemaOpt.get().validate(LOG, validationType);
                LOG.info(
                    "{} model validation passed",
                    normalized.toUpperCase(Locale.ROOT)
                );
            } catch (CliValidationException e) {
                int issueCount = e.getErrors().size();
                totalIssues += issueCount;
                failedModels.add(normalized.toUpperCase(Locale.ROOT));

                // Format error output with validation type prefix
                String typePrefix =
                    e.getValidationType() != null
                        ? "[" + e.getValidationType().name() + "] "
                        : "";
                for (String error : e.getErrors()) {
                    LOG.error("  {}{}", typePrefix, error);
                }
            }
        }

        // Return result
        if (failedModels.isEmpty()) {
            return 0;
        } else if (strict) {
            LOG.error(
                "{} model(s) failed: {}",
                failedModels.size(),
                failedModels
            );
            return 1;
        } else {
            LOG.warn(
                "{} model(s) have issues: {}",
                failedModels.size(),
                failedModels
            );
            return 0;
        }
    }
}
