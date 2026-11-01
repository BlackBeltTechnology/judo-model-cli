package recon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Line diff of two canonical forms by key . */
public final class CanonicalDiff {

    public enum Kind { MISSING, EXTRA, CHANGED, EQUIVALENT }

    /** One difference by canonical key. */
    public record Diff(Kind kind, String key, String reference, String rebuilt) {
        public String line() {
            return switch (kind) {
                case MISSING -> "missing " + key + "  reference=" + reference;
                case EXTRA -> "extra   " + key + "  rebuilt=" + rebuilt;
                case CHANGED -> "changed " + key + "  reference=" + reference + "  rebuilt=" + rebuilt;
                case EQUIVALENT -> "equiv   " + key + "  " + (reference == null ? "rebuilt=" + rebuilt + " (reference unset)"
                    : rebuilt == null ? "reference=" + reference + " (rebuilt unset)"
                    : "reference=" + reference + "  rebuilt=" + rebuilt + " (same member)");
            };
        }
    }

    private CanonicalDiff() {
    }

    public static List<Diff> diff(Map<String, String> reference, Map<String, String> rebuilt) {
        return diff(reference, rebuilt, Map.of());
    }

    /** Like {@link #diff(Map, Map)}; a one-sided attribute equal to its default (or "") is EQUIVALENT. */
    public static List<Diff> diff(Map<String, String> reference, Map<String, String> rebuilt, Map<String, String> defaults) {
        List<Diff> out = new ArrayList<>();
        TreeSet<String> keys = new TreeSet<>(reference.keySet());
        keys.addAll(rebuilt.keySet());
        for (String k : keys) {
            String a = reference.get(k);
            String b = rebuilt.get(k);
            if (a == null) {
                out.add(new Diff(isDefault(k, b, defaults) ? Kind.EQUIVALENT : Kind.EXTRA, k, null, b));
            } else if (b == null) {
                out.add(new Diff(isDefault(k, a, defaults) ? Kind.EQUIVALENT : Kind.MISSING, k, a, null));
            } else if (!a.equals(b)) {
                out.add(new Diff(sameMember(k, a, b) ? Kind.EQUIVALENT : Kind.CHANGED, k, a, b));
            }
        }
        return out;
    }

    /**
     * R24: a widget bound to a member or to the member's InheritedDataFeatureReference ({@code <member>/inherited})
     * is the same binding: the UI generator reads both through {@code getMember()}. Which one a model holds
     * depends on its edit history (Designer's purifyAttribute rebinds embedded-table columns/filters).
     */
    private static boolean sameMember(String key, String a, String b) {
        return (key.endsWith("|dataFeature") || key.endsWith("|relationFeature"))
            && (a.equals(b + "/inherited") || b.equals(a + "/inherited"));
    }

    private static boolean isDefault(String key, String value, Map<String, String> defaults) {
        String d = defaults.get(key);
        return d != null && (value.equals(d) || value.isEmpty());
    }
}
