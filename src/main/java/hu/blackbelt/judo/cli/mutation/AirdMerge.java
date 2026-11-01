package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge.ModelFiles;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge.Options;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge.Origin;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge.RepresentationConflict;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge.RepresentationMergeReport;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * {@code merge --aird} (aird-merge spec): finds each copy's designer {@code .aird}, merges the three
 * through {@link EsmRepresentationMerge} (which writes only mine's {@code .aird}) and renders the
 * report. Conflict keys are the helper's keys prefixed {@code aird:}.
 */
public final class AirdMerge {

    public static final String KEY_PREFIX = "aird:";

    /** The aird part of a merge: mine's model file plus optional explicit {@code .aird} paths. */
    public record Args(Path mineModel, String mineAird, String theirsAird, String baseAird) {
        /** Options to repeat in a fix line so it finds the same files. */
        public String explicitOptions() {
            StringBuilder sb = new StringBuilder();
            if (mineAird != null) sb.append(" --mine-aird ").append(mineAird);
            if (theirsAird != null) sb.append(" --theirs-aird ").append(theirsAird);
            if (baseAird != null) sb.append(" --base-aird ").append(baseAird);
            return sb.toString();
        }
    }

    /** The three {@code .aird} files. */
    public record Files3(Path base, Path mine, Path theirs) {
    }

    private static final Pattern MODEL_HREF = Pattern.compile("href=\"([^\"#]+\\.model)#");
    private static final int SEARCH_LEVELS = 3; // the model's directory and two parents

    private AirdMerge() {
    }

    /**
     * The {@code .aird} of the copy whose model is {@code modelFile}: {@code explicit} if given,
     * else the only {@code .aird} in the model's directory or up to two parents whose model links
     * resolve to {@code modelFile}.
     *
     * @throws IllegalArgumentException {@code error ...\nfix ...} when none or more than one is found
     */
    public static Path find(Path modelFile, String explicit, String option) {
        if (explicit != null) {
            Path path = Path.of(explicit).toAbsolutePath().normalize();
            if (!Files.isRegularFile(path)) {
                throw new IllegalArgumentException("error " + explicit + " does not exist\nfix pass the copy's .aird with "
                    + option + " <file.aird>");
            }
            return path;
        }
        Path given = modelFile.toAbsolutePath().normalize();
        Path model = real(given);
        List<Path> found = new ArrayList<>();
        Path directory = given.getParent();
        for (int level = 0; level < SEARCH_LEVELS && directory != null; level++, directory = directory.getParent()) {
            try (Stream<Path> files = Files.list(directory)) {
                for (Path aird : files.filter(f -> f.toString().endsWith(".aird") && Files.isRegularFile(f)).sorted().toList()) {
                    Path linked = linkedModel(aird);
                    if (linked != null && real(linked).equals(model)) {
                        found.add(aird);
                    }
                }
            } catch (IOException e) {
                // unreadable directory: not a candidate
            }
        }
        if (found.isEmpty()) {
            throw new IllegalArgumentException("error no .aird links to " + modelFile.toAbsolutePath().normalize()
                + "\nfix pass it with " + option + " <file.aird>");
        }
        if (found.size() > 1) {
            throw new IllegalArgumentException("error more than one .aird links to " + modelFile.toAbsolutePath().normalize()
                + ": " + found + "\nfix pass one with " + option + " <file.aird>");
        }
        return found.get(0);
    }

    /** The model file the {@code .aird} links to (its first model href), or null. */
    static Path linkedModel(Path aird) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(aird, StandardCharsets.UTF_8)) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Matcher matcher = MODEL_HREF.matcher(line);
                if (matcher.find()) {
                    String href = matcher.group(1);
                    if (href.contains(":")) {
                        return null; // platform:/ or other URI schemes: not a sibling file
                    }
                    return aird.getParent().resolve(href).normalize();
                }
            }
        }
        return null;
    }

    private static Path real(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            return path;
        }
    }

    /** {@code --take} keys meant for the aird, without the prefix. */
    public static Set<String> airdKeys(Set<String> take) {
        return take.stream().filter(k -> k.startsWith(KEY_PREFIX)).map(k -> k.substring(KEY_PREFIX.length()))
            .collect(Collectors.toUnmodifiableSet());
    }

    /** {@code --take} keys meant for the model. */
    public static Set<String> modelKeys(Set<String> take) {
        return take.stream().filter(k -> !k.startsWith(KEY_PREFIX)).collect(Collectors.toUnmodifiableSet());
    }

    /** Merges the three {@code .aird} files; mine's is written unless {@code dryRun}. */
    public static RepresentationMergeReport run(Files3 airds, ModelFiles models, boolean preferTheirs, Set<String> take,
                                                boolean dryRun) throws IOException {
        return EsmRepresentationMerge.merge(airds.base(), airds.mine(), airds.theirs(),
            new Options(preferTheirs, airdKeys(take), dryRun), models);
    }

    // --- output --------------------------------------------------------------------------

    /** Text report; {@code takePrefix} is the command a fix line appends {@code --take aird:<key>} to. */
    public static void print(PrintWriter out, RepresentationMergeReport report, Path mineAird, String takePrefix,
                             boolean dryRun, Set<String> mineModelIds) {
        String prefix = dryRun ? "dry-run " : "";
        Map<Origin, Integer> by = report.mergedByOrigin();
        out.println(prefix + "merged " + report.merged() + " aird changes (noise " + by.getOrDefault(Origin.NOISE, 0)
            + ", generated " + by.getOrDefault(Origin.GENERATED, 0) + ", user " + by.getOrDefault(Origin.USER, 0) + ")");
        int n = 0;
        for (RepresentationConflict c : report.conflicts()) {
            n++;
            String head = n + " " + kind(c) + " " + describe(c);
            if (c.resolvedTheirs()) {
                out.println("resolved theirs " + head);
                continue;
            }
            out.println("conflict " + head);
            out.println("  base   " + c.base());
            out.println("  mine   " + c.mine());
            out.println("  theirs " + c.theirs());
            if (c.modelElementId() != null) out.println("  model  " + c.modelElementId());
            if (c.modelCause() != null) out.println("  cause  " + c.modelCause());
            out.println("  key    " + KEY_PREFIX + c.key());
            out.println("  fix    keep mine:   nothing to do");
            out.println("  fix    take theirs: " + takeCommand(takePrefix, c));
        }
        for (String representation : report.refreshRequired()) {
            out.println("refresh " + representation);
        }
        int old = 0;
        for (EsmRepresentationMerge.DanglingLink link : report.danglingLinks()) {
            if (isNew(link, mineModelIds)) {
                out.println("dangling " + link.representation() + " " + link.elementId() + " -> " + link.modelElementId());
            } else {
                old++;
            }
        }
        if (old > 0) {
            out.println("already dangling " + old + " (links to model elements mine did not have before this merge)");
        }
        out.println(report.saved()
            ? "aird saved " + mineAird + " (discard does not revert it)"
            : "aird not written (dry run)");
        out.println("aird conflicts " + report.open());
        out.flush();
    }

    /** The {@code aird} object of the JSON report. */
    public static Map<String, Object> json(RepresentationMergeReport report, Path mineAird, String takePrefix,
                                           Set<String> mineModelIds) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("file", mineAird.toString());
        root.put("merged", report.merged());
        Map<String, Integer> byOrigin = new LinkedHashMap<>();
        for (Origin origin : Origin.values()) {
            byOrigin.put(origin.name().toLowerCase(), report.mergedByOrigin().getOrDefault(origin, 0));
        }
        root.put("mergedByOrigin", byOrigin);
        List<Map<String, Object>> conflicts = new ArrayList<>();
        int n = 0;
        for (RepresentationConflict c : report.conflicts()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ++n);
            m.put("key", KEY_PREFIX + c.key());
            m.put("kind", kind(c));
            m.put("representation", c.representation());
            m.put("elementType", c.elementType());
            m.put("feature", c.feature());
            m.put("base", c.base());
            m.put("mine", c.mine());
            m.put("theirs", c.theirs());
            m.put("modelElement", c.modelElementId());
            m.put("modelCause", c.modelCause());
            m.put("fixKeepMine", List.of());
            m.put("fixTakeTheirs", List.of(takeCommand(takePrefix, c)));
            m.put("resolved", c.resolvedTheirs() ? "theirs" : null);
            conflicts.add(m);
        }
        root.put("conflicts", conflicts);
        root.put("refresh", report.refreshRequired());
        List<Map<String, Object>> dangling = new ArrayList<>();
        for (EsmRepresentationMerge.DanglingLink link : report.danglingLinks()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("representation", link.representation());
            m.put("element", link.elementId());
            m.put("modelElement", link.modelElementId());
            m.put("modelCause", link.modelCause());
            m.put("new", isNew(link, mineModelIds));
            dangling.add(m);
        }
        root.put("dangling", dangling);
        root.put("saved", report.saved());
        root.put("open", report.open());
        return root;
    }

    /**
     * The {@code xmi:id}s of a model file. A dangling link is caused by this merge only when mine's
     * model had its element before; links that already pointed nowhere are summarised, not listed.
     */
    public static Set<String> modelIds(Path modelFile) throws IOException {
        Set<String> ids = new java.util.HashSet<>();
        Matcher matcher = Pattern.compile("xmi:id=\"([^\"]+)\"").matcher(Files.readString(modelFile, StandardCharsets.UTF_8));
        while (matcher.find()) {
            ids.add(matcher.group(1));
        }
        return ids;
    }

    private static boolean isNew(EsmRepresentationMerge.DanglingLink link, Set<String> mineModelIds) {
        return link.modelElementId() != null && mineModelIds.contains(link.modelElementId());
    }

    private static String takeCommand(String takePrefix, RepresentationConflict c) {
        return takePrefix + " --take " + KEY_PREFIX + c.key();
    }

    private static String kind(RepresentationConflict c) {
        return c.kind() == null ? "conflict" : c.kind().name().toLowerCase().replace('_', '-');
    }

    private static String describe(RepresentationConflict c) {
        StringBuilder sb = new StringBuilder();
        sb.append(c.representation() == null ? "(no representation)" : c.representation());
        if (c.elementType() != null) sb.append(' ').append(c.elementType());
        if (c.feature() != null) sb.append(' ').append(c.feature());
        return sb.toString();
    }
}
