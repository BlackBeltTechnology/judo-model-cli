package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * Command for executing simple query syntax against JUDO models.
 */
@Command(
    name = "query",
    description = "Query models using simple syntax: model:package:Type --select fields --where filters",
    mixinStandardHelpOptions = true
)
public class QueryCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(QueryCommand.class);

    @Parameters(
        index = "0",
        description = "Query target in format: model:package:Type (e.g., esm:structure:EntityType)"
    )
    private String target;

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
        names = { "--count" },
        description = "Only return the count of matching elements"
    )
    private boolean countOnly;

    @Option(
        names = { "--limit", "-l" },
        description = "Limit the number of results"
    )
    private Integer limit;

    @Option(
        names = { "--offset", "-o" },
        description = "Skip the first N results"
    )
    private Integer offset;

    @Override
    public Integer call() {
        try {
            // Parse the target
            QueryTarget queryTarget = parseTarget(target);

            // Get the schema registry from the server
            ModelSchemaRegistry registry = getSchemaRegistry();
            if (registry == null || registry.isEmpty()) {
                LOG.error("No model schemas available. Please ensure models are loaded before querying.");
                return 1;
            }

            // Check if the requested model type is available
            String modelType = queryTarget.modelType;
            if (!registry.hasSchema(modelType)) {
                LOG.error("Model type '{}' is not available.", modelType);
                LOG.info("Available model types: {}", String.join(", ", registry.getRegisteredModelTypes()));

                if (!modelType.equals("esm")) {
                    LOG.info("Note: Non-ESM models (PSM, ASM, RDBMS, UI) are only available after building.");
                }
                return 1;
            }

            // Build and execute GraphQL query
            CrossModelSchema schema = new CrossModelSchema(registry);
            String graphqlQuery = buildGraphQLQuery(queryTarget);
            String result = schema.execute(graphqlQuery);
            LOG.info(result);

            return 0;
        } catch (IllegalArgumentException e) {
            LOG.error("Query parse error: {}", e.getMessage());
            LOG.info("Expected format: model:package:Type");
            LOG.info("Examples: esm:structure:EntityType, psm:structure:EntityType, rdbms:rdbms:RdbmsTable");
            return 1;
        } catch (Exception e) {
            LOG.error("Query execution error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Builds a GraphQL query from the simple query syntax.
     *
     * @param queryTarget the parsed query target
     * @return the GraphQL query string
     */
    private String buildGraphQLQuery(QueryTarget queryTarget) {
        StringBuilder graphql = new StringBuilder();
        graphql.append("{ ");

        // Model selection (e.g., "esm" or "psm")
        graphql.append(queryTarget.modelType).append(" { ");

        // Elements query with type filter
        graphql.append("elements(type: \"").append(queryTarget.typeName).append("\"");

        // Add filter if where conditions are provided
        if (whereConditions != null && !whereConditions.isEmpty()) {
            String filter = whereConditions.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(", "));
            graphql.append(", filter: \"").append(escapeGraphQLString(filter)).append("\"");
        }

        graphql.append(") { ");

        // Field selection
        if (selectFields != null && !selectFields.isEmpty()) {
            graphql.append(String.join(" ", selectFields));
        } else {
            // Default fields if none specified
            graphql.append("fqn type name");
        }

        graphql.append(" } } }");

        return graphql.toString();
    }

    /**
     * Escapes special characters in a GraphQL string value.
     */
    private String escapeGraphQLString(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Parses the target string into components.
     *
     * @param target the target string (e.g., "esm:structure:EntityType")
     * @return the parsed query target
     * @throws IllegalArgumentException if the format is invalid
     */
    private QueryTarget parseTarget(String target) {
        if (target == null || target.isBlank()) {
            throw new IllegalArgumentException("Target cannot be empty");
        }

        String[] parts = target.split(":");
        if (parts.length < 2) {
            throw new IllegalArgumentException(
                "Invalid target format. Expected: model:package:Type or model:Type"
            );
        }

        String modelType = parts[0].toLowerCase();
        String typeName;
        String packageName = null;

        if (parts.length == 2) {
            // model:Type format
            typeName = parts[1];
        } else {
            // model:package:Type format
            packageName = parts[1];
            typeName = parts[parts.length - 1];
        }

        return new QueryTarget(modelType, packageName, typeName);
    }

    /**
     * Gets the ModelSchemaRegistry from the server.
     */
    private ModelSchemaRegistry getSchemaRegistry() {
        MainCommand server = MainCommand.getInstance();
        if (server != null) {
            return server.getModelSchemaRegistry();
        }
        return new ModelSchemaRegistry();
    }

    /**
     * Gets the query target.
     *
     * @return the target string
     */
    public String getTarget() {
        return target;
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

    /**
     * Simple record to hold parsed query target components.
     */
    private static class QueryTarget {
        final String modelType;
        final String packageName;
        final String typeName;

        QueryTarget(String modelType, String packageName, String typeName) {
            this.modelType = modelType;
            this.packageName = packageName;
            this.typeName = typeName;
        }
    }
}
