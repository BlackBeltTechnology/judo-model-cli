package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import graphql.schema.idl.SchemaPrinter;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.util.MermaidFormatter;
import java.io.File;
import java.io.IOException;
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
        "  graphql '{ _models { name loaded } }'",
        "",
        "  # Count entities in ESM",
        "  graphql '{ esm { count(type: \"EntityType\") } }'",
        "",
        "  # List all entity types with their FQN and name",
        "  graphql '{ esm { entitytypes { items { fqn name } } } }'",
        "",
        "  # Query with where filter (nested filter syntax)",
        "  graphql '{ esm { entitytypes(where: {name: {eq: \"Address\"}}) { items { fqn } } } }'",
        "",
        "  # Query with pagination (limit and offset)",
        "  graphql '{ esm { entitytypes(limit: 10, offset: 20) { items { fqn name } totalCount } } }'",
        "",
        "  # Trace ESM element to target model",
        "  graphql '{ trace { forward(fqn: \"demo::entities::Person\", sourceModel: \"esm\", targetModel: \"rdbms\") { derivedElements { fqn type } } } }'",
        "",
        "  # Export full schema",
        "  graphql --schema",
        "",
        "  # Read query from file",
        "  graphql -f query.graphql",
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
        description = "GraphQL query string. If not provided, use --file to read from a file."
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

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Accepted on every command for a uniform surface (Slice 5e); this output is already JSON. */
    @Option(names = { "--json" }, description = "Output is JSON already (accepted for uniformity)")
    private boolean json;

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

            // Handle output based on --mermaid flag; a result with errors is never drawn
            // (the errors are reported below with exit 2)
            if (server.isMermaid() && MermaidFormatter.errors(result).isEmpty()) {
                String mermaidOutput = MermaidFormatter.toMermaid(result);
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
                // Output result to stdout (clean formatting)
                spec.commandLine().getOut().println(result);
            }

            // Honest exit code: GraphQL errors or any failed mutation payload → 2.
            var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(result);
            if (json.has("errors") && json.get("errors").size() > 0) {
                for (var e : json.get("errors")) {
                    String hint = validHint(schema.getSchema(), e.path("message").asText());
                    if (hint != null) spec.commandLine().getErr().println(hint);
                }
                return 2;
            }
            for (var payload : json.path("data")) {
                if (payload.isObject() && payload.has("success") && !payload.get("success").asBoolean()) {
                    return 2;
                }
            }
            return 0;
        } catch (Exception e) {
            LOG.error("GraphQL execution error: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    private static final java.util.regex.Pattern UNDEFINED_FIELD = java.util.regex.Pattern.compile(
        "Field '(\\w+)' in type '(\\w+)' is undefined");
    private static final java.util.regex.Pattern NOT_IN_INPUT = java.util.regex.Pattern.compile(
        "contains a field not in '(\\w+)': '(\\w+)'");

    /** {@code valid ...} for an undefined field or unknown input field, from the schema itself. */
    static String validHint(graphql.schema.GraphQLSchema gql, String message) {
        var m = UNDEFINED_FIELD.matcher(message);
        if (m.find() && gql.getType(m.group(2)) instanceof graphql.schema.GraphQLObjectType t) {
            return "valid " + join(t.getFieldDefinitions().stream().map(f -> f.getName()).sorted().toList());
        }
        m = NOT_IN_INPUT.matcher(message);
        if (m.find() && gql.getType(m.group(1)) instanceof graphql.schema.GraphQLInputObjectType t) {
            return "valid " + join(t.getFieldDefinitions().stream().map(f -> f.getName()).sorted().toList());
        }
        return null;
    }

    private static String join(java.util.List<String> names) {
        String head = String.join(" \u00b7 ", names.subList(0, Math.min(60, names.size())));
        return names.size() > 60 ? head + " \u00b7 +" + (names.size() - 60) + " more" : head;
    }


    /**
     * Resolves the GraphQL query from various sources.
     * Priority: parameter > file
     *
     * @return the GraphQL query string
     * @throws IOException if reading from file fails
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
     * Prints the GraphQL schema in SDL format using graphql-java's SchemaPrinter.
     */
    private void printGraphQLSchema(CrossModelSchema schema) {
        SchemaPrinter printer = new SchemaPrinter();
        spec.commandLine().getOut().println(printer.print(schema.getSchema()));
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
