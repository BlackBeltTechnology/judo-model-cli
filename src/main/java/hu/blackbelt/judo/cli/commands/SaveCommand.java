package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.mutation.EsmTransaction;
import hu.blackbelt.judo.cli.mutation.ModelSnapshots;
import hu.blackbelt.judo.cli.mutation.ModelVersioning;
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
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Saves the in-memory ESM model and records it as a git version (DECISIONS [51]).
 *
 * <p>Phases, each reported on failure with a matching exit code (field report 0009/0014):
 * <ol>
 *   <li>serialize — the model is serialized in memory; nothing reaches disk on failure (exit 2)</li>
 *   <li>write — written to a temp file and moved over the model file (exit 3)</li>
 *   <li>commit — when the model is in a git work tree: commit message = session comments
 *       (intent) + {@code EsmModelCompare.summarize} (changes) (exit 4; file is written)</li>
 * </ol>
 * The editing session is flushed only after write and commit succeed.
 */
@Command(
    name = "save",
    description = "Save the in-memory model to its file and commit it to git with a generated message",
    mixinStandardHelpOptions = true
)
public class SaveCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Option(names = { "--no-commit" }, description = "Write the file but do not create a git commit")
    private boolean noCommit;

    @Option(names = { "-m", "--message" }, description = "Extra intent line for the commit message")
    private String message;

    private static void rebaseOverlay(Path modelPath) {
        Path base = PersistenceThread.computeBaseHashPath(modelPath);
        String hash = PersistenceThread.sha256(modelPath);
        try {
            if (Files.exists(PersistenceThread.computeDirtyFilePath(modelPath)) && hash != null) {
                Files.writeString(base, hash + "\n");
            }
        } catch (Exception ignored) {
            // a missing base record is accepted as a legacy overlay
        }
    }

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
                changes = ModelVersioning.changesSinceHead(modelPath, resource);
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
                err.println("error save failed in phase write: " + e.getMessage());
                err.println("fix the model file is unchanged; your edits are kept in memory");
                return 3;
            }
            // The written file is the new base of any overlay still pending (commit may fail).
            rebaseOverlay(modelPath);
            out.println("saved " + modelPath);

            if (!noCommit && ModelVersioning.inGitRepo(modelPath)) {
                List<String> intent = new java.util.ArrayList<>(tx != null ? tx.allComments() : List.of());
                if (message != null && !message.isBlank()) intent.add(0, message);
                if (changes.isEmpty()) {
                    out.println("unchanged no model changes since the last commit");
                } else {
                    ModelVersioning.GitResult r;
                    try {
                        r = ModelVersioning.commit(modelPath, ModelVersioning.commitMessage(intent, changes));
                    } catch (java.io.IOException e) {
                        r = new ModelVersioning.GitResult(1, e.getMessage());
                    }
                    if (!r.ok()) {
                        // session stays dirty and the overlay stays: rerunning save retries the commit
                        String why = r.out().trim().isEmpty() ? "git commit exited non-zero (a hook refused it?)" : r.out().trim();
                        err.println("error save failed in phase commit: " + why);
                        err.println("fix the file is saved and the session is still dirty; fix git and rerun save");
                        return 4;
                    }
                    out.println("committed " + changes.size() + " change(s)");
                }
            }
            // Clean only after both write and commit succeeded (tasks Slice 0c).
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
