package hu.blackbelt.judo.cli.graphql;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Argument rules for {@code trace { forward / backward }}: model names, direction, chain trimming
 * and which derived elements are internal noise. Pure; no model access.
 *
 * <p>Pipeline: esm → psm → asm → rdbms, and esm → ui.
 */
final class TraceRules {

    static final List<String> MODELS = List.of("esm", "psm", "asm", "rdbms", "ui");
    private static final List<String> BACKEND = List.of("esm", "psm", "asm", "rdbms");

    /** Bookkeeping elements that drown real results (annotations, map entries, cardinality holders). */
    private static final Set<String> INTERNAL = Set.of(
        "EAnnotation", "EStringToStringMapEntry", "EGenericType", "Cardinality");

    /** A trace argument or availability problem; reported as a GraphQL error (exit 2). */
    static final class TraceException extends RuntimeException {
        TraceException(String message) {
            super(message);
        }
    }

    private TraceRules() {
    }

    /** Lower-cased model name; unknown names fail with the valid list. */
    static String model(String name) {
        String m = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (!MODELS.contains(m)) {
            throw new TraceException("unknown model '" + name + "' (valid: " + String.join(", ", MODELS) + ")");
        }
        return m;
    }

    /** Models from esm to {@code model}, in transformation order. */
    static List<String> pipeline(String model) {
        return "ui".equals(model) ? List.of("esm", "ui") : BACKEND.subList(0, BACKEND.indexOf(model) + 1);
    }

    static void checkForward(String source, String target) {
        if (source.equals(target) || !pipeline(target).contains(source)) {
            throw new TraceException("forward goes from a model to one derived from it"
                + " (esm → psm, asm, rdbms, ui; psm → asm, rdbms; asm → rdbms); for " + source + " → " + target
                + " use backward(fqn: ..., sourceModel: \"" + source + "\", targetModel: \"" + target + "\")");
        }
    }

    static void checkBackward(String source, String target) {
        if (!pipeline(source).contains(target)) {
            throw new TraceException("backward goes from a derived model to one it came from"
                + " (rdbms → asm, psm, esm; ui → esm); for " + source + " → " + target
                + " use forward(fqn: ..., sourceModel: \"" + source + "\", targetModel: \"" + target + "\")");
        }
    }

    /** Models a backward chain passes through: from {@code target} up to {@code source}. */
    static List<String> hopModels(String source, String target) {
        List<String> all = pipeline(source);
        return all.subList(all.indexOf(target), all.size());
    }

    static boolean internal(String eClassName) {
        return INTERNAL.contains(eClassName);
    }

    /** Last name segment of an FQN in any model's style ({@code ::}, {@code .}, {@code #}, {@code /}). */
    static String simpleName(String fqn) {
        int cut = -1;
        for (char c : new char[] {':', '.', '#', '/'}) {
            cut = Math.max(cut, fqn.lastIndexOf(c));
        }
        return fqn.substring(cut + 1);
    }
}
