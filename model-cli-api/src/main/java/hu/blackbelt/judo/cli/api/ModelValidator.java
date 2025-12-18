package hu.blackbelt.judo.cli.api;

import org.slf4j.Logger;

/**
 * Interface for model validation.
 * <p>
 * Implementations provide model-specific validation logic using
 * Epsilon EVL scripts or other validation mechanisms.
 * <p>
 * This interface is in model-cli-api to avoid circular dependencies.
 * Model modules implement this interface, and model-cli-core uses it.
 */
@FunctionalInterface
public interface ModelValidator {

    //TODO: Validator should parse better error message with fqn

    /**
     * Validates the given model.
     *
     * @param logger the logger for validation messages
     * @param model  the model object to validate (type depends on model kind)
     * @throws Exception if validation fails
     */
    void validate(Logger logger, Object model) throws Exception;
}
