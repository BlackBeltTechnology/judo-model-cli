package hu.blackbelt.judo.cli.graphql;

import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.api.CliValidationException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

/**
 * Unified registry for GenericModelSchema implementations.
 * <p>
 * The registry supports:
 * <ul>
 *   <li>Direct registration of GenericModelSchema implementations</li>
 *   <li>Parallel background loading of models</li>
 *   <li>Cross-model FQN resolution</li>
 *   <li>Model validation (single model or all models)</li>
 *   <li>GraphQL schema aggregation</li>
 * </ul>
 * <p>
 * Thread-safe: This registry can be safely accessed from multiple threads.
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * GenericModelSchemaRegistry registry = new GenericModelSchemaRegistry();
 *
 * // Direct registration (all model modules are compile-time dependencies)
 * registry.registerPlainSchema(EsmGenericModelSchema.getInstance());
 * registry.registerPlainSchema(PsmGenericModelSchema.getInstance());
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
 * Collection<GenericModelSchema> available = registry.getAvailable();
 * }</pre>
 */
public class ModelSchemaRegistry {

    /**
     * Map of model type identifiers to their schemas.
     */
    private final Map<String, GenericModelSchema> schemas =
        new ConcurrentHashMap<>();

    /**
     * Map of model type identifiers to loaders that load models in background.
     */
    private final Map<String, Runnable> modelLoaders =
        new ConcurrentHashMap<>();

    /**
     * Tracks which model loaders have already been executed.
     */
    private final Set<String> loadedModels = ConcurrentHashMap.newKeySet();

    /**
     * Tracks which models are currently being loaded (to prevent duplicate loading).
     */
    private final Map<String, Object> loadLocks =
        new ConcurrentHashMap<>();

    /**
     * Tracks source file paths for loaded models (for file watching).
     */
    private final Map<String, java.nio.file.Path> modelFilePaths =
        new ConcurrentHashMap<>();

    /**
     * Map of model types to their loading futures for parallel loading.
     */
    private final Map<String, CompletableFuture<Void>> loadingFutures =
        new ConcurrentHashMap<>();

    /**
     * Flag to track if parallel loading has been started.
     */
    private volatile boolean parallelLoadingStarted = false;

    /**
     * Logger for this class.
     */
    private static final org.slf4j.Logger LOG =
        org.slf4j.LoggerFactory.getLogger(ModelSchemaRegistry.class);

    /**
     * Default constructor creating an empty registry.
     */
    public ModelSchemaRegistry() {}

    // ========================================================================
    // Registration
    // ========================================================================

    /**
     * Registers a schema instance that implements the {@link GenericModelSchema} interface.
     * <p>
     * Model modules generate schema classes that directly implement the {@code GenericModelSchema}
     * interface from model-cli-api, enabling type-safe registration without reflection.
     *
     * @param schema the schema instance (e.g., EsmGenericModelSchema.getInstance())
     * @throws IllegalArgumentException if the schema is not a GenericModelSchema instance
     */
    public void registerPlainSchema(GenericModelSchema schema) {
        Objects.requireNonNull(schema, "schema must not be null");
        register(schema);
    }

    /**
     * Registers a GenericModelSchema.
     * <p>
     * If a schema is already registered for the model type, it will be replaced.
     *
     * @param schema the schema to register
     * @throws NullPointerException if schema is null
     */
    public void register(GenericModelSchema schema) {
        Objects.requireNonNull(schema, "schema must not be null");
        schemas.put(normalizeModelType(schema.getModelType()), schema);
    }

    /**
     * Unregisters the schema for a specific model type.
     *
     * @param modelType the model type identifier
     * @return the previously registered schema, or null if none was registered
     */
    public GenericModelSchema unregister(String modelType) {
        String normalized = normalizeModelType(modelType);
        modelLoaders.remove(normalized);
        loadedModels.remove(normalized);
        return schemas.remove(normalized);
    }

    // ========================================================================
    // Parallel Model Loading Support
    // ========================================================================

    /**
     * Registers a background loader for a model type.
     * <p>
     * The loader will be executed in a background thread when
     * {@link #startParallelLoading()} is called. Queries that need
     * the model will await its completion via {@link #awaitModel(String)}.
     *
     * @param modelType the model type identifier
     * @param loader    the loader to execute in background
     */
    public void setModelLoader(String modelType, Runnable loader) {
        Objects.requireNonNull(modelType, "modelType must not be null");
        Objects.requireNonNull(loader, "loader must not be null");
        modelLoaders.put(normalizeModelType(modelType), loader);
    }

    /**
     * @deprecated Use {@link #setModelLoader(String, Runnable)} instead.
     */
    @Deprecated
    public void setLazyLoader(String modelType, Runnable loader) {
        setModelLoader(modelType, loader);
    }

    /**
     * Checks if a model has been loaded, that is, its schema was bound to a model.
     *
     * @param modelType the model type identifier
     * @return true if the model has been loaded
     */
    public boolean isLoaded(String modelType) {
        return loadedModels.contains(normalizeModelType(modelType));
    }

    /**
     * Starts loading all registered models in parallel.
     * <p>
     * Call this once when the first query is executed. Models will load
     * in background threads. Use {@link #awaitModel(String)} to wait for
     * a specific model to finish loading.
     * <p>
     * This method is idempotent - subsequent calls have no effect.
     */
    public synchronized void startParallelLoading() {
        if (parallelLoadingStarted) {
            return; // Already started
        }
        parallelLoadingStarted = true;

        if (modelLoaders.isEmpty()) {
            return;
        }

        ExecutorService executor = Executors.newFixedThreadPool(
            Math.min(4, modelLoaders.size())
        );

        for (Map.Entry<String, Runnable> entry : modelLoaders.entrySet()) {
            String modelType = entry.getKey();
            Runnable loader = entry.getValue();

            if (!loadedModels.contains(modelType)) {
                CompletableFuture<Void> future = CompletableFuture.runAsync(
                    () -> {
                        try {
                            loader.run();
                        } catch (Exception e) {
                            LOG.warn(
                                "Failed to load model {}: {}",
                                modelType,
                                e.getMessage()
                            );
                        }
                    },
                    executor
                );
                loadingFutures.put(modelType, future);
            }
        }

        // Shutdown executor after all tasks complete
        CompletableFuture.allOf(
            loadingFutures.values().toArray(new CompletableFuture[0])
        ).thenRun(executor::shutdown);
    }

    /**
     * Waits for a specific model to finish loading.
     * <p>
     * Returns immediately if:
     * <ul>
     *   <li>Model is already loaded</li>
     *   <li>No loader registered for the model</li>
     *   <li>Parallel loading hasn't been started</li>
     * </ul>
     *
     * @param modelType the model type to wait for
     */
    public void awaitModel(String modelType) {
        String normalized = normalizeModelType(modelType);
        CompletableFuture<Void> future = loadingFutures.get(normalized);
        if (future != null) {
            try {
                future.join(); // Block until complete
            } catch (Exception e) {
                LOG.warn(
                    "Error waiting for model {}: {}",
                    modelType,
                    e.getMessage()
                );
            }
        }
    }

    /**
     * Returns the loading status of all registered models.
     * <p>
     * Status values:
     * <ul>
     *   <li>"loaded" - Model is fully loaded and available</li>
     *   <li>"loading" - Model is currently being loaded in background</li>
     *   <li>"pending" - Model has a loader but is not loaded: not needed yet, or the loader found no usable file</li>
     *   <li>"registered" - Model schema is registered (no loader)</li>
     * </ul>
     *
     * @return map of model type to loading status
     */
    public Map<String, String> getLoadingStatus() {
        Map<String, String> status = new LinkedHashMap<>();

        for (String modelType : getRegisteredModelTypes()) {
            String normalized = normalizeModelType(modelType);
            GenericModelSchema schema = schemas.get(normalized);

            // Check if schema is bound (actually usable) - catches ESM which loads at startup
            if (schema != null && schema.isBound()) {
                status.put(modelType, "loaded");
            } else if (loadedModels.contains(normalized)) {
                status.put(modelType, "loaded");
            } else if (loadingFutures.containsKey(normalized)) {
                CompletableFuture<Void> future = loadingFutures.get(normalized);
                if (future.isDone()) {
                    status.put(modelType, "pending"); // the loader bound nothing
                } else {
                    status.put(modelType, "loading");
                }
            } else if (modelLoaders.containsKey(normalized)) {
                status.put(modelType, "pending");
            } else {
                status.put(modelType, "registered");
            }
        }

        return status;
    }

    /**
     * Registers the source file path for a model.
     * Used for file watching to detect when derived models are regenerated.
     *
     * @param modelType the model type identifier
     * @param filePath  the path to the model file
     */
    public void registerFilePath(
        String modelType,
        java.nio.file.Path filePath
    ) {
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
     * Invalidates a model, causing it to be reloaded on next access.
     * Used when a derived model file is regenerated.
     *
     * @param modelType the model type identifier
     */
    public void invalidate(String modelType) {
        String normalized = normalizeModelType(modelType);
        loadedModels.remove(normalized);
        modelFilePaths.remove(normalized);
        GenericModelSchema schema = schemas.get(normalized);
        if (schema != null) {
            schema.unbind();
        }
    }

    /**
     * Invalidates all derived models (PSM, ASM, RDBMS, UI), causing them to be
     * reloaded on next access. ESM is not invalidated by this method.
     */
    public void invalidateAll() {
        for (String modelType : schemas.keySet()) {
            // Skip ESM - it's reloaded separately via loadEsmModel
            if ("esm".equals(modelType)) {
                continue;
            }
            invalidate(modelType);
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
     * This method returns the schema without triggering loading.
     * Loading is the responsibility of the schema itself when data is accessed.
     *
     * @param modelType the model type identifier (e.g., "esm", "psm")
     * @return an Optional containing the schema, or empty if not registered
     */
    public Optional<GenericModelSchema> get(String modelType) {
        String normalized = normalizeModelType(modelType);
        return Optional.ofNullable(schemas.get(normalized));
    }

    /**
     * Ensures a model is loaded, triggering lazy loading if needed.
     * <p>
     * Call this from data fetchers that need model data (list, count, get, etc.).
     * This method blocks until the model is loaded.
     *
     * @param modelType the model type identifier (e.g., "esm", "psm")
     */
    public void ensureLoaded(String modelType) {
        String normalized = normalizeModelType(modelType);
        triggerLazyLoad(normalized);
        awaitModel(normalized);
    }

    /**
     * Triggers lazy loading of a model if it has a loader and hasn't been loaded yet.
     * Thread-safe: only one thread will execute the loader.
     *
     * @param modelType the normalized model type identifier
     */
    private void triggerLazyLoad(String modelType) {
        // Skip if already loaded
        if (loadedModels.contains(modelType)) {
            return;
        }

        // Skip if no loader registered
        Runnable loader = modelLoaders.get(modelType);
        if (loader == null) {
            return;
        }

        // One lock per model: concurrent queries do not load it twice
        Object lock = loadLocks.computeIfAbsent(modelType, k ->
            new Object()
        );
        synchronized (lock) {
            // Double-check after acquiring lock
            if (loadedModels.contains(modelType)) {
                return;
            }

            LOG.debug("Loading {} model...", modelType);
            try {
                // bind() marks the model as loaded. A loader that found no usable file binds
                // nothing: the model stays unloaded, and the next access tries again.
                loader.run();
                LOG.debug("{} model loaded: {}", modelType, loadedModels.contains(modelType));
            } catch (Exception e) {
                LOG.warn(
                    "Failed to load {} model: {}",
                    modelType,
                    e.getMessage()
                );
            }
        }
    }

    /**
     * Gets the schema for a specific model type, throwing if not found.
     *
     * @param modelType the model type identifier
     * @return the schema
     * @throws NoSuchElementException if no schema is registered for the model type
     */
    public GenericModelSchema getOrThrow(String modelType) {
        return get(modelType).orElseThrow(() ->
            new NoSuchElementException(
                "No GenericModelSchema registered for model type: " +
                    modelType +
                    ". Available types: " +
                    getRegisteredModelTypes()
            )
        );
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
    public Collection<GenericModelSchema> getAll() {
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
    public Collection<GenericModelSchema> getAvailable() {
        return schemas
            .values()
            .stream()
            .filter(GenericModelSchema::isAvailable)
            .collect(Collectors.toList());
    }

    // ========================================================================
    // Bind/Unbind Methods
    // ========================================================================

    /**
     * Binds a specific model's schema to the given ResourceSet.
     * <p>
     * Note: This method does NOT wait for parallel loading because bind is called
     * as part of the loading process itself.
     *
     * @param modelType   the model type identifier
     * @param resourceSet the ResourceSet to bind to
     * @return true if the schema was found and bound, false otherwise
     */
    public boolean bind(String modelType, ResourceSet resourceSet) {
        String normalized = normalizeModelType(modelType);
        GenericModelSchema schema = schemas.get(normalized);
        if (schema != null) {
            schema.bind(resourceSet);
            loadedModels.add(normalized);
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
        GenericModelSchema schema = schemas.get(normalizeModelType(modelType));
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
        schemas.values().forEach(GenericModelSchema::unbind);
    }

    // ========================================================================
    // FQN Resolution Methods
    // ========================================================================

    /**
     * Resolves an FQN within a specific model type.
     * <p>
     * Waits for the model to finish loading if parallel loading is in progress.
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
    public <T extends EObject> Optional<T> resolve(
        String modelType,
        String fqn,
        Class<T> type
    ) {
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
        return schemas
            .values()
            .stream()
            .filter(GenericModelSchema::isBound)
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
        return schemas
            .entrySet()
            .stream()
            .filter(e -> e.getValue().isBound())
            .flatMap(e ->
                e
                    .getValue()
                    .getFqnCollection()
                    .map(fqn -> e.getKey() + ":" + fqn)
            );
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
        return schemas
            .entrySet()
            .stream()
            .filter(e -> e.getValue().isBound())
            .flatMap(e ->
                e
                    .getValue()
                    .findByPattern(pattern)
                    .map(fqn -> e.getKey() + ":" + fqn)
            );
    }

    // ========================================================================
    // Validation Methods
    // ========================================================================

    /**
     * Validates a specific model.
     *
     * @param modelType the model type identifier
     * @param logger    the logger to use for validation messages
     * @throws CliValidationException if validation fails
     * @throws NoSuchElementException if no schema is registered for the model type
     */
    public void validate(String modelType, Logger logger)
        throws CliValidationException {
        GenericModelSchema schema = get(modelType).orElseThrow(() ->
            new NoSuchElementException(
                "No schema registered for model type: " + modelType
            )
        );
        schema.validate(logger);
    }

    /**
     * Validates all bound models and collects any failures.
     *
     * @param logger the logger to use for validation messages
     * @return a map of model type to exception (empty if all valid)
     */
    public Map<String, CliValidationException> validateAll(Logger logger) {
        Map<String, CliValidationException> failures = new LinkedHashMap<>();

        for (Map.Entry<String, GenericModelSchema> entry : schemas.entrySet()) {
            if (entry.getValue().isBound()) {
                try {
                    entry.getValue().validate(logger);
                } catch (CliValidationException e) {
                    failures.put(entry.getKey(), e);
                }
            }
        }

        return failures;
    }

    /**
     * Validates all bound models and throws if any fail.
     *
     * @param logger the logger to use for validation messages
     * @throws CliValidationException if any validation fails, with all errors aggregated
     */
    public void validateAllOrThrow(Logger logger)
        throws CliValidationException {
        Map<String, CliValidationException> failures = validateAll(logger);

        if (!failures.isEmpty()) {
            List<String> allErrors = new ArrayList<>();
            for (Map.Entry<
                String,
                CliValidationException
            > entry : failures.entrySet()) {
                allErrors.add(
                    "[" +
                        entry.getKey().toUpperCase() +
                        "] " +
                        entry.getValue().getMessage()
                );
            }
            throw new CliValidationException("all", allErrors);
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
        modelLoaders.clear();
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
        return (
            "ModelSchemaRegistry{" +
            "models=" +
            getRegisteredModelTypes() +
            ", available=" +
            getAvailable()
                .stream()
                .map(GenericModelSchema::getModelType)
                .collect(Collectors.toList()) +
            '}'
        );
    }
}
