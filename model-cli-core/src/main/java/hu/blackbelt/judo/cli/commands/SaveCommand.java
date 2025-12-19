package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.daemon.PersistenceThread;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.concurrent.Callable;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;

/**
 * Command to save the in-memory ESM model to the original file.
 */
@Command(
    name = "save",
    description = "Save in-memory model to the original file",
    mixinStandardHelpOptions = true
)
public class SaveCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        SaveCommand.class
    );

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

        server.getModelLock().lock();
        try {
            // Get the resource containing the model
            var resourceSet = server.getLoadedEsmModel().getResourceSet();
            if (resourceSet.getResources().isEmpty()) {
                LOG.error("No resources to save");
                return 1;
            }

            Resource resource = resourceSet.getResources().get(0);

            // If resource URI differs from original, save to a stream
            try (
                FileOutputStream fos = new FileOutputStream(
                    server.getModelPath().toFile()
                )
            ) {
                resource.save(
                    fos,
                    Map.of(
                        XMLResource.OPTION_KEEP_DEFAULT_CONTENT,
                        Boolean.TRUE,
                        XMLResource.OPTION_ENCODING,
                        "UTF-8"
                    )
                );
            }

            // Clear dirty state
            persistence.clearDirty();
            persistence.deleteDirtyFile();

            LOG.info("Model saved to: {}", server.getModelPath());
            return 0;
        } catch (Exception e) {
            LOG.error("Failed to save model: {}", e.getMessage());
            LOG.debug("Save error details:", e);
            return 1;
        } finally {
            server.getModelLock().unlock();
        }
    }
}
