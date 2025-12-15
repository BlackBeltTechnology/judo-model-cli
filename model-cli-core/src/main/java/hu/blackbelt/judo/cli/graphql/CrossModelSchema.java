package hu.blackbelt.judo.cli.graphql;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import graphql.schema.*;
import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.api.ModelSchema;
import org.eclipse.emf.ecore.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import static graphql.Scalars.*;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLObjectType.newObject;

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

    private final ModelSchemaRegistry schemaRegistry;
    private final ObjectMapper objectMapper;
    private final Map<String, GraphQLSchema> schemaCache;

    private GraphQL graphQL;
    private GraphQLSchema schema;
    private boolean schemaBuilt = false;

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
     * Note: This method builds the schema structure without loading models.
     * Models are loaded lazily when their fields are actually queried.
     */
    private void buildSchema() {
        LOG.debug("Building GraphQL schema for models: {}", schemaRegistry.getRegisteredModelTypes());

        GraphQLObjectType.Builder queryTypeBuilder = newObject().name("Query");

        // Build model-specific query types for each registered model
        for (String modelType : schemaRegistry.getRegisteredModelTypes()) {
            // Build the model query type structure (doesn't require the schema to be bound)
            GraphQLObjectType modelQueryType = buildModelQueryType(modelType);

            // Add nested model query (e.g., psm { ... }, rdbms { ... })
            // The data fetcher will trigger lazy loading when actually queried
            queryTypeBuilder.field(newFieldDefinition()
                    .name(modelType)
                    .type(modelQueryType)
                    .dataFetcher(env -> {
                        // Lazy load the model when queried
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
                    })
                    .build());
        }

        // Add default ESM fields at root level if ESM is available
        Optional<ModelSchema> esmSchemaOpt = schemaRegistry.get("esm");
        if (esmSchemaOpt.isPresent() && esmSchemaOpt.get().isBound()) {
            addDefaultEsmFields(queryTypeBuilder, esmSchemaOpt.get());
        }

        // Add introspection helpers
        queryTypeBuilder.field(newFieldDefinition()
                .name("_models")
                .description("List of available model types")
                .type(GraphQLList.list(GraphQLString))
                .dataFetcher(env -> new ArrayList<>(schemaRegistry.getRegisteredModelTypes()))
                .build());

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
                        return input;
                    }
                })
                .build();

        // Build mutation type if ESM is available
        GraphQLObjectType mutationType = null;
        Optional<ModelSchema> esmForMutation = schemaRegistry.get("esm");
        if (esmForMutation.isPresent()) {
            EsmMutations esmMutations = new EsmMutations(esmForMutation.get());
            mutationType = esmMutations.buildMutationType();
        }

        GraphQLSchema.Builder schemaBuilder = GraphQLSchema.newSchema()
                .query(queryType)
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
     * The data fetchers in this type will lazily load the model when queried.
     */
    private GraphQLObjectType buildModelQueryType(String modelType) {
        GraphQLObjectType.Builder builder = newObject()
                .name(modelType.toUpperCase() + "Query")
                .description("Query type for " + modelType.toUpperCase() + " model");

        // Add generic element type
        GraphQLObjectType elementType = buildGenericElementType(modelType);

        // Add elements field - returns all elements with FQNs
        builder.field(newFieldDefinition()
                .name("elements")
                .description("All elements in the " + modelType + " model")
                .type(GraphQLList.list(elementType))
                .argument(GraphQLArgument.newArgument()
                        .name("type")
                        .type(GraphQLString)
                        .description("Filter by element type name")
                        .build())
                .argument(GraphQLArgument.newArgument()
                        .name("fqnPattern")
                        .type(GraphQLString)
                        .description("Filter by FQN pattern (glob-style)")
                        .build())
                .dataFetcher(env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    return fetchElements(env, modelType, schema);
                })
                .build());

        // Add resolve field - resolve a single element by FQN
        builder.field(newFieldDefinition()
                .name("resolve")
                .description("Resolve an element by its FQN")
                .type(elementType)
                .argument(GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("The fully qualified name to resolve")
                        .build())
                .dataFetcher(env -> {
                    String fqn = env.getArgument("fqn");
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    return schema.resolve(fqn)
                            .map(obj -> createElementMap(obj, schema))
                            .orElse(null);
                })
                .build());

        // Add fqns field - list all FQNs
        builder.field(newFieldDefinition()
                .name("fqns")
                .description("List all FQNs in the model")
                .type(GraphQLList.list(GraphQLString))
                .argument(GraphQLArgument.newArgument()
                        .name("pattern")
                        .type(GraphQLString)
                        .description("Filter by FQN pattern (glob-style)")
                        .build())
                .dataFetcher(env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    String pattern = env.getArgument("pattern");
                    if (pattern != null && !pattern.isEmpty()) {
                        return schema.findByPattern(pattern).collect(Collectors.toList());
                    }
                    return schema.getFqnCollection().collect(Collectors.toList());
                })
                .build());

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
                .dataFetcher(env -> {
                    ModelSchema schema = schemaRegistry.getOrThrow(modelType);
                    String typeName = env.getArgument("type");
                    return (int) schema.getFqnCollection()
                            .map(fqn -> schema.resolve(fqn).orElse(null))
                            .filter(Objects::nonNull)
                            .filter(obj -> typeName == null || obj.eClass().getName().equals(typeName))
                            .count();
                })
                .build());

        return builder.build();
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
     */
    private void addDefaultEsmFields(GraphQLObjectType.Builder builder, ModelSchema esmSchema) {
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
                .dataFetcher(env -> {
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
                            .map(obj -> createElementMap(obj, esmSchema))
                            .collect(Collectors.toList());
                })
                .build());

        // Add resolve field at root level (defaults to ESM)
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
                .dataFetcher(env -> {
                    String fqn = env.getArgument("fqn");
                    String model = env.getArgumentOrDefault("model", "esm");
                    ModelSchema schema = schemaRegistry.get(model).orElse(esmSchema);
                    return schema.resolve(fqn)
                            .map(obj -> createElementMap(obj, schema))
                            .orElse(null);
                })
                .build());
    }

    /**
     * Fetches elements based on query arguments.
     */
    private List<Map<String, Object>> fetchElements(DataFetchingEnvironment env,
                                                      String modelType,
                                                      ModelSchema schema) {
        String typeFilter = env.getArgument("type");
        String fqnPattern = env.getArgument("fqnPattern");

        return schema.getFqnCollection()
                .filter(fqn -> fqnPattern == null || matchesPattern(fqn, fqnPattern))
                .map(fqn -> schema.resolve(fqn).orElse(null))
                .filter(Objects::nonNull)
                .filter(obj -> typeFilter == null || obj.eClass().getName().equals(typeFilter))
                .map(obj -> createElementMap(obj, schema))
                .collect(Collectors.toList());
    }

    /**
     * Creates a map representation of an EObject for GraphQL output.
     */
    private Map<String, Object> createElementMap(EObject obj, ModelSchema schema) {
        Map<String, Object> map = new LinkedHashMap<>();

        // Add FQN
        map.put("fqn", schema.getFqn(obj).orElse(null));

        // Add type
        map.put("type", obj.eClass().getName());

        // Add name if available
        Object name = getAttributeValue(obj, "name");
        map.put("name", name);

        // Add all attributes as JSON-like structure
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
        map.put("attributes", attributes);

        return map;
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
     * Checks if an FQN matches a glob pattern.
     */
    private boolean matchesPattern(String fqn, String pattern) {
        String regex = pattern
                .replace(".", "\\.")
                .replace("::", "::")
                .replace("*", ".*")
                .replace("?", ".");
        return fqn.matches(regex);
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
     */
    private static class ModelContext {
        private final String modelType;
        private final ModelSchema schema;

        public ModelContext(String modelType, ModelSchema schema) {
            this.modelType = modelType;
            this.schema = schema;
        }

        public String getModelType() {
            return modelType;
        }

        public ModelSchema getSchema() {
            return schema;
        }
    }
}
