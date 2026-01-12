package hu.blackbelt.judo.cli.server;

import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.io.IOException;
import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Watches the derived models directory for changes and invalidates models when regenerated.
 * <p>
 * When a build regenerates derived models (PSM, ASM, RDBMS, UI), this watcher detects
 * the file changes and invalidates the cached models in the registry, causing them
 * to be reloaded on next access.
 * <p>
 * Unlike ESM which has dirty state and persistence, derived models are read-only
 * (generated from ESM), so we simply invalidate and reload them on next access.
 */
public class DerivedModelWatcher implements Runnable {

    private static final Logger LOG = LoggerFactory.getLogger(
        DerivedModelWatcher.class
    );

    private final Path watchedDirectory;
    private final ModelSchemaRegistry registry;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private WatchService watchService;
    private Thread watchThread;

    /**
     * Creates a new derived model watcher.
     *
     * @param watchedDirectory the directory containing derived models
     * @param registry         the model schema registry to invalidate models in
     */
    public DerivedModelWatcher(
        Path watchedDirectory,
        ModelSchemaRegistry registry
    ) {
        this.watchedDirectory = watchedDirectory.toAbsolutePath();
        this.registry = registry;
    }

    /**
     * Starts watching the directory in a background thread.
     *
     * @throws IOException if the watch service cannot be created
     */
    public void start() throws IOException {
        if (running.get()) {
            LOG.warn("DerivedModelWatcher is already running");
            return;
        }

        if (!Files.isDirectory(watchedDirectory)) {
            LOG.debug(
                "Derived models directory does not exist: {}",
                watchedDirectory
            );
            return;
        }

        watchService = FileSystems.getDefault().newWatchService();
        watchedDirectory.register(
            watchService,
            StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_CREATE
        );

        running.set(true);

        watchThread = new Thread(this, "derived-model-watcher");
        watchThread.setDaemon(true);
        watchThread.start();

        LOG.debug(
            "Started watching derived models directory: {}",
            watchedDirectory
        );
    }

    /**
     * Stops watching the directory.
     */
    public void stop() {
        if (!running.get()) {
            return;
        }

        LOG.debug("Stopping derived model watcher...");
        running.set(false);

        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException e) {
                LOG.debug("Error closing watch service: {}", e.getMessage());
            }
        }

        if (watchThread != null) {
            watchThread.interrupt();
            try {
                watchThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        LOG.info("Stopped watching derived models directory");
    }

    /**
     * Checks if the watcher is running.
     *
     * @return true if running
     */
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public void run() {
        LOG.debug("Derived model watcher thread started");

        while (running.get()) {
            try {
                WatchKey key = watchService.take();

                for (WatchEvent<?> event : key.pollEvents()) {
                    WatchEvent.Kind<?> kind = event.kind();

                    if (kind == StandardWatchEventKinds.OVERFLOW) {
                        continue;
                    }

                    @SuppressWarnings("unchecked")
                    WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
                    Path changedFileName = pathEvent.context();
                    Path changedFile = watchedDirectory.resolve(
                        changedFileName
                    );

                    // Check if this file matches any registered model
                    String modelType = findModelTypeForFile(changedFile);
                    if (modelType != null) {
                        LOG.info(
                            "Derived model file changed: {} ({})",
                            changedFileName,
                            modelType
                        );

                        // Small delay to ensure file write is complete
                        Thread.sleep(100);

                        // Invalidate the model - it will be reloaded on next access
                        registry.invalidate(modelType);
                        LOG.info(
                            "Invalidated {} model - will reload on next access",
                            modelType
                        );
                    }
                }

                boolean valid = key.reset();
                if (!valid) {
                    LOG.warn(
                        "Watch key is no longer valid - directory may have been deleted"
                    );
                    break;
                }
            } catch (InterruptedException e) {
                if (running.get()) {
                    LOG.debug("Derived model watcher interrupted");
                }
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (running.get()) {
                    LOG.error(
                        "Error in derived model watcher: {}",
                        e.getMessage()
                    );
                }
            }
        }

        LOG.debug("Derived model watcher thread stopped");
    }

    /**
     * Finds the model type for a changed file by checking registered file paths.
     *
     * @param changedFile the file that changed
     * @return the model type, or null if not a registered model file
     */
    private String findModelTypeForFile(Path changedFile) {
        Map<String, Path> filePaths = registry.getAllFilePaths();
        for (Map.Entry<String, Path> entry : filePaths.entrySet()) {
            if (entry.getValue().equals(changedFile)) {
                return entry.getKey();
            }
        }

        // Also check by filename pattern for models not yet loaded
        String fileName = changedFile.getFileName().toString();
        if (fileName.endsWith("-psm.model")) return "psm";
        if (fileName.endsWith("-asm.model")) return "asm";
        if (
            fileName.contains("-rdbms_") && fileName.endsWith(".model")
        ) return "rdbms";
        if (fileName.endsWith("-ui.model")) return "ui";

        return null;
    }
}
