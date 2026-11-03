package hu.blackbelt.judo.cli.mutation;

import java.util.Map;

/**
 * CLI field names vs EsmUtils authoring-API feature names (change esm-authoring-api-migration, D2).
 * Users only ever see the CLI names; every API call uses {@link #toApi}.
 */
public final class EsmFieldNames {

    private static final Map<String, String> TO_API = Map.of(
        "mapping", "mappedEntity", "input", "inputType", "output", "outputType");
    private static final Map<String, String> TO_CLI = Map.of(
        "mappedEntity", "mapping", "inputType", "input", "outputType", "output");

    private EsmFieldNames() {
    }

    public static String toApi(String cliName) {
        return TO_API.getOrDefault(cliName, cliName);
    }

    public static String toCli(String apiName) {
        return TO_CLI.getOrDefault(apiName, apiName);
    }
}
