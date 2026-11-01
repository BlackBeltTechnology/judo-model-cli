package recon;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** {@code compare <reference> <rebuilt> [--volatile f] [--scope prefix]... [--limit N] [--dump-reference f]}: score line + differences; exit 0 = identical. */
public final class CompareMain {

    private CompareMain() {
    }

    public static void main(String[] args) throws Exception {
        System.exit(run(args, System.out));
    }

    static int run(String[] args, java.io.PrintStream out) throws Exception {
        if (args.length < 2) {
            out.println("usage: CompareMain <reference.model> <rebuilt.model> [--volatile f] [--scope p]... [--limit N]");
            return 2;
        }
        Path reference = Path.of(args[0]);
        Path rebuilt = Path.of(args[1]);
        Set<String> volatileFeatures = Set.of();
        List<String> scopes = new ArrayList<>();
        int limit = 200;
        Path dump = null;
        for (int i = 2; i < args.length; i++) {
            switch (args[i]) {
                case "--volatile" -> volatileFeatures = Canonical.parseVolatile(Files.readAllLines(Path.of(args[++i])));
                case "--scope" -> scopes.add(args[++i]);
                case "--limit" -> { int n = Integer.parseInt(args[++i]); limit = n <= 0 ? Integer.MAX_VALUE : n; }
                case "--dump-reference" -> dump = Path.of(args[++i]);
                default -> {
                    out.println("error unknown option " + args[i]);
                    return 2;
                }
            }
        }
        var refRes = Load.load(reference);
        Map<String, String> ref = scoped(Canonical.of(refRes, volatileFeatures), scopes);
        if (dump != null) Files.writeString(dump, Canonical.text(ref));
        var rebRes = Load.load(rebuilt);
        Map<String, String> reb = scoped(Canonical.of(rebRes, volatileFeatures), scopes);
        Map<String, String> defaults = new java.util.HashMap<>(Canonical.defaults(refRes));
        defaults.putAll(Canonical.defaults(rebRes));
        List<CanonicalDiff.Diff> diffs = new ArrayList<>(CanonicalDiff.diff(ref, reb, defaults));
        long equivalent = count(diffs, CanonicalDiff.Kind.EQUIVALENT);
        long missing = count(diffs, CanonicalDiff.Kind.MISSING);
        long changed = count(diffs, CanonicalDiff.Kind.CHANGED);
        long extra = count(diffs, CanonicalDiff.Kind.EXTRA);
        out.printf("score matched=%d missing=%d extra=%d changed=%d of=%d equivalent=%d %n",
            ref.size() - missing - changed, missing, extra, changed, ref.size(), equivalent);
        // real differences first, then equivalents (unset vs default / "")
        diffs.sort(java.util.Comparator.comparing(d -> d.kind() == CanonicalDiff.Kind.EQUIVALENT));
        diffs.stream().limit(limit).forEach(d -> out.println(d.line()));
        if (diffs.size() > limit) out.println("... " + (diffs.size() - limit) + " more");
        return missing + extra + changed == 0 ? 0 : 1;
    }

    private static Map<String, String> scoped(Map<String, String> c, List<String> scopes) {
        if (scopes.isEmpty()) return c;
        Map<String, String> out = new TreeMap<>();
        c.forEach((k, v) -> {
            if (scopes.stream().anyMatch(k::startsWith)) out.put(k, v);
        });
        return out;
    }

    private static long count(List<CanonicalDiff.Diff> d, CanonicalDiff.Kind k) {
        return d.stream().filter(x -> x.kind() == k).count();
    }
}
