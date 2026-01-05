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
 * <h3>Example Composite IDs</h3>
 * <pre>
 * Standard format (PSM, ASM, RDBMS):
 * (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table
 * 
 * UI format:
 * GenericUser/(esm/_2IsaQB8AEe6lzaZ1TR-WqQ)/Application
 * </pre>
 *
 * <h3>Extracted Chain (Standard)</h3>
 * <ul>
 *   <li>ESM: _8PafIHHSEe-ioL1NC0oO1A (rule: null - original element)</li>
 *   <li>PSM: (esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType (rule: EntityType)</li>
 *   <li>ASM: (psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass (rule: EntityClass)</li>
 *   <li>RDBMS: (asm/...)/Table (rule: Table)</li>
 * </ul>
 *
 * <h3>Extracted Chain (UI)</h3>
 * <ul>
 *   <li>ESM: _2IsaQB8AEe6lzaZ1TR-WqQ (rule: null - original element)</li>
 *   <li>UI: GenericUser/(esm/_2IsaQB8AEe6lzaZ1TR-WqQ)/Application (rule: Application)</li>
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
     *   <li>UI: GenericUser/(esm/_2IsaQB8AEe6lzaZ1TR-WqQ)/Application</li>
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

        // Handle UI format: ActorName/(esm/_id)/Rule
        // UI IDs don't start with '(' but contain '/(esm/' pattern
        if (!xmiId.startsWith("(")) {
            int esmStart = xmiId.indexOf("/(esm/");
            if (esmStart >= 0) {
                // Extract the (esm/_id)/... portion
                String esmPortion = xmiId.substring(esmStart + 1);
                
                // Parse the inner (esm/_id)/Rule portion
                List<TraceHop> innerHops = new ArrayList<>();
                parseRecursive(esmPortion, innerHops);
                
                // Add UI hop at the end
                innerHops.add(new TraceHop("ui", xmiId, extractUiRule(xmiId)));
                return innerHops;
            }
            // Simple ESM ID (no transformation chain)
            return Collections.singletonList(new TraceHop("esm", xmiId, null));
        }

        List<TraceHop> hops = new ArrayList<>();

        // Parse recursively from outermost to innermost, building the chain
        parseRecursive(xmiId, hops);

        return hops;
    }

    /**
     * Extracts the rule from a UI format xmi:id.
     * <p>
     * UI format: ActorName/(esm/_id)/Rule
     * The rule is the text after the last ')/' sequence.
     * </p>
     */
    private static String extractUiRule(String uiXmiId) {
        int lastCloseParen = uiXmiId.lastIndexOf(')');
        if (lastCloseParen >= 0 && lastCloseParen + 1 < uiXmiId.length() 
                && uiXmiId.charAt(lastCloseParen + 1) == '/') {
            return uiXmiId.substring(lastCloseParen + 2);
        }
        return null;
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
     * Handles both standard format and UI format:
     * <ul>
     *   <li>Standard: (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table → _8PafIHHSEe-ioL1NC0oO1A</li>
     *   <li>UI: GenericUser/(esm/_2IsaQB8AEe6lzaZ1TR-WqQ)/Application → _2IsaQB8AEe6lzaZ1TR-WqQ</li>
     * </ul>
     * </p>
     *
     * @param xmiId the composite xmi:id
     * @return the ESM base ID, or the original xmiId if not composite
     */
    public static String extractEsmId(String xmiId) {
        if (xmiId == null || xmiId.isEmpty()) {
            return xmiId;
        }
        
        List<TraceHop> hops = parseCompositeId(xmiId);
        if (hops.isEmpty()) {
            return xmiId;
        }
        // First hop is always ESM
        return hops.get(0).getXmiId();
    }

    /**
     * Extracts the xmi:id for a specific model type from a composite xmi:id.
     * <p>
     * This is useful for tracing from intermediate models (not just ESM).
     * </p>
     * <p>
     * Examples:
     * <ul>
     *   <li>extractIdForModel("(asm/(psm/(esm/_abc)/EntityType)/EntityClass)/Table", "psm") → "(esm/_abc)/EntityType"</li>
     *   <li>extractIdForModel("(asm/(psm/(esm/_abc)/EntityType)/EntityClass)/Table", "asm") → "(psm/(esm/_abc)/EntityType)/EntityClass"</li>
     *   <li>extractIdForModel("(asm/(psm/(esm/_abc)/EntityType)/EntityClass)/Table", "esm") → "_abc"</li>
     * </ul>
     * </p>
     *
     * @param xmiId the composite xmi:id to parse
     * @param modelType the model type to extract (esm, psm, asm, rdbms, ui)
     * @return the xmi:id for that model, or null if not found
     */
    public static String extractIdForModel(String xmiId, String modelType) {
        List<TraceHop> hops = parseCompositeId(xmiId);
        for (TraceHop hop : hops) {
            if (hop.getModelType().equalsIgnoreCase(modelType)) {
                return hop.getXmiId();
            }
        }
        return null;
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
