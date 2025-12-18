package hu.blackbelt.judo.cli.api;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Interface for model schema implementations.
 * <p>
 * Each model (ESM, PSM, ASM, RDBMS, UI) implements this interface to provide:
 * <ul>
 *   <li>FQN resolution (resolve FQN to EObject, get FQN for EObject)</li>
 *   <li>Model validation</li>
 *   <li>EPackage and EClass access for GraphQL schema building</li>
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

    /**
     * Returns the bound ResourceSet.
     *
     * @return the ResourceSet, or null if not bound
     */
    ResourceSet getResourceSet();

    /**
     * Returns the primary Resource containing the model.
     *
     * @return the Resource, or null if not bound
     */
    default Resource getResource() {
        ResourceSet rs = getResourceSet();
        if (rs == null || rs.getResources().isEmpty()) {
            return null;
        }
        return rs.getResources().get(0);
    }

    // =========================================================================
    // EPackage and EClass Access
    // =========================================================================

    /**
     * Returns the EPackages for this model's metamodel.
     * <p>
     * Implementations should override this to return the actual metamodel EPackages
     * (e.g., StructurePackage.eINSTANCE, NamespacePackage.eINSTANCE for ESM).
     *
     * @return stream of EPackages from the metamodel
     */
    Stream<EPackage> getEPackages();

    /**
     * Returns all concrete (non-abstract) EClasses from this model's EPackages.
     */
    default Stream<EClass> getConcreteEClasses() {
        return getEPackages()
            .flatMap(pkg -> pkg.getEClassifiers().stream())
            .filter(EClass.class::isInstance)
            .map(EClass.class::cast)
            .filter(ec -> !ec.isAbstract() && !ec.isInterface());
    }

    /**
     * Streams all instances of a given EClass in the model.
     */
    default Stream<EObject> streamInstances(EClass eClass) {
        Resource resource = getResource();
        if (resource == null) {
            return Stream.empty();
        }
        Iterable<EObject> iterable = resource::getAllContents;
        return StreamSupport.stream(iterable.spliterator(), false)
            .filter(eClass::isInstance);
    }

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
     * Returns a stream of FQNs matching a regex pattern.
     *
     * @param pattern the regex pattern to match (e.g., ".*Customer.*" for any FQN containing "Customer")
     * @return a Stream of matching FQNs
     */
    default Stream<String> findByPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return getFqnCollection();
        }
        return getFqnCollection().filter(fqn -> fqn.matches(pattern));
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

    // =========================================================================
    // Nested Types
    // =========================================================================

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
