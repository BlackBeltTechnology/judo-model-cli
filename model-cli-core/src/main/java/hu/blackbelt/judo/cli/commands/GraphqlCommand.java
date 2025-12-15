package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.MainCommand;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * Command for executing GraphQL queries against JUDO models.
 */
@Command(
    name = "graphql",
    description = "Execute GraphQL queries against JUDO models",
    mixinStandardHelpOptions = true
)
public class GraphqlCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(GraphqlCommand.class);

    @Parameters(
        index = "0",
        arity = "0..1",
        description = "GraphQL query string. If not provided, reads from stdin or --file."
    )
    private String query;

    @Option(
        names = { "--file", "-f" },
        description = "Read GraphQL query from file"
    )
    private File queryFile;

    @Option(
        names = { "--variables", "--vars" },
        description = "JSON string containing query variables"
    )
    private String variablesJson;

    @Option(
        names = { "--variables-file" },
        description = "Read variables from JSON file"
    )
    private File variablesFile;

    @Option(
        names = { "--operation", "-o" },
        description = "Operation name (for multi-operation documents)"
    )
    private String operationName;

    @Option(
        names = { "--schema" },
        description = "Print the GraphQL schema and exit"
    )
    private boolean printSchema;

    @Option(
        names = { "--introspect" },
        description = "Run introspection query and print result"
    )
    private boolean introspect;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
            // Get the schema registry
            ModelSchemaRegistry registry = getSchemaRegistry();
            if (registry == null || registry.isEmpty()) {
                LOG.error("No model schemas available. Please ensure models are loaded before querying.");
                return 1;
            }

            // Create the schema
            CrossModelSchema schema = new CrossModelSchema(registry);

            // Handle schema printing
            if (printSchema) {
                printGraphQLSchema(schema, registry);
                return 0;
            }

            // Handle introspection
            if (introspect) {
                return runIntrospection(schema);
            }

            // Get the query
            String graphqlQuery = resolveQuery();
            if (graphqlQuery == null || graphqlQuery.isBlank()) {
                LOG.error("No GraphQL query provided.");
                LOG.info("Usage: graphql \"{{ entities {{ fqn name }} }}\"");
                LOG.info("       graphql --file query.graphql");
                return 1;
            }

            // Get variables if provided
            Map<String, Object> variables = resolveVariables();

            // Execute the query
            String result = schema.execute(
                graphqlQuery,
                variables,
                operationName
            );
            LOG.info(result);

            return 0;
        } catch (Exception e) {
            LOG.error("GraphQL execution error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    /**
     * Resolves the GraphQL query from various sources.
     * Priority: parameter > file > stdin
     *
     * @return the GraphQL query string
     * @throws IOException if reading from file or stdin fails
     */
    private String resolveQuery() throws IOException {
        // First priority: command line parameter
        if (query != null && !query.isBlank()) {
            return query;
        }

        // Second priority: file
        if (queryFile != null) {
            return readFile(queryFile);
        }

        // Third priority: stdin (only if not a terminal)
        if (System.console() == null) {
            return readStdin();
        }

        return null;
    }

    /**
     * Resolves variables from JSON string or file.
     *
     * @return map of variables, or null if none provided
     * @throws IOException if reading fails
     */
    private Map<String, Object> resolveVariables() throws IOException {
        String json = null;

        if (variablesJson != null && !variablesJson.isBlank()) {
            json = variablesJson;
        } else if (variablesFile != null) {
            json = readFile(variablesFile);
        }

        if (json == null || json.isBlank()) {
            return null;
        }

        try {
            return objectMapper.readValue(
                json,
                new TypeReference<HashMap<String, Object>>() {}
            );
        } catch (Exception e) {
            throw new IOException(
                "Failed to parse variables JSON: " + e.getMessage(),
                e
            );
        }
    }

    /**
     * Reads content from a file.
     */
    private String readFile(File file) throws IOException {
        if (!file.exists()) {
            throw new IOException("File not found: " + file.getAbsolutePath());
        }

        StringBuilder content = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString().trim();
    }

    /**
     * Reads content from stdin.
     */
    private String readStdin() throws IOException {
        StringBuilder content = new StringBuilder();
        try (
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in)
            )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString().trim();
    }

    /**
     * Prints the GraphQL schema.
     */
    private void printGraphQLSchema(CrossModelSchema schema, ModelSchemaRegistry registry) {
        LOG.info("# JUDO Model CLI GraphQL Schema");
        LOG.info("#");
        LOG.info("# Available models: {}", String.join(", ", registry.getRegisteredModelTypes()));
        LOG.info("#");
        LOG.info("# Query examples:");
        LOG.info("#   {{ entities {{ fqn name }} }}  - Query ESM entities (default)");
        LOG.info("#   {{ psm {{ elements {{ fqn type }} }} }}  - Query PSM elements");
        LOG.info("#   {{ resolve(fqn: \"demo::Person\") {{ fqn type attributes }} }}");
        LOG.info("#   {{ _models }}  - List available models");
        LOG.info("");

        LOG.info("type Query {{");
        LOG.info("  # Default ESM queries");
        LOG.info("  entities(name: String): [Element]");
        LOG.info("  resolve(fqn: String!, model: String = \"esm\"): Element");
        LOG.info("  _models: [String]");
        LOG.info("");
        LOG.info("  # Model-specific queries (available for each loaded model)");
        for (String model : registry.getRegisteredModelTypes()) {
            LOG.info("  {}: {}Query", model, model.toUpperCase());
        }
        LOG.info("}}");
        LOG.info("");
        LOG.info("type Element {{");
        LOG.info("  fqn: String");
        LOG.info("  type: String");
        LOG.info("  name: String");
        LOG.info("  attributes: JSON");
        LOG.info("}}");
    }

    /**
     * Runs a GraphQL introspection query.
     */
    private int runIntrospection(CrossModelSchema schema) {
        String introspectionQuery = """
            {
              __schema {
                queryType { name }
                mutationType { name }
                types {
                  name
                  kind
                  fields {
                    name
                    type {
                      name
                      kind
                    }
                  }
                }
              }
            }
            """;

        String result = schema.execute(introspectionQuery);
        LOG.info(result);
        return 0;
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
     * Gets the query string.
     *
     * @return the query
     */
    public String getQuery() {
        return query;
    }

    /**
     * Gets the query file.
     *
     * @return the query file
     */
    public File getQueryFile() {
        return queryFile;
    }

    /**
     * Gets the operation name.
     *
     * @return the operation name
     */
    public String getOperationName() {
        return operationName;
    }
}
