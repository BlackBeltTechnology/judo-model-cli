package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.mutation.AirdMerge;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.mutation.ModelMerge;
import hu.blackbelt.judo.cli.mutation.ModelSnapshots;
import hu.blackbelt.judo.cli.mutation.MutationResult;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.runtime.EsmRepresentationMerge;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.Supplier;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * {@code merge <theirs> --base <base>}: three-way merge of a model copy (another worktree or
 * directory) into the loaded model as one unsaved editing step (model-merge spec, DECISIONS [53]).
 * Conflicts are reported with CLI fix commands; {@code --take <key>} / {@code --prefer theirs}
 * resolve them for theirs. Plain files in, no git.
 *
 * <p>Exit: 0 merged, no open conflicts; 4 merged with open conflicts (mine kept);
 * 2 rejected, nothing changed.
 */
@Command(
    name = "merge",
    description = "Merge a copy of this model (another worktree) into the loaded model; reports conflicts with fix commands (never runs git)",
    mixinStandardHelpOptions = true,
    footer = {
        "",
        "Examples:",
        "  merge ../wt-b/model/app.model --base /tmp/app-base.model",
        "  merge ../wt-b/model/app.model --base /tmp/app-base.model --dry-run",
        "  merge ../wt-b/model/app.model --base /tmp/app-base.model --take <key>[,<key>...]",
        "  merge ../wt-b/model/app.model --base /tmp/app-base.model --prefer theirs",
        "  merge ../wt-b/model/app.model --base /tmp/base/model/app.model --aird --dry-run",
        "",
        "--aird also merges the designer .aird files (written to mine's .aird at once; discard does not revert it).",
        "Exit codes: 0 merged, no open conflicts | 4 merged, open conflicts (mine kept) | 2 rejected",
    }
)
public class MergeCommand implements Callable<Integer> {

    /** Which side wins conflicts not named by --take. */
    public enum Mode { MINE, THEIRS }

    public static final int EXIT_OK = 0;
    public static final int EXIT_REJECTED = 2;
    public static final int EXIT_CONFLICTS = 4;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger ENGINE = LoggerFactory.getLogger("judo.engine.evl");

    @Spec
    CommandSpec spec;

    @Parameters(index = "0", arity = "0..1", paramLabel = "<theirs>",
        description = "The other copy of the model (its saved file)")
    String theirs;

    @Option(names = "--base", paramLabel = "<base>",
        description = "The common ancestor of both copies (the model file both copies started from)")
    String base;

    @Option(names = "--prefer", paramLabel = "mine|theirs", defaultValue = "mine",
        description = "Who wins conflicts not named by --take (default: mine)")
    String prefer;

    @Option(names = "--take", split = ",", paramLabel = "<key>",
        description = "Resolve these conflicts for theirs (keys from the conflict report)")
    List<String> take = new ArrayList<>();

    @Option(names = "--dry-run", description = "Report the merge and its conflicts, change nothing")
    boolean dryRun;

    @Option(names = "--json", description = "One JSON object on stdout")
    boolean json;

    @Option(names = "--aird", description = "Also merge the designer .aird files of the three copies")
    boolean aird;

    @Option(names = "--mine-aird", paramLabel = "<file.aird>",
        description = "Mine's .aird (default: the .aird next to the loaded model that links to it)")
    String mineAird;

    @Option(names = "--theirs-aird", paramLabel = "<file.aird>",
        description = "Theirs' .aird (default: the .aird next to <theirs> that links to it)")
    String theirsAird;

    @Option(names = "--base-aird", paramLabel = "<file.aird>",
        description = "Base's .aird (default: the .aird next to <base> that links to it)")
    String baseAird;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        Mode mode;
        try {
            mode = Mode.valueOf(prefer.toUpperCase());
        } catch (IllegalArgumentException e) {
            err.println("error --prefer " + prefer + " is not a mode");
            err.println("valid mine \u00b7 theirs");
            return EXIT_REJECTED;
        }
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null || server.getEsmTransaction() == null || server.getEsmSchema() == null) {
            err.println("error ESM model is not loaded");
            return EXIT_REJECTED;
        }
        GenericModelSchema schema = server.getEsmSchema();
        EsmTransaction tx = server.getEsmTransaction();
        Function<EObject, String> fqn = o -> schema.getFqn(o)
            .orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
        Supplier<List<String>> validator = () -> {
            try {
                schema.validate(ENGINE);
                return List.of();
            } catch (CliValidationException e) {
                return e.getErrors();
            } catch (Exception e) {
                return List.of("validation could not run: " + e.getMessage());
            }
        };
        server.getModelLock().lock();
        try {
            int stepsBefore = tx.comments().size();
            AirdMerge.Args airdArgs = aird || mineAird != null || theirsAird != null || baseAird != null
                ? new AirdMerge.Args(server.getModelPath(), mineAird, theirsAird, baseAird) : null;
            int exit = execute(out, err, tx, theirs, base, mode, Set.copyOf(take), dryRun, json, fqn, validator, airdArgs);
            if (!dryRun && tx.comments().size() != stepsBefore) {
                server.markDirty();
            }
            return exit;
        } finally {
            hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl.invalidateCurrentCache();
            server.getModelLock().unlock();
        }
    }

    /** The command without the daemon: loads/validates the inputs, merges, prints the report. */
    public static int execute(PrintWriter out, PrintWriter err, EsmTransaction tx, String theirsArg,
                              String baseArg, Mode mode, Set<String> take, boolean dryRun, boolean json,
                              Function<EObject, String> fqn, Supplier<List<String>> validator) {
        return execute(out, err, tx, theirsArg, baseArg, mode, take, dryRun, json, fqn, validator, null);
    }

    /** As above; with {@code aird} also merges the three copies' {@code .aird} files (aird-merge spec). */
    public static int execute(PrintWriter out, PrintWriter err, EsmTransaction tx, String theirsArg,
                              String baseArg, Mode mode, Set<String> take, boolean dryRun, boolean json,
                              Function<EObject, String> fqn, Supplier<List<String>> validator,
                              AirdMerge.Args aird) {
        if (theirsArg == null || theirsArg.isBlank()) {
            err.println("error <theirs> is required (the other copy of the model)");
            err.println("fix merge <theirs.model> --base <base.model>");
            return EXIT_REJECTED;
        }
        if (baseArg == null || baseArg.isBlank()) {
            err.println("error --base is required (the common ancestor of both copies)");
            err.println("fix merge " + theirsArg + " --base <the model file both copies started from>");
            return EXIT_REJECTED;
        }
        Resource theirsRes;
        Resource baseRes;
        try {
            theirsRes = load(theirsArg);
            baseRes = load(baseArg);
        } catch (Rejected r) {
            err.println(r.getMessage());
            return EXIT_REJECTED;
        }
        String mineRoot = rootId(tx.model().getResource());
        for (Map.Entry<String, Resource> input : List.of(Map.entry(theirsArg, theirsRes), Map.entry(baseArg, baseRes))) {
            if (!java.util.Objects.equals(mineRoot, rootId(input.getValue()))) {
                err.println("error " + input.getKey() + " is not a copy of the loaded model (root xmi:id differs)");
                err.println("fix merge only copies of the same model (worktree copies of one model file)");
                return EXIT_REJECTED;
            }
        }

        AirdMerge.Files3 airds = null;
        Path mineModelState = null;
        if (aird != null) {
            try {
                if (aird.mineModel() == null && aird.mineAird() == null) {
                    throw new IllegalArgumentException("error the loaded model has no file to find its .aird from"
                        + "\nfix pass it with --mine-aird <file.aird>");
                }
                airds = new AirdMerge.Files3(
                    AirdMerge.find(Path.of(baseArg), aird.baseAird(), "--base-aird"),
                    AirdMerge.find(aird.mineModel() == null ? Path.of(".") : aird.mineModel(), aird.mineAird(), "--mine-aird"),
                    AirdMerge.find(Path.of(theirsArg), aird.theirsAird(), "--theirs-aird"));
                // mine's model as the session holds it before the merge (incl. unsaved edits), for model causes
                mineModelState = Files.createTempFile("judo-merge-mine", ".model");
                Files.write(mineModelState, ModelSnapshots.bytes(tx.model().getResource()));
            } catch (IllegalArgumentException e) {
                err.println(e.getMessage());
                return EXIT_REJECTED;
            } catch (java.io.IOException e) {
                err.println("error cannot snapshot the loaded model: " + rootMessage(e));
                err.println("fix nothing was changed; retry");
                return EXIT_REJECTED;
            }
        }
        try {
            Set<String> modelTake = aird == null ? take : AirdMerge.modelKeys(take);
            ModelMerge.Options options = new ModelMerge.Options(theirsArg, baseArg, mode == Mode.THEIRS, modelTake, dryRun);
            int stepsBefore = tx.comments().size();
            ModelMerge.Report report;
            try {
                report = ModelMerge.run(tx, baseRes, theirsRes, options, fqn, validator);
            } catch (RuntimeException e) {
                err.println("error merge failed: " + rootMessage(e));
                err.println("fix nothing was changed; check both files with validate and retry");
                return EXIT_REJECTED;
            }
            EsmRepresentationMerge.RepresentationMergeReport airdReport = null;
            Set<String> mineModelIds = Set.of();
            if (airds != null) {
                try {
                    mineModelIds = AirdMerge.modelIds(mineModelState);
                    airdReport = AirdMerge.run(airds,
                        new EsmRepresentationMerge.ModelFiles(Path.of(baseArg), mineModelState, Path.of(theirsArg)),
                        mode == Mode.THEIRS, take, dryRun);
                } catch (java.io.IOException | RuntimeException e) {
                    if (tx.comments().size() > stepsBefore) {
                        tx.session().undo(); // keep "2 = nothing changed"
                    }
                    err.println("error aird merge failed: " + rootMessage(e));
                    err.println("fix nothing was changed; open and save the .aird files in the designer, or merge without --aird");
                    return EXIT_REJECTED;
                }
            }
            String takePrefix = "merge " + theirsArg + " --base " + baseArg + " --aird"
                + (aird == null ? "" : aird.explicitOptions());
            if (json) {
                Map<String, Object> root = jsonMap(report, theirsArg);
                if (airdReport != null) {
                    root.put("aird", AirdMerge.json(airdReport, airds.mine(), takePrefix, mineModelIds));
                }
                out.println(write(root));
            } else {
                print(out, report, theirsArg);
                if (airdReport != null) {
                    AirdMerge.print(out, airdReport, airds.mine(), takePrefix, dryRun, mineModelIds);
                }
            }
            boolean open = report.open() > 0 || (airdReport != null && airdReport.open() > 0);
            return open ? EXIT_CONFLICTS : EXIT_OK;
        } finally {
            if (mineModelState != null) {
                try {
                    Files.deleteIfExists(mineModelState);
                } catch (java.io.IOException e) {
                    // temp file; the OS cleans it up
                }
            }
        }
    }

    // --- output --------------------------------------------------------------------------

    private static void print(PrintWriter out, ModelMerge.Report report, String theirsArg) {
        MutationResult result = report.result();
        String prefix = result.isDryRun() ? "dry-run " : "";
        for (List<MutationResult.Change> changes : List.of(result.getCreated(), result.getChanged(), result.getRemoved())) {
            for (MutationResult.Change c : changes) {
                StringBuilder line = new StringBuilder(prefix).append(c.kind()).append(' ');
                if (c.eClass() != null) line.append(c.eClass()).append(' ');
                line.append(c.fqn());
                if (c.detail() != null) line.append(" (").append(c.detail()).append(')');
                out.println(line);
            }
        }
        out.println(prefix + "merged " + report.merged() + " changes from " + theirsArg);
        int n = 0;
        for (ModelMerge.Conflict c : report.conflicts()) {
            n++;
            String head = n + " " + c.kind() + (c.fqn() == null ? "" : " " + c.fqn())
                + (c.feature() == null ? "" : " " + c.feature());
            if (c.resolvedTheirs()) {
                out.println("resolved theirs " + head);
                continue;
            }
            out.println("conflict " + head);
            if ("validation".equals(c.kind())) {
                out.println("  finding " + c.mine());
                out.println("  fix    inspect:     validate --skip esm2ui,transform");
                continue;
            }
            out.println("  base   " + c.base());
            out.println("  mine   " + c.mine());
            out.println("  theirs " + c.theirs());
            out.println("  key    " + c.key());
            for (String fix : c.fixKeepMine()) out.println("  fix    keep mine:   " + fix);
            for (String fix : c.fixTakeTheirs()) out.println("  fix    take theirs: " + fix);
        }
        out.println("conflicts " + report.open());
        out.flush();
    }

    private static Map<String, Object> jsonMap(ModelMerge.Report report, String theirsArg) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("from", theirsArg);
        root.put("dryRun", report.result().isDryRun());
        root.put("merged", report.merged());
        root.put("changes", report.result().getSummary());
        List<Map<String, Object>> conflicts = new ArrayList<>();
        int n = 0;
        for (ModelMerge.Conflict c : report.conflicts()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ++n);
            m.put("key", c.key());
            m.put("kind", c.kind());
            m.put("fqn", c.fqn());
            m.put("feature", c.feature());
            m.put("base", c.base());
            m.put("mine", c.mine());
            m.put("theirs", c.theirs());
            m.put("fixKeepMine", c.fixKeepMine());
            m.put("fixTakeTheirs", c.fixTakeTheirs());
            m.put("resolved", c.resolvedTheirs() ? "theirs" : null);
            conflicts.add(m);
        }
        root.put("conflicts", conflicts);
        root.put("open", report.open());
        return root;
    }

    private static String write(Map<String, Object> root) {
        try {
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // --- inputs --------------------------------------------------------------------------

    private static final class Rejected extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Rejected(String message) {
            super(message);
        }
    }

    private static Resource load(String file) {
        Path path = Path.of(file).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            throw new Rejected("error " + file + " does not exist\nfix pass the saved model file of the other copy (save it there first)");
        }
        Resource resource;
        try {
            resource = ModelSnapshots.load(Files.readAllBytes(path), URI.createFileURI(path.toString()));
        } catch (Exception e) {
            throw new Rejected("error cannot load " + file + ": " + rootMessage(e) + "\nfix pass an ESM model file (*.model)");
        }
        if (resource.getContents().isEmpty() || !(resource.getContents().get(0) instanceof Model)) {
            throw new Rejected("error cannot load " + file + ": not an ESM model\nfix pass an ESM model file (*.model)");
        }
        return resource;
    }

    private static String rootId(Resource resource) {
        return resource.getContents().isEmpty() ? null : resource.getURIFragment(resource.getContents().get(0));
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}
