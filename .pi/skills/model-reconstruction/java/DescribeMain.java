package recon;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;

/** {@code describe <reference> <scope-prefix>...}: readable element tree of the scoped part of a model. */
public final class DescribeMain {

    private static final Set<String> MEMBER_FEATURES = Set.of("attributes", "relations", "operations");

    private DescribeMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("usage: DescribeMain <reference.model> <scope-prefix>...");
            System.exit(2);
        }
        System.out.print(describe(Load.load(Path.of(args[0])), List.of(args).subList(1, args.length)));
    }

    static String describe(Resource reference, List<String> scopes) {
        TreeMap<String, String> canonical = Canonical.of(reference, Set.of());
        Map<EObject, String> paths = Canonical.paths(reference);
        StringBuilder sb = new StringBuilder();
        for (String path : paths.values()) {
            List<String[]> lines = new ArrayList<>();
            String type = null;
            for (Map.Entry<String, String> e : canonical.subMap(path + "|", path + "|\uffff").entrySet()) {
                if (scopes.stream().noneMatch(e.getKey()::startsWith)) continue;
                String feature = e.getKey().substring(path.length() + 1);
                if (feature.equals("@type")) {
                    type = e.getValue();
                } else {
                    lines.add(new String[] {feature, e.getValue()});
                }
            }
            if (type == null && lines.isEmpty()) continue;
            int depth = (int) path.chars().filter(c -> c == '/').count() - 1;
            String indent = "  ".repeat(Math.max(0, depth));
            sb.append(indent).append("- ").append(type == null ? "" : type.substring(type.indexOf(':') + 1) + " ")
                .append('`').append(readable(path)).append("`\n");
            for (String[] l : lines) {
                String value = l[1];
                if (value.startsWith("/") || value.startsWith("[/")) value = readableList(value);
                String feature = l[0].endsWith(".order") ? "order of " + l[0].substring(0, l[0].length() - 6) : l[0];
                sb.append(indent).append("    ").append(feature).append(": ").append(value.replace("\n", "\\n")).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * {@code /elements[entities]/elements[Order]/attributes[total]} → {@code entities::Order.total};
     * unnamed list items {@code terms[#0]} → {@code (unnamed terms 1)} so they never read like names.
     */
    static String readable(String path) {
        if (path.equals("/")) return "(model)";
        StringBuilder sb = new StringBuilder();
        for (String seg : path.substring(1).split("/(?![^\\[]*\\])")) {
            int b = seg.indexOf('[');
            String feature = b < 0 ? seg : seg.substring(0, b);
            String name = b < 0 ? null : seg.substring(b + 1, seg.length() - 1);
            String part = name == null ? "(" + feature + ")"
                : name.startsWith("#") ? "(unnamed " + feature + " " + (Integer.parseInt(name.substring(1)) + 1) + ")" : name;
            if (sb.length() > 0) sb.append(MEMBER_FEATURES.contains(feature) ? "." : "::");
            sb.append(part);
        }
        return sb.toString();
    }

    private static String readableList(String value) {
        if (!value.startsWith("[")) return readable(value);
        List<String> out = new ArrayList<>();
        for (String p : value.substring(1, value.length() - 1).split(", ")) out.add(p.startsWith("/") ? readable(p) : p);
        return out.toString();
    }
}
