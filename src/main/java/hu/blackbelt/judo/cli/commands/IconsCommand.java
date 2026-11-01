package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * {@code icons [query]}: icon names the Designer's icon picker offers (Material Design Icons), searched
 * like the Designer's icon browser (name, alias or tag, case-insensitive). Also the advisory check for
 * {@code iconName}/{@code applicationIcon} inputs ({@link #warning}).
 */
@Command(
    name = "icons",
    description = "List icon names for iconName/applicationIcon (Material Design Icons, as the Designer's "
        + "icon picker); with a query: icons whose name, alias or tag contains it",
    mixinStandardHelpOptions = true
)
public class IconsCommand implements Callable<Integer> {

    /** Fields holding an icon name. */
    static final Set<String> ICON_FIELDS = Set.of("iconName", "applicationIcon");

    @Spec
    CommandSpec spec;

    @Parameters(arity = "0..1", paramLabel = "<query>", description = "Text to search in name, alias or tag")
    private String query;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        List<String> found = EsmUtils.searchIcons(query);
        found.forEach(out::println);
        if (found.isEmpty()) {
            spec.commandLine().getErr().println("error no icon matches '" + query + "'; similar: "
                + String.join(" · ", similar(query)));
            return 2;
        }
        return 0;
    }

    /**
     * Advisory warnings for icon fields set to a name the Designer does not know (the value is still written:
     * iconName is free text). {@code in} is the mutation's field → value map.
     */
    static List<String> warnings(Map<?, ?> in) {
        List<String> out = new ArrayList<>();
        if (in == null) return out;
        for (Map.Entry<?, ?> e : in.entrySet()) {
            if (!ICON_FIELDS.contains(String.valueOf(e.getKey())) || !(e.getValue() instanceof String v)) continue;
            String w = warning(String.valueOf(e.getKey()), v);
            if (w != null) out.add(w);
        }
        return out;
    }

    /** The warning for one icon field value, or {@code null} when empty or known. */
    static String warning(String field, String value) {
        if (value.isEmpty() || EsmUtils.isKnownIconName(value)) return null;
        List<String> similar = similar(value);
        return field + ": '" + value + "' is not a known icon (Material Design Icons; written anyway)"
            + (similar.isEmpty() ? "" : "; similar: " + String.join(" · ", similar))
            + " — list with: icons <query>";
    }

    /** Up to 5 known names close to {@code value}: by edit distance, then by search hits of its words. */
    static List<String> similar(String value) {
        if (value == null || value.isBlank()) return List.of();
        String v = value.toLowerCase();
        Set<String> result = new LinkedHashSet<>();
        EsmUtils.getIconNames().stream()
            .map(n -> Map.entry(n, distance(v, n)))
            .filter(e -> e.getValue() <= Math.max(1, v.length() / 4))
            .sorted(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
            .limit(5)
            .forEach(e -> result.add(e.getKey()));
        for (String word : v.split("[-_\\s]+")) {
            if (result.size() >= 5 || word.length() < 3) continue;
            EsmUtils.searchIcons(word).stream()
                .sorted(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()))
                .limit(5 - result.size())
                .forEach(result::add);
        }
        return new ArrayList<>(result).subList(0, Math.min(5, result.size()));
    }

    private static int distance(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 3) return Integer.MAX_VALUE;
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
