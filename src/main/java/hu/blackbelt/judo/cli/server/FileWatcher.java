package hu.blackbelt.judo.cli.server;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Monitors a model file for external modifications using Java NIO WatchService.
 * <p>
 * When the original model file is modified externally (e.g., saved from Designer),
 * this watcher detects the change and triggers a callback so the daemon can:
 * <ul>
 *   <li>Reload the model from the modified original file</li>
 *   <li>Delete any .dirty file (discard unsaved CLI changes)</li>
 *   <li>Notify the user that unsaved changes were discarded</li>
 * </ul>
 * <p>
 * The watcher uses OS-level notifications (via WatchService) for efficiency -
 * no polling or hash comparison needed.
 */
public class FileWatcher implements Runnable {

    private static final Logger LOG = LoggerFactory.getLogger(
        FileWatcher.class
    );

    /**
     * Callback interface for file change notifications.
     */
    @FunctionalInterface
    public interface FileChangeCallback {
        /**
         * Called when the watched file is modified.
         *
         * @param path the path to the modified file
         */
        void onFileChanged(Path path);
    }

    private final Path watchedFile;
    private final FileChangeCallback callback;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private WatchService watchService;
    private Thread watchThread;

    /**
     * Creates a new file watcher for the specified file.
     *
     * @param watchedFile the file to watch for modifications
     * @param callback    the callback to invoke when the file changes
     */
    public FileWatcher(Path watchedFile, FileChangeCallback callback) {
        this.watchedFile = watchedFile.toAbsolutePath();
        this.callback = callback;
    }

    /**
     * Starts watching the file in a background thread.
     *
     * @throws IOException if the watch service cannot be created
     */
    public void start() throws IOException {
        if (running.get()) {
            LOG.warn("FileWatcher is already running");
            return;
        }

        if (!Files.exists(watchedFile)) {
            LOG.warn("Watched file does not exist: {}", watchedFile);
        }

        watchService = FileSystems.getDefault().newWatchService();

        // Watch the parent directory (WatchService only works on directories)
        Path parentDir = watchedFile.getParent();
        if (parentDir == null) {
            throw new IOException(
                "Cannot watch file without parent directory: " + watchedFile
            );
        }

        parentDir.register(
            watchService,
            StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_CREATE
        );

        running.set(true);

        watchThread = new Thread(
            this,
            "file-watcher-" + watchedFile.getFileName()
        );
        watchThread.setDaemon(true);
        watchThread.start();

        LOG.debug("Started watching file: {}", watchedFile);
    }

    /**
     * Stops watching the file.
     */
    public void stop() {
        if (!running.get()) {
            return;
        }

        LOG.debug("Stopping file watcher...");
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

        LOG.info("Stopped watching file: {}", watchedFile);
    }

    /**
     * Checks if the watcher is running.
     *
     * @return true if running
     */
    public boolean isRunning() {
        return running.get();
    }

    /**
     * Gets the path being watched.
     *
     * @return the watched file path
     */
    public Path getWatchedFile() {
        return watchedFile;
    }

    @Override
    public void run() {
        LOG.debug("File watcher thread started");
        String fileName = watchedFile.getFileName().toString();

        while (running.get()) {
            try {
                // Wait for events
                WatchKey key = watchService.take();

                for (WatchEvent<?> event : key.pollEvents()) {
                    WatchEvent.Kind<?> kind = event.kind();

                    // Handle overflow
                    if (kind == StandardWatchEventKinds.OVERFLOW) {
                        LOG.debug("Watch event overflow");
                        continue;
                    }

                    // Get the filename from the event
                    @SuppressWarnings("unchecked")
                    WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
                    Path changedFileName = pathEvent.context();

                    // Check if this is our watched file
                    if (changedFileName.toString().equals(fileName)) {
                        LOG.info("Detected modification to: {}", watchedFile);

                        // Small delay to ensure file write is complete
                        Thread.sleep(100);

                        try {
                            callback.onFileChanged(watchedFile);
                        } catch (Exception e) {
                            LOG.error(
                                "Error in file change callback: {}",
                                e.getMessage()
                            );
                            if (LOG.isDebugEnabled()) {
                                LOG.debug("Callback error details:", e);
                            }
                        }
                    }
                }

                // Reset the key to receive further events
                boolean valid = key.reset();
                if (!valid) {
                    LOG.warn(
                        "Watch key is no longer valid - directory may have been deleted"
                    );
                    break;
                }
            } catch (InterruptedException e) {
                if (running.get()) {
                    LOG.debug("File watcher interrupted");
                }
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (running.get()) {
                    LOG.error("Error in file watcher: {}", e.getMessage());
                }
            }
        }

        LOG.debug("File watcher thread stopped");
    }
}
