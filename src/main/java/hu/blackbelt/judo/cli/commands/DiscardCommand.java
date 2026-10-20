package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.io.PrintWriter;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command to discard unsaved changes and reload from the original file.
 *
 * <p>stdout: {@code discarded ...} / {@code derived ...} on success; {@code error} + {@code fix}
 * lines when it refuses (exit 1).
 */
@Command(
    name = "discard",
    description = "Discard unsaved changes and reload from original file",
    mixinStandardHelpOptions = true
)
public class DiscardCommand implements Callable<Integer> {

    @Spec
    private CommandSpec spec;

    @Option(
        names = { "-f", "--force" },
        description = "Skip confirmation prompt"
    )
    private boolean force;

    @Option(
        names = { "-d", "--derived" },
        description = "Reset derived models: Maven build output (generated-resources/model/), then transform output (cli-generated/); --from <dir> takes that directory first"
    )
    private boolean derived;

    @Option(names = { "--from" }, paramLabel = "<dir>",
        description = "With --derived: reload derived models from this directory (e.g. transform output)")
    private java.nio.file.Path from;

    @Option(names = { "-a", "--all" }, description = "Discard unsaved ESM edits AND reset derived models (accepts --from)")
    private boolean all;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            out.println("error server not initialized");
            return 1;
        }
        String cli = "judo-cli -m " + server.getModelPath();

        // Stale overlay (model load refused): drop the overlay and load the model file.
        if (server.getModelLoadError() != null) {
            if (!force) {
                out.println("error unsaved edits were made on a different model file");
                out.println("fix " + cli + " discard --force");
                return 1;
            }
            try {
                server.recoverFromStaleOverlay();
                out.println("discarded stale unsaved edits; loaded " + server.getModelPath());
                return 0;
            } catch (Exception e) {
                out.println("error failed to discard stale edits: " + e.getMessage());
                return 1;
            }
        }

        PersistenceThread persistence = server.getPersistenceThread();
        if (persistence == null) {
            out.println("error persistence not available");
            return 1;
        }

        if (from != null && !derived && !all) {
            out.println("error --from requires --derived (or --all)");
            out.println("fix " + cli + " discard --derived --force --from " + from);
            return 1;
        }
        if (all) {
            if (!force) {
                out.println("error discard --all drops unsaved edits and resets derived models; confirm with --force");
                out.println("fix " + cli + " discard --all --force" + (from != null ? " --from " + from : ""));
                return 1;
            }
            server.getModelLock().lock();
            try {
                server.reloadModel();
                persistence.clearDirty();
                persistence.deleteDirtyFile();
                if (server.getEsmTransaction() != null) server.getEsmTransaction().flush();
                if (from != null) {
                    server.loadExperimentalDerivedModels(from);
                } else {
                    server.reloadOfficialDerivedModels();
                }
                out.println("discarded unsaved edits; loaded " + server.getModelPath());
                out.println("derived reset" + (from != null ? "; first from " + from : ""));
                return 0;
            } catch (Exception e) {
                out.println("error failed to discard: " + e.getMessage());
                return 1;
            } finally {
                server.getModelLock().unlock();
            }
        }

        // --derived flag: reset derived models to official Maven build output (or --from <dir>)
        if (derived) {
            if (!force) {
                out.println("error discard --derived resets derived models; confirm with --force");
                out.println("fix " + cli + " discard --derived --force" + (from != null ? " --from " + from : ""));
                return 1;
            }

            server.getModelLock().lock();
            try {
                if (from != null) {
                    server.loadExperimentalDerivedModels(from);
                    out.println("derived reset; first from " + from);
                } else {
                    server.reloadOfficialDerivedModels();
                    out.println("derived reset");
                }
                // NOTE: Do NOT clear dirty state - ESM state is preserved
                return 0;
            } catch (Exception e) {
                out.println("error failed to reload derived models: " + e.getMessage());
                return 1;
            } finally {
                server.getModelLock().unlock();
            }
        }

        // Default behavior: only discard ESM if dirty
        if (!persistence.isDirty() && !persistence.dirtyFileExists()) {
            out.println("discarded nothing: no unsaved changes");
            return 0;
        }

        // Confirm unless --force is used
        if (!force) {
            out.println("error there are unsaved changes; confirm with --force");
            out.println("fix " + cli + " discard --force");
            return 1;
        }

        server.getModelLock().lock();
        try {
            // Reload from original file
            server.reloadModel();

            // Clear dirty state
            persistence.clearDirty();
            persistence.deleteDirtyFile();

            out.println("discarded unsaved edits; loaded " + server.getModelPath());
            return 0;
        } catch (Exception e) {
            out.println("error failed to discard changes: " + e.getMessage());
            return 1;
        } finally {
            server.getModelLock().unlock();
        }
    }
}
