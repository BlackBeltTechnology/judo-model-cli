package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.ModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.meta.esm.cli.EsmValidatorImpl;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Command to validate JUDO models.
 * <p>
 * Supports validating a specific model (default: ESM) or all loaded models.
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
        description = "Model to validate (esm, psm, asm, rdbms, ui). Default: esm",
        defaultValue = "esm"
    )
    private String model;

    @Option(
        names = { "--all", "-a" },
        description = "Validate all loaded models"
    )
    private boolean all;

    @Option(
        names = { "--strict" },
        description = "Fail on warnings (not just errors)"
    )
    private boolean strict;

    @Option(
        names = { "--quiet", "-q" },
        description = "Only show summary, not individual issues"
    )
    private boolean quiet;

    @Option(
        names = { "--designer-constraints" },
        description = "Validate designer constraints for ESM (default: false)"
    )
    private boolean designerConstraints;

    @Override
    public Integer call() {
        // Configure designer constraints validation globally
        // This affects ESM validation including mutations
        EsmValidatorImpl.setGlobalDesignerConstraintsEnabled(
            designerConstraints
        );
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

        // Create a logger that captures validation output
        Logger validationLogger = quiet
            ? LoggerFactory.getLogger("Validation.Quiet")
            : LOG;

        if (all) {
            return validateAllModels(registry, validationLogger);
        } else {
            return validateSingleModel(registry, validationLogger, model);
        }
    }

    /**
     * Validates a single model.
     */
    private int validateSingleModel(
        ModelSchemaRegistry registry,
        Logger logger,
        String modelType
    ) {
        String normalizedModel = modelType.toLowerCase();

        // Check if model is registered
        if (!registry.hasSchema(normalizedModel)) {
            LOG.error(
                "Unknown model type: {}. Available: {}",
                modelType,
                registry.getRegisteredModelTypes()
            );
            return 1;
        }

        // Get the schema
        var schemaOpt = registry.get(normalizedModel);
        if (schemaOpt.isEmpty() || !schemaOpt.get().isBound()) {
            LOG.error("{} model not loaded", modelType.toUpperCase());
            return 1;
        }

        LOG.info("Validating {} model...", modelType.toUpperCase());

        ModelSchema.ValidationResult result = schemaOpt
            .get()
            .validateSafely(logger);

        return processValidationResult(result, modelType);
    }

    /**
     * Validates all loaded models.
     */
    private int validateAllModels(ModelSchemaRegistry registry, Logger logger) {
        Set<String> registeredTypes = registry.getRegisteredModelTypes();

        if (registeredTypes.isEmpty()) {
            LOG.error("No models registered");
            return 1;
        }

        LOG.info("Validating all models: {}", registeredTypes);

        Map<String, ModelSchema.ValidationResult> results =
            registry.validateAll(logger);

        if (results.isEmpty()) {
            LOG.error("No models were validated (none are bound/loaded)");
            return 1;
        }

        int totalErrors = 0;
        int failedModels = 0;

        for (Map.Entry<
            String,
            ModelSchema.ValidationResult
        > entry : results.entrySet()) {
            String modelType = entry.getKey();
            ModelSchema.ValidationResult result = entry.getValue();

            if (result.isSuccess()) {
                LOG.info("[{}] Validation successful", modelType.toUpperCase());
            } else {
                int errorCount = result.getErrors().size();
                totalErrors += errorCount;
                failedModels++;
                LOG.warn(
                    "[{}] {} issue(s) found",
                    modelType.toUpperCase(),
                    errorCount
                );
            }
        }

        // Summary
        LOG.info("");
        LOG.info("=== Validation Summary ===");
        LOG.info("Models validated: {}", results.size());

        if (failedModels == 0) {
            LOG.info("All models passed validation");
            return 0;
        } else {
            if (strict) {
                LOG.error(
                    "{} model(s) failed with {} total issue(s)",
                    failedModels,
                    totalErrors
                );
                return 1;
            } else {
                LOG.warn(
                    "{} model(s) have warnings ({} total issue(s))",
                    failedModels,
                    totalErrors
                );
                return 0;
            }
        }
    }

    /**
     * Processes a single validation result and returns exit code.
     */
    private int processValidationResult(
        ModelSchema.ValidationResult result,
        String modelType
    ) {
        if (result.isSuccess()) {
            LOG.info(
                "[{}] Validation successful - no errors found",
                modelType.toUpperCase()
            );
            return 0;
        } else {
            int errorCount = result.getErrors().size();

            if (strict) {
                LOG.error(
                    "[{}] Validation failed: {} issue(s) found",
                    modelType.toUpperCase(),
                    errorCount
                );
                return 1;
            } else {
                LOG.warn(
                    "[{}] Validation completed with {} warning(s)",
                    modelType.toUpperCase(),
                    errorCount
                );
                return 0;
            }
        }
    }
}
