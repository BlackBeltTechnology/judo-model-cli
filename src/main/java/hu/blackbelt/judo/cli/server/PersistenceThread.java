package hu.blackbelt.judo.cli.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Background thread that periodically persists dirty model state to a .dirty file.
 * <p>
 * The persistence thread ensures crash recovery by writing modified model state
 * to a side-car file (e.g., {@code .app-esm.model.dirty}). This allows the daemon
 * to recover unsaved changes after a crash.
 * <p>
 * <b>Locking Strategy</b>: A single lock is shared between mutations and persistence.
 * <ul>
 *   <li>Queries: No lock needed (read-only)</li>
 *   <li>Mutations: Acquire lock, modify model, mark dirty, release lock</li>
 *   <li>Persistence: Acquire lock, write .dirty file, clear dirty flag, release lock</li>
 * </ul>
 * Mutations are only blocked during the brief .dirty file write operation.
 * <p>
 * <b>File Format</b>: The .dirty file uses XMI format (same as the original model),
 * so recovery is simply loading the .dirty file instead of the original.
 */
public class PersistenceThread implements Runnable {

    private static final Logger LOG = LoggerFactory.getLogger(
        PersistenceThread.class
    );

    /**
     * Default interval between persistence checks (milliseconds).
     */
    public static final long DEFAULT_INTERVAL_MS = 500;

    /**
     * Prefix for dirty files (hidden file on Unix systems).
     */
    public static final String DIRTY_FILE_PREFIX = ".";

    /**
     * Suffix for dirty files.
     */
    public static final String DIRTY_FILE_SUFFIX = ".dirty";

    private final ResourceSet resourceSet;
    private final Path originalModelPath;
    private final Path dirtyFilePath;
    private final ReentrantLock modelLock;
    private final long intervalMs;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean isDirty = new AtomicBoolean(false);
    private Thread persistenceThread;

    /**
     * Creates a new persistence thread with default interval.
     *
     * @param resourceSet       the EMF resource set containing the model
     * @param originalModelPath the path to the original model file
     * @param modelLock         the shared lock for model access
     */
    public PersistenceThread(
        ResourceSet resourceSet,
        Path originalModelPath,
        ReentrantLock modelLock
    ) {
        this(resourceSet, originalModelPath, modelLock, DEFAULT_INTERVAL_MS);
    }

    /**
     * Creates a new persistence thread with custom interval.
     *
     * @param resourceSet       the EMF resource set containing the model
     * @param originalModelPath the path to the original model file
     * @param modelLock         the shared lock for model access
     * @param intervalMs        the interval between persistence checks
     */
    public PersistenceThread(
        ResourceSet resourceSet,
        Path originalModelPath,
        ReentrantLock modelLock,
        long intervalMs
    ) {
        this.resourceSet = resourceSet;
        this.originalModelPath = originalModelPath.toAbsolutePath();
        this.dirtyFilePath = computeDirtyFilePath(this.originalModelPath);
        this.modelLock = modelLock;
        this.intervalMs = intervalMs;
    }

    /**
     * Computes the path for the dirty file based on the original model path.
     * <p>
     * Example: {@code app-esm.model} → {@code .app-esm.model.dirty}
     *
     * @param originalPath the original model file path
     * @return the dirty file path
     */
    /** Sidecar holding the intent (step comments) of the overlay's edits, one per line. */
    public static Path computeIntentPath(Path originalPath) {
        Path dirty = computeDirtyFilePath(originalPath);
        return dirty.resolveSibling(dirty.getFileName() + ".intent");
    }

    /** Intent lines recorded with an overlay, empty when none. */
    public static java.util.List<String> readIntent(Path originalPath) {
        try {
            Path p = computeIntentPath(originalPath);
            return Files.exists(p) ? Files.readAllLines(p).stream().filter(l -> !l.isBlank()).toList()
                : java.util.List.of();
        } catch (IOException e) {
            return java.util.List.of();
        }
    }

    private volatile java.util.function.Supplier<java.util.List<String>> intent = java.util.List::of;

    /** Source of the intent lines written next to the overlay (the session's step comments). */
    public void setIntentSupplier(java.util.function.Supplier<java.util.List<String>> intent) {
        this.intent = intent;
    }

    /** Sidecar holding the SHA-256 of the model file the overlay was based on (field report 0001). */
    public static Path computeBaseHashPath(Path originalPath) {
        Path dirty = computeDirtyFilePath(originalPath);
        return dirty.resolveSibling(dirty.getFileName() + ".base");
    }

    /** SHA-256 hex of a file, or {@code null} when it cannot be read. */
    public static String sha256(Path file) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
            return java.util.HexFormat.of().formatHex(d);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Checks that the overlay belongs to the current model file. Overlays without a base
     * record (written by older CLI versions) are accepted.
     *
     * @return {@code null} when consistent, otherwise the reason
     */
    public static String checkOverlayBase(Path originalPath) {
        Path base = computeBaseHashPath(originalPath);
        if (!Files.exists(computeDirtyFilePath(originalPath)) || !Files.exists(base)) {
            return null;
        }
        try {
            String recorded = Files.readString(base).trim();
            String current = sha256(originalPath);
            return recorded.equals(current) ? null
                : originalPath.getFileName() + " changed on disk since the unsaved edits were made";
        } catch (IOException e) {
            return "cannot read " + base.getFileName() + ": " + e.getMessage();
        }
    }

    public static Path computeDirtyFilePath(Path originalPath) {
        Path parent = originalPath.getParent();
        String fileName = originalPath.getFileName().toString();
        String dirtyFileName = DIRTY_FILE_PREFIX + fileName + DIRTY_FILE_SUFFIX;
        return parent != null
            ? parent.resolve(dirtyFileName)
            : Path.of(dirtyFileName);
    }

    /**
     * Starts the persistence thread.
     */
    public void start() {
        if (running.get()) {
            LOG.warn("Persistence thread is already running");
            return;
        }

        running.set(true);
        persistenceThread = new Thread(this, "persistence-thread");
        persistenceThread.setDaemon(true);
        persistenceThread.start();

        LOG.debug(
            "Started persistence thread (interval: {}ms, dirty file: {})",
            intervalMs,
            dirtyFilePath
        );
    }

    /**
     * Stops the persistence thread.
     */
    public void stop() {
        if (!running.get()) {
            return;
        }

        LOG.debug("Stopping persistence thread...");
        running.set(false);

        if (persistenceThread != null) {
            persistenceThread.interrupt();
            try {
                persistenceThread.join(intervalMs * 2);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        LOG.info("Stopped persistence thread");
    }

    /**
     * Marks the model as dirty, triggering persistence on the next cycle.
     */
    public void markDirty() {
        isDirty.set(true);
        LOG.debug("Model marked as dirty");
    }

    /**
     * Checks if the model has unsaved changes.
     *
     * @return true if there are unsaved changes
     */
    public boolean isDirty() {
        return isDirty.get();
    }

    /**
     * Clears the dirty flag without persisting.
     * Used when the model is discarded or reloaded from the original file.
     */
    public void clearDirty() {
        isDirty.set(false);
        LOG.debug("Dirty flag cleared");
    }

    /**
     * Gets the path to the dirty file.
     *
     * @return the dirty file path
     */
    public Path getDirtyFilePath() {
        return dirtyFilePath;
    }

    /**
     * Gets the path to the original model file.
     *
     * @return the original model path
     */
    public Path getOriginalModelPath() {
        return originalModelPath;
    }

    /**
     * Checks if a dirty file exists.
     *
     * @return true if the dirty file exists
     */
    public boolean dirtyFileExists() {
        return Files.exists(dirtyFilePath);
    }

    /**
     * Deletes the dirty file if it exists.
     *
     * @return true if the file was deleted
     */
    public boolean deleteDirtyFile() {
        try {
            Files.deleteIfExists(computeBaseHashPath(originalModelPath));
            Files.deleteIfExists(computeIntentPath(originalModelPath));
            boolean deleted = Files.deleteIfExists(dirtyFilePath);
            if (deleted) {
                LOG.info("Deleted dirty file: {}", dirtyFilePath);
            }
            return deleted;
        } catch (IOException e) {
            LOG.warn("Failed to delete dirty file: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Gets the shared model lock.
     * <p>
     * Callers performing mutations should:
     * <pre>
     * modelLock.lock();
     * try {
     *     // modify model
     *     persistenceThread.markDirty();
     * } finally {
     *     modelLock.unlock();
     * }
     * </pre>
     *
     * @return the model lock
     */
    public ReentrantLock getModelLock() {
        return modelLock;
    }

    /**
     * Forces an immediate persist of the dirty state.
     * Blocks until the persist is complete.
     */
    public void forcePersist() {
        if (!isDirty.get()) {
            LOG.debug("No dirty state to persist");
            return;
        }
        persistDirtyState();
    }

    @Override
    public void run() {
        LOG.debug("Persistence thread started");

        while (running.get()) {
            try {
                Thread.sleep(intervalMs);

                if (isDirty.get()) {
                    persistDirtyState();
                }
            } catch (InterruptedException e) {
                if (running.get()) {
                    LOG.debug("Persistence thread interrupted");
                }
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                LOG.error("Error in persistence thread: {}", e.getMessage());
                if (LOG.isDebugEnabled()) {
                    LOG.debug("Persistence error details:", e);
                }
            }
        }

        LOG.debug("Persistence thread stopped");
    }

    /**
     * Persists the current model state to the dirty file.
     */
    private void persistDirtyState() {
        modelLock.lock();
        try {
            // Re-check under the lock: a save/discard that held the lock may have just cleaned
            // the session; writing now would resurrect the overlay of already-saved edits.
            if (!isDirty.get()) {
                return;
            }
            LOG.debug("Persisting dirty state to: {}", dirtyFilePath);

            // Get the primary resource from the resource set
            if (resourceSet.getResources().isEmpty()) {
                LOG.warn("No resources in resource set to persist");
                return;
            }

            Resource resource = resourceSet.getResources().get(0);

            try (
                java.io.FileOutputStream fos = new java.io.FileOutputStream(
                    dirtyFilePath.toFile()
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
            Files.write(computeIntentPath(originalModelPath), intent.get());
            // Record the base once per overlay: the hash of the model file the edits started from.
            Path base = computeBaseHashPath(originalModelPath);
            if (!Files.exists(base)) {
                String hash = sha256(originalModelPath);
                if (hash != null) {
                    Files.writeString(base, hash + "\n");
                }
            }

            isDirty.set(false);
            LOG.info("Persisted dirty state to: {}", dirtyFilePath);
        } catch (Exception e) {
            LOG.error("Failed to persist dirty state: {}", e.getMessage());
            if (LOG.isDebugEnabled()) {
                LOG.debug("Persist error details:", e);
            }
        } finally {
            modelLock.unlock();
        }
    }
}
