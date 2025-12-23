package hu.blackbelt.judo.cli.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Parses composite xmi:id strings to extract transformation chain information.
 * <p>
 * JUDO models use composite xmi:ids to encode the full transformation chain from ESM to derived models.
 * This parser extracts the chain of transformations and the rules that were applied.
 * </p>
 *
 * <h3>Example Composite ID</h3>
 * <pre>
 * (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table
 * </pre>
 *
 * <h3>Extracted Chain</h3>
 * <ul>
 *   <li>ESM: _8PafIHHSEe-ioL1NC0oO1A (rule: null - original element)</li>
 *   <li>PSM: (esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType (rule: EntityType)</li>
 *   <li>ASM: (psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass (rule: EntityClass)</li>
 *   <li>RDBMS: (asm/...)/Table (rule: Table)</li>
 * </ul>
 *
 * @see <a href="agent-docs/model/xmi-id-traceability.md">XMI ID Traceability Guide</a>
 */
public class XmiIdTracer {

    /**
     * Represents a single hop in the transformation chain.
     */
    public static class TraceHop {
        private final String modelType;
        private final String xmiId;
        private final String rule;

        public TraceHop(String modelType, String xmiId, String rule) {
            this.modelType = modelType;
            this.xmiId = xmiId;
            this.rule = rule;
        }

        public String getModelType() {
            return modelType;
        }

        public String getXmiId() {
            return xmiId;
        }

        public String getRule() {
            return rule;
        }

        @Override
        public String toString() {
            return "TraceHop{" +
                    "modelType='" + modelType + '\'' +
                    ", xmiId='" + xmiId + '\'' +
                    ", rule='" + rule + '\'' +
                    '}';
        }
    }

    /**
     * Parses a composite xmi:id and extracts the transformation chain.
     * <p>
     * Handles nested composite IDs like:
     * <ul>
     *   <li>Simple: _8PafIHHSEe-ioL1NC0oO1A (ESM original)</li>
     *   <li>PSM: (esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType</li>
     *   <li>ASM: (psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass</li>
     *   <li>RDBMS: (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table</li>
     * </ul>
     * </p>
     *
     * @param xmiId the composite xmi:id to parse
     * @return list of TraceHop objects from ESM (innermost) to target (outermost), or empty list if not a composite ID
     */
    public static List<TraceHop> parseCompositeId(String xmiId) {
        if (xmiId == null || xmiId.isEmpty()) {
            return Collections.emptyList();
        }

        // If it doesn't start with '(', it's a simple ESM ID
        if (!xmiId.startsWith("(")) {
            return Collections.singletonList(new TraceHop("esm", xmiId, null));
        }

        List<TraceHop> hops = new ArrayList<>();

        // Parse recursively from outermost to innermost, building the chain
        parseRecursive(xmiId, hops);

        return hops;
    }

    private static void parseRecursive(String xmiId, List<TraceHop> hops) {
        if (xmiId == null || xmiId.isEmpty()) {
            return;
        }

        // If it doesn't start with '(', it's a base ID (ESM)
        if (!xmiId.startsWith("(")) {
            hops.add(new TraceHop("esm", xmiId, null));
            return;
        }

        // Pattern: (modelPrefix/inner)/rule
        // Find the matching closing paren for the opening paren
        int depth = 0;
        int closingParen = -1;
        for (int i = 0; i < xmiId.length(); i++) {
            if (xmiId.charAt(i) == '(') {
                depth++;
            } else if (xmiId.charAt(i) == ')') {
                depth--;
                if (depth == 0) {
                    closingParen = i;
                    break;
                }
            }
        }

        if (closingParen == -1) {
            // Malformed
            return;
        }

        // Extract the part inside the outermost parens
        String inner = xmiId.substring(1, closingParen);

        // Extract the rule (text after )/)
        String rule = null;
        if (closingParen + 1 < xmiId.length() && xmiId.charAt(closingParen + 1) == '/') {
            rule = xmiId.substring(closingParen + 2);
        }

        // The model prefix is the first part before the first '/'
        int firstSlash = inner.indexOf('/');
        if (firstSlash <= 0) {
            // Malformed
            return;
        }

        String modelPrefix = inner.substring(0, firstSlash);
        String rest = inner.substring(firstSlash + 1);

        // Recursively parse the inner part (builds the chain from innermost out)
        parseRecursive(rest, hops);

        // Determine the target model type based on the prefix
        // The prefix tells us what the INNER model is, so the current level is the next one
        String targetModelType = getNextModelType(modelPrefix);

        // Add this level's hop
        hops.add(new TraceHop(targetModelType, xmiId, rule));
    }

    /**
     * Determines the target model type based on the source model prefix.
     * <p>
     * The pattern is: (sourceModel/...)/Rule
     * So if we see (esm/...) the target is PSM
     * If we see (psm/...) the target is ASM
     * If we see (asm/...) the target is RDBMS or UI
     * </p>
     */
    private static String getNextModelType(String sourcePrefix) {
        return switch (sourcePrefix.toLowerCase()) {
            case "esm" -> "psm";
            case "psm" -> "asm";
            case "asm" -> "rdbms";  // Could also be UI, but we can't tell from the prefix alone
            default -> "unknown";
        };
    }

    /**
     * Extracts just the ESM base ID from a composite xmi:id.
     * <p>
     * Example: (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table
     * Returns: _8PafIHHSEe-ioL1NC0oO1A
     * </p>
     *
     * @param xmiId the composite xmi:id
     * @return the ESM base ID, or the original xmiId if not composite
     */
    public static String extractEsmId(String xmiId) {
        List<TraceHop> hops = parseCompositeId(xmiId);
        if (hops.isEmpty()) {
            return xmiId;
        }
        // First hop is always ESM
        return hops.get(0).getXmiId();
    }

    /**
     * Determines the model type of the given xmi:id.
     * <p>
     * Examples:
     * <ul>
     *   <li>_8PafIHHSEe-ioL1NC0oO1A → "esm"</li>
     *   <li>(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType → "psm"</li>
     *   <li>(psm/...)/EntityClass → "asm"</li>
     *   <li>(asm/...)/Table → "rdbms"</li>
     * </ul>
     * </p>
     *
     * @param xmiId the xmi:id to analyze
     * @return the model type ("esm", "psm", "asm", "rdbms", "ui"), or "unknown"
     */
    public static String getModelType(String xmiId) {
        List<TraceHop> hops = parseCompositeId(xmiId);
        if (hops.isEmpty()) {
            return "unknown";
        }
        // Last hop is the current model type
        return hops.get(hops.size() - 1).getModelType();
    }
}
