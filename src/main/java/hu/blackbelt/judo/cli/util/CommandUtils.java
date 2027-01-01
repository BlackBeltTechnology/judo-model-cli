package hu.blackbelt.judo.cli.util;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;

/**
 * Shared utility methods for CLI commands.
 */
public final class CommandUtils {

    private CommandUtils() {
        // Utility class
    }

    /**
     * Gets the JudoModelServer instance.
     *
     * @return the server instance
     * @throws IllegalStateException if the server is not running
     */
    public static JudoModelServer getServer() {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            throw new IllegalStateException("Server not running");
        }
        return server;
    }

    /**
     * Gets the ModelSchemaRegistry from the server.
     *
     * @return the schema registry, or an empty registry if server is not running
     */
    public static ModelSchemaRegistry getSchemaRegistry() {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server != null) {
            return server.getModelSchemaRegistry();
        }
        return new ModelSchemaRegistry();
    }

    /**
     * Parses an attribute value, attempting to convert to appropriate types.
     *
     * @param value the string value
     * @return the parsed value (Boolean, Integer, Double, or String)
     */
    public static Object parseAttributeValue(String value) {
        if (value == null) {
            return null;
        }

        // Try boolean
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }

        // Try integer
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            // Not an integer
        }

        // Try double
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            // Not a double
        }

        // Return as string
        return value;
    }

    /**
     * Escapes special characters for GraphQL strings.
     *
     * @param value the value to escape
     * @return the escaped value
     */
    public static String escapeGraphQL(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r"); // a quoted GraphQL string cannot span lines
    }
}
