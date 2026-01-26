package hu.blackbelt.judo.cli.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.util.SessionMetadata;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Manages daemon lifecycle: starting, detecting, and connecting to running daemons.
 * <p>
 * Session Directory Structure:
 * <pre>
 * ~/.judo/sessions/{session-hash}/
 * ├── session.json        # Session metadata (port, pid, model path)
 * └── daemon.log          # Daemon output
 * </pre>
 */
public class ServerManager {

    private static final Logger LOG = LoggerFactory.getLogger(
        ServerManager.class
    );

    public static final String JUDO_DIR = ".judo";
    public static final String SESSIONS_DIR = "sessions";
    public static final String SESSION_FILE_NAME = "session.json";
    public static final String LOG_FILE_NAME = "daemon.log";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    // Prevent instantiation
    private ServerManager() {}

    /**
     * Gets the base directory for all CLI sessions.
     *
     * @return the base directory path (~/.judo/sessions)
     */
    public static Path getBaseDir() {
        String userHome = System.getProperty("user.home");
        return Path.of(userHome, JUDO_DIR, SESSIONS_DIR);
    }

    /**
     * Gets the session directory for a given model path.
     * <p>
     * The session directory is based on a hash of the model path's absolute path,
     * ensuring different projects get different sessions.
     *
     * @param modelPath the path to the model file
     * @return the session directory path
     */
    public static Path getSessionDir(Path modelPath) {
        String hash = computePathHash(modelPath.toAbsolutePath().toString());
        return getBaseDir().resolve(hash);
    }

    /**
     * Gets the session file path for a given model path.
     *
     * @param modelPath the path to the model file
     * @return the session file path
     */
    public static Path getSessionFile(Path modelPath) {
        return getSessionDir(modelPath).resolve(SESSION_FILE_NAME);
    }

    /**
     * Gets the log file path for a given model path.
     *
     * @param modelPath the path to the model file
     * @return the log file path
     */
    public static Path getLogFile(Path modelPath) {
        return getSessionDir(modelPath).resolve(LOG_FILE_NAME);
    }

    /**
     * Computes a short hash of the given path for use as a directory name.
     *
     * @param path the path string to hash
     * @return an 8-character hex hash
     */
    public static String computePathHash(String path) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(path.getBytes(StandardCharsets.UTF_8));
            // Use first 4 bytes (8 hex chars) for brevity
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            // Fallback to simple hash
            return String.format("%08x", path.hashCode());
        }
    }

    /**
     * Writes the session metadata.
     *
     * @param modelPath the path to the model file
     * @param metadata  the session metadata
     * @throws IOException if writing fails
     */
    public static void writeSession(Path modelPath, SessionMetadata metadata)
        throws IOException {
        Path sessionFile = getSessionFile(modelPath);
        Files.createDirectories(sessionFile.getParent());
        String json =
            OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(
                metadata
            );
        Files.writeString(sessionFile, json, StandardCharsets.UTF_8);
        LOG.debug("Wrote session file: {}", sessionFile);
    }

    /**
     * Reads the session metadata.
     *
     * @param modelPath the path to the model file
     * @return the session metadata, or empty if not found
     */
    public static Optional<SessionMetadata> readSession(Path modelPath) {
        Path sessionFile = getSessionFile(modelPath);
        if (!Files.exists(sessionFile)) {
            return Optional.empty();
        }

        try {
            String json = Files.readString(sessionFile, StandardCharsets.UTF_8);
            return Optional.of(
                OBJECT_MAPPER.readValue(json, SessionMetadata.class)
            );
        } catch (IOException e) {
            LOG.debug("Failed to read session file: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Deletes the session file.
     *
     * @param modelPath the path to the model file
     * @return true if deleted
     */
    public static boolean deleteSession(Path modelPath) {
        try {
            boolean deleted = Files.deleteIfExists(getSessionFile(modelPath));
            if (deleted) {
                LOG.debug("Deleted session file");
            }
            return deleted;
        } catch (IOException e) {
            LOG.debug("Failed to delete session file: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Cleans up session file for a model.
     *
     * @param modelPath the path to the model file
     */
    public static void cleanupSession(Path modelPath) {
        deleteSession(modelPath);
        LOG.debug("Cleaned up session for: {}", modelPath);
    }

    /**
     * Cleans up session file only if it belongs to the current process.
     * <p>
     * This prevents a shutting-down server from deleting a newly-started server's session file.
     * Use this method in server cleanup instead of {@link #cleanupSession(Path)}.
     *
     * @param modelPath the path to the model file
     * @param currentPid the PID of the current process
     * @return true if session was deleted, false if skipped (different PID or no session)
     */
    public static boolean cleanupSessionIfOwned(Path modelPath, long currentPid) {
        Optional<SessionMetadata> session = readSession(modelPath);
        if (session.isEmpty()) {
            LOG.debug("No session file to clean up for: {}", modelPath);
            return false;
        }

        if (session.get().getPid() != currentPid) {
            LOG.debug(
                "Session file belongs to PID {} (we are {}), skipping cleanup",
                session.get().getPid(),
                currentPid
            );
            return false;
        }

        deleteSession(modelPath);
        LOG.debug("Cleaned up session for: {}", modelPath);
        return true;
    }

    /**
     * Checks if a daemon is running for the given model.
     * <p>
     * Reads session.json for PID and port, checks if process is alive,
     * then verifies the server responds to PING.
     *
     * @param modelPath the path to the model file
     * @return true if a daemon is running and responding
     */
    public static boolean isDaemonRunning(Path modelPath) {
        // Read session file (contains PID)
        Optional<SessionMetadata> session = readSession(modelPath);
        if (session.isEmpty()) {
            return false;
        }

        // Check if process is alive
        long pid = session.get().getPid();
        if (!isProcessRunning(pid)) {
            LOG.debug("PID {} is not running, cleaning up stale session", pid);
            cleanupSession(modelPath);
            return false;
        }

        // Check if server responds
        if (!isServerAlive(session.get())) {
            LOG.debug("Server not responding, cleaning up stale session");
            cleanupSession(modelPath);
            return false;
        }

        return true;
    }

    /**
     * Gets the session metadata for a running daemon, if available.
     *
     * @param modelPath the path to the model file
     * @return the session metadata, or empty if no daemon is running
     */
    public static Optional<SessionMetadata> getRunningDaemon(Path modelPath) {
        if (!isDaemonRunning(modelPath)) {
            return Optional.empty();
        }
        return readSession(modelPath);
    }

    /**
     * Checks if a dirty file exists for the given model.
     *
     * @param modelPath the path to the model file
     * @return true if a dirty file exists
     */
    public static boolean hasDirtyFile(Path modelPath) {
        return Files.exists(PersistenceThread.computeDirtyFilePath(modelPath));
    }

    /**
     * Gets the dirty file path for a model.
     *
     * @param modelPath the path to the model file
     * @return the dirty file path
     */
    public static Path getDirtyFilePath(Path modelPath) {
        return PersistenceThread.computeDirtyFilePath(modelPath);
    }

    // ========================================================================
    // Server Communication Utilities
    // ========================================================================

    private static final int CONNECTION_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 30000;

    /**
     * Sends a SHUTDOWN command to the running server.
     *
     * @param modelPath the path to the model file
     * @return true if shutdown was sent successfully, false if no server running or error
     */
    public static boolean sendShutdown(Path modelPath) {
        Optional<SessionMetadata> session = readSession(modelPath);
        if (session.isEmpty()) {
            return false;
        }

        try (Socket socket = new Socket()) {
            socket.connect(
                new InetSocketAddress("localhost", session.get().getPort()),
                CONNECTION_TIMEOUT_MS
            );

            PrintWriter out = new PrintWriter(
                new OutputStreamWriter(
                    socket.getOutputStream(),
                    StandardCharsets.UTF_8
                ),
                true
            );

            out.println("SHUTDOWN");
            LOG.debug(
                "Sent SHUTDOWN to server at port {}",
                session.get().getPort()
            );
            return true;
        } catch (IOException e) {
            LOG.debug("Failed to send SHUTDOWN: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Checks if a server is alive and responding.
     *
     * @param session the session metadata containing host and port
     * @return true if the server is alive, false otherwise
     */
    public static boolean isServerAlive(SessionMetadata session) {
        return isServerAlive("localhost", session.getPort());
    }

    /**
     * Checks if a server is alive and responding.
     *
     * @param host the server host
     * @param port the server port
     * @return true if the server is alive, false otherwise
     */
    public static boolean isServerAlive(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(
                new InetSocketAddress(host, port),
                CONNECTION_TIMEOUT_MS
            );
            socket.setSoTimeout(READ_TIMEOUT_MS);

            PrintWriter out = new PrintWriter(
                new OutputStreamWriter(
                    socket.getOutputStream(),
                    StandardCharsets.UTF_8
                ),
                true
            );
            BufferedReader in = new BufferedReader(
                new InputStreamReader(
                    socket.getInputStream(),
                    StandardCharsets.UTF_8
                )
            );

            // Send ping command
            out.println("PING");
            String response = in.readLine();

            return "PONG".equals(response);
        } catch (IOException e) {
            LOG.debug(
                "Server not responding at {}:{} - {}",
                host,
                port,
                e.getMessage()
            );
            return false;
        }
    }

    /**
     * Checks if the process with the given PID is still running.
     *
     * @param pid the process ID to check
     * @return true if the process is running, false otherwise
     */
    public static boolean isProcessRunning(long pid) {
        try {
            ProcessHandle handle = ProcessHandle.of(pid).orElse(null);
            return handle != null && handle.isAlive();
        } catch (Exception e) {
            LOG.debug("Failed to check process {}: {}", pid, e.getMessage());
            return false;
        }
    }
}
