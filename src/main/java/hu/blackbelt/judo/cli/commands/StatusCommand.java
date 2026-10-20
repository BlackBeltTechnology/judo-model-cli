package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.mutation.ModelChanges;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import hu.blackbelt.judo.cli.util.ManifestVersion;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Session state (tasks Slice 5e): unsaved edits, their intent, the unsaved model changes
 * (EMF Compare: saved file vs. in-memory), and whether the unsaved-edits overlay still matches
 * the model file on disk. Read-only; never runs git.
 */
@Command(
    name = "status",
    description = "Show unsaved edits, unsaved changes and overlay/base consistency",
    mixinStandardHelpOptions = true
)
public class StatusCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Option(names = { "--json" }, description = "Print JSON")
    private boolean json;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null || server.getLoadedEsmModel() == null) {
            err.println("error ESM model is not loaded");
            return 2;
        }
        Path model = server.getModelPath();
        EsmTransaction tx = server.getEsmTransaction();
        PersistenceThread persistence = server.getPersistenceThread();
        boolean dirty = (tx != null && tx.isDirty()) || (persistence != null && (persistence.isDirty()
            || persistence.dirtyFileExists()));
        String stale = PersistenceThread.checkOverlayBase(model);
        List<String> intent = tx == null ? List.of() : tx.allComments();
        List<String> changes;
        String changesError = null;
        try {
            changes = ModelChanges.sinceSaved(model, server.getLoadedEsmModel().getResource());
        } catch (Exception e) {
            changes = List.of();
            changesError = e.getMessage();
        }

        Map<String, Object> s = new LinkedHashMap<>();
        s.put("model", model.toString());
        s.put("cli", ManifestVersion.get());
        s.put("dirty", dirty);
        s.put("overlay", Files.exists(PersistenceThread.computeDirtyFilePath(model)));
        s.put("base", stale == null ? "match" : "mismatch");
        s.put("intent", intent);
        s.put("unsavedChanges", changes);
        if (changesError != null) s.put("changesError", changesError);

        if (json) {
            try {
                out.println(new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(s));
            } catch (Exception e) {
                err.println("error " + e.getMessage());
                return 1;
            }
            return 0;
        }
        out.println("model " + model);
        out.println("state " + (dirty ? "unsaved edits" : "clean") + (Boolean.TRUE.equals(s.get("overlay")) ? " (overlay on disk)" : ""));
        out.println("base " + s.get("base") + (stale == null ? "" : " - " + stale));
        if (!intent.isEmpty()) {
            out.println("intent");
            intent.forEach(i -> out.println("  " + i));
        }
        out.println("unsaved changes" + (changes.isEmpty() ? " none" : ""));
        changes.forEach(c -> out.println("  " + c));
        if (changesError != null) out.println("warn cannot compare with the saved file: " + changesError);
        if (dirty) out.println("fix save   # or: discard --force");
        return 0;
    }
}
