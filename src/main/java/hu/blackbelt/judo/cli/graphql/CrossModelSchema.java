package hu.blackbelt.judo.cli.graphql;

import static graphql.Scalars.*;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLInputObjectField.newInputObjectField;
import static graphql.schema.GraphQLObjectType.newObject;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import graphql.language.*;
import graphql.schema.*;
import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.util.DerivedAttributes;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.*;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GraphQL schema supporting cross-model querying with nested model selection.
 * <p>
 * This class builds a GraphQL schema that allows querying across multiple JUDO models
 * (ESM, PSM, ASM, RDBMS, UI) using a unified interface. The schema supports:
 * <ul>
 *   <li>Default ESM queries: {@code { entities { fqn name } }}</li>
 *   <li>Nested model selection: {@code { psm { entities { fqn } } }}</li>
 *   <li>Multiple models in one query: {@code { esm { entities { fqn } } psm { types { fqn } } }}</li>
 * </ul>
 * <p>
 * <b>Unified ModelSchema Design (Decision 26)</b>: This class uses the unified
 * {@link ModelSchemaRegistry} which combines FQN resolution, validation, and GraphQL
 * schema contribution in a single registry.
 * <p>
 * <b>Data Fetching Pattern</b>: Uses {@link GraphQLCodeRegistry} to wire data fetchers
 * to field coordinates, following the recommended graphql-java pattern instead of the
 * deprecated {@code dataFetcher()} method on field builders.
 *
 * <h2>Usage Example</h2>
 * <pre>{@code
 * ModelSchemaRegistry registry = new ModelSchemaRegistry();
 * registry.register(new EsmModelSchema());
 * registry.register(new PsmModelSchema());
 *
 * CrossModelSchema schema = new CrossModelSchema(registry);
 * String result = schema.execute("{ entities { fqn name } }");
 * }</pre>
 */
public class CrossModelSchema {

    private static final Logger LOG = LoggerFactory.getLogger(
        CrossModelSchema.class
    );

    // =========================================================================
    // Record Types for GraphQL Output
    // =========================================================================

    /**
     * Generic element representation for GraphQL output.
     * GraphQL-Java reads these fields directly via PropertyDataFetcher.
     *
     * @param fqn        fully qualified name
     * @param type       element type name (EClass name)
     * @param name       element name (if available)
     * @param attributes all attributes as a map
     */
    public record ElementRecord(
        String fqn,
        String type,
        String name,
        Map<String, Object> attributes
    ) {}

    private final ModelSchemaRegistry schemaRegistry;
    private final ObjectMapper objectMapper;
    private final Map<String, GraphQLSchema> schemaCache;

    private GraphQL graphQL;
    private GraphQLSchema schema;
    private boolean schemaBuilt = false;

    // Reusable scalar filter types for nested where syntax
    private GraphQLInputObjectType stringFilterType;
    private GraphQLInputObjectType booleanFilterType;
    private GraphQLInputObjectType intFilterType;

    // Cache for GraphQL enum types built from EMF EEnums
    private final Map<String, GraphQLEnumType> enumTypeCache =
        new ConcurrentHashMap<>();

    // Cache for GraphQL types built from EClasses (model-prefixed type names)
    private final Map<String, GraphQLObjectType> objectTypeCache =
        new ConcurrentHashMap<>();

    // Cache for GraphQL interface types built from abstract EClasses
    private final Map<String, GraphQLInterfaceType> interfaceTypeCache =
        new ConcurrentHashMap<>();

    // Cache for connection types (wrapping collections)
    private final Map<String, GraphQLObjectType> connectionTypeCache =
        new ConcurrentHashMap<>();

    // Cache for nested WhereInput types (for reference filtering)
    private final Map<String, GraphQLInputObjectType> whereInputTypeCache =
        new ConcurrentHashMap<>();

    /**
     * Optional tracer for cross-model transformation tracing.
     * When set, adds a "trace" field to the Query type.
     */
    private ModelTransformationTracer tracer;

    /**
     * Creates a new CrossModelSchema with the given schema registry.
     *
     * @param schemaRegistry the registry containing ModelSchemas for each model type
     */
    public CrossModelSchema(ModelSchemaRegistry schemaRegistry) {
        this.schemaRegistry = Objects.requireNonNull(
            schemaRegistry,
            "schemaRegistry must not be null"
        );
        this.objectMapper = new ObjectMapper();
        this.schemaCache = new ConcurrentHashMap<>();
    }

    /**
     * Creates a new CrossModelSchema with a custom ObjectMapper.
     *
     * @param schemaRegistry the registry containing ModelSchemas for each model type
     * @param objectMapper   the ObjectMapper for JSON serialization
     */
    public CrossModelSchema(
        ModelSchemaRegistry schemaRegistry,
        ObjectMapper objectMapper
    ) {
        this.schemaRegistry = Objects.requireNonNull(
            schemaRegistry,
            "schemaRegistry must not be null"
        );
        this.objectMapper = Objects.requireNonNull(
            objectMapper,
            "objectMapper must not be null"
        );
        this.schemaCache = new ConcurrentHashMap<>();
    }

    /**
     * Builds or retrieves the GraphQL schema.
     * <p>
     * The schema is built lazily on first access and cached for subsequent calls.
     * Call {@link #invalidateSchema()} to force a rebuild.
     *
     * @return the GraphQL schema
     */
    public synchronized GraphQLSchema getSchema() {
        if (!schemaBuilt) {
            buildSchema();
        }
        return schema;
    }

    /**
     * Gets the GraphQL instance for executing queries.
     *
     * @return the GraphQL instance
     */
    public synchronized GraphQL getGraphQL() {
        if (!schemaBuilt) {
            buildSchema();
        }
        return graphQL;
    }

    /**
     * Invalidates the cached schema, forcing a rebuild on next access.
     */
    public synchronized void invalidateSchema() {
        schemaBuilt = false;
        schema = null;
        graphQL = null;
        schemaCache.clear();
        enumTypeCache.clear();
        objectTypeCache.clear();
        interfaceTypeCache.clear();
        connectionTypeCache.clear();
        whereInputTypeCache.clear();
    }

    /**
     * Sets the transformation tracer for cross-model tracing queries.
     * <p>
     * When set, adds a "trace" field to the Query type with:
     * <ul>
     *   <li>{@code toEsm(fqn, modelType)} - trace element back to ESM source</li>
     *   <li>{@code descendants(esmFqn, modelType?)} - find descendants of ESM element</li>
     * </ul>
     * <p>
     * Call this before the schema is built, or call {@link #invalidateSchema()} after
     * to force a rebuild with the tracer included.
     *
     * @param tracer the transformation tracer, or null to disable tracing
     */
    public void setTracer(ModelTransformationTracer tracer) {
        this.tracer = tracer;
        if (schemaBuilt) {
            invalidateSchema();
        }
    }

    /**
     * Gets the current transformation tracer.
     *
     * @return the tracer, or null if not set
     */
    public ModelTransformationTracer getTracer() {
        return tracer;
    }

    /**
     * Executes a GraphQL query and returns the result as a JSON string.
     *
     * @param query the GraphQL query string
     * @return JSON string containing the query results
     */
    public String execute(String query) {
        return execute(query, null, null);
    }

    /**
     * Executes a GraphQL query with variables and returns the result as a JSON string.
     *
     * @param query     the GraphQL query string
     * @param variables the query variables (may be null)
     * @return JSON string containing the query results
     */
    public String execute(String query, Map<String, Object> variables) {
        return execute(query, variables, null);
    }

    /**
     * Executes a GraphQL query with variables and operation name.
     *
     * @param query         the GraphQL query string
     * @param variables     the query variables (may be null)
     * @param operationName the operation name (may be null)
     * @return JSON string containing the query results
     */
    public String execute(
        String query,
        Map<String, Object> variables,
        String operationName
    ) {
        try {
            ExecutionInput.Builder inputBuilder =
                ExecutionInput.newExecutionInput().query(query);

            if (variables != null && !variables.isEmpty()) {
                inputBuilder.variables(variables);
            }

            if (operationName != null && !operationName.isEmpty()) {
                inputBuilder.operationName(operationName);
            }

            ExecutionInput executionInput = inputBuilder.build();
            ExecutionResult result;
            hu.blackbelt.judo.cli.mutation.MutationResult mutationResult = null;
            EsmTransaction tx = transactionSupplier.get();
            if (tx != null && isMutationDocument(query, operationName)) {
                // One GraphQL mutation document = one EsmEditingSession step (DECISIONS [51]):
                // any failed mutation rolls the whole document back.
                boolean dryRun = Boolean.TRUE.equals(DRY_RUN.get());
                EsmTransaction.Outcome<ExecutionResult> outcome = tx.run(
                    mutationComment(query),
                    dryRun,
                    () -> {
                        ExecutionResult r = getGraphQL().execute(executionInput);
                        if (!r.getErrors().isEmpty() || hasFailedMutation(r.getData())) {
                            throw new EsmTransaction.Rejected("mutation rejected", r);
                        }
                        return r;
                    }
                );
                if (outcome.failed()) {
                    if (outcome.failure() instanceof EsmTransaction.Rejected rejected) {
                        result = markRolledBack((ExecutionResult) rejected.getPayload());
                    } else {
                        // unexpected failure (not a rejection): keep the stack trace for the daemon log
                        LOG.warn("Mutation failed unexpectedly: {}", rootMessage(outcome.failure()), outcome.failure());
                        return createErrorResponse(rootMessage(outcome.failure()));
                    }
                } else {
                    result = outcome.value();
                    mutationResult = outcome.result();
                    if (!dryRun && !mutationResult.isEmpty()) {
                        afterMutation.run();
                    }
                }
            } else {
                result = getGraphQL().execute(executionInput);
            }

            ObjectNode responseNode = objectMapper.createObjectNode();
            if (mutationResult != null) {
                responseNode.set("changes", objectMapper.valueToTree(mutationResult.toMap()));
                List<String> findings = EsmMutations.VALIDATION.get();
                if (!findings.isEmpty()) {
                    responseNode.set("validation", objectMapper.valueToTree(new ArrayList<>(findings)));
                }
            }
            EsmMutations.VALIDATION.remove();

            // Add data
            Object data = result.getData();
            if (data != null) {
                responseNode.set("data", objectMapper.valueToTree(data));
            } else {
                responseNode.putNull("data");
            }

            // Add errors if any
            if (result.getErrors() != null && !result.getErrors().isEmpty()) {
                ArrayNode errorsNode = objectMapper.createArrayNode();
                for (var error : result.getErrors()) {
                    ObjectNode errorNode = objectMapper.createObjectNode();
                    errorNode.put("message", error.getMessage());
                    if (
                        error.getLocations() != null &&
                        !error.getLocations().isEmpty()
                    ) {
                        ArrayNode locationsNode =
                            objectMapper.createArrayNode();
                        for (var location : error.getLocations()) {
                            ObjectNode locNode =
                                objectMapper.createObjectNode();
                            locNode.put("line", location.getLine());
                            locNode.put("column", location.getColumn());
                            locationsNode.add(locNode);
                        }
                        errorNode.set("locations", locationsNode);
                    }
                    errorsNode.add(errorNode);
                }
                responseNode.set("errors", errorsNode);
            }

            return objectMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(responseNode);
        } catch (Exception e) {
            LOG.error("Failed to execute GraphQL query", e);
            return createErrorResponse(e.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // Mutation transaction support (DECISIONS [51])
    // ---------------------------------------------------------------------

    /** Set by flat commands for the duration of one execute call. */
    public static final ThreadLocal<Boolean> DRY_RUN = new ThreadLocal<>();

    /** Intent comment of the current flat command (the CLI line); null for raw GraphQL. */
    public static final ThreadLocal<String> COMMENT = new ThreadLocal<>();

    private java.util.function.Supplier<EsmTransaction> transactionSupplier = () -> null;
    private Runnable afterMutation = () -> {};

    /** Wires the ESM editing session and the after-step hook (dirty mark, FQN cache). */
    public void setTransactionSupport(
        java.util.function.Supplier<EsmTransaction> supplier,
        Runnable afterMutation
    ) {
        this.transactionSupplier = supplier != null ? supplier : () -> null;
        this.afterMutation = afterMutation != null ? afterMutation : () -> {};
    }

    private static boolean isMutationDocument(String query, String operationName) {
        try {
            Document doc = new graphql.parser.Parser().parseDocument(query);
            return doc.getDefinitionsOfType(OperationDefinition.class).stream()
                .filter(op -> operationName == null || operationName.isEmpty()
                    || operationName.equals(op.getName()))
                .anyMatch(op -> op.getOperation() == OperationDefinition.Operation.MUTATION);
        } catch (Exception e) {
            return false; // syntax errors are reported by the normal execution path
        }
    }

    /** A mutation payload with {@code success: false} rejects the document. */
    @SuppressWarnings("unchecked")
    private static boolean hasFailedMutation(Object data) {
        if (!(data instanceof Map<?, ?> map)) return false;
        for (Object value : map.values()) {
            if (value instanceof Map<?, ?> payload && Boolean.FALSE.equals(payload.get("success"))) {
                return true;
            }
        }
        return false;
    }

    /** Rewrites successful payloads of a rolled-back document so nothing claims success. */
    @SuppressWarnings("unchecked")
    private static ExecutionResult markRolledBack(ExecutionResult r) {
        Object data = r.getData();
        if (!(data instanceof Map<?, ?> map)) return r;
        Map<String, Object> rewritten = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            Object value = e.getValue();
            if (value instanceof Map<?, ?> payload && Boolean.TRUE.equals(payload.get("success"))) {
                Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) payload);
                copy.put("success", false);
                copy.put("message", "Rolled back: another mutation in the same document failed");
                value = copy;
            }
            rewritten.put(String.valueOf(e.getKey()), value);
        }
        return graphql.ExecutionResultImpl.newExecutionResult()
            .data(rewritten).errors(r.getErrors()).build();
    }

    private static String mutationComment(String query) {
        String given = COMMENT.get();
        if (given != null && !given.isBlank()) return given;
        String flat = query.replaceAll("\\s+", " ").trim();
        return "graphql: " + (flat.length() > 200 ? flat.substring(0, 200) + "…" : flat);
    }

    private static String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) c = c.getCause();
        return c.getMessage() != null ? c.getMessage() : c.toString();
    }

    /**
     * Executes a GraphQL query and returns the raw ExecutionResult.
     *
     * @param query the GraphQL query string
     * @return the ExecutionResult
     */
    public ExecutionResult executeRaw(String query) {
        return getGraphQL().execute(query);
    }

    /**
     * Builds the GraphQL schema based on registered schemas.
     * <p>
     * Uses {@link GraphQLCodeRegistry} to wire data fetchers to field coordinates,
     * following the recommended graphql-java pattern.
     * <p>
     * Note: Schema building uses only metamodel EPackages (compile-time knowledge),
     * not actual model data. Models are loaded lazily when queries execute.
     */
    private void buildSchema() {
        // Note: Models are loaded lazily when data fetchers execute, not at schema build time.
        // The schema structure comes from metamodel EPackages (getConcreteEClasses()),
        // which are registered at compile time and don't require model data.

        LOG.debug(
            "Building GraphQL schema for models: {}",
            schemaRegistry.getRegisteredModelTypes()
        );

        // Build reusable filter types first (used by all model where clauses)
        buildScalarFilterTypes();

        GraphQLCodeRegistry.Builder codeRegistryBuilder =
            GraphQLCodeRegistry.newCodeRegistry();
        GraphQLObjectType.Builder queryTypeBuilder = newObject().name("Query");

        // Build model-specific query types for each registered model
        for (String modelType : schemaRegistry.getRegisteredModelTypes()) {
            // Build the model query type structure
            GraphQLObjectType modelQueryType = buildModelQueryType(
                modelType,
                codeRegistryBuilder
            );

            // Add nested model query field (e.g., psm { ... }, rdbms { ... })
            queryTypeBuilder.field(
                newFieldDefinition()
                    .name(modelType)
                    .type(modelQueryType)
                    .build()
            );

            // Register data fetcher for the model field
            codeRegistryBuilder.dataFetcher(
                coordinates("Query", modelType),
                (DataFetcher<ModelContext>) env -> {
                    // Ensure model is loaded before accessing data
                    schemaRegistry.ensureLoaded(modelType);

                    Optional<GenericModelSchema> schemaOpt = schemaRegistry.get(
                        modelType
                    );
                    if (schemaOpt.isEmpty()) {
                        LOG.warn(
                            "Model {} is not registered, skipping",
                            modelType
                        );
                        return null;
                    }
                    GenericModelSchema modelSchema = schemaOpt.get();
                    if (!modelSchema.isBound()) {
                        LOG.warn("Model {} is not bound, skipping", modelType);
                        return null;
                    }
                    return new ModelContext(modelType, modelSchema);
                }
            );
        }

        // Legacy ESM shortcuts removed - use esm { entitytypes { ... } } instead

        // Add simple _models introspection query - returns list of {name, loaded}
        queryTypeBuilder.field(
            newFieldDefinition()
                .name("_models")
                .description("List of available models with load status")
                .type(GraphQLList.list(buildModelType()))
                .build()
        );

        codeRegistryBuilder.dataFetcher(
            coordinates("Query", "_models"),
            (DataFetcher<List<Map<String, Object>>>) env -> {
                return schemaRegistry
                    .getRegisteredModelTypes()
                    .stream()
                    .map(name -> {
                        Map<String, Object> model = new HashMap<>();
                        model.put("name", name);
                        model.put("loaded", schemaRegistry.isLoaded(name));
                        return model;
                    })
                    .collect(Collectors.toList());
            }
        );

        // Add trace query type if tracer is configured (traces load lazily on first query)
        // Also build TraceElement type for element fields in trace results
        GraphQLObjectType traceElementType = null;
        if (tracer != null) {
            // Build TraceElement type first (data fetchers need it registered)
            traceElementType = tracer.buildTraceElementType(codeRegistryBuilder);

            GraphQLObjectType traceQueryType = tracer.buildTraceQueryType(
                codeRegistryBuilder
            );
            queryTypeBuilder.field(
                newFieldDefinition()
                    .name("trace")
                    .description("Cross-model transformation tracing")
                    .type(traceQueryType)
                    .build()
            );

            // Return non-null context for trace queries
            codeRegistryBuilder.dataFetcher(
                coordinates("Query", "trace"),
                (DataFetcher<Object>) env -> new Object()
            ); // Dummy context, actual data fetchers are in TraceQuery
        }

        GraphQLObjectType queryType = queryTypeBuilder.build();

        // Create JSON scalar type for arbitrary JSON data
        GraphQLScalarType jsonScalar = GraphQLScalarType.newScalar()
            .name("JSON")
            .description("Arbitrary JSON value")
            .coercing(
                new Coercing<Object, Object>() {
                    @Override
                    public Object serialize(Object dataFetcherResult) {
                        return dataFetcherResult;
                    }

                    @Override
                    public Object parseValue(Object input) {
                        return input;
                    }

                    @Override
                    public Object parseLiteral(Object input) {
                        return convertAstToJava(input);
                    }

                    private Object convertAstToJava(Object input) {
                        if (input instanceof ObjectValue) {
                            Map<String, Object> map = new LinkedHashMap<>();
                            for (ObjectField field : (
                                (ObjectValue) input
                            ).getObjectFields()) {
                                map.put(
                                    field.getName(),
                                    convertAstToJava(field.getValue())
                                );
                            }
                            return map;
                        } else if (input instanceof ArrayValue) {
                            List<Object> list = new ArrayList<>();
                            for (Value<?> value : (
                                (ArrayValue) input
                            ).getValues()) {
                                list.add(convertAstToJava(value));
                            }
                            return list;
                        } else if (input instanceof StringValue) {
                            return ((StringValue) input).getValue();
                        } else if (input instanceof IntValue) {
                            return ((IntValue) input).getValue().intValue();
                        } else if (input instanceof FloatValue) {
                            return (
                                (FloatValue) input
                            ).getValue().doubleValue();
                        } else if (input instanceof BooleanValue) {
                            return ((BooleanValue) input).isValue();
                        } else if (input instanceof NullValue) {
                            return null;
                        } else if (input instanceof EnumValue) {
                            return ((EnumValue) input).getName();
                        }
                        return input;
                    }
                }
            )
            .build();

        // Build mutation type if ESM is available
        GraphQLObjectType mutationType = null;
        Optional<GenericModelSchema> esmForMutation = schemaRegistry.get("esm");
        if (esmForMutation.isPresent()) {
            EsmMutations esmMutations = new EsmMutations(esmForMutation.get());
            mutationType = esmMutations.buildMutationType(codeRegistryBuilder);
        }

        GraphQLCodeRegistry codeRegistry = codeRegistryBuilder.build();

        GraphQLSchema.Builder schemaBuilder = GraphQLSchema.newSchema()
            .query(queryType)
            .codeRegistry(codeRegistry)
            .additionalType(jsonScalar);

        // Add TraceElement type if tracer is configured
        if (traceElementType != null) {
            schemaBuilder.additionalType(traceElementType);
        }

        // Add all cached interface, object, and connection types to schema
        for (GraphQLInterfaceType interfaceType : interfaceTypeCache.values()) {
            schemaBuilder.additionalType(interfaceType);
        }
        for (GraphQLObjectType objectType : objectTypeCache.values()) {
            schemaBuilder.additionalType(objectType);
        }
        for (GraphQLObjectType connectionType : connectionTypeCache.values()) {
            schemaBuilder.additionalType(connectionType);
        }
        for (GraphQLInputObjectType whereInputType : whereInputTypeCache.values()) {
            schemaBuilder.additionalType(whereInputType);
        }

        if (mutationType != null) {
            schemaBuilder.mutation(mutationType);
        }

        schema = schemaBuilder.build();

        graphQL = GraphQL.newGraphQL(schema).build();
        schemaBuilt = true;

        LOG.debug(
            "GraphQL schema built with {} model types",
            schemaRegistry.getRegisteredModelTypes().size()
        );
    }

    /**
     * Builds a GraphQL query type for a specific model.
     * <p>
     * Generates type-specific GraphQL types from EClass metadata and provides:
     * - Type-specific queries (e.g., entityTypes, dataMembers)
     * - Where clause filtering with field operators
     * - Limit and offset pagination
     * - TotalCount field
     * - Hierarchical navigation via EReferences (both containment and non-containment)
     * <p>
     * The schema building uses a two-pass approach:
     * <ol>
     *   <li>First pass: Collect all EClasses and build interfaces for abstract ones</li>
     *   <li>Second pass: Build concrete types with fields using type references</li>
     * </ol>
     * <p>
     * Registers data fetchers via the {@link GraphQLCodeRegistry.Builder}.
     *
     * @param modelType           the model type name
     * @param codeRegistryBuilder the code registry builder to register data fetchers
     * @return the built GraphQL object type
     */
    private GraphQLObjectType buildModelQueryType(
        String modelType,
        GraphQLCodeRegistry.Builder codeRegistryBuilder
    ) {
        String typeName = modelType.toUpperCase() + "Query";

        GraphQLObjectType.Builder builder = newObject()
            .name(typeName)
            .description(
                "Query type for " + modelType.toUpperCase() + " model"
            );

        // Get schema - get() doesn't trigger loading, schema structure is known at registration time
        Optional<GenericModelSchema> schemaOpt = schemaRegistry.get(modelType);
        if (schemaOpt.isEmpty()) {
            // Return empty query type - model not registered
            return newObject()
                .name(typeName)
                .description(
                    "Query type for " +
                        modelType.toUpperCase() +
                        " model (not available)"
                )
                .build();
        }
        GenericModelSchema modelSchema = schemaOpt.get();

        // Add generic element type for backward compatibility
        GraphQLObjectType genericElementType = buildGenericElementType(
            modelType
        );

        // =====================================================================
        // Phase 1: Collect all EClasses from all EPackages
        // =====================================================================
        Set<EClass> allEClasses = new HashSet<>();
        modelSchema.getEPackages().forEach(pkg ->
            collectAllEClasses(pkg, allEClasses)
        );

        LOG.debug(
            "Building type-specific fields for {}: {} total EClasses found ({} abstract)",
            modelType,
            allEClasses.size(),
            allEClasses.stream().filter(EClass::isAbstract).count()
        );

        // =====================================================================
        // Phase 2: Build GraphQL interfaces for abstract EClasses
        // These use type references so they can be built before concrete types
        // =====================================================================
        for (EClass eClass : allEClasses) {
            if (eClass.isAbstract() || eClass.isInterface()) {
                buildInterfaceForEClass(modelType, eClass, codeRegistryBuilder);
            }
        }

        // =====================================================================
        // Phase 3: Build GraphQL object types for concrete EClasses
        // Uses type references for EReferences to handle circular dependencies
        // =====================================================================
        for (EClass eClass : allEClasses) {
            if (!eClass.isAbstract() && !eClass.isInterface()) {
                buildObjectTypeForEClass(modelType, eClass, modelSchema, codeRegistryBuilder);
            }
        }

        // =====================================================================
        // Phase 3b: Pre-build WhereInput types for all EClasses
        // This ensures nested filter types exist before they're referenced
        // =====================================================================
        for (EClass eClass : allEClasses) {
            getOrBuildWhereInputType(modelType, eClass);
        }

        // =====================================================================
        // Phase 4: Add query fields for concrete types
        // =====================================================================
        for (EClass eClass : (Iterable<EClass>) modelSchema.getConcreteEClasses()::iterator) {
            String eClassTypeName = eClass.getName().toLowerCase();
            String specificTypeName = buildGraphQLTypeName(modelType, eClass);

            // Get or build the connection type for this EClass
            String connectionTypeName = specificTypeName + "Connection";
            GraphQLObjectType connectionType = getOrBuildConnectionType(
                modelType, eClass, connectionTypeName
            );

            // Add query field for this type (e.g., "entitytypes", "datamembers")
            String pluralFieldName = pluralize(eClassTypeName);
            builder.field(
                newFieldDefinition()
                    .name(pluralFieldName)
                    .description("Query " + eClass.getName() + " elements")
                    .type(connectionType)
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("where")
                            .type(getOrBuildWhereInputType(modelType, eClass))
                            .description("Filter conditions")
                            .build()
                    )
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("limit")
                            .type(GraphQLInt)
                            .description("Maximum number of items to return")
                            .build()
                    )
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("offset")
                            .type(GraphQLInt)
                            .defaultValueProgrammatic(0)
                            .description("Number of items to skip")
                            .build()
                    )
                    .build()
            );

            // Capture eClass for lambda
            final EClass capturedEClass = eClass;

            // Register data fetcher for this type - returns EObjectContext for nested resolution
            codeRegistryBuilder.dataFetcher(
                coordinates(typeName, pluralFieldName),
                (DataFetcher<Map<String, Object>>) env -> {
                    Map<String, Object> where = env.getArgument("where");
                    Integer limit = env.getArgument("limit");
                    Integer offset = env.getArgumentOrDefault("offset", 0);

                    // Check if model is available
                    if (modelSchema.getResource() == null) {
                        LOG.warn("Model not available for {}", modelType);
                        Map<String, Object> emptyConnection = new HashMap<>();
                        emptyConnection.put("items", Collections.emptyList());
                        emptyConnection.put("totalCount", 0);
                        return emptyConnection;
                    }

                    // Stream elements as EObjectContext for nested navigation
                    Stream<EObjectContext> stream = modelSchema
                        .streamInstances(capturedEClass)
                        .map(obj -> new EObjectContext(obj, modelSchema, modelType));

                    // Apply where filters
                    if (where != null && !where.isEmpty()) {
                        stream = applyWhereFiltersToEObjects(stream, where, modelSchema);
                    }

                    // Collect to list for counting and slicing
                    List<EObjectContext> allItems = stream.collect(Collectors.toList());
                    int totalCount = allItems.size();

                    // Apply offset and limit
                    Stream<EObjectContext> resultStream = allItems.stream().skip(offset);
                    if (limit != null && limit > 0) {
                        resultStream = resultStream.limit(limit);
                    }

                    Map<String, Object> connection = new HashMap<>();
                    connection.put("items", resultStream.collect(Collectors.toList()));
                    connection.put("totalCount", totalCount);
                    return connection;
                }
            );
        }

        // Add resolve field - resolve a single element by FQN
        builder.field(
            newFieldDefinition()
                .name("resolve")
                .description("Resolve an element by its FQN")
                .type(genericElementType)
                .argument(
                    GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("The fully qualified name to resolve")
                        .build()
                )
                .build()
        );

        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, "resolve"),
            (DataFetcher<ElementRecord>) env -> {
                String fqn = env.getArgument("fqn");
                GenericModelSchema schema = schemaRegistry.getOrThrow(
                    modelType
                );
                return schema
                    .resolve(fqn)
                    .map(obj -> createElementRecord(obj, schema))
                    .orElse(null);
            }
        );

        // The generic <Model>Element type exposes _type (GraphQL field) which
        // backs onto ElementRecord.type() (Java accessor). PropertyDataFetcher
        // looks up by GraphQL field name, so we register an explicit fetcher
        // for the underscore-prefixed field to bridge the naming mismatch.
        String elementTypeName = modelType.toUpperCase() + "Element";
        codeRegistryBuilder.dataFetcher(
            coordinates(elementTypeName, "_type"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof ElementRecord rec) {
                    return rec.type();
                }
                return null;
            }
        );

        // Add count field
        builder.field(
            newFieldDefinition()
                .name("count")
                .description("Count elements in the model")
                .type(GraphQLInt)
                .argument(
                    GraphQLArgument.newArgument()
                        .name("type")
                        .type(GraphQLString)
                        .description("Count only elements of this type, subtypes included (as totalCount of its list)")
                        .build()
                )
                .build()
        );

        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, "count"),
            (DataFetcher<Integer>) env -> {
                GenericModelSchema schema = schemaRegistry.getOrThrow(
                    modelType
                );
                String typeNameFilter = env.getArgument("type");
                List<EClass> types = allEClasses.stream()
                    .filter(type -> type.getName().equals(typeNameFilter))
                    .toList();
                if (typeNameFilter != null && types.isEmpty()) {
                    throw new IllegalArgumentException(
                        "Unknown type '" + typeNameFilter + "' in the " + modelType + " model"
                    );
                }
                return (int) schema
                    .streamInstances(EcorePackage.Literals.EOBJECT)
                    .filter(
                        obj ->
                            typeNameFilter == null ||
                            types.stream().anyMatch(type -> type.isInstance(obj))
                    )
                    .count();
            }
        );

        return builder.build();
    }

    /**
     * Builds the simple Model type for _models introspection query.
     * Returns just name and loaded status.
     */
    private GraphQLObjectType buildModelType() {
        return newObject()
            .name("Model")
            .description("Model status information")
            .field(
                newFieldDefinition()
                    .name("name")
                    .description("Model type name (esm, psm, asm, rdbms, ui)")
                    .type(GraphQLNonNull.nonNull(GraphQLString))
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("loaded")
                    .description(
                        "Whether the model is currently loaded in memory"
                    )
                    .type(GraphQLNonNull.nonNull(GraphQLBoolean))
                    .build()
            )
            .build();
    }

    /**
     * Builds a generic element type for GraphQL output.
     */
    @Deprecated
    private GraphQLObjectType buildGenericElementType(String modelType) {
        return newObject()
            .name(modelType.toUpperCase() + "Element")
            .description("Generic element from " + modelType + " model")
            .field(
                newFieldDefinition()
                    .name("fqn")
                    .type(GraphQLString)
                    .description("Fully qualified name")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("_type")
                    .type(GraphQLString)
                    .description("Element type name (EClass)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("name")
                    .type(GraphQLString)
                    .description("Element name (if available)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("attributes")
                    .type(GraphQLTypeReference.typeRef("JSON"))
                    .description("All attributes as JSON")
                    .build()
            )
            .build();
    }

    /**
     * Creates an ElementRecord from an EObject for GraphQL output.
     * GraphQL-Java reads record fields directly via PropertyDataFetcher.
     */
    private ElementRecord createElementRecord(
        EObject obj,
        GenericModelSchema schema
    ) {
        String fqn = schema.getFqn(obj).orElse(null);
        String type = obj.eClass().getName();
        // Use DerivedAttributes for the `name` field so EClasses with a
        // genmodel-generated getter (e.g. DataColumn.getName()) return the
        // effective derived value rather than the typically-blank stored
        // EAttribute.
        EStructuralFeature nameFeature = obj.eClass().getEStructuralFeature("name");
        String name = null;
        if (nameFeature instanceof EAttribute nameAttr) {
            Object effective = DerivedAttributes.readEffective(obj, nameAttr);
            if (effective != null) {
                name = effective.toString();
            }
        }

        // Build attributes map. Each attribute also goes through
        // DerivedAttributes so the legacy ElementRecord output is
        // consistent with the per-EClass connection types.
        Map<String, Object> attributes = new LinkedHashMap<>();
        for (EAttribute attr : obj.eClass().getEAllAttributes()) {
            if (!attr.isDerived() && !attr.isTransient()) {
                Object value = DerivedAttributes.readEffective(obj, attr);
                if (value != null) {
                    if (value instanceof Enum<?>) {
                        attributes.put(
                            attr.getName(),
                            ((Enum<?>) value).name()
                        );
                    } else {
                        attributes.put(attr.getName(), value);
                    }
                }
            }
        }

        return new ElementRecord(fqn, type, name, attributes);
    }

    /**
     * Gets an attribute value from an EObject by name.
     */
    private Object getAttributeValue(EObject obj, String attributeName) {
        EStructuralFeature feature = obj
            .eClass()
            .getEStructuralFeature(attributeName);
        if (feature != null && feature instanceof EAttribute) {
            return obj.eGet(feature);
        }
        return null;
    }

    /**
     * Creates an error response JSON string.
     */
    private String createErrorResponse(String message) {
        try {
            ObjectNode response = objectMapper.createObjectNode();
            response.putNull("data");
            ArrayNode errors = objectMapper.createArrayNode();
            ObjectNode error = objectMapper.createObjectNode();
            error.put("message", message);
            errors.add(error);
            response.set("errors", errors);
            return objectMapper
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(response);
        } catch (Exception e) {
            return (
                "{\"data\":null,\"errors\":[{\"message\":\"" +
                message.replace("\"", "\\\"") +
                "\"}]}"
            );
        }
    }

    /**
     * Context object passed to nested model queries.
     *
     * @param modelType the model type name
     * @param schema    the model schema instance
     */
    public record ModelContext(String modelType, GenericModelSchema schema) {}

    /**
     * Context wrapper for an EObject that includes the schema for FQN resolution.
     * This is used by data fetchers to resolve nested references.
     *
     * @param eObject   the EMF object
     * @param schema    the model schema for FQN resolution
     * @param modelType the model type name
     */
    public record EObjectContext(
        EObject eObject,
        GenericModelSchema schema,
        String modelType
    ) {
        /**
         * Gets the FQN of the wrapped EObject.
         */
        public String getFqn() {
            return schema.getFqn(eObject).orElse(null);
        }

        /**
         * Gets the EClass type name.
         */
        public String getType() {
            return eObject.eClass().getName();
        }

        /**
         * Gets the XMI ID of the wrapped EObject.
         * This is the unique identifier from the model file.
         */
        public String getXmiId() {
            if (eObject.eResource() != null) {
                // Try resource's intrinsic ID first
                String id = eObject.eResource().getURIFragment(eObject);
                if (id != null && !id.startsWith("/")) {
                    return id;
                }
                // Fall back to EcoreUtil
                return EcoreUtil.getID(eObject);
            }
            return null;
        }
    }

    /**
     * Connection wrapper for multi-valued references.
     *
     * @param items      the list of EObject contexts
     * @param totalCount the total count of items
     */
    public record ConnectionResult(
        List<EObjectContext> items,
        int totalCount
    ) {}

    // =========================================================================
    // Type Building Helper Methods (for nested structural features)
    // =========================================================================

    /**
     * Collects all EClasses from an EPackage and its sub-packages recursively.
     */
    private void collectAllEClasses(EPackage pkg, Set<EClass> result) {
        for (EClassifier classifier : pkg.getEClassifiers()) {
            if (classifier instanceof EClass) {
                result.add((EClass) classifier);
            }
        }
        for (EPackage subPkg : pkg.getESubpackages()) {
            collectAllEClasses(subPkg, result);
        }
    }

    /**
     * Builds a consistent GraphQL type name from model type and EClass.
     * Format: MODEL_EClassName (e.g., ESM_EntityType, RDBMS_RdbmsTable)
     */
    private String buildGraphQLTypeName(String modelType, EClass eClass) {
        return modelType.toUpperCase() + "_" + eClass.getName();
    }

    /**
     * Builds a GraphQL interface for an abstract EClass.
     * Interfaces include common fields (fqn, type) and all attributes.
     */
    private void buildInterfaceForEClass(
        String modelType,
        EClass eClass,
        GraphQLCodeRegistry.Builder codeRegistryBuilder
    ) {
        String interfaceName = buildGraphQLTypeName(modelType, eClass);

        // Check if already built
        if (interfaceTypeCache.containsKey(interfaceName)) {
            return;
        }

        GraphQLInterfaceType.Builder interfaceBuilder = GraphQLInterfaceType.newInterface()
            .name(interfaceName)
            .description("Interface for " + eClass.getName() + " (abstract)");

        // Add fqn, type, and xmiId fields (always present)
        interfaceBuilder.field(
            newFieldDefinition()
                .name("fqn")
                .description("Fully qualified name")
                .type(GraphQLString)
                .build()
        );
        interfaceBuilder.field(
            newFieldDefinition()
                .name("_type")
                .description("Element type name")
                .type(GraphQLString)
                .build()
        );
        interfaceBuilder.field(
            newFieldDefinition()
                .name("xmiId")
                .description("Unique XMI identifier from the model file")
                .type(GraphQLString)
                .build()
        );

        // Add fields for all attributes (not references - those vary by implementation)
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }
            GraphQLOutputType fieldType = mapEAttributeToGraphQLType(attr);
            interfaceBuilder.field(
                newFieldDefinition()
                    .name(attr.getName())
                    .type(fieldType)
                    .build()
            );
        }

        GraphQLInterfaceType interfaceType = interfaceBuilder.build();
        interfaceTypeCache.put(interfaceName, interfaceType);

        // Register type resolver for this interface
        codeRegistryBuilder.typeResolver(
            interfaceName,
            env -> {
                Object obj = env.getObject();
                if (obj instanceof EObjectContext ctx) {
                    String concreteTypeName = buildGraphQLTypeName(modelType, ctx.eObject().eClass());
                    return (GraphQLObjectType) env.getSchema().getType(concreteTypeName);
                }
                return null;
            }
        );
    }

    /**
     * Builds a GraphQL object type for a concrete EClass.
     * Includes all attributes and EReferences as navigable fields.
     */
    private void buildObjectTypeForEClass(
        String modelType,
        EClass eClass,
        GenericModelSchema modelSchema,
        GraphQLCodeRegistry.Builder codeRegistryBuilder
    ) {
        String typeName = buildGraphQLTypeName(modelType, eClass);

        // Check if already built
        if (objectTypeCache.containsKey(typeName)) {
            return;
        }

        GraphQLObjectType.Builder typeBuilder = newObject()
            .name(typeName)
            .description(eClass.getName() + " from " + modelType + " model");

        // Implement interfaces for all super types
        for (EClass superType : eClass.getEAllSuperTypes()) {
            if (superType.isAbstract() || superType.isInterface()) {
                String interfaceName = buildGraphQLTypeName(modelType, superType);
                if (interfaceTypeCache.containsKey(interfaceName)) {
                    typeBuilder.withInterface(GraphQLTypeReference.typeRef(interfaceName));
                }
            }
        }

        // Add fqn field (always present)
        typeBuilder.field(
            newFieldDefinition()
                .name("fqn")
                .description("Fully qualified name")
                .type(GraphQLString)
                .build()
        );

        // Add type field (always present)
        typeBuilder.field(
            newFieldDefinition()
                .name("_type")
                .description("Element type name")
                .type(GraphQLString)
                .build()
        );

        // Add xmiId field (always present)
        typeBuilder.field(
            newFieldDefinition()
                .name("xmiId")
                .description("Unique XMI identifier from the model file")
                .type(GraphQLString)
                .build()
        );

        // Register data fetchers for fqn, type, and xmiId
        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, "fqn"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof EObjectContext ctx) {
                    return ctx.getFqn();
                }
                return null;
            }
        );
        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, "_type"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof EObjectContext ctx) {
                    return ctx.getType();
                }
                return null;
            }
        );
        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, "xmiId"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof EObjectContext ctx) {
                    return ctx.getXmiId();
                }
                return null;
            }
        );

        // Add fields for all attributes
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }
            addAttributeField(typeName, attr, codeRegistryBuilder, typeBuilder);
        }

        // Add fields for ALL references (containment AND non-containment)
        for (EReference ref : eClass.getEAllReferences()) {
            if (ref.isDerived() || ref.isTransient()) {
                continue;
            }
            addReferenceField(modelType, typeName, ref, modelSchema, codeRegistryBuilder, typeBuilder);
        }

        GraphQLObjectType objectType = typeBuilder.build();
        objectTypeCache.put(typeName, objectType);
    }

    /**
     * Adds an attribute field to a GraphQL type builder.
     */
    private void addAttributeField(
        String typeName,
        EAttribute attr,
        GraphQLCodeRegistry.Builder codeRegistryBuilder,
        GraphQLObjectType.Builder typeBuilder
    ) {
        GraphQLOutputType fieldType = mapEAttributeToGraphQLType(attr);
        String description = getEAnnotationValue(
            attr,
            "http://www.eclipse.org/emf/2002/GenModel",
            "documentation"
        );
        if (description == null || description.isEmpty()) {
            description = attr.getName() + " attribute";
        }

        typeBuilder.field(
            newFieldDefinition()
                .name(attr.getName())
                .description(description)
                .type(fieldType)
                .build()
        );

        // Register data fetcher for this attribute. Uses DerivedAttributes
        // so EClasses with a no-arg getter EOperation (genmodel-derived names
        // such as DataColumn.getName()) return the effective value rather
        // than the raw stored EAttribute, while plain attributes still go
        // through eGet(attr).
        final String attrName = attr.getName();
        codeRegistryBuilder.dataFetcher(
            coordinates(typeName, attrName),
            (DataFetcher<Object>) env -> {
                Object source = env.getSource();
                if (source instanceof EObjectContext ctx) {
                    Object value = DerivedAttributes.readEffective(ctx.eObject(), attr);
                    if (value instanceof Enum<?>) {
                        return ((Enum<?>) value).name();
                    }
                    return value;
                }
                return null;
            }
        );
    }

    /**
     * Adds a reference field to a GraphQL type builder.
     * Handles both containment and non-containment references.
     * Multi-valued references use a connection type.
     */
    private void addReferenceField(
        String modelType,
        String parentTypeName,
        EReference ref,
        GenericModelSchema modelSchema,
        GraphQLCodeRegistry.Builder codeRegistryBuilder,
        GraphQLObjectType.Builder typeBuilder
    ) {
        EClass refType = ref.getEReferenceType();
        String refTypeName = buildGraphQLTypeName(modelType, refType);

        String description = getEAnnotationValue(
            ref,
            "http://www.eclipse.org/emf/2002/GenModel",
            "documentation"
        );
        if (description == null || description.isEmpty()) {
            String refKind = ref.isContainment() ? "Containment" : "Reference";
            description = refKind + " to " + refType.getName();
        }

        final String refName = ref.getName();

        if (ref.isMany()) {
            // Multi-valued reference: use connection type with items and totalCount
            String connectionTypeName = refTypeName + "Connection";
            GraphQLObjectType connectionType = getOrBuildConnectionType(
                modelType, refType, connectionTypeName
            );

            // Get the where input type for the reference target EClass
            GraphQLInputObjectType whereInputType = getOrBuildWhereInputType(modelType, refType);

            typeBuilder.field(
                newFieldDefinition()
                    .name(refName)
                    .description(description)
                    .type(connectionType)
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("where")
                            .type(whereInputType)
                            .description("Filter conditions for nested collection")
                            .build()
                    )
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("limit")
                            .type(GraphQLInt)
                            .description("Maximum number of items to return")
                            .build()
                    )
                    .argument(
                        GraphQLArgument.newArgument()
                            .name("offset")
                            .type(GraphQLInt)
                            .defaultValueProgrammatic(0)
                            .description("Number of items to skip")
                            .build()
                    )
                    .build()
            );

            // Register data fetcher for multi-valued reference with filtering and pagination
            codeRegistryBuilder.dataFetcher(
                coordinates(parentTypeName, refName),
                (DataFetcher<Map<String, Object>>) env -> {
                    Object source = env.getSource();
                    if (source instanceof EObjectContext ctx) {
                        // Extract arguments
                        Map<String, Object> where = env.getArgument("where");
                        Integer limit = env.getArgument("limit");
                        Integer offset = env.getArgumentOrDefault("offset", 0);

                        Object value = ctx.eObject().eGet(ref);
                        if (value instanceof List<?> list) {
                            @SuppressWarnings("unchecked")
                            List<EObject> eObjects = (List<EObject>) list;

                            // Convert to EObjectContext stream
                            Stream<EObjectContext> stream = eObjects.stream()
                                .map(obj -> new EObjectContext(obj, ctx.schema(), ctx.modelType()));

                            // Apply where filters if provided
                            if (where != null && !where.isEmpty()) {
                                stream = applyWhereFiltersToEObjects(stream, where, ctx.schema());
                            }

                            // Collect to list for counting and slicing
                            List<EObjectContext> filteredItems = stream.collect(Collectors.toList());
                            int totalCount = filteredItems.size();

                            // Apply offset and limit for pagination
                            Stream<EObjectContext> resultStream = filteredItems.stream().skip(offset);
                            if (limit != null && limit > 0) {
                                resultStream = resultStream.limit(limit);
                            }

                            Map<String, Object> connection = new HashMap<>();
                            connection.put("items", resultStream.collect(Collectors.toList()));
                            connection.put("totalCount", totalCount);
                            return connection;
                        }
                    }
                    Map<String, Object> emptyConnection = new HashMap<>();
                    emptyConnection.put("items", Collections.emptyList());
                    emptyConnection.put("totalCount", 0);
                    return emptyConnection;
                }
            );
        } else {
            // Single-valued reference: return object directly (nullable)
            GraphQLOutputType outputType;
            if (refType.isAbstract() || refType.isInterface()) {
                // Use interface type for abstract references
                outputType = GraphQLTypeReference.typeRef(refTypeName);
            } else {
                // Use concrete type
                outputType = GraphQLTypeReference.typeRef(refTypeName);
            }

            typeBuilder.field(
                newFieldDefinition()
                    .name(refName)
                    .description(description)
                    .type(outputType)
                    .build()
            );

            // Register data fetcher for single-valued reference
            codeRegistryBuilder.dataFetcher(
                coordinates(parentTypeName, refName),
                (DataFetcher<EObjectContext>) env -> {
                    Object source = env.getSource();
                    if (source instanceof EObjectContext ctx) {
                        Object value = ctx.eObject().eGet(ref);
                        if (value instanceof EObject refObj) {
                            return new EObjectContext(refObj, ctx.schema(), ctx.modelType());
                        }
                    }
                    return null;
                }
            );
        }
    }

    /**
     * Gets or builds a connection type for an EClass.
     * Connection types wrap collections with items and totalCount.
     */
    private GraphQLObjectType getOrBuildConnectionType(
        String modelType,
        EClass eClass,
        String connectionTypeName
    ) {
        return connectionTypeCache.computeIfAbsent(connectionTypeName, name -> {
            String itemTypeName = buildGraphQLTypeName(modelType, eClass);

            // Determine the item type (use interface if abstract)
            GraphQLOutputType itemType;
            if (eClass.isAbstract() || eClass.isInterface()) {
                itemType = GraphQLTypeReference.typeRef(itemTypeName);
            } else {
                itemType = GraphQLTypeReference.typeRef(itemTypeName);
            }

            return newObject()
                .name(name)
                .description("Connection wrapper for " + eClass.getName())
                .field(
                    newFieldDefinition()
                        .name("items")
                        .description("List of " + eClass.getName() + " elements")
                        .type(GraphQLList.list(itemType))
                        .build()
                )
                .field(
                    newFieldDefinition()
                        .name("totalCount")
                        .description("Total count of elements")
                        .type(GraphQLInt)
                        .build()
                )
                .build();
        });
    }

    /**
     * Gets or builds a where input type for an EClass.
     * Includes filters for all attributes and references.
     */
    private GraphQLInputObjectType getOrBuildWhereInputType(
        String modelType,
        EClass eClass
    ) {
        String typeName = buildGraphQLTypeName(modelType, eClass) + "WhereInput";

        return whereInputTypeCache.computeIfAbsent(typeName, name ->
            buildWhereInputType(modelType, eClass)
        );
    }

    /**
     * Applies where filters to a stream of EObjectContext elements.
     */
    private Stream<EObjectContext> applyWhereFiltersToEObjects(
        Stream<EObjectContext> stream,
        Map<String, Object> where,
        GenericModelSchema modelSchema
    ) {
        return stream.filter(ctx -> matchesWhereConditionsForEObject(ctx, where, modelSchema));
    }

    /**
     * Checks if an EObjectContext matches all where conditions.
     */
    @SuppressWarnings("unchecked")
    private boolean matchesWhereConditionsForEObject(
        EObjectContext ctx,
        Map<String, Object> where,
        GenericModelSchema modelSchema
    ) {
        EObject eObject = ctx.eObject();

        for (Map.Entry<String, Object> condition : where.entrySet()) {
            String fieldName = condition.getKey();
            Object filterValue = condition.getValue();

            if (filterValue == null) {
                continue;
            }

            // Get the value from the EObject
            Object itemValue;
            if (fieldName.equals("fqn")) {
                itemValue = ctx.getFqn();
            } else if (fieldName.equals("_type")) {
                itemValue = ctx.getType();
            } else {
                EStructuralFeature feature = eObject.eClass().getEStructuralFeature(fieldName);
                if (feature == null) {
                    continue;
                }
                itemValue = eObject.eGet(feature);

                // Handle reference values - check if filtering by nested fields
                if (feature instanceof EReference ref && filterValue instanceof Map) {
                    Map<String, Object> nestedFilter = (Map<String, Object>) filterValue;
                    if (!matchesReferenceFilter(itemValue, ref, nestedFilter, modelSchema)) {
                        return false;
                    }
                    continue;
                }

                // Convert enum to string for comparison
                if (itemValue instanceof Enum<?>) {
                    itemValue = ((Enum<?>) itemValue).name();
                }

                // For references, get FQN for string-based filtering
                if (feature instanceof EReference && itemValue instanceof EObject refObj) {
                    itemValue = modelSchema.getFqn(refObj).orElse(null);
                } else if (feature instanceof EReference && itemValue instanceof List<?> list) {
                    itemValue = list.stream()
                        .filter(o -> o instanceof EObject)
                        .map(o -> modelSchema.getFqn((EObject) o).orElse(null))
                        .filter(Objects::nonNull)
                        .collect(Collectors.toList());
                }
            }

            // Filter value should be a map with operators
            if (!(filterValue instanceof Map)) {
                continue;
            }

            Map<String, Object> filter = (Map<String, Object>) filterValue;
            if (!matchesNestedFilter(itemValue, filter)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks if a reference value matches a nested filter.
     * Used for filtering by properties of referenced objects.
     */
    @SuppressWarnings("unchecked")
    private boolean matchesReferenceFilter(
        Object refValue,
        EReference ref,
        Map<String, Object> nestedFilter,
        GenericModelSchema modelSchema
    ) {
        if (refValue == null) {
            return false; // Null reference never matches
        }

        if (ref.isMany()) {
            // For multi-valued references, check if ANY element matches
            if (refValue instanceof List<?> list) {
                return list.stream()
                    .filter(o -> o instanceof EObject)
                    .anyMatch(o -> matchesSingleReferenceFilter((EObject) o, nestedFilter, modelSchema));
            }
            return false;
        } else {
            // For single-valued references
            if (refValue instanceof EObject refObj) {
                return matchesSingleReferenceFilter(refObj, nestedFilter, modelSchema);
            }
            return false;
        }
    }

    /**
     * Checks if a single referenced EObject matches a nested filter.
     */
    @SuppressWarnings("unchecked")
    private boolean matchesSingleReferenceFilter(
        EObject refObj,
        Map<String, Object> nestedFilter,
        GenericModelSchema modelSchema
    ) {
        for (Map.Entry<String, Object> entry : nestedFilter.entrySet()) {
            String fieldName = entry.getKey();
            Object filterValue = entry.getValue();

            if (filterValue == null || !(filterValue instanceof Map)) {
                continue;
            }

            Object itemValue;
            if (fieldName.equals("fqn")) {
                itemValue = modelSchema.getFqn(refObj).orElse(null);
            } else if (fieldName.equals("_type")) {
                itemValue = refObj.eClass().getName();
            } else {
                EStructuralFeature feature = refObj.eClass().getEStructuralFeature(fieldName);
                if (feature == null) {
                    continue;
                }
                itemValue = refObj.eGet(feature);
                if (itemValue instanceof Enum<?>) {
                    itemValue = ((Enum<?>) itemValue).name();
                }
            }

            Map<String, Object> filter = (Map<String, Object>) filterValue;
            if (!matchesNestedFilter(itemValue, filter)) {
                return false;
            }
        }
        return true;
    }

    // =========================================================================
    // Reusable Filter Types
    // =========================================================================

    /**
     * Builds reusable scalar filter types for nested where syntax.
     * <p>
     * Creates three filter types that are reused across all model queries:
     * <ul>
     *   <li>StringFilter: eq, contains, startsWith</li>
     *   <li>BooleanFilter: eq</li>
     *   <li>IntFilter: eq, gt, lt, gte, lte</li>
     * </ul>
     */
    private void buildScalarFilterTypes() {
        stringFilterType = GraphQLInputObjectType.newInputObject()
            .name("StringFilter")
            .description("Filter operators for String fields")
            .field(
                newInputObjectField()
                    .name("eq")
                    .type(GraphQLString)
                    .description("Equals")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("contains")
                    .type(GraphQLString)
                    .description("Contains substring (case-sensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("startsWith")
                    .type(GraphQLString)
                    .description("Starts with prefix (case-sensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("endsWith")
                    .type(GraphQLString)
                    .description("Ends with suffix (case-sensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("regex")
                    .type(GraphQLString)
                    .description("Matches regular expression pattern")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("icontains")
                    .type(GraphQLString)
                    .description("Contains substring (case-insensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("istartsWith")
                    .type(GraphQLString)
                    .description("Starts with prefix (case-insensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("iendsWith")
                    .type(GraphQLString)
                    .description("Ends with suffix (case-insensitive)")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("iregex")
                    .type(GraphQLString)
                    .description("Matches regular expression pattern (case-insensitive)")
                    .build()
            )
            .build();

        booleanFilterType = GraphQLInputObjectType.newInputObject()
            .name("BooleanFilter")
            .description("Filter operators for Boolean fields")
            .field(
                newInputObjectField()
                    .name("eq")
                    .type(GraphQLBoolean)
                    .description("Equals")
                    .build()
            )
            .build();

        intFilterType = GraphQLInputObjectType.newInputObject()
            .name("IntFilter")
            .description("Filter operators for Int fields")
            .field(
                newInputObjectField()
                    .name("eq")
                    .type(GraphQLInt)
                    .description("Equals")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("gt")
                    .type(GraphQLInt)
                    .description("Greater than")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("lt")
                    .type(GraphQLInt)
                    .description("Less than")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("gte")
                    .type(GraphQLInt)
                    .description("Greater than or equal")
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("lte")
                    .type(GraphQLInt)
                    .description("Less than or equal")
                    .build()
            )
            .build();
    }

    // =========================================================================
    // Type-Specific Schema Building Helper Methods
    // =========================================================================

    /**
     * Describes an EObject as a Map for GraphQL output using generic EMF introspection.
     * This replaces the generated OperationsImpl.describe() method.
     *
     * @param eObject     the object to describe
     * @param modelSchema the model schema for FQN resolution
     * @return a Map containing all attributes and references
     */
    private Map<String, Object> describeObject(
        EObject eObject,
        GenericModelSchema modelSchema
    ) {
        Map<String, Object> result = new LinkedHashMap<>();
        EClass eClass = eObject.eClass();

        // Add type name
        result.put("type", eClass.getName());

        // Add FQN if available
        modelSchema.getFqn(eObject).ifPresent(fqn -> result.put("fqn", fqn));

        // Add all attributes
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }
            Object value = eObject.eGet(attr);
            if (value != null) {
                if (value instanceof Enum<?>) {
                    result.put(attr.getName(), ((Enum<?>) value).name());
                } else {
                    result.put(attr.getName(), value);
                }
            } else {
                // Return empty string for null string attributes (consistency with generated code)
                if (
                    attr.getEAttributeType().getInstanceClass() == String.class
                ) {
                    result.put(attr.getName(), "");
                }
            }
        }

        // Add references as FQNs
        for (EReference ref : eClass.getEAllReferences()) {
            if (ref.isContainment() || ref.isDerived() || ref.isTransient()) {
                continue;
            }
            Object value = eObject.eGet(ref);
            if (value != null) {
                if (ref.isMany()) {
                    @SuppressWarnings("unchecked")
                    List<EObject> targets = (List<EObject>) value;
                    List<String> fqns = targets
                        .stream()
                        .map(modelSchema::getFqn)
                        .filter(Optional::isPresent)
                        .map(Optional::get)
                        .collect(Collectors.toList());
                    if (!fqns.isEmpty()) {
                        result.put(ref.getName(), fqns);
                    }
                } else {
                    modelSchema
                        .getFqn((EObject) value)
                        .ifPresent(fqn -> result.put(ref.getName(), fqn));
                }
            }
        }

        return result;
    }

    /**
     * Streams all instances of an EClass as Maps for GraphQL.
     */
    private Stream<Map<String, Object>> streamInstancesAsMaps(
        GenericModelSchema modelSchema,
        EClass eClass
    ) {
        return modelSchema
            .streamInstances(eClass)
            .map(obj -> describeObject(obj, modelSchema));
    }

    /**
     * Pluralizes a type name for query field names.
     * Example: "entitytype" -> "entitytypes", "datamember" -> "datamembers"
     */
    private String pluralize(String typeName) {
        if (typeName.endsWith("s")) {
            return typeName + "es";
        }
        return typeName + "s";
    }

    /**
     * Maps an EAttribute to a GraphQL output type.
     * <p>
     * Handles scalar types, enums (as proper GraphQL enum types), and many-valued attributes.
     *
     * @param attr the EMF attribute
     * @return the corresponding GraphQL output type
     */
    private GraphQLOutputType mapEAttributeToGraphQLType(EAttribute attr) {
        EClassifier type = attr.getEAttributeType();
        GraphQLOutputType outputType;

        // Map EMF types to GraphQL types
        if (
            type.getName().equals("EString") || type.getName().equals("String")
        ) {
            outputType = GraphQLString;
        } else if (
            type.getName().equals("EInt") || type.getName().equals("Integer")
        ) {
            outputType = GraphQLInt;
        } else if (
            type.getName().equals("ELong") || type.getName().equals("Long")
        ) {
            outputType = GraphQLInt; // GraphQL doesn't have Long, use Int
        } else if (
            type.getName().equals("EBoolean") ||
            type.getName().equals("Boolean")
        ) {
            outputType = GraphQLBoolean;
        } else if (
            type.getName().equals("EFloat") || type.getName().equals("Float")
        ) {
            outputType = GraphQLFloat;
        } else if (
            type.getName().equals("EDouble") || type.getName().equals("Double")
        ) {
            outputType = GraphQLFloat;
        } else if (type instanceof EEnum) {
            // Build or retrieve cached GraphQL enum type
            outputType = buildGraphQLEnumType((EEnum) type);
        } else if (
            type.getInstanceClass() != null && type.getInstanceClass().isEnum()
        ) {
            // Java enum without EEnum - map to String
            outputType = GraphQLString;
        } else {
            // Default to String for unknown types
            outputType = GraphQLString;
        }

        // Wrap in list if many-valued
        if (attr.isMany()) {
            return GraphQLList.list(outputType);
        }

        return outputType;
    }

    /**
     * Builds a GraphQL enum type from an EMF EEnum, using cache to avoid duplicates.
     *
     * @param eEnum the EMF enum
     * @return the GraphQL enum type
     */
    private GraphQLEnumType buildGraphQLEnumType(EEnum eEnum) {
        String enumName = eEnum.getName();

        return enumTypeCache.computeIfAbsent(enumName, name -> {
            GraphQLEnumType.Builder builder = GraphQLEnumType.newEnum()
                .name(name)
                .description("Enum type: " + name);

            // Name, value, descirption
            for (EEnumLiteral literal : eEnum.getELiterals()) {
                builder.value(
                    literal.getName(),
                    literal.getName(),
                    literal.getName()
                );
            }

            return builder.build();
        });
    }

    /**
     * Gets an annotation value from an EModelElement.
     */
    private String getEAnnotationValue(
        EModelElement element,
        String source,
        String key
    ) {
        EAnnotation annotation = element.getEAnnotation(source);
        if (annotation != null) {
            return annotation.getDetails().get(key);
        }
        return null;
    }

    /**
     * Builds a where input type for filtering using nested filter structure.
     * <p>
     * Uses reusable scalar filter types for a clean, GraphQL-best-practice syntax:
     * <pre>
     * { entityTypes(where: { name: { contains: "Customer" }, fqn: { startsWith: "demo" } }) { ... } }
     * </pre>
     * <p>
     * Supports nested reference filtering:
     * <pre>
     * { datamembers(where: { dataType: { name: { eq: "String" } } }) { ... } }
     * </pre>
     * <p>
     * Includes filters for all structural features that appear in the query type:
     * - All non-derived, non-transient attributes (strings, booleans, integers, enums)
     * - All non-derived references (with nested filter types for navigation)
     */
    private GraphQLInputObjectType buildWhereInputType(
        String modelType,
        EClass eClass
    ) {
        String typeName = buildGraphQLTypeName(modelType, eClass) + "WhereInput";

        GraphQLInputObjectType.Builder builder =
            GraphQLInputObjectType.newInputObject()
                .name(typeName)
                .description("Filter conditions for " + eClass.getName());

        // Add FQN filter using StringFilter
        builder.field(
            newInputObjectField()
                .name("fqn")
                .description("Filter by fully qualified name")
                .type(stringFilterType)
                .build()
        );

        // Add type filter using StringFilter (always present in query type)
        builder.field(
            newInputObjectField()
                .name("_type")
                .description("Filter by element type name")
                .type(stringFilterType)
                .build()
        );

        // Add filters for all attributes using appropriate filter types
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }

            EClassifier type = attr.getEAttributeType();
            String attrName = attr.getName();

            // For many-valued attributes, filter checks if list contains matching value
            String description = attr.isMany()
                ? "Filter by " + attrName + " (matches if list contains value)"
                : "Filter by " + attrName;

            if (
                type.getName().equals("EString") ||
                type.getName().equals("String")
            ) {
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(description)
                        .type(stringFilterType)
                        .build()
                );
            } else if (
                type.getName().equals("EBoolean") ||
                type.getName().equals("Boolean")
            ) {
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(description)
                        .type(booleanFilterType)
                        .build()
                );
            } else if (
                type.getName().equals("EInt") ||
                type.getName().equals("Integer") ||
                type.getName().equals("ELong") ||
                type.getName().equals("Long")
            ) {
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(description)
                        .type(intFilterType)
                        .build()
                );
            } else if (
                type.getName().equals("EFloat") ||
                type.getName().equals("Float") ||
                type.getName().equals("EDouble") ||
                type.getName().equals("Double")
            ) {
                // Use int filter for numeric comparisons (GraphQL has no separate float filter)
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(description)
                        .type(intFilterType)
                        .build()
                );
            } else if (
                type.getInstanceClass() != null &&
                type.getInstanceClass().isEnum()
            ) {
                // Enums are mapped to String in queries, use StringFilter
                String enumDescription = attr.isMany()
                    ? "Filter by " +
                      attrName +
                      " (enum, matches if list contains value)"
                    : "Filter by " + attrName + " (enum value)";
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(enumDescription)
                        .type(stringFilterType)
                        .build()
                );
            } else {
                // Default: treat unknown types as strings (same as buildTypeFromEClass)
                builder.field(
                    newInputObjectField()
                        .name(attrName)
                        .description(description)
                        .type(stringFilterType)
                        .build()
                );
            }
        }

        // Add filters for all references - use nested filter types for navigation
        for (EReference ref : eClass.getEAllReferences()) {
            if (ref.isDerived() || ref.isTransient()) {
                continue;
            }

            String refName = ref.getName();
            EClass refType = ref.getEReferenceType();

            // Build or get the nested WhereInput type for the reference type
            // Use type reference to avoid circular dependency issues
            String nestedTypeName = buildGraphQLTypeName(modelType, refType) + "WhereInput";

            String description = ref.isMany()
                ? "Filter by " + refName + " (matches if any referenced element matches)"
                : "Filter by " + refName + " properties";

            builder.field(
                newInputObjectField()
                    .name(refName)
                    .description(description)
                    .type(GraphQLTypeReference.typeRef(nestedTypeName))
                    .build()
            );
        }

        return builder.build();
    }

    /**
     * Applies where filters to a stream of element maps.
     */
    private Stream<Map<String, Object>> applyWhereFilters(
        Stream<Map<String, Object>> stream,
        Map<String, Object> where
    ) {
        return stream.filter(item -> matchesWhereConditions(item, where));
    }

    /**
     * Checks if an item matches all where conditions using nested filter structure.
     * <p>
     * Expected format: { fieldName: { operator: value, ... }, ... }
     * Example: { name: { contains: "Customer" }, fqn: { startsWith: "demo" } }
     */
    @SuppressWarnings("unchecked")
    private boolean matchesWhereConditions(
        Map<String, Object> item,
        Map<String, Object> where
    ) {
        for (Map.Entry<String, Object> condition : where.entrySet()) {
            String fieldName = condition.getKey();
            Object filterValue = condition.getValue();

            if (filterValue == null) {
                continue; // Skip null conditions
            }

            // Filter value should be a map with operators: { eq: "x", contains: "y", ... }
            if (!(filterValue instanceof Map)) {
                continue; // Skip invalid filter format
            }

            Map<String, Object> filter = (Map<String, Object>) filterValue;
            Object itemValue = item.get(fieldName);

            if (!matchesNestedFilter(itemValue, filter)) {
                return false; // Condition not met
            }
        }

        return true; // All conditions met
    }

    /**
     * Checks if a value matches all operators in a nested filter.
     * <p>
     * For single values, checks the value directly.
     * For list values (many-valued attributes/references), checks if ANY element matches.
     * <p>
     * Supports operators:
     * <ul>
     *   <li>eq - equals</li>
     *   <li>contains - string contains (case-sensitive)</li>
     *   <li>startsWith - string starts with (case-sensitive)</li>
     *   <li>gt - greater than</li>
     *   <li>lt - less than</li>
     *   <li>gte - greater than or equal</li>
     *   <li>lte - less than or equal</li>
     * </ul>
     *
     * @param value  the item value to check (can be single value or List)
     * @param filter the filter map with operators
     * @return true if all operators match
     */
    @SuppressWarnings("unchecked")
    private boolean matchesNestedFilter(
        Object value,
        Map<String, Object> filter
    ) {
        if (filter == null || filter.isEmpty()) {
            return true;
        }

        // Handle list values: check if ANY element in the list matches ALL operators
        if (value instanceof List) {
            List<?> listValue = (List<?>) value;
            if (listValue.isEmpty()) {
                // Empty list only matches if filter is looking for null/empty
                return false;
            }
            // Return true if any element in the list matches all filter operators
            return listValue
                .stream()
                .anyMatch(element -> matchesSingleValue(element, filter));
        }

        // Single value: check directly
        return matchesSingleValue(value, filter);
    }

    /**
     * Checks if a single value matches all operators in a filter.
     * <p>
     * Supports operators:
     * <ul>
     *   <li>eq - equals</li>
     *   <li>contains - string contains (case-sensitive)</li>
     *   <li>startsWith - string starts with (case-sensitive)</li>
     *   <li>endsWith - string ends with (case-sensitive)</li>
     *   <li>regex - matches regular expression</li>
     *   <li>icontains - string contains (case-insensitive)</li>
     *   <li>istartsWith - string starts with (case-insensitive)</li>
     *   <li>iendsWith - string ends with (case-insensitive)</li>
     *   <li>iregex - matches regular expression (case-insensitive)</li>
     *   <li>gt - greater than</li>
     *   <li>lt - less than</li>
     *   <li>gte - greater than or equal</li>
     *   <li>lte - less than or equal</li>
     * </ul>
     */
    private boolean matchesSingleValue(
        Object value,
        Map<String, Object> filter
    ) {
        for (Map.Entry<String, Object> entry : filter.entrySet()) {
            String op = entry.getKey();
            Object expected = entry.getValue();

            if (expected == null) {
                continue; // Skip null expected values
            }

            boolean matches = switch (op) {
                case "eq" -> Objects.equals(value, expected);
                case "contains" -> value != null &&
                    value.toString().contains(expected.toString());
                case "startsWith" -> value != null &&
                    value.toString().startsWith(expected.toString());
                case "endsWith" -> value != null &&
                    value.toString().endsWith(expected.toString());
                case "regex" -> matchesRegex(value, expected.toString(), false);
                case "icontains" -> value != null &&
                    value.toString().toLowerCase().contains(expected.toString().toLowerCase());
                case "istartsWith" -> value != null &&
                    value.toString().toLowerCase().startsWith(expected.toString().toLowerCase());
                case "iendsWith" -> value != null &&
                    value.toString().toLowerCase().endsWith(expected.toString().toLowerCase());
                case "iregex" -> matchesRegex(value, expected.toString(), true);
                case "gt" -> compareNumbers(value, expected) > 0;
                case "gte" -> compareNumbers(value, expected) >= 0;
                case "lt" -> compareNumbers(value, expected) < 0;
                case "lte" -> compareNumbers(value, expected) <= 0;
                default -> true; // Unknown operator, skip
            };

            if (!matches) {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks if a value matches a regular expression pattern.
     *
     * @param value the value to check
     * @param pattern the regex pattern
     * @param caseInsensitive whether to match case-insensitively
     * @return true if the value matches the pattern, false otherwise (including invalid regex)
     */
    private boolean matchesRegex(Object value, String pattern, boolean caseInsensitive) {
        if (value == null || pattern == null) {
            return false;
        }
        try {
            int flags = caseInsensitive ? Pattern.CASE_INSENSITIVE : 0;
            Pattern p = Pattern.compile(pattern, flags);
            return p.matcher(value.toString()).matches();
        } catch (PatternSyntaxException e) {
            LOG.warn("Invalid regex pattern '{}': {}", pattern, e.getMessage());
            return false;
        }
    }

    /**
     * Compares two values as numbers.
     *
     * @return negative if value < expected, positive if value > expected, 0 if equal
     */
    private int compareNumbers(Object value, Object expected) {
        if (value == null || expected == null) {
            return value == null ? -1 : 1;
        }

        if (value instanceof Number && expected instanceof Number) {
            double v = ((Number) value).doubleValue();
            double e = ((Number) expected).doubleValue();
            return Double.compare(v, e);
        }

        // Try to compare as comparable
        if (value instanceof Comparable && expected instanceof Comparable) {
            try {
                @SuppressWarnings("rawtypes")
                Comparable v = (Comparable) value;
                return v.compareTo(expected);
            } catch (ClassCastException e) {
                return 0;
            }
        }

        return 0;
    }
}
