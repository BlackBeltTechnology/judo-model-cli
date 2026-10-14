package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * Command to discard unsaved changes and reload from the original file.
 */
@Command(
    name = "discard",
    description = "Discard unsaved changes and reload from original file",
    mixinStandardHelpOptions = true
)
public class DiscardCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        DiscardCommand.class
    );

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
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            LOG.error("Server not initialized");
            return 1;
        }

        // Stale overlay (model load refused): drop the overlay and load the model file.
        if (server.getModelLoadError() != null) {
            if (!force) {
                LOG.warn("Unsaved edits were made on a different model file. Use --force to discard them.");
                return 1;
            }
            try {
                server.recoverFromStaleOverlay();
                LOG.info("Stale unsaved edits discarded, model loaded from: {}", server.getModelPath());
                return 0;
            } catch (Exception e) {
                LOG.error("Failed to discard stale edits: {}", e.getMessage());
                return 1;
            }
        }

        PersistenceThread persistence = server.getPersistenceThread();
        if (persistence == null) {
            LOG.error("Persistence not available");
            return 1;
        }

        if (from != null && !derived && !all) {
            LOG.error("--from requires --derived (or --all)");
            return 1;
        }
        if (all) {
            if (!force) {
                LOG.warn("This drops unsaved ESM edits and resets derived models. Use --force to confirm.");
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
                LOG.info("Unsaved edits discarded and derived models reset{}; model reloaded from: {}",
                    from != null ? " to " + from : "", server.getModelPath());
                return 0;
            } catch (Exception e) {
                LOG.error("Failed to discard: {}", e.getMessage());
                return 1;
            } finally {
                server.getModelLock().unlock();
            }
        }

        // --derived flag: reset derived models to official Maven build output (or --from <dir>)
        if (derived) {
            if (!force) {
                LOG.warn(
                    "This will reset derived models. Use --force to confirm."
                );
                return 1;
            }

            server.getModelLock().lock();
            try {
                if (from != null) {
                    server.loadExperimentalDerivedModels(from);
                    LOG.info("Derived models reloaded from: {}", from);
                } else {
                    server.reloadOfficialDerivedModels();
                    LOG.info("Derived models reset.");
                }
                // NOTE: Do NOT clear dirty state - ESM state is preserved
                return 0;
            } catch (Exception e) {
                LOG.error("Failed to reload derived models: {}", e.getMessage());
                return 1;
            } finally {
                server.getModelLock().unlock();
            }
        }

        // Default behavior: only discard ESM if dirty
        if (!persistence.isDirty() && !persistence.dirtyFileExists()) {
            LOG.info("No unsaved changes to discard.");
            return 0;
        }

        // Confirm unless --force is used
        if (!force) {
            LOG.warn("You have unsaved changes. Use --force to discard them.");
            return 1;
        }

        server.getModelLock().lock();
        try {
            // Reload from original file
            server.reloadModel();

            // Clear dirty state
            persistence.clearDirty();
            persistence.deleteDirtyFile();

            LOG.info(
                "Changes discarded, model reloaded from: {}",
                server.getModelPath()
            );
            return 0;
        } catch (Exception e) {
            LOG.error("Failed to discard changes: {}", e.getMessage());
            return 1;
        } finally {
            server.getModelLock().unlock();
        }
    }
}
