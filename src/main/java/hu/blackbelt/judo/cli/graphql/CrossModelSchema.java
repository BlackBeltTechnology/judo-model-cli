package hu.blackbelt.judo.cli.graphql;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import graphql.language.*;
import graphql.schema.*;
import hu.blackbelt.judo.cli.api.ModelSchema;
import org.eclipse.emf.ecore.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static graphql.Scalars.*;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLObjectType.newObject;

import hu.blackbelt.judo.cli.graphql.ModelTransformationTracer;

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

    private static final Logger LOG = LoggerFactory.getLogger(CrossModelSchema.class);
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
        this.schemaRegistry = Objects.requireNonNull(schemaRegistry, "schemaRegistry must not be null");
        this.objectMapper = new ObjectMapper();
        this.schemaCache = new ConcurrentHashMap<>();
    }

    /**
     * Creates a new CrossModelSchema with a custom ObjectMapper.
     *
     * @param schemaRegistry the registry containing ModelSchemas for each model type
     * @param objectMapper   the ObjectMapper for JSON serialization
     */
    public CrossModelSchema(ModelSchemaRegistry schemaRegistry, ObjectMapper objectMapper) {
        this.schemaRegistry = Objects.requireNonNull(schemaRegistry, "schemaRegistry must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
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
    public String execute(String query, Map<String, Object> variables, String operationName) {
        try {
            ExecutionInput.Builder inputBuilder = ExecutionInput.newExecutionInput()
                    .query(query);

            if (variables != null && !variables.isEmpty()) {
                inputBuilder.variables(variables);
            }

            if (operationName != null && !operationName.isEmpty()) {
                inputBuilder.operationName(operationName);
            }

            ExecutionResult result = getGraphQL().execute(inputBuilder.build());

            ObjectNode responseNode = objectMapper.createObjectNode();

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
                    if (error.getLocations() != null && !error.getLocations().isEmpty()) {
                        ArrayNode locationsNode = objectMapper.createArrayNode();
                        for (var location : error.getLocations()) {
                            ObjectNode locNode = objectMapper.createObjectNode();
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

            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(responseNode);
        } catch (Exception e) {
            LOG.error("Failed to execute GraphQL query", e);
            return createErrorResponse(e.getMessage());
        }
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
     */
    private void buildSchema() {
        LOG.debug("Building GraphQL schema for models: {}", schemaRegistry.getRegisteredModelTypes());

        GraphQLCodeRegistry.Builder codeRegistryBuilder = GraphQLCodeRegistry.newCodeRegistry();
        GraphQLObjectType.Builder queryTypeBuilder = newObject().name("Query");

        // Build model-specific query types for each registered model
        for (String modelType : schemaRegistry.getRegisteredModelTypes()) {
            // Build the model query type structure
            GraphQLObjectType modelQueryType = buildModelQueryType(modelType, codeRegistryBuilder);

            // Add nested model query field (e.g., psm { ... }, rdbms { ... })
            queryTypeBuilder.field(newFieldDefinition()
                    .name(modelType)
                    .type(modelQueryType)
                    .build());

            // Register data fetcher for the model field
            codeRegistryBuilder.dataFetcher(
                    coordinates("Query", modelType),
                    (DataFetcher<ModelContext>) env -> {
                        Optional<ModelSchema> schemaOpt = schemaRegistry.get(modelType);
                        if (schemaOpt.isEmpty()) {
                            LOG.warn("Model {} is not registered, skipping", modelType);
                            return null;
                        }
                        ModelSchema modelSchema = schemaOpt.get();
                        if (!modelSchema.isBound()) {
                            LOG.warn("Model {} is not bound, skipping", modelType);
                            return null;
                        }
                        return new ModelContext(modelType, modelSchema);
                    });
        }

        // Add default ESM fields at root level if ESM is available
        Optional<ModelSchema> esmSchemaOpt = schemaRegistry.get("esm");
        if (esmSchemaOpt.isPresent() && esmSchemaOpt.get().isBound()) {
            addDefaultEsmFields(queryTypeBuilder, esmSchemaOpt.get(), codeRegistryBuilder);
        }

        // Add introspection helpers
        queryTypeBuilder
            .field(newFieldDefinition()
                .name("_models")
                .description("List of available model types")
                .type(GraphQLList.list(GraphQLString))
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates("Query", "_models"),
                (DataFetcher<List<String>>) env -> new ArrayList<>(schemaRegistry.getRegisteredModelTypes()));

        // Add _modelInfo introspection query
        queryTypeBuilder
            .field(newFieldDefinition()
                .name("_modelInfo")
                .description("Introspection query for model type information")
                .type(buildModelInfoType())
                .argument(GraphQLArgument.newArgument()
                        .name("model")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("Model type to introspect (esm, psm, asm, rdbms, ui)")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates("Query", "_modelInfo"),
                (DataFetcher<Map<String, Object>>) env -> {
                    String modelType = env.getArgument("model");
                    Optional<ModelSchema> schemaOpt = schemaRegistry.get(modelType);

                    if (schemaOpt.isEmpty() || !schemaOpt.get().isBound()) {
                        return null;
                    }

                    ModelSchema modelSchema = schemaOpt.get();
                    Map<String, Object> info = new HashMap<>();
                    info.put("modelType", modelType);
                    info.put("available", modelSchema.isAvailable());
                    info.put("supportsMutations", modelSchema.supportsMutations());

                    // Collect element types using getConcreteEClasses
                    List<Map<String, Object>> elementTypes = new ArrayList<>();
                    for (EClass eClass : (Iterable<EClass>) modelSchema.getConcreteEClasses()::iterator) {
                        Map<String, Object> typeInfo = new HashMap<>();
                        typeInfo.put("name", eClass.getName());
                        typeInfo.put("typeName", eClass.getName().toLowerCase());

                        // Collect attributes
                        List<Map<String, Object>> attributes = new ArrayList<>();
                        for (EAttribute attr : eClass.getEAllAttributes()) {
                            if (attr.isDerived() || attr.isTransient()) {
                                continue;
                            }
                            Map<String, Object> attrInfo = new HashMap<>();
                            attrInfo.put("name", attr.getName());
                            attrInfo.put("type", attr.getEAttributeType().getName());
                            attrInfo.put("many", attr.isMany());
                            attrInfo.put("required", attr.isRequired());
                            attributes.add(attrInfo);
                        }
                        typeInfo.put("attributes", attributes);

                        // Collect references
                        List<Map<String, Object>> references = new ArrayList<>();
                        for (EReference ref : eClass.getEAllReferences()) {
                            if (ref.isContainment() || ref.isDerived() || ref.isTransient()) {
                                continue;
                            }
                            Map<String, Object> refInfo = new HashMap<>();
                            refInfo.put("name", ref.getName());
                            refInfo.put("targetType", ref.getEReferenceType().getName());
                            refInfo.put("many", ref.isMany());
                            refInfo.put("required", ref.isRequired());
                            references.add(refInfo);
                        }
                        typeInfo.put("references", references);

                        elementTypes.add(typeInfo);
                    }
                    info.put("elementTypes", elementTypes);

                    // Add statistics using generic introspection
                    if (modelSchema.getResource() != null) {
                        Map<String, Object> stats = new HashMap<>();
                        int totalElements = (int) modelSchema.getFqnCollection().count();
                        stats.put("totalElements", totalElements);

                        // Count by type using getConcreteEClasses
                        Map<String, Integer> countByType = new HashMap<>();
                        for (EClass eClass : (Iterable<EClass>) modelSchema.getConcreteEClasses()::iterator) {
                            int count = (int) modelSchema.streamInstances(eClass).count();
                            countByType.put(eClass.getName(), count);
                        }
                        stats.put("elementsByType", countByType);

                        info.put("statistics", stats);
                    }

                    return info;
                });

        // Add trace query type if tracer is configured (traces load lazily on first query)
        if (tracer != null) {
            GraphQLObjectType traceQueryType = tracer.buildTraceQueryType(codeRegistryBuilder);
            queryTypeBuilder.field(newFieldDefinition()
                    .name("trace")
                    .description("Cross-model transformation tracing")
                    .type(traceQueryType)
                    .build());

            // Return non-null context for trace queries
            codeRegistryBuilder.dataFetcher(
                    coordinates("Query", "trace"),
                    (DataFetcher<Object>) env -> new Object()); // Dummy context, actual data fetchers are in TraceQuery
        }

        GraphQLObjectType queryType = queryTypeBuilder.build();

        // Create JSON scalar type for arbitrary JSON data
        GraphQLScalarType jsonScalar = GraphQLScalarType.newScalar()
                .name("JSON")
                .description("Arbitrary JSON value")
                .coercing(new Coercing<Object, Object>() {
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
                            for (ObjectField field : ((ObjectValue) input).getObjectFields()) {
                                map.put(field.getName(), convertAstToJava(field.getValue()));
                            }
                            return map;
                        } else if (input instanceof ArrayValue) {
                            List<Object> list = new ArrayList<>();
                            for (Value<?> value : ((ArrayValue) input).getValues()) {
                                list.add(convertAstToJava(value));
                            }
                            return list;
                        } else if (input instanceof StringValue) {
                            return ((StringValue) input).getValue();
                        } else if (input instanceof IntValue) {
                            return ((IntValue) input).getValue().intValue();
                        } else if (input instanceof FloatValue) {
                            return ((FloatValue) input).getValue().doubleValue();
                        } else if (input instanceof BooleanValue) {
                            return ((BooleanValue) input).isValue();
                        } else if (input instanceof NullValue) {
                            return null;
                        } else if (input instanceof EnumValue) {
                            return ((EnumValue) input).getName();
                        }
                        return input;
                    }
                })
                .build();

        // Build mutation type if ESM is available
        GraphQLObjectType mutationType = null;
        Optional<ModelSchema> esmForMutation = schemaRegistry.get("esm");
        if (esmForMutation.isPresent()) {
            EsmMutations esmMutations = new EsmMutations(esmForMutation.get());
            mutationType = esmMutations.buildMutationType(codeRegistryBuilder);
        }

        GraphQLCodeRegistry codeRegistry = codeRegistryBuilder.build();

        GraphQLSchema.Builder schemaBuilder = GraphQLSchema.newSchema()
                .query(queryType)
                .codeRegistry(codeRegistry)
                .additionalType(jsonScalar);

        if (mutationType != null) {
            schemaBuilder.mutation(mutationType);
        }

        schema = schemaBuilder.build();

        graphQL = GraphQL.newGraphQL(schema).build();
        schemaBuilt = true;

        LOG.debug("GraphQL schema built with {} model types", schemaRegistry.getRegisteredModelTypes().size());
    }

    /**
     * Builds a GraphQL query type for a specific model.
     * <p>
     * Generates type-specific GraphQL types from EClass metadata and provides:
     * - Type-specific queries (e.g., entityTypes, dataMembers)
     * - Where clause filtering with field operators
     * - Limit and offset pagination
     * - TotalCount field
     * - Hierarchical navigation via references
     * <p>
     * Registers data fetchers via the {@link GraphQLCodeRegistry.Builder}.
     *
     * @param modelType           the model type name
     * @param codeRegistryBuilder the code registry builder to register data fetchers
     * @return the built GraphQL object type
     */
    private GraphQLObjectType buildModelQueryType(String modelType, GraphQLCodeRegistry.Builder codeRegistryBuilder) {
        String typeName = modelType.toUpperCase() + "Query";

        GraphQLObjectType.Builder builder = newObject()
                .name(typeName)
                .description("Query type for " + modelType.toUpperCase() + " model");

        ModelSchema modelSchema = schemaRegistry.getOrThrow(modelType);

        // Track all type-specific GraphQL types we create (for reference resolution)
        Map<String, GraphQLObjectType> typeRegistry = new HashMap<>();

        // Add generic element type for backward compatibility
        GraphQLObjectType genericElementType = buildGenericElementType(modelType);

        // Build type-specific GraphQL types using getConcreteEClasses
        for (EClass eClass : (Iterable<EClass>) modelSchema.getConcreteEClasses()::iterator) {
            String eClassTypeName = eClass.getName().toLowerCase();
            String specificTypeName = buildSpecificTypeName(modelType, eClassTypeName);

            // Build the GraphQL type for this EClass
            GraphQLObjectType specificType = buildTypeFromEClass(modelType, eClass, specificTypeName, typeRegistry);
            typeRegistry.put(eClass.getName(), specificType);

            // Add query field for this type (e.g., "entitytypes", "datamembers")
            String pluralFieldName = pluralize(eClassTypeName);
            builder.field(newFieldDefinition()
                    .name(pluralFieldName)
                    .description("Query " + eClass.getName() + " elements")
                    .type(newObject()
                            .name(specificTypeName + "Connection")
                            .description("Connection wrapper for " + eClass.getName())
                            .field(newFieldDefinition()
                                    .name("items")
                                    .description("List of " + eClass.getName() + " elements")
                                    .type(GraphQLList.list(specificType))
                                    .build())
                            .field(newFieldDefinition()
                                    .name("totalCount")
                                    .description("Total count of matching elements")
                                    .type(GraphQLInt)
                                    .build())
                            .build())
                    .argument(GraphQLArgument.newArgument()
                            .name("where")
                            .type(buildWhereInputType(modelType, eClass))
                            .description("Filter conditions")
                            .build())
                    .argument(GraphQLArgument.newArgument()
                            .name("limit")
                            .type(GraphQLInt)
                            .description("Maximum number of items to return")
                            .build())
                    .argument(GraphQLArgument.newArgument()
                            .name("offset")
                            .type(GraphQLInt)
                            .defaultValueProgrammatic(0)
                            .description("Number of items to skip")
                            .build())
                    .build());

            // Capture eClass for lambda
            final EClass capturedEClass = eClass;

            // Register data fetcher for this type using generic introspection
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

                        // Stream elements using generic EMF introspection
                        Stream<Map<String, Object>> stream = streamInstancesAsMaps(modelSchema, capturedEClass);

                        // Apply where filters
                        if (where != null && !where.isEmpty()) {
                            stream = applyWhereFilters(stream, where);
                        }

                        // Collect to list for counting and slicing
                        List<Map<String, Object>> allItems = stream.collect(Collectors.toList());
                        int totalCount = allItems.size();

                        // Apply offset and limit
                        Stream<Map<String, Object>> resultStream = allItems.stream().skip(offset);
                        if (limit != null && limit > 0) {
                            resultStream = resultStream.limit(limit);
                        }

                        Map<String, Object> connection = new HashMap<>();
                        connection.put("items", resultStream.collect(Collectors.toList()));
                        connection.put("totalCount", totalCount);
                        return connection;
                    });
        }

        // Add generic elements field for backward compatibility
        builder.field(newFieldDefinition()
                .name("elements")
                .description("All elements in the " + modelType + " model (generic)")
                .type(GraphQLList.list(genericElementType))
                .argument(GraphQLArgument.newArgument()
                        .name("type")
                        .type(GraphQLString)
                        .description("Filter by element type name")
                        .build())
                .argument(GraphQLArgument.newArgument()
                        .name("fqnPattern")
                        .type(GraphQLString)
                        .description("Filter by FQN pattern (regex)")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates(typeName, "elements"),
                (DataFetcher<List<ElementRecord>>) env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    return fetchElements(env, modelType, schema);
                });

        // Add resolve field - resolve a single element by FQN
        builder.field(newFieldDefinition()
                .name("resolve")
                .description("Resolve an element by its FQN")
                .type(genericElementType)
                .argument(GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("The fully qualified name to resolve")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates(typeName, "resolve"),
                (DataFetcher<ElementRecord>) env -> {
                    String fqn = env.getArgument("fqn");
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    return schema.resolve(fqn)
                            .map(obj -> createElementRecord(obj, schema))
                            .orElse(null);
                });

        // Add fqns field - list all FQNs
        builder.field(newFieldDefinition()
                .name("fqns")
                .description("List all FQNs in the model")
                .type(GraphQLList.list(GraphQLString))
                .argument(GraphQLArgument.newArgument()
                        .name("pattern")
                        .type(GraphQLString)
                        .description("Filter by FQN pattern (regex)")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates(typeName, "fqns"),
                (DataFetcher<List<String>>) env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    String pattern = env.getArgument("pattern");
                    if (pattern != null && !pattern.isEmpty()) {
                        return schema.findByPattern(pattern).collect(Collectors.toList());
                    }
                    return schema.getFqnCollection().collect(Collectors.toList());
                });

        // Add count field
        builder.field(newFieldDefinition()
                .name("count")
                .description("Count elements in the model")
                .type(GraphQLInt)
                .argument(GraphQLArgument.newArgument()
                        .name("type")
                        .type(GraphQLString)
                        .description("Filter by element type name")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates(typeName, "count"),
                (DataFetcher<Integer>) env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    String typeNameFilter = env.getArgument("type");
                    return (int) schema.getFqnCollection()
                            .map(fqn -> schema.resolve(fqn).orElse(null))
                            .filter(Objects::nonNull)
                            .filter(obj -> typeNameFilter == null || obj.eClass().getName().equals(typeNameFilter))
                            .count();
                });

        return builder.build();
    }

    /**
     * Builds the ModelInfo type for introspection queries.
     */
    private GraphQLObjectType buildModelInfoType() {
        // TypeInfo type for element type information
        GraphQLObjectType typeInfoType = newObject()
                .name("TypeInfo")
                .description("Element type information")
                .field(newFieldDefinition()
                        .name("name")
                        .description("EClass name")
                        .type(GraphQLString)
                        .build())
                .field(newFieldDefinition()
                        .name("typeName")
                        .description("Lowercase type name")
                        .type(GraphQLString)
                        .build())
                .field(newFieldDefinition()
                        .name("attributes")
                        .description("List of attributes")
                        .type(GraphQLList.list(GraphQLTypeReference.typeRef("JSON")))
                        .build())
                .field(newFieldDefinition()
                        .name("references")
                        .description("List of references")
                        .type(GraphQLList.list(GraphQLTypeReference.typeRef("JSON")))
                        .build())
                .build();

        // StatisticsInfo type
        GraphQLObjectType statisticsInfoType = newObject()
                .name("StatisticsInfo")
                .description("Model statistics")
                .field(newFieldDefinition()
                        .name("totalElements")
                        .description("Total number of elements with FQNs")
                        .type(GraphQLInt)
                        .build())
                .field(newFieldDefinition()
                        .name("elementsByType")
                        .description("Count of elements by type")
                        .type(GraphQLTypeReference.typeRef("JSON"))
                        .build())
                .build();

        // ModelInfo type
        return newObject()
                .name("ModelInfo")
                .description("Model introspection information")
                .field(newFieldDefinition()
                        .name("modelType")
                        .description("Model type identifier")
                        .type(GraphQLString)
                        .build())
                .field(newFieldDefinition()
                        .name("available")
                        .description("Whether the model is available for queries")
                        .type(GraphQLBoolean)
                        .build())
                .field(newFieldDefinition()
                        .name("supportsMutations")
                        .description("Whether the model supports mutations")
                        .type(GraphQLBoolean)
                        .build())
                .field(newFieldDefinition()
                        .name("elementTypes")
                        .description("List of element types in the model")
                        .type(GraphQLList.list(typeInfoType))
                        .build())
                .field(newFieldDefinition()
                        .name("statistics")
                        .description("Model statistics")
                        .type(statisticsInfoType)
                        .build())
                .build();
    }

    /**
     * Builds a generic element type for GraphQL output.
     */
    private GraphQLObjectType buildGenericElementType(String modelType) {
        return newObject()
                .name(modelType.toUpperCase() + "Element")
                .description("Generic element from " + modelType + " model")
                .field(newFieldDefinition()
                        .name("fqn")
                        .type(GraphQLString)
                        .description("Fully qualified name")
                        .build())
                .field(newFieldDefinition()
                        .name("type")
                        .type(GraphQLString)
                        .description("Element type name (EClass)")
                        .build())
                .field(newFieldDefinition()
                        .name("name")
                        .type(GraphQLString)
                        .description("Element name (if available)")
                        .build())
                .field(newFieldDefinition()
                        .name("attributes")
                        .type(GraphQLTypeReference.typeRef("JSON"))
                        .description("All attributes as JSON")
                        .build())
                .build();
    }

    /**
     * Adds default ESM query fields at the root level for convenience.
     * <p>
     * Registers data fetchers via the {@link GraphQLCodeRegistry.Builder}.
     *
     * @param builder             the query type builder
     * @param esmSchema           the ESM model schema
     * @param codeRegistryBuilder the code registry builder to register data fetchers
     */
    private void addDefaultEsmFields(GraphQLObjectType.Builder builder,
                                     ModelSchema esmSchema,
                                     GraphQLCodeRegistry.Builder codeRegistryBuilder) {
        GraphQLObjectType elementType = buildGenericElementType("esm_default");

        // Add entities field - convenience for ESM EntityType
        builder.field(newFieldDefinition()
                .name("entities")
                .description("Query ESM entities (shortcut for esm.elements)")
                .type(GraphQLList.list(elementType))
                .argument(GraphQLArgument.newArgument()
                        .name("name")
                        .type(GraphQLString)
                        .description("Filter by entity name")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates("Query", "entities"),
                (DataFetcher<List<ElementRecord>>) env -> {
                    String nameFilter = env.getArgument("name");
                    return esmSchema.getFqnCollection()
                            .map(fqn -> esmSchema.resolve(fqn).orElse(null))
                            .filter(Objects::nonNull)
                            .filter(obj -> obj.eClass().getName().equals("EntityType"))
                            .filter(obj -> {
                                if (nameFilter == null) return true;
                                Object name = getAttributeValue(obj, "name");
                                return nameFilter.equals(name);
                            })
                            .map(obj -> createElementRecord(obj, esmSchema))
                            .collect(Collectors.toList());
                });

        builder.field(newFieldDefinition()
                .name("resolve")
                .description("Resolve an element by FQN (defaults to ESM)")
                .type(elementType)
                .argument(GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .build())
                .argument(GraphQLArgument.newArgument()
                        .name("model")
                        .type(GraphQLString)
                        .defaultValueProgrammatic("esm")
                        .description("Model to search in (default: esm)")
                        .build())
                .build());

        codeRegistryBuilder.dataFetcher(
                coordinates("Query", "resolve"),
                (DataFetcher<ElementRecord>) env -> {
                    String fqn = env.getArgument("fqn");
                    String model = env.getArgumentOrDefault("model", "esm");
                    ModelSchema schema = schemaRegistry.get(model).orElse(esmSchema);
                    return schema.resolve(fqn)
                            .map(obj -> createElementRecord(obj, schema))
                            .orElse(null);
                });
    }

    /**
     * Fetches elements based on query arguments.
     */
    private List<ElementRecord> fetchElements(DataFetchingEnvironment env,
                                              String modelType,
                                              ModelSchema schema) {
        String typeFilter = env.getArgument("type");
        String fqnPattern = env.getArgument("fqnPattern");

        return schema.getFqnCollection()
                .filter(fqn -> fqnPattern == null || matchesPattern(fqn, fqnPattern))
                .map(fqn -> schema.resolve(fqn).orElse(null))
                .filter(Objects::nonNull)
                .filter(obj -> typeFilter == null || obj.eClass().getName().equals(typeFilter))
                .map(obj -> createElementRecord(obj, schema))
                .collect(Collectors.toList());
    }

    /**
     * Creates an ElementRecord from an EObject for GraphQL output.
     * GraphQL-Java reads record fields directly via PropertyDataFetcher.
     */
    private ElementRecord createElementRecord(EObject obj, ModelSchema schema) {
        String fqn = schema.getFqn(obj).orElse(null);
        String type = obj.eClass().getName();
        String name = (String) getAttributeValue(obj, "name");

        // Build attributes map
        Map<String, Object> attributes = new LinkedHashMap<>();
        for (EAttribute attr : obj.eClass().getEAllAttributes()) {
            if (!attr.isDerived() && !attr.isTransient()) {
                Object value = obj.eGet(attr);
                if (value != null) {
                    if (value instanceof Enum<?>) {
                        attributes.put(attr.getName(), ((Enum<?>) value).name());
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
        EStructuralFeature feature = obj.eClass().getEStructuralFeature(attributeName);
        if (feature != null && feature instanceof EAttribute) {
            return obj.eGet(feature);
        }
        return null;
    }

    /**
     * Checks if an FQN matches a regex pattern.
     */
    private boolean matchesPattern(String fqn, String pattern) {
        return fqn.matches(pattern);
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
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(response);
        } catch (Exception e) {
            return "{\"data\":null,\"errors\":[{\"message\":\"" + message.replace("\"", "\\\"") + "\"}]}";
        }
    }

    /**
     * Context object passed to nested model queries.
     *
     * @param modelType the model type name
     * @param schema    the model schema instance
     */
    public record ModelContext(
        String modelType,
        ModelSchema schema
    ) {}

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
    private Map<String, Object> describeObject(EObject eObject, ModelSchema modelSchema) {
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
                if (attr.getEAttributeType().getInstanceClass() == String.class) {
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
                    List<String> fqns = targets.stream()
                        .map(modelSchema::getFqn)
                        .filter(Optional::isPresent)
                        .map(Optional::get)
                        .collect(Collectors.toList());
                    if (!fqns.isEmpty()) {
                        result.put(ref.getName(), fqns);
                    }
                } else {
                    modelSchema.getFqn((EObject) value).ifPresent(fqn ->
                        result.put(ref.getName(), fqn)
                    );
                }
            }
        }

        return result;
    }

    /**
     * Streams all instances of an EClass as Maps for GraphQL.
     */
    private Stream<Map<String, Object>> streamInstancesAsMaps(ModelSchema modelSchema, EClass eClass) {
        return modelSchema.streamInstances(eClass)
            .map(obj -> describeObject(obj, modelSchema));
    }

    /**
     * Builds a specific GraphQL type name from model type and element type.
     * Example: buildSpecificTypeName("esm", "entitytype") -> "ESM_EntityType"
     */
    private String buildSpecificTypeName(String modelType, String elementTypeName) {
        // Capitalize first letter of each word
        String[] parts = elementTypeName.split("(?=[A-Z])");
        String capitalized = Arrays.stream(parts)
                .map(s -> s.substring(0, 1).toUpperCase() + s.substring(1).toLowerCase())
                .collect(Collectors.joining());
        return modelType.toUpperCase() + "_" + capitalized;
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
     * Builds a GraphQL object type from an EClass.
     * Includes fields for all attributes and references.
     *
     * @param modelType    the model type name
     * @param eClass       the EClass to build from
     * @param typeName     the GraphQL type name
     * @param typeRegistry registry of already-built types for reference resolution
     * @return the built GraphQL object type
     */
    private GraphQLObjectType buildTypeFromEClass(String modelType, EClass eClass, String typeName,
                                                    Map<String, GraphQLObjectType> typeRegistry) {
        GraphQLObjectType.Builder typeBuilder = newObject()
                .name(typeName)
                .description(eClass.getName() + " from " + modelType + " model");

        // Add FQN field (always present)
        typeBuilder.field(newFieldDefinition()
                .name("fqn")
                .description("Fully qualified name")
                .type(GraphQLString)
                .build());

        // Add type field (always present)
        typeBuilder.field(newFieldDefinition()
                .name("type")
                .description("Element type name")
                .type(GraphQLString)
                .build());

        // Add fields for all attributes
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue; // Skip derived and transient attributes
            }

            GraphQLOutputType fieldType = mapEAttributeToGraphQLType(attr);
            String description = getEAnnotationValue(attr, "http://www.eclipse.org/emf/2002/GenModel", "documentation");
            if (description == null || description.isEmpty()) {
                description = attr.getName() + " attribute";
            }

            typeBuilder.field(newFieldDefinition()
                    .name(attr.getName())
                    .description(description)
                    .type(fieldType)
                    .build());
        }

        // Add fields for all references (as FQN strings or lists of FQN strings)
        for (EReference ref : eClass.getEAllReferences()) {
            if (ref.isContainment() || ref.isDerived() || ref.isTransient()) {
                continue; // Skip containment, derived, and transient references
            }

            String description = getEAnnotationValue(ref, "http://www.eclipse.org/emf/2002/GenModel", "documentation");
            if (description == null || description.isEmpty()) {
                description = "Reference to " + ref.getEReferenceType().getName();
            }

            // References are serialized as FQN strings (or list of FQN strings)
            GraphQLOutputType fieldType = ref.isMany()
                    ? GraphQLList.list(GraphQLString)
                    : GraphQLString;

            typeBuilder.field(newFieldDefinition()
                    .name(ref.getName())
                    .description(description)
                    .type(fieldType)
                    .build());
        }

        return typeBuilder.build();
    }

    /**
     * Maps an EAttribute to a GraphQL type.
     */
    private GraphQLOutputType mapEAttributeToGraphQLType(EAttribute attr) {
        EClassifier type = attr.getEAttributeType();
        GraphQLScalarType scalarType;

        // Map EMF types to GraphQL scalar types
        if (type.getName().equals("EString") || type.getName().equals("String")) {
            scalarType = GraphQLString;
        } else if (type.getName().equals("EInt") || type.getName().equals("Integer")) {
            scalarType = GraphQLInt;
        } else if (type.getName().equals("ELong") || type.getName().equals("Long")) {
            scalarType = GraphQLInt; // GraphQL doesn't have Long, use Int
        } else if (type.getName().equals("EBoolean") || type.getName().equals("Boolean")) {
            scalarType = GraphQLBoolean;
        } else if (type.getName().equals("EFloat") || type.getName().equals("Float")) {
            scalarType = GraphQLFloat;
        } else if (type.getName().equals("EDouble") || type.getName().equals("Double")) {
            scalarType = GraphQLFloat;
        } else if (type.getInstanceClass() != null && type.getInstanceClass().isEnum()) {
            // Enums are mapped to String
            scalarType = GraphQLString;
        } else {
            // Default to String for unknown types
            scalarType = GraphQLString;
        }

        // Wrap in list if many-valued
        if (attr.isMany()) {
            return GraphQLList.list(scalarType);
        }

        return scalarType;
    }

    /**
     * Gets an annotation value from an EModelElement.
     */
    private String getEAnnotationValue(EModelElement element, String source, String key) {
        EAnnotation annotation = element.getEAnnotation(source);
        if (annotation != null) {
            return annotation.getDetails().get(key);
        }
        return null;
    }

    /**
     * Builds a where input type for filtering.
     * Supports field operators like: name_eq, name_contains, name_startsWith, etc.
     */
    private GraphQLInputObjectType buildWhereInputType(String modelType, EClass eClass) {
        String typeName = buildSpecificTypeName(modelType, eClass.getName()) + "WhereInput";

        GraphQLInputObjectType.Builder builder = GraphQLInputObjectType.newInputObject()
                .name(typeName)
                .description("Filter conditions for " + eClass.getName());

        // Add FQN filters
        builder.field(GraphQLInputObjectField.newInputObjectField()
                .name("fqn_eq")
                .description("FQN equals")
                .type(GraphQLString)
                .build());
        builder.field(GraphQLInputObjectField.newInputObjectField()
                .name("fqn_contains")
                .description("FQN contains")
                .type(GraphQLString)
                .build());
        builder.field(GraphQLInputObjectField.newInputObjectField()
                .name("fqn_startsWith")
                .description("FQN starts with")
                .type(GraphQLString)
                .build());

        // Add filters for all string attributes
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient() || attr.isMany()) {
                continue;
            }

            EClassifier type = attr.getEAttributeType();
            String attrName = attr.getName();

            if (type.getName().equals("EString") || type.getName().equals("String")) {
                // String operators
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_eq")
                        .description(attrName + " equals")
                        .type(GraphQLString)
                        .build());
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_contains")
                        .description(attrName + " contains")
                        .type(GraphQLString)
                        .build());
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_startsWith")
                        .description(attrName + " starts with")
                        .type(GraphQLString)
                        .build());
            } else if (type.getName().equals("EBoolean") || type.getName().equals("Boolean")) {
                // Boolean operator
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_eq")
                        .description(attrName + " equals")
                        .type(GraphQLBoolean)
                        .build());
            } else if (type.getName().equals("EInt") || type.getName().equals("Integer") ||
                       type.getName().equals("ELong") || type.getName().equals("Long")) {
                // Numeric operators
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_eq")
                        .description(attrName + " equals")
                        .type(GraphQLInt)
                        .build());
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_gt")
                        .description(attrName + " greater than")
                        .type(GraphQLInt)
                        .build());
                builder.field(GraphQLInputObjectField.newInputObjectField()
                        .name(attrName + "_lt")
                        .description(attrName + " less than")
                        .type(GraphQLInt)
                        .build());
            }
        }

        return builder.build();
    }

    /**
     * Applies where filters to a stream of element maps.
     */
    private Stream<Map<String, Object>> applyWhereFilters(Stream<Map<String, Object>> stream,
                                                            Map<String, Object> where) {
        return stream.filter(item -> matchesWhereConditions(item, where));
    }

    /**
     * Checks if an item matches all where conditions.
     */
    private boolean matchesWhereConditions(Map<String, Object> item, Map<String, Object> where) {
        for (Map.Entry<String, Object> condition : where.entrySet()) {
            String key = condition.getKey();
            Object value = condition.getValue();

            if (value == null) {
                continue; // Skip null conditions
            }

            // Parse operator suffix (_eq, _contains, _startsWith, _gt, _lt)
            String fieldName;
            String operator;

            if (key.endsWith("_eq")) {
                fieldName = key.substring(0, key.length() - 3);
                operator = "eq";
            } else if (key.endsWith("_contains")) {
                fieldName = key.substring(0, key.length() - 9);
                operator = "contains";
            } else if (key.endsWith("_startsWith")) {
                fieldName = key.substring(0, key.length() - 11);
                operator = "startsWith";
            } else if (key.endsWith("_gt")) {
                fieldName = key.substring(0, key.length() - 3);
                operator = "gt";
            } else if (key.endsWith("_lt")) {
                fieldName = key.substring(0, key.length() - 3);
                operator = "lt";
            } else {
                continue; // Unknown operator, skip
            }

            Object itemValue = item.get(fieldName);
            if (!matchesOperator(itemValue, operator, value)) {
                return false; // Condition not met
            }
        }

        return true; // All conditions met
    }

    /**
     * Checks if a value matches an operator condition.
     */
    private boolean matchesOperator(Object itemValue, String operator, Object conditionValue) {
        if (itemValue == null) {
            return false;
        }

        switch (operator) {
            case "eq":
                return itemValue.equals(conditionValue);
            case "contains":
                if (itemValue instanceof String && conditionValue instanceof String) {
                    return ((String) itemValue).contains((String) conditionValue);
                }
                return false;
            case "startsWith":
                if (itemValue instanceof String && conditionValue instanceof String) {
                    return ((String) itemValue).startsWith((String) conditionValue);
                }
                return false;
            case "gt":
                if (itemValue instanceof Number && conditionValue instanceof Number) {
                    return ((Number) itemValue).doubleValue() > ((Number) conditionValue).doubleValue();
                }
                return false;
            case "lt":
                if (itemValue instanceof Number && conditionValue instanceof Number) {
                    return ((Number) itemValue).doubleValue() < ((Number) conditionValue).doubleValue();
                }
                return false;
            default:
                return false;
        }
    }
}
