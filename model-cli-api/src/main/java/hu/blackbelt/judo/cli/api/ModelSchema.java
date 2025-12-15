package hu.blackbelt.judo.cli.api;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Interface for model schema implementations.
 * <p>
 * Each model (ESM, PSM, ASM, RDBMS, UI) implements this interface to provide:
 * <ul>
 *   <li>FQN resolution (resolve FQN to EObject, get FQN for EObject)</li>
 *   <li>Model validation</li>
 *   <li>GraphQL schema contribution via OperationsProviders</li>
 * </ul>
 * <p>
 * This interface is in a separate API module to avoid circular dependencies.
 * Model modules depend on this API module, and model-cli-core depends on both.
 */
public interface ModelSchema {

    // =========================================================================
    // Identity
    // =========================================================================

    /**
     * Returns the model type identifier (e.g., "esm", "psm", "asm").
     *
     * @return the model type in lowercase
     */
    String getModelType();

    // =========================================================================
    // Resource Binding
    // =========================================================================

    /**
     * Binds this schema to a ResourceSet containing the model.
     *
     * @param resourceSet the ResourceSet containing the model resources
     */
    void bind(ResourceSet resourceSet);

    /**
     * Unbinds this schema from its ResourceSet.
     */
    void unbind();

    /**
     * Checks if this schema is currently bound to a ResourceSet.
     *
     * @return true if bound, false otherwise
     */
    boolean isBound();

    // =========================================================================
    // FQN Resolution
    // =========================================================================

    /**
     * Resolves a Fully Qualified Name to an EObject.
     *
     * @param fqn the fully qualified name to resolve
     * @return an Optional containing the resolved EObject, or empty if not found
     */
    Optional<EObject> resolve(String fqn);

    /**
     * Gets the Fully Qualified Name for an EObject.
     *
     * @param eObject the EObject to get the FQN for
     * @return an Optional containing the FQN, or empty if the object has no FQN
     */
    Optional<String> getFqn(EObject eObject);

    /**
     * Returns a stream of all FQNs in the bound model.
     *
     * @return a Stream of all FQNs in the model
     */
    Stream<String> getFqnCollection();

    /**
     * Returns a stream of FQNs matching a glob pattern.
     *
     * @param pattern the glob pattern to match (* for any sequence)
     * @return a Stream of matching FQNs
     */
    default Stream<String> findByPattern(String pattern) {
        String regex = pattern
                .replace(".", "\\.")
                .replace("*", ".*")
                .replace("?", ".");
        return getFqnCollection().filter(fqn -> fqn.matches(regex));
    }

    /**
     * Resolves an FQN and casts to the expected type.
     */
    default <T extends EObject> Optional<T> resolve(String fqn, Class<T> type) {
        return resolve(fqn).filter(type::isInstance).map(type::cast);
    }

    // =========================================================================
    // Validation
    // =========================================================================

    /**
     * Validates the bound model.
     *
     * @param logger the logger to use for validation messages
     * @return the validation result
     */
    ValidationResult validate(Logger logger);

    /**
     * Validates the bound model, catching any exceptions.
     */
    default ValidationResult validateSafely(Logger logger) {
        try {
            return validate(logger);
        } catch (Exception e) {
            return ValidationResult.failure(getModelType(), e.getMessage(), e);
        }
    }

    // =========================================================================
    // GraphQL Support
    // =========================================================================

    /**
     * Returns true if the model is currently available for queries.
     */
    default boolean isAvailable() {
        return isBound();
    }

    /**
     * Returns true if this model supports mutations (only ESM).
     */
    default boolean supportsMutations() {
        return false;
    }

    /**
     * Returns all element types with their streaming capabilities.
     * <p>
     * Each entry provides: EClass, type name, and a function to stream elements as Maps.
     *
     * @return stream of OperationsEntry instances
     */
    Stream<OperationsEntry> getOperationsProviders();

    // =========================================================================
    // Nested Types
    // =========================================================================

    /**
     * Entry describing an Operations class for GraphQL schema building.
     */
    interface OperationsEntry {
        /**
         * Returns the EClass this entry handles.
         */
        org.eclipse.emf.ecore.EClass getEClass();

        /**
         * Returns the lowercase type name (e.g., "entitytype").
         */
        String getTypeName();

        /**
         * Streams all instances as Map descriptions for GraphQL.
         *
         * @param model the model object to stream from
         * @return stream of element descriptions as Maps
         */
        Stream<Map<String, Object>> streamAsMaps(Object model);
    }

    /**
     * Validation result.
     */
    class ValidationResult {
        private final String modelType;
        private final boolean success;
        private final String message;
        private final List<String> errors;
        private final Throwable cause;

        private ValidationResult(String modelType, boolean success, String message, List<String> errors, Throwable cause) {
            this.modelType = modelType;
            this.success = success;
            this.message = message;
            this.errors = errors != null ? List.copyOf(errors) : List.of();
            this.cause = cause;
        }

        public static ValidationResult success(String modelType) {
            return new ValidationResult(modelType, true, null, null, null);
        }

        public static ValidationResult failure(String modelType, String message, Throwable cause) {
            return new ValidationResult(modelType, false, message, List.of(message), cause);
        }

        public static ValidationResult failure(String modelType, List<String> errors) {
            String message = errors.isEmpty() ? "Validation failed" : errors.get(0);
            return new ValidationResult(modelType, false, message, errors, null);
        }

        public String getModelType() { return modelType; }
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public List<String> getErrors() { return errors; }
        public Throwable getCause() { return cause; }

        @Override
        public String toString() {
            return success
                ? "ValidationResult{modelType='" + modelType + "', success=true}"
                : "ValidationResult{modelType='" + modelType + "', success=false, message='" + message + "'}";
        }
    }
}
