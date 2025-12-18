package hu.blackbelt.judo.cli.graphql;

import hu.blackbelt.judo.cli.api.ModelSchema;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Unified registry for ModelSchema implementations.
 * <p>
 * The registry supports:
 * <ul>
 *   <li>Direct registration of ModelSchema implementations</li>
 *   <li>Lazy loading of models on first access</li>
 *   <li>Cross-model FQN resolution</li>
 *   <li>Model validation (single model or all models)</li>
 *   <li>GraphQL schema aggregation</li>
 * </ul>
 * <p>
 * Thread-safe: This registry can be safely accessed from multiple threads.
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * ModelSchemaRegistry registry = new ModelSchemaRegistry();
 *
 * // Direct registration (all model modules are compile-time dependencies)
 * registry.registerPlainSchema(EsmModelSchema.getInstance());
 * registry.registerPlainSchema(PsmModelSchema.getInstance());
 *
 * // Bind a model
 * registry.bind("esm", resourceSet);
 *
 * // Resolve FQNs
 * Optional<EObject> element = registry.resolve("esm", "demo::types::Person");
 *
 * // Validate
 * ValidationResult result = registry.validate("esm", logger);
 *
 * // Get all available schemas for GraphQL
 * Collection<ModelSchema> available = registry.getAvailable();
 * }</pre>
 */
public class ModelSchemaRegistry {

    /**
     * Map of model type identifiers to their schemas.
     */
    private final Map<String, ModelSchema> schemas = new ConcurrentHashMap<>();

    /**
     * Map of model type identifiers to lazy loaders that load models on demand.
     */
    private final Map<String, Runnable> lazyLoaders = new ConcurrentHashMap<>();

    /**
     * Tracks which lazy loaders have already been executed.
     */
    private final Set<String> loadedModels = ConcurrentHashMap.newKeySet();

    /**
     * Tracks which models are currently being loaded (to prevent duplicate loading).
     */
    private final Map<String, Object> loadingInProgress = new ConcurrentHashMap<>();

    /**
     * Tracks source file paths for loaded models (for file watching).
     */
    private final Map<String, java.nio.file.Path> modelFilePaths = new ConcurrentHashMap<>();

    /**
     * Default constructor creating an empty registry.
     */
    public ModelSchemaRegistry() {
    }

    // ========================================================================
    // Registration
    // ========================================================================

    /**
     * Registers a schema instance that implements the {@link ModelSchema} interface.
     * <p>
     * Model modules generate schema classes that directly implement the {@code ModelSchema}
     * interface from model-cli-api, enabling type-safe registration without reflection.
     *
     * @param schema the schema instance (e.g., EsmModelSchema.getInstance())
     * @throws IllegalArgumentException if the schema is not a ModelSchema instance
     */
    public void registerPlainSchema(ModelSchema schema) {
        Objects.requireNonNull(schema, "schema must not be null");
        register(schema);
    }

    /**
     * Registers a ModelSchema.
     * <p>
     * If a schema is already registered for the model type, it will be replaced.
     *
     * @param schema the schema to register
     * @throws NullPointerException if schema is null
     */
    public void register(ModelSchema schema) {
        Objects.requireNonNull(schema, "schema must not be null");
        schemas.put(normalizeModelType(schema.getModelType()), schema);
    }

    /**
     * Unregisters the schema for a specific model type.
     *
     * @param modelType the model type identifier
     * @return the previously registered schema, or null if none was registered
     */
    public ModelSchema unregister(String modelType) {
        String normalized = normalizeModelType(modelType);
        lazyLoaders.remove(normalized);
        loadedModels.remove(normalized);
        return schemas.remove(normalized);
    }

    // ========================================================================
    // Lazy Loading Support
    // ========================================================================

    /**
     * Sets a lazy loader for a model type.
     * <p>
     * The loader will be invoked once when the model is first accessed
     * (e.g., when resolving FQNs or validating). This enables on-demand
     * loading of derived models (PSM, ASM, RDBMS) instead of loading
     * everything upfront.
     *
     * @param modelType the model type identifier
     * @param loader    the loader to execute on first access
     */
    public void setLazyLoader(String modelType, Runnable loader) {
        Objects.requireNonNull(modelType, "modelType must not be null");
        Objects.requireNonNull(loader, "loader must not be null");
        lazyLoaders.put(normalizeModelType(modelType), loader);
    }

    /**
     * Triggers lazy loading for a model type if a loader is registered
     * and hasn't been executed yet.
     * <p>
     * Uses ConcurrentHashMap's putIfAbsent for thread-safety without holding
     * locks during model loading (which may use parallel streams).
     *
     * @param modelType the model type to load
     */
    private void ensureLoaded(String modelType) {
        String normalized = normalizeModelType(modelType);
        if (lazyLoaders.containsKey(normalized) && !loadedModels.contains(normalized)) {
            Object marker = new Object();
            Object existing = loadingInProgress.putIfAbsent(normalized, marker);
            if (existing == null) {
                try {
                    Runnable loader = lazyLoaders.get(normalized);
                    if (loader != null) {
                        loader.run();
                        loadedModels.add(normalized);
                    }
                } finally {
                    loadingInProgress.remove(normalized);
                }
            } else {
                // Another thread is loading, wait for it to complete
                while (loadingInProgress.containsKey(normalized)) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }

    /**
     * Checks if a model has been lazily loaded.
     *
     * @param modelType the model type identifier
     * @return true if the model has been loaded
     */
    public boolean isLoaded(String modelType) {
        return loadedModels.contains(normalizeModelType(modelType));
    }

    /**
     * Registers the source file path for a model.
     * Used for file watching to detect when derived models are regenerated.
     *
     * @param modelType the model type identifier
     * @param filePath  the path to the model file
     */
    public void registerFilePath(String modelType, java.nio.file.Path filePath) {
        modelFilePaths.put(normalizeModelType(modelType), filePath);
    }

    /**
     * Gets the registered file path for a model type.
     *
     * @param modelType the model type identifier
     * @return the file path, or null if not registered
     */
    public java.nio.file.Path getFilePath(String modelType) {
        return modelFilePaths.get(normalizeModelType(modelType));
    }

    /**
     * Invalidates a lazily-loaded model, causing it to be reloaded on next access.
     * Used when a derived model file is regenerated.
     *
     * @param modelType the model type identifier
     */
    public void invalidate(String modelType) {
        String normalized = normalizeModelType(modelType);
        loadedModels.remove(normalized);
        modelFilePaths.remove(normalized);
        ModelSchema schema = schemas.get(normalized);
        if (schema != null) {
            schema.unbind();
        }
    }

    /**
     * Returns all registered model file paths.
     *
     * @return unmodifiable map of model type to file path
     */
    public Map<String, java.nio.file.Path> getAllFilePaths() {
        return Collections.unmodifiableMap(new HashMap<>(modelFilePaths));
    }

    // ========================================================================
    // Lookup Methods
    // ========================================================================

    /**
     * Gets the schema for a specific model type.
     * <p>
     * If a lazy loader is registered for this model type, it will be
     * triggered before returning the schema.
     *
     * @param modelType the model type identifier (e.g., "esm", "psm")
     * @return an Optional containing the schema, or empty if not registered
     */
    public Optional<ModelSchema> get(String modelType) {
        String normalized = normalizeModelType(modelType);
        ensureLoaded(normalized);
        return Optional.ofNullable(schemas.get(normalized));
    }

    /**
     * Gets the schema for a specific model type WITHOUT triggering lazy loading.
     * <p>
     * This is useful for checking schema availability during operations that
     * should not cause expensive model loading (e.g., tracer setup during startup).
     *
     * @param modelType the model type identifier (e.g., "esm", "psm")
     * @return an Optional containing the schema, or empty if not registered or not yet loaded
     */
    public Optional<ModelSchema> getWithoutLoading(String modelType) {
        String normalized = normalizeModelType(modelType);
        return Optional.ofNullable(schemas.get(normalized));
    }

    /**
     * Gets the schema for a specific model type, throwing if not found.
     *
     * @param modelType the model type identifier
     * @return the schema
     * @throws NoSuchElementException if no schema is registered for the model type
     */
    public ModelSchema getOrThrow(String modelType) {
        return get(modelType).orElseThrow(() ->
                new NoSuchElementException(
                        "No ModelSchema registered for model type: " + modelType +
                        ". Available types: " + getRegisteredModelTypes()));
    }

    /**
     * Checks if a schema is registered for the given model type.
     *
     * @param modelType the model type identifier
     * @return true if a schema is registered, false otherwise
     */
    public boolean hasSchema(String modelType) {
        return schemas.containsKey(normalizeModelType(modelType));
    }

    /**
     * Returns the set of registered model types.
     *
     * @return an unmodifiable set of registered model type identifiers
     */
    public Set<String> getRegisteredModelTypes() {
        return Collections.unmodifiableSet(new TreeSet<>(schemas.keySet()));
    }

    /**
     * Returns all registered schemas.
     *
     * @return an unmodifiable collection of all schemas
     */
    public Collection<ModelSchema> getAll() {
        return Collections.unmodifiableCollection(schemas.values());
    }

    /**
     * Returns all currently available (bound) schemas.
     * <p>
     * This is useful for GraphQL schema building where we only want to include
     * models that are actually loaded.
     *
     * @return collection of available schemas
     */
    public Collection<ModelSchema> getAvailable() {
        return schemas.values().stream()
                .filter(ModelSchema::isAvailable)
                .collect(Collectors.toList());
    }

    // ========================================================================
    // Bind/Unbind Methods
    // ========================================================================

    /**
     * Binds a specific model's schema to the given ResourceSet.
     * <p>
     * Note: This method does NOT trigger lazy loading because bind is called
     * as part of the lazy loading process itself.
     *
     * @param modelType   the model type identifier
     * @param resourceSet the ResourceSet to bind to
     * @return true if the schema was found and bound, false otherwise
     */
    public boolean bind(String modelType, ResourceSet resourceSet) {
        ModelSchema schema = schemas.get(normalizeModelType(modelType));
        if (schema != null) {
            schema.bind(resourceSet);
            return true;
        }
        return false;
    }

    /**
     * Unbinds a specific model's schema.
     *
     * @param modelType the model type identifier
     * @return true if the schema was found and unbound, false otherwise
     */
    public boolean unbind(String modelType) {
        ModelSchema schema = schemas.get(normalizeModelType(modelType));
        if (schema != null) {
            schema.unbind();
            return true;
        }
        return false;
    }

    /**
     * Binds all registered schemas to the given ResourceSet.
     *
     * @param resourceSet the ResourceSet to bind to
     */
    public void bindAll(ResourceSet resourceSet) {
        schemas.values().forEach(schema -> schema.bind(resourceSet));
    }

    /**
     * Unbinds all registered schemas.
     */
    public void unbindAll() {
        schemas.values().forEach(ModelSchema::unbind);
    }

    // ========================================================================
    // FQN Resolution Methods
    // ========================================================================

    /**
     * Resolves an FQN within a specific model type.
     * <p>
     * If a lazy loader is registered for this model type, it will be
     * triggered before resolving.
     *
     * @param modelType the model type identifier
     * @param fqn       the fully qualified name to resolve
     * @return an Optional containing the resolved EObject, or empty if not found
     * @throws NoSuchElementException if no schema is registered for the model type
     */
    public Optional<EObject> resolve(String modelType, String fqn) {
        return getOrThrow(modelType).resolve(fqn);
    }

    /**
     * Resolves an FQN within a specific model type, casting to the expected type.
     *
     * @param modelType the model type identifier
     * @param fqn       the fully qualified name to resolve
     * @param type      the expected type
     * @param <T>       the type parameter
     * @return an Optional containing the resolved and cast EObject
     */
    public <T extends EObject> Optional<T> resolve(String modelType, String fqn, Class<T> type) {
        return getOrThrow(modelType).resolve(fqn, type);
    }

    /**
     * Resolves an FQN across all bound schemas.
     * <p>
     * Searches through all bound schemas and returns the first match.
     *
     * @param fqn the fully qualified name to resolve
     * @return an Optional containing the resolved EObject, or empty if not found
     */
    public Optional<EObject> resolveAcrossModels(String fqn) {
        return schemas.values().stream()
                .filter(ModelSchema::isBound)
                .map(schema -> schema.resolve(fqn))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /**
     * Gets the FQN for an EObject from a specific model type.
     *
     * @param modelType the model type identifier
     * @param eObject   the EObject to get the FQN for
     * @return an Optional containing the FQN, or empty if not found
     */
    public Optional<String> getFqn(String modelType, EObject eObject) {
        return getOrThrow(modelType).getFqn(eObject);
    }

    /**
     * Returns all FQNs from a specific model type.
     *
     * @param modelType the model type identifier
     * @return a Stream of all FQNs in the model
     */
    public Stream<String> getFqns(String modelType) {
        return getOrThrow(modelType).getFqnCollection();
    }

    /**
     * Returns all FQNs from all bound models, prefixed with model type.
     *
     * @return a Stream of all FQNs across all models (format: "modelType:fqn")
     */
    public Stream<String> getAllFqns() {
        return schemas.entrySet().stream()
                .filter(e -> e.getValue().isBound())
                .flatMap(e -> e.getValue().getFqnCollection()
                        .map(fqn -> e.getKey() + ":" + fqn));
    }

    /**
     * Searches for FQNs matching a pattern in a specific model.
     *
     * @param modelType the model type identifier
     * @param pattern   the regex pattern to match
     * @return a Stream of matching FQNs
     */
    public Stream<String> findByPattern(String modelType, String pattern) {
        return getOrThrow(modelType).findByPattern(pattern);
    }

    /**
     * Searches for FQNs matching a pattern across all bound models.
     *
     * @param pattern the regex pattern to match
     * @return a Stream of matching FQNs, prefixed with model type
     */
    public Stream<String> findByPatternAcrossModels(String pattern) {
        return schemas.entrySet().stream()
                .filter(e -> e.getValue().isBound())
                .flatMap(e -> e.getValue().findByPattern(pattern)
                        .map(fqn -> e.getKey() + ":" + fqn));
    }

    // ========================================================================
    // Validation Methods
    // ========================================================================

    /**
     * Validates a specific model.
     *
     * @param modelType the model type identifier
     * @param logger    the logger to use for validation messages
     * @return the validation result
     */
    public ModelSchema.ValidationResult validate(String modelType, Logger logger) {
        return get(modelType)
                .map(schema -> schema.validateSafely(logger))
                .orElse(ModelSchema.ValidationResult.failure(
                        modelType,
                        "No schema registered for model type: " + modelType,
                        null));
    }

    /**
     * Validates all bound models.
     *
     * @param logger the logger to use for validation messages
     * @return a map of model type to validation result
     */
    public Map<String, ModelSchema.ValidationResult> validateAll(Logger logger) {
        return schemas.entrySet().stream()
                .filter(e -> e.getValue().isBound())
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> e.getValue().validateSafely(logger)
                ));
    }

    /**
     * Validates all bound models and throws if any fail.
     *
     * @param logger the logger to use for validation messages
     * @throws RuntimeException if any validation fails, with all errors aggregated
     */
    public void validateAllOrThrow(Logger logger) {
        Map<String, ModelSchema.ValidationResult> results = validateAll(logger);

        List<ModelSchema.ValidationResult> failures = results.values().stream()
                .filter(r -> !r.isSuccess())
                .collect(Collectors.toList());

        if (!failures.isEmpty()) {
            StringBuilder message = new StringBuilder("Validation failed for models:");
            for (ModelSchema.ValidationResult failure : failures) {
                message.append("\n  [").append(failure.getModelType().toUpperCase()).append("] ")
                       .append(failure.getMessage());
            }
            throw new RuntimeException(message.toString());
        }
    }

    // ========================================================================
    // Utility Methods
    // ========================================================================

    /**
     * Returns the number of registered schemas.
     *
     * @return the count of registered schemas
     */
    public int size() {
        return schemas.size();
    }

    /**
     * Checks if the registry is empty.
     *
     * @return true if no schemas are registered, false otherwise
     */
    public boolean isEmpty() {
        return schemas.isEmpty();
    }

    /**
     * Clears all registered schemas.
     */
    public void clear() {
        unbindAll();
        schemas.clear();
        lazyLoaders.clear();
        loadedModels.clear();
        modelFilePaths.clear();
    }

    /**
     * Normalizes the model type to lowercase for consistent lookups.
     *
     * @param modelType the model type to normalize
     * @return the normalized model type
     */
    private String normalizeModelType(String modelType) {
        return modelType.toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return "ModelSchemaRegistry{" +
                "models=" + getRegisteredModelTypes() +
                ", available=" + getAvailable().stream()
                        .map(ModelSchema::getModelType)
                        .collect(Collectors.toList()) +
                '}';
    }
}
