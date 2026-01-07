package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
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
        "  esm    - Entity Structure Model (source model)",
        "  psm    - Platform Specific Model (derived)",
        "  asm    - Architecture Specific Model (derived, Ecore)",
        "  rdbms  - Database schema model (derived)",
        "  ui     - User Interface model (derived)",
        "",
        "Examples:",
        "  # List all entity types in ESM",
        "  query esm EntityType",
        "",
        "  # Select specific fields",
        "  query esm EntityType --select fqn,name,createable",
        "",
        "  # Filter by attribute",
        "  query esm EntityType --where name=Person",
        "",
        "  # Query RDBMS tables",
        "  query rdbms RdbmsTable --select fqn,sqlName",
        "",
        "  # Query UI pages",
        "  query ui Page --select fqn,name",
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

            // Build and execute GraphQL query
            String graphqlQuery = buildGraphQLQuery(modelType, typeName);
            String result = schema.execute(graphqlQuery);
            spec.commandLine().getOut().println(result);

            return 0;
        } catch (Exception e) {
            LOG.error("Query execution error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Builds a GraphQL query from the simple query syntax.
     * Uses type-specific query fields (e.g., entitytypes) when filtering with --where,
     * as they support proper where input objects. Falls back to generic elements field
     * for simple queries without filtering.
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

        // Determine if we should use type-specific field (required for where clause or limit)
        boolean useTypeSpecific =
            (whereConditions != null && !whereConditions.isEmpty()) ||
            limit != null;

        if (useTypeSpecific) {
            // Use type-specific field which supports where input and limit
            // Field name is lowercase plural of type name (e.g., EntityType -> entitytypes)
            String fieldName = type.toLowerCase() + "s";
            graphql.append(fieldName);

            // Build arguments
            graphql.append("(");

            boolean hasArgs = false;

            // Build where input object if conditions exist
            if (whereConditions != null && !whereConditions.isEmpty()) {
                graphql.append("where: { ");
                String whereClause = whereConditions
                    .entrySet()
                    .stream()
                    .map(e -> formatWhereCondition(e.getKey(), e.getValue()))
                    .collect(Collectors.joining(", "));
                graphql.append(whereClause);
                graphql.append(" }");
                hasArgs = true;
            }

            // Add limit if specified
            if (limit != null) {
                if (hasArgs) {
                    graphql.append(", ");
                }
                graphql.append("limit: ").append(limit);
            }

            graphql.append(") { items { ");

            // Field selection
            if (selectFields != null && !selectFields.isEmpty()) {
                graphql.append(String.join(" ", selectFields));
            } else {
                graphql.append("fqn type name");
            }

            graphql.append(" } totalCount }");
        } else {
            // Use generic elements query (no filtering or limit support but works for all types)
            graphql.append("elements(type: \"").append(type).append("\") { ");

            // Field selection
            if (selectFields != null && !selectFields.isEmpty()) {
                graphql.append(String.join(" ", selectFields));
            } else {
                graphql.append("fqn type name");
            }

            graphql.append(" }");
        }

        graphql.append(" } }");

        return graphql.toString();
    }

    /**
     * Formats a where condition value, handling booleans and numbers without quotes.
     */
    private String formatWhereCondition(String key, String value) {
        // Boolean values (true/false) should not be quoted
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return key + "_eq: " + value.toLowerCase();
        }
        // Numeric values should not be quoted
        try {
            Double.parseDouble(value);
            return key + "_eq: " + value;
        } catch (NumberFormatException e) {
            // String values need quotes
            return key + "_eq: \"" + escapeGraphQL(value) + "\"";
        }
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
