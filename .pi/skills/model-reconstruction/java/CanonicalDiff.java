package recon;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Line diff of two canonical forms by key . */
public final class CanonicalDiff {

    public enum Kind { MISSING, EXTRA, CHANGED }

    /** One difference by canonical key. */
    public record Diff(Kind kind, String key, String reference, String rebuilt) {
        public String line() {
            return switch (kind) {
                case MISSING -> "missing " + key + "  reference=" + reference;
                case EXTRA -> "extra   " + key + "  rebuilt=" + rebuilt;
                case CHANGED -> "changed " + key + "  reference=" + reference + "  rebuilt=" + rebuilt;
            };
        }
    }

    private CanonicalDiff() {
    }

    public static List<Diff> diff(Map<String, String> reference, Map<String, String> rebuilt) {
        List<Diff> out = new ArrayList<>();
        TreeSet<String> keys = new TreeSet<>(reference.keySet());
        keys.addAll(rebuilt.keySet());
        for (String k : keys) {
            String a = reference.get(k);
            String b = rebuilt.get(k);
            if (a == null) {
                out.add(new Diff(Kind.EXTRA, k, null, b));
            } else if (b == null) {
                out.add(new Diff(Kind.MISSING, k, a, null));
            } else if (!a.equals(b)) {
                out.add(new Diff(Kind.CHANGED, k, a, b));
            }
        }
        return out;
    }
}
