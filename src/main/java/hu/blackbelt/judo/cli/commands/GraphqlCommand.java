package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import graphql.schema.idl.SchemaPrinter;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Command for executing GraphQL queries against JUDO models.
 */
@Command(
    name = "graphql",
    description = "Execute GraphQL queries against JUDO models",
    mixinStandardHelpOptions = true,
    footer = {
        "",
        "Examples:",
        "  # List available models",
        "  graphql '{ _models }'",
        "",
        "  # Count entities in ESM",
        "  graphql '{ esm { count(type: \"EntityType\") } }'",
        "",
        "  # List all entity types with their FQN and name",
        "  graphql '{ esm { list(type: \"EntityType\") { __fqn name } } }'",
        "",
        "  # Query with filter",
        "  graphql '{ esm { list(type: \"EntityType\", filter: \"name=Address\") { __fqn } } }'",
        "",
        "  # Query RDBMS tables",
        "  graphql '{ rdbms { list(type: \"RdbmsTable\", limit: 5) { __fqn sqlName } } }'",
        "",
        "  # Trace ESM element to RDBMS",
        "  graphql '{ trace { toRdbms(fqn: \"demo::entities::Person\") { rdbmsFqn } } }'",
        "",
        "  # Export full schema",
        "  graphql --schema",
        "",
        "  # Read query from file",
        "  graphql -f query.graphql",
        "",
        "  # Query with variables",
        "  graphql --vars '{\"type\": \"EntityType\"}' '{ esm { count(type: $type) } }'"
    }
)
public class GraphqlCommand implements Callable<Integer> {

    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(
        GraphqlCommand.class
    );

    @Spec
    CommandSpec spec;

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
        description = "Export the GraphQL schema in SDL format and exit"
    )
    private boolean exportSchema;

    @Option(
        names = { "--introspect" },
        description = "Run introspection query and print result"
    )
    private boolean introspect;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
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

            // Handle schema export (SDL format)
            if (exportSchema) {
                printGraphQLSchema(schema);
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

            // Output result to stdout (clean formatting)
            spec.commandLine().getOut().println(result);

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
        return Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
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
     * Prints the GraphQL schema in SDL format using graphql-java's SchemaPrinter.
     */
    private void printGraphQLSchema(CrossModelSchema schema) {
        SchemaPrinter printer = new SchemaPrinter();
        spec.commandLine().getOut().println(printer.print(schema.getSchema()));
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
        spec.commandLine().getOut().println(result);
        return 0;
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
