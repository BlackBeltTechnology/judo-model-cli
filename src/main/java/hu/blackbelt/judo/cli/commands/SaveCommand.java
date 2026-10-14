package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.mutation.ModelSnapshots;
import hu.blackbelt.judo.cli.mutation.ModelChanges;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.Callable;
import org.eclipse.emf.ecore.resource.Resource;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * Saves the in-memory ESM model: the unsaved edits are merged into the model file.
 * The CLI never runs git — committing is the user's job.
 *
 * <p>Phases, each reported on failure with a matching exit code (field report 0009/0014):
 * <ol>
 *   <li>serialize — the model is serialized and compared with the saved file
 *       ({@code EsmModelCompare}); nothing reaches disk on failure (exit 2)</li>
 *   <li>write — written to a temp file and moved over the model file (exit 3)</li>
 * </ol>
 * The editing session is flushed only after the write succeeds.
 */
@Command(
    name = "save",
    description = "Save the in-memory model to its file (merges the unsaved edits; never runs git)",
    mixinStandardHelpOptions = true
)
public class SaveCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null || server.getLoadedEsmModel() == null) {
            err.println("error ESM model is not loaded");
            return 2;
        }
        PersistenceThread persistence = server.getPersistenceThread();
        Path modelPath = server.getModelPath();

        server.getModelLock().lock();
        try {
            Resource resource = server.getLoadedEsmModel().getResource();
            EsmTransaction tx = server.getEsmTransaction();

            byte[] bytes;
            List<String> changes;
            try {
                bytes = ModelSnapshots.bytes(resource);
                changes = ModelChanges.sinceSaved(modelPath, resource);
            } catch (Exception e) {
                err.println("error save failed in phase serialize: " + e.getMessage());
                err.println("fix nothing was written; check the validate output and retry");
                return 2;
            }

            try {
                Path tmp = Files.createTempFile(modelPath.toAbsolutePath().getParent(), ".judo-save", ".tmp");
                Files.write(tmp, bytes);
                Files.move(tmp, modelPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                err.println("error save failed in phase write: " + e.getClass().getSimpleName() + " " + e.getMessage());
                err.println("fix the model file is unchanged; your edits are kept in memory");
                return 3;
            }
            out.println("saved " + modelPath);
            if (changes.isEmpty()) {
                out.println("unchanged the file already had this state");
            } else {
                changes.forEach(c -> out.println("  " + c));
            }
            // Clean only after the write succeeded (tasks Slice 0c).
            if (persistence != null) {
                persistence.clearDirty();
                persistence.deleteDirtyFile();
            }
            if (tx != null) tx.flush();
            return 0;
        } finally {
            server.getModelLock().unlock();
        }
    }
}
