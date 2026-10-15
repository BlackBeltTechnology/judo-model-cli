package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.util.EsmClassDiagram;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Kind;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Members;
import hu.blackbelt.judo.cli.util.MermaidFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Command for executing simple query syntax against JUDO models.
 */
@Command(
    name = "query",
    description = "Query models using simple syntax: query <model> <Type> --select fields --where filters",
    mixinStandardHelpOptions = true,
    footer = {
        "",
        "Available Models:",
        "  esm    - Editor Specific Model (source model)",
        "  psm    - Platform Specific Model (derived)",
        "  asm    - Architecture Specific Model (derived, Ecore)",
        "  rdbms  - Database schema model (derived)",
        "  ui     - User Interface model (derived)",
        "",
        "Filter Operators:",
        "  field=value           Exact match (eq)",
        "  field.eq=value        Exact match",
        "  field.contains=value  Contains substring",
        "  field.startsWith=val  Starts with prefix",
        "  field.endsWith=val    Ends with suffix",
        "  field.regex=pattern   Matches regex",
        "  field.icontains=val   Contains (case-insensitive)",
        "  field.istartsWith=val Starts with (case-insensitive)",
        "  field.iendsWith=val   Ends with (case-insensitive)",
        "  field.iregex=pattern  Regex (case-insensitive)",
        "",
        "Examples:",
        "  # List all entity types in ESM",
        "  query esm EntityType",
        "",
        "  # Select specific fields",
        "  query esm EntityType --select fqn,name,createable",
        "",
        "  # Filter by exact match",
        "  query esm EntityType --where name=Person",
        "",
        "  # Filter with operators",
        "  query esm EntityType --where name.endsWith=Type",
        "  query esm EntityType --where name.contains=Address",
        "  query esm EntityType --where \"name.regex=^User.*\"",
        "  query esm DataMember --where \"name.icontains=id,required=true\"",
        "",
        "  # Query RDBMS tables",
        "  query rdbms RdbmsTable --select fqn,sqlName",
        "",
        "  # Pagination with limit and offset",
        "  query esm EntityType --limit 10 --offset 20",
        "",
        "Note: Derived models (PSM, ASM, RDBMS, UI) are only available after building.",
    }
)
public class QueryCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        QueryCommand.class
    );

    @Spec
    CommandSpec spec;

    @Parameters(
        index = "0",
        description = "Model to query: esm, psm, asm, rdbms, ui"
    )
    private String model;

    @Parameters(
        index = "1",
        description = "Type name to query (e.g., EntityType, RdbmsTable, Page)"
    )
    private String typeName;

    @Option(
        names = { "--select", "-s" },
        description = "Comma-separated list of fields to select (e.g., fqn,name,createable)",
        split = ","
    )
    private List<String> selectFields;

    @Option(
        names = { "--where", "-w" },
        description = "Filter conditions as key=value pairs (e.g., name=Address,createable=true)",
        split = ","
    )
    private Map<String, String> whereConditions;

    @Option(
        names = { "-l", "--limit" },
        description = "Maximum number of results to return"
    )
    private Integer limit;

    @Option(
        names = { "-o", "--offset" },
        description = "Number of results to skip (for pagination)"
    )
    private Integer offset;

    /** Accepted on every command for a uniform surface (Slice 5e); this output is already JSON. */
    @Option(names = { "--json" }, description = "Output is JSON already (accepted for uniformity)")
    private boolean json;

    @Override
    public Integer call() {
        try {
            // Normalize model type to lowercase
            String modelType = model.toLowerCase();

            // Get the server's CrossModelSchema (includes tracer if available)
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null) {
                LOG.error(
                    "Server not initialized. Please ensure the server is running."
                );
                return 1;
            }

            CrossModelSchema schema = server.getCrossModelSchema();
            if (schema == null) {
                LOG.error(
                    "No model schemas available. Please ensure models are loaded before querying."
                );
                return 1;
            }

            ModelSchemaRegistry registry = server.getModelSchemaRegistry();

            // Check if the requested model type is available
            if (!registry.hasSchema(modelType)) {
                LOG.error("Model type '{}' is not available.", modelType);
                LOG.info(
                    "Available model types: {}",
                    String.join(", ", registry.getRegisteredModelTypes())
                );

                if (!modelType.equals("esm")) {
                    LOG.info(
                        "Note: Non-ESM models (PSM, ASM, RDBMS, UI) are only available after building."
                    );
                }
                return 1;
            }

            // Unknown type / field / operator: error + valid, exit 2 — never a GraphQL dump or [] (Slice 5e)
            String rejected = checkQuery(schema.getSchema(), modelType);
            if (rejected != null) {
                spec.commandLine().getErr().println(rejected);
                return 2;
            }

            // Build and execute GraphQL query
            String graphqlQuery = buildGraphQLQuery(modelType, typeName);
            String result = schema.execute(graphqlQuery);

            // Handle output based on --mermaid flag
            if (server.isMermaid()) {
                List<String> errors = MermaidFormatter.errors(result);
                if (!errors.isEmpty()) {
                    errors.forEach(m -> spec.commandLine().getErr().println("error " + m));
                    return 2;
                }
                String mermaidOutput = "esm".equals(modelType) && selectFields == null
                    ? esmDiagram(server, result) : null;
                if (mermaidOutput == null) {
                    mermaidOutput = MermaidFormatter.toMermaid(result);
                }
                if (server.isQuiet()) {
                    // Quiet mode: only Mermaid output (no JSON, no marker)
                    spec.commandLine().getOut().println(mermaidOutput);
                } else {
                    // Normal mode: JSON first, then marker, then Mermaid
                    spec.commandLine().getOut().println(result);
                    LOG.info("Mermaid diagram:");
                    spec.commandLine().getOut().println(mermaidOutput);
                }
            } else {
                spec.commandLine().getOut().println(result);
            }

            return 0;
        } catch (Exception e) {
            LOG.error("Query execution error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * ESM classes drawn from the model itself (same generator as {@code mermaid model}): the
     * result FQNs are resolved and drawn with members, relations and used enums. Null when the
     * result holds no drawable element (the JSON formatter is used instead).
     */
    static String esmDiagram(JudoModelServer server, String result) {
        try {
            var esm = server.getModelSchemaRegistry().getOrThrow("esm");
            List<EObject> elements = new ArrayList<>();
            new ObjectMapper().readTree(result).findValues("fqn").forEach(f -> {
                if (f.isTextual()) {
                    esm.resolve(f.asText()).filter(o -> EsmClassDiagram.kindOf(o) != null)
                        .ifPresent(elements::add);
                }
            });
            if (elements.isEmpty()) return null;
            var gen = new EsmClassDiagram(o -> esm.getFqn(o).orElse(o.eClass().getName()));
            var kinds = EnumSet.of(Kind.ENTITY,
                Kind.ENUM, Kind.TRANSFER,
                Kind.ACTOR);
            return gen.draw("query", new LinkedHashSet<>(elements), kinds,
                Members.TYPES).text().stripTrailing();
        } catch (Exception e) {
            LOG.debug("ESM diagram failed, using the JSON formatter: {}", e.getMessage());
            return null;
        }
    }

    /** Validates type, --select fields and --where field/operator against the live GraphQL schema. */
    private String checkQuery(graphql.schema.GraphQLSchema gql, String modelType) {
        var root = gql.getQueryType().getFieldDefinition(modelType);
        if (root == null || !(graphql.schema.GraphQLTypeUtil.unwrapAll(root.getType())
                instanceof graphql.schema.GraphQLObjectType modelQuery)) {
            return null;
        }
        String fieldName = pluralize(typeName.toLowerCase());
        var listField = modelQuery.getFieldDefinition(fieldName);
        if (listField == null) {
            List<String> types = modelQuery.getFieldDefinitions().stream()
                .map(f -> graphql.schema.GraphQLTypeUtil.unwrapAll(f.getType()))
                .filter(t -> t instanceof graphql.schema.GraphQLObjectType o && o.getFieldDefinition("items") != null)
                .map(t -> ((graphql.schema.GraphQLObjectType) t).getFieldDefinition("items").getType())
                .map(t -> graphql.schema.GraphQLTypeUtil.unwrapAll(t).getName())
                .map(n -> n.replaceFirst("^" + modelType.toUpperCase() + "_", ""))
                .sorted().distinct().toList();
            return "error " + modelType + " type '" + typeName + "' does not exist\nvalid " + capped(types, 40);
        }
        var page = (graphql.schema.GraphQLObjectType) graphql.schema.GraphQLTypeUtil.unwrapAll(listField.getType());
        var item = (graphql.schema.GraphQLObjectType) graphql.schema.GraphQLTypeUtil.unwrapAll(
            page.getFieldDefinition("items").getType());
        List<String> fields = item.getFieldDefinitions().stream().map(f -> f.getName()).sorted().toList();
        if (selectFields != null) {
            for (String s : selectFields) {
                if (item.getFieldDefinition(s) == null) {
                    return "error --select " + s + ": not a field of " + typeName + "\nvalid " + capped(fields, 60);
                }
            }
        }
        var whereArg = listField.getArgument("where");
        if (whereConditions != null && whereArg != null
                && graphql.schema.GraphQLTypeUtil.unwrapAll(whereArg.getType()) instanceof graphql.schema.GraphQLInputObjectType where) {
            List<String> filterable = where.getFieldDefinitions().stream().map(f -> f.getName()).sorted().toList();
            for (String key : whereConditions.keySet()) {
                String field = key;
                int dot = key.lastIndexOf('.');
                if (dot > 0) {
                    String op = key.substring(dot + 1);
                    if (!FILTER_OPERATORS.contains(op)) {
                        return "error --where " + key + ": unknown operator '" + op + "'\nvalid "
                            + String.join(" \u00b7 ", new java.util.TreeSet<>(FILTER_OPERATORS));
                    }
                    field = key.substring(0, dot);
                }
                if (where.getFieldDefinition(field) == null) {
                    return "error --where " + field + ": not a filterable field of " + typeName + "\nvalid "
                        + capped(filterable, 60);
                }
                var ops = graphql.schema.GraphQLTypeUtil.unwrapAll(where.getFieldDefinition(field).getType());
                String op = dot > 0 ? key.substring(dot + 1) : "eq";
                if (ops instanceof graphql.schema.GraphQLInputObjectType opType && opType.getFieldDefinition(op) == null) {
                    return "error --where " + key + ": operator '" + op + "' does not apply to " + field + "\nvalid "
                        + capped(opType.getFieldDefinitions().stream().map(f -> f.getName()).sorted().toList(), 20);
                }
            }
        }
        return null;
    }

    private static String capped(List<String> values, int cap) {
        String head = String.join(" \u00b7 ", values.subList(0, Math.min(cap, values.size())));
        return values.size() > cap ? head + " \u00b7 +" + (values.size() - cap) + " more" : head;
    }

    /**
     * Builds a GraphQL query from the simple query syntax.
     * Always uses type-specific query fields (e.g., entitytypes) which support
     * where input objects, limit, and offset.
     *
     * @param modelType the model type (esm, psm, asm, rdbms, ui)
     * @param type      the type name to query
     * @return the GraphQL query string
     */
    private String buildGraphQLQuery(String modelType, String type) {
        StringBuilder graphql = new StringBuilder();
        graphql.append("{ ");

        // Model selection (e.g., "esm" or "psm")
        graphql.append(modelType).append(" { ");

        // Use type-specific field which supports where input and limit
        // Field name is lowercase plural of type name (e.g., EntityType -> entitytypes)
        String fieldName = pluralize(type.toLowerCase());
        graphql.append(fieldName);

        // Build arguments
        boolean hasArgs = false;
        StringBuilder args = new StringBuilder();

        // Build where input object if conditions exist
        if (whereConditions != null && !whereConditions.isEmpty()) {
            args.append("where: { ");
            String whereClause = whereConditions
                .entrySet()
                .stream()
                .map(e -> formatWhereCondition(e.getKey(), e.getValue()))
                .collect(Collectors.joining(", "));
            args.append(whereClause);
            args.append(" }");
            hasArgs = true;
        }

        // Add limit if specified
        if (limit != null) {
            if (hasArgs) {
                args.append(", ");
            }
            args.append("limit: ").append(limit);
            hasArgs = true;
        }

        // Add offset if specified
        if (offset != null) {
            if (hasArgs) {
                args.append(", ");
            }
            args.append("offset: ").append(offset);
            hasArgs = true;
        }

        if (hasArgs) {
            graphql.append("(").append(args).append(")");
        }

        graphql.append(" { items { ");

        // Field selection
        if (selectFields != null && !selectFields.isEmpty()) {
            graphql.append(String.join(" ", selectFields));
        } else {
            graphql.append("fqn _type name");
        }

        graphql.append(" } totalCount }");

        graphql.append(" } }");

        return graphql.toString();
    }

    /**
     * Supported filter operators for the --where syntax.
     */
    private static final java.util.Set<String> FILTER_OPERATORS = java.util.Set.of(
        "eq", "contains", "startsWith", "endsWith", "regex",
        "icontains", "istartsWith", "iendsWith", "iregex",
        "gt", "gte", "lt", "lte"
    );

    /**
     * Formats a where condition using nested filter syntax.
     * <p>
     * Supports two formats:
     * <ul>
     *   <li>key=value → key: { eq: value }</li>
     *   <li>key.operator=value → key: { operator: value }</li>
     * </ul>
     * <p>
     * Handles booleans and numbers without quotes, strings with quotes.
     */
    private String formatWhereCondition(String key, String value) {
        // Check if key contains an operator (field.operator format)
        String field = key;
        String operator = "eq";

        int dotIndex = key.lastIndexOf('.');
        if (dotIndex > 0 && dotIndex < key.length() - 1) {
            String possibleOperator = key.substring(dotIndex + 1);
            if (FILTER_OPERATORS.contains(possibleOperator)) {
                field = key.substring(0, dotIndex);
                operator = possibleOperator;
            }
        }

        // Boolean values (true/false) should not be quoted
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return field + ": { " + operator + ": " + value.toLowerCase() + " }";
        }
        // Numeric values should not be quoted (only for numeric operators or eq)
        if (operator.equals("eq") || operator.equals("gt") || operator.equals("gte")
            || operator.equals("lt") || operator.equals("lte")) {
            try {
                Double.parseDouble(value);
                return field + ": { " + operator + ": " + value + " }";
            } catch (NumberFormatException e) {
                // Fall through to string handling
            }
        }
        // String values need quotes
        return field + ": { " + operator + ": \"" + escapeGraphQL(value) + "\" }";
    }

    /**
     * Pluralizes a word following standard English rules.
     * Handles words ending in s, ss, sh, ch, x, z by adding "es".
     *
     * @param word the singular word to pluralize
     * @return the pluralized form
     */
    private String pluralize(String word) {
        if (word == null || word.isEmpty()) {
            return word;
        }
        // Words ending in s, ss, sh, ch, x, z get "es"
        if (word.endsWith("s") || word.endsWith("sh") || word.endsWith("ch")
                || word.endsWith("x") || word.endsWith("z")) {
            return word + "es";
        }
        // Words ending in consonant + y: change y to ies
        if (word.endsWith("y") && word.length() > 1) {
            char beforeY = word.charAt(word.length() - 2);
            if (!isVowel(beforeY)) {
                return word.substring(0, word.length() - 1) + "ies";
            }
        }
        // Default: add s
        return word + "s";
    }

    /**
     * Checks if a character is a vowel.
     */
    private boolean isVowel(char c) {
        return "aeiouAEIOU".indexOf(c) >= 0;
    }

    /**
     * Gets the model type.
     *
     * @return the model type
     */
    public String getModel() {
        return model;
    }

    /**
     * Gets the type name.
     *
     * @return the type name
     */
    public String getTypeName() {
        return typeName;
    }

    /**
     * Gets the select fields.
     *
     * @return the select fields list
     */
    public List<String> getSelectFields() {
        return selectFields;
    }

    /**
     * Gets the where conditions.
     *
     * @return the where conditions map
     */
    public Map<String, String> getWhereConditions() {
        return whereConditions;
    }
}
