package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.server.PersistenceThread;
import java.nio.file.Path;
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
        description = "Reload derived models only (PSM, ASM, RDBMS, UI), keep ESM state"
    )
    private boolean derived;

    @Option(
        names = { "--from" },
        description = "Load derived models from this directory (use with --derived)"
    )
    private Path fromPath;

    @Override
    public Integer call() {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server == null) {
            LOG.error("Server not initialized");
            return 1;
        }

        PersistenceThread persistence = server.getPersistenceThread();
        if (persistence == null) {
            LOG.error("Persistence not available");
            return 1;
        }

        // --from requires --derived
        if (fromPath != null && !derived) {
            LOG.error("--from requires --derived flag");
            return 1;
        }

        // --derived flag: reload only derived models, keep ESM state
        if (derived) {
            if (!force) {
                LOG.warn(
                    "This will reload derived models (PSM, ASM, RDBMS, UI). Use --force to confirm."
                );
                return 1;
            }

            server.getModelLock().lock();
            try {
                // Update derived model path if --from specified
                if (fromPath != null) {
                    server.setCustomDerivedModelPath(fromPath);
                    LOG.info("Derived models path set to: {}", fromPath);
                }

                server.reloadDerivedModels();

                // NOTE: Do NOT clear dirty state - ESM state is preserved

                LOG.info("Derived models reloaded. ESM state preserved.");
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
