package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared runner for the flat mutation commands (create/update/delete/move/relocate/fill).
 *
 * <p>Flat commands build the same GraphQL mutation the {@code graphql} path uses, but pass
 * every value as a variable (no string escaping; field report 0006). The document runs as
 * one {@code EsmEditingSession} step (DECISIONS [51]); {@code --dry-run} executes and undoes.
 *
 * <p>Output: {@code created|changed|removed <EClass> <fqn>} lines, or {@code error}/
 * {@code valid}/{@code fix} lines on stderr. {@code --json} prints the raw response.
 * Exit 0 = written (or would be, for a dry run); 2 = nothing written.
 */
final class FlatMutation {

    static final int EXIT_OK = 0;
    static final int EXIT_REJECTED = 2;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FlatMutation() {}

    /** Executes {@code document} with {@code variables}; {@code field} is the payload key. */
    static int run(
        PrintWriter out,
        PrintWriter err,
        String document,
        Map<String, Object> variables,
        String field,
        boolean dryRun,
        boolean json,
        boolean brief
    ) {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null || server.getCrossModelSchema() == null) {
            err.println("error ESM model is not loaded");
            return EXIT_REJECTED;
        }
        CrossModelSchema schema = server.getCrossModelSchema();
        String response;
        CrossModelSchema.DRY_RUN.set(dryRun);
        CrossModelSchema.COMMENT.set(comment(field, variables));
        try {
            response = schema.execute(document, variables);
        } finally {
            CrossModelSchema.DRY_RUN.remove();
            CrossModelSchema.COMMENT.remove();
        }
        try {
            int exit = report(out, err, MAPPER.readTree(response), field, dryRun, json, brief, response);
            if (exit == EXIT_OK && !json) {
                // advisory: iconName is free text, but an unknown name shows no icon in the app
                IconsCommand.warnings((Map<?, ?>) (variables.get("in") instanceof Map<?, ?> m ? m : null))
                    .forEach(w -> err.println("warn " + w));
            }
            return exit;
        } catch (Exception e) {
            err.println("error " + e.getMessage());
            return EXIT_REJECTED;
        }
    }

    /** Deterministic intent line for the step, in CLI form (e.g. {@code update Order --set name=Sale}). */
    @SuppressWarnings("unchecked")
    static String comment(String verb, Map<String, Object> variables) {
        StringBuilder sb = new StringBuilder(verb);
        Object fqn = variables.get("fqn");
        if (fqn != null) sb.append(' ').append(fqn);
        Object in = variables.get("in");
        if (in instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : ((Map<String, Object>) m).entrySet()) {
                sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
            }
        }
        for (Map.Entry<String, Object> e : variables.entrySet()) {
            if (!"fqn".equals(e.getKey()) && !"in".equals(e.getKey()) && e.getValue() != null
                && !Boolean.FALSE.equals(e.getValue())) {
                sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
            }
        }
        return sb.toString();
    }

    static int report(
        PrintWriter out,
        PrintWriter err,
        JsonNode root,
        String field,
        boolean dryRun,
        boolean json,
        boolean brief,
        String raw
    ) {
        JsonNode payload = root.path("data").path(field);
        boolean ok = !root.has("errors") && payload.path("success").asBoolean(false);
        if (json) {
            out.println(raw);
            return ok ? EXIT_OK : EXIT_REJECTED;
        }
        if (!ok) {
            for (JsonNode e : root.path("errors")) {
                err.println("error " + e.path("message").asText());
            }
            String message = payload.path("message").asText("");
            for (String line : message.split("\n")) {
                if (line.isBlank()) continue;
                err.println(line.matches("^(error|valid|fix|why) .*") ? line : "error " + line);
            }
            return EXIT_REJECTED;
        }
        String fqn = payload.has("fqn") ? payload.path("fqn").asText("")
            : payload.path("deletedFqn").asText("");
        if (brief) {
            out.println(fqn);
            return EXIT_OK;
        }
        JsonNode changes = root.path("changes");
        String prefix = dryRun ? "dry-run " : "";
        if (payload.hasNonNull("fromIndex")) {
            // move: the moved element itself, not the siblings EMF Compare sees shift (field report item 7)
            int from = payload.path("fromIndex").asInt();
            int to = payload.path("index").asInt();
            out.println(prefix + (from == to ? "unchanged " + fqn + " (index " + to + ")"
                : "moved " + fqn + " index " + from + " -> " + to));
            printValidation(err, root);
            return EXIT_OK;
        }
        int printed = 0;
        for (String kind : List.of("created", "changed", "removed")) {
            for (JsonNode c : changes.path(kind)) {
                StringBuilder line = new StringBuilder(prefix).append(kind).append(' ');
                if (c.has("eClass")) line.append(c.path("eClass").asText()).append(' ');
                line.append(c.path("fqn").asText());
                if (c.has("detail")) line.append(" (").append(c.path("detail").asText()).append(')');
                out.println(line);
                printed++;
            }
        }
        if (printed == 0) {
            out.println(prefix + "unchanged " + fqn);
        }
        printValidation(err, root);
        return EXIT_OK;
    }

    private static void printValidation(PrintWriter err, JsonNode root) {
        for (JsonNode finding : root.path("validation")) {
            for (String line : finding.asText().split("\n")) {
                if (!line.isBlank()) err.println("warn " + line.trim());
            }
        }
    }

    /**
     * Parses a CLI value: true/false become booleans, integers become ints, everything else
     * stays a string. Commas are kept: the server splits them only for list fields, so
     * {@code --set description="a, b"} keeps its comma while {@code --set members=a,b}
     * replaces the list.
     */
    static Object parseValue(String raw) {
        if (raw == null) return null;
        // R37: exactly "" is the empty string (as --help documents), also when no shell strips the quotes
        if ("\"\"".equals(raw)) return "";
        if ("true".equalsIgnoreCase(raw) || "false".equalsIgnoreCase(raw)) {
            return Boolean.parseBoolean(raw);
        }
        if (raw.matches("-?\\d+")) {
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                return raw;
            }
        }
        return raw;
    }

    /**
     * Re-types the scalar values of {@code slot} by the attribute types of {@code eClass} (finding 0019):
     * {@link #parseValue} guesses from the text alone, so {@code 0.001} stayed a string for a number field
     * and {@code 0} became a number for a string field. The mapping matches the GraphQL input types
     * ({@code EsmMutations.mapEAttributeToInputType}): string, boolean, integer, floating point; anything
     * else (enums, other data types) is text. Keys that are not attributes (references, connector fields,
     * routing, field ops) are left as they are.
     */
    static Map<String, Object> typed(org.eclipse.emf.ecore.EClass eClass, Map<String, Object> slot) {
        if (eClass == null) return slot;
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : slot.entrySet()) {
            Object value = e.getValue();
            if (eClass.getEStructuralFeature(e.getKey()) instanceof org.eclipse.emf.ecore.EAttribute attr
                    && !attr.isMany() && (value instanceof String || value instanceof Number || value instanceof Boolean)) {
                value = typedScalar(attr.getEAttributeType().getInstanceClass(), String.valueOf(value));
            }
            out.put(e.getKey(), value);
        }
        return out;
    }

    private static Object typedScalar(Class<?> type, String raw) {
        try {
            if (type == boolean.class || type == Boolean.class) {
                return "true".equalsIgnoreCase(raw) || "false".equalsIgnoreCase(raw) ? Boolean.parseBoolean(raw) : raw;
            }
            if (type == int.class || type == Integer.class || type == short.class || type == Short.class) {
                return Integer.parseInt(raw);
            }
            if (type == long.class || type == Long.class) {
                return Long.parseLong(raw);
            }
            if (type == double.class || type == Double.class || type == float.class || type == Float.class) {
                return Double.parseDouble(raw);
            }
        } catch (NumberFormatException notANumber) {
            return raw; // the GraphQL type check reports it with the field name
        }
        return raw;
    }

    /** Splits {@code key=value} strings, keeping commas inside the value. */
    static Map<String, Object> pairs(List<String> raw) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (raw == null) return map;
        for (String pair : raw) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException("expected key=value, got '" + pair + "'");
            }
            String key = pair.substring(0, eq);
            String value = pair.substring(eq + 1);
            if ("null".equals(value)) {
                // null and empty are different in JUDO (DECISIONS [44] issue 4)
                throw new IllegalArgumentException("error " + key + ": null is not a value\nfix --unset " + key);
            }
            map.put(key, parseValue(value));
        }
        return map;
    }

    /** Groups {@code key=value} list-op pairs into {@code { key: [values] }}. */
    static Map<String, Object> listOps(List<String> raw) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : pairs(raw).entrySet()) {
            List<Object> values = new ArrayList<>();
            for (String part : String.valueOf(e.getValue()).split(",")) {
                if (!part.isBlank()) values.add(part.trim());
            }
            map.put(e.getKey(), values);
        }
        return map;
    }

    /**
     * Resolves the EClass name of an element given as FQN, {@code id:<xmi:id>} or unique
     * short name. Returns null when not found; throws on an ambiguous short name.
     */
    static String resolveType(String ref) {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) return null;
        var esm = server.getModelSchemaRegistry().get("esm").orElse(null);
        if (esm == null) return null;
        org.eclipse.emf.ecore.EObject found = null;
        if (ref.startsWith("id:") && esm.getResource() != null) {
            found = esm.getResource().getEObject(ref.substring(3));
        } else {
            found = esm.resolveExact(ref).orElse(null);
            if (found == null && !ref.contains("::") && ref.contains(".")) {
                int dot = ref.indexOf('.');
                String ownerType = resolveType(ref.substring(0, dot));
                if (ownerType != null) {
                    String owner = ref.substring(0, dot);
                    org.eclipse.emf.ecore.EObject o = esm.resolve(owner).orElseGet(() -> esm.streamInstances(
                            org.eclipse.emf.ecore.EcorePackage.Literals.EOBJECT)
                        .filter(x -> x.eClass().getEStructuralFeature("name") != null
                            && owner.equals(x.eGet(x.eClass().getEStructuralFeature("name"))))
                        .findFirst().orElse(null));
                    if (o != null) {
                        found = esm.getFqn(o).flatMap(f -> esm.resolve(f + ref.substring(dot))).orElse(null);
                    }
                }
            } else if (found == null && !ref.contains("::")) {
                List<org.eclipse.emf.ecore.EObject> matches = esm.streamInstances(
                        org.eclipse.emf.ecore.EcorePackage.Literals.EOBJECT)
                    .filter(o -> o.eClass().getEStructuralFeature("name") != null
                        && ref.equals(o.eGet(o.eClass().getEStructuralFeature("name"))))
                    .toList();
                if (matches.size() > 1) {
                    throw new IllegalArgumentException("'" + ref + "' is ambiguous\nvalid " + matches.stream()
                        .map(m -> esm.getFqn(m).orElse("?")).collect(java.util.stream.Collectors.joining(" · ")));
                }
                found = matches.isEmpty() ? null : matches.get(0);
            }
        }
        return found == null ? null : found.eClass().getName();
    }

    static String camel(String pascal) {
        return pascal == null || pascal.isEmpty() ? pascal
            : Character.toLowerCase(pascal.charAt(0)) + pascal.substring(1);
    }
}
