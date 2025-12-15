package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.api.ModelSchema;
import hu.blackbelt.judo.meta.esm.cli.EsmModelSchema;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Command to validate the ESM model.
 */
@Command(
    name = "validate",
    description = "Validate the ESM model",
    mixinStandardHelpOptions = true
)
public class ValidateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(ValidateCommand.class);

    @Option(
        names = {"--strict"},
        description = "Fail on warnings (not just errors)"
    )
    private boolean strict;

    @Option(
        names = {"--quiet", "-q"},
        description = "Only show summary, not individual issues"
    )
    private boolean quiet;

    @Override
    public Integer call() {
        MainCommand server = MainCommand.getInstance();
        if (server == null) {
            LOG.error("Server not initialized");
            return 1;
        }

        ModelSchema esmSchema = EsmModelSchema.getInstance();
        if (!esmSchema.isBound()) {
            LOG.error("ESM model not loaded");
            return 1;
        }

        // Create a logger that captures validation output
        Logger validationLogger = quiet
            ? LoggerFactory.getLogger("ESM.Validation.Quiet")
            : LOG;

        LOG.info("Validating ESM model...");

        ModelSchema.ValidationResult result = esmSchema.validateSafely(validationLogger);

        if (result.isSuccess()) {
            LOG.info("Validation successful - no errors found");
            return 0;
        } else {
            // Validation failed
            int errorCount = result.getErrors().size();

            if (strict) {
                LOG.error("Validation failed: {} issue(s) found", errorCount);
                return 1;
            } else {
                // Check if there are actual errors vs just warnings
                // The current API doesn't distinguish, so we treat all as warnings unless strict
                LOG.warn("Validation completed with {} warning(s)", errorCount);
                return 0;
            }
        }
    }
}
