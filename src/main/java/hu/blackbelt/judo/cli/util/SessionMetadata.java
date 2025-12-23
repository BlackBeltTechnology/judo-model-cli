package hu.blackbelt.judo.cli.util;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Session metadata for JSON serialization/deserialization.
 * <p>
 * This POJO represents the state stored in session files that track
 * running server instances. It is used by both the server (to write
 * session state) and the client (to read and connect to servers).
 * <p>
 * This is an extracted static utility class that can be shared across
 * all JUDO CLI implementations instead of being generated per model.
 * <p>
 * The CLI is ESM-centric: sessions always belong to the ESM model
 * loaded from {@code model/*.model}. There is no modelType field
 * because all CRUD operations target ESM, and other models (PSM, ASM,
 * RDBMS, UI) are read-only derived artifacts.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionMetadata {

    /**
     * The absolute path to the ESM model file being served.
     */
    private String modelPath;

    /**
     * The port number the server is listening on (command socket).
     */
    private int port;

    /**
     * The port number for stdout output (clean output socket).
     */
    private int stdoutPort;

    /**
     * The process ID of the server.
     */
    private long pid;

    /**
     * The timestamp when the server was started (milliseconds since epoch).
     */
    private long timestamp;

    /**
     * Default constructor for Jackson deserialization.
     */
    public SessionMetadata() {}

    /**
     * Creates a new SessionMetadata with the specified values.
     *
     * @param modelPath  the path to the ESM model file
     * @param port       the server port (command socket)
     * @param stdoutPort the stdout port (clean output socket)
     * @param pid        the process ID
     * @param timestamp  the start timestamp
     */
    public SessionMetadata(
        String modelPath,
        int port,
        int stdoutPort,
        long pid,
        long timestamp
    ) {
        this.modelPath = modelPath;
        this.port = port;
        this.stdoutPort = stdoutPort;
        this.pid = pid;
        this.timestamp = timestamp;
    }

    /**
     * Gets the model path.
     *
     * @return the path to the ESM model file
     */
    public String getModelPath() {
        return modelPath;
    }

    /**
     * Sets the model path.
     *
     * @param modelPath the path to the ESM model file
     */
    public void setModelPath(String modelPath) {
        this.modelPath = modelPath;
    }

    /**
     * Gets the server port.
     *
     * @return the port number
     */
    public int getPort() {
        return port;
    }

    /**
     * Sets the server port.
     *
     * @param port the port number
     */
    public void setPort(int port) {
        this.port = port;
    }

    /**
     * Gets the stdout port (clean output socket).
     *
     * @return the stdout port number
     */
    public int getStdoutPort() {
        return stdoutPort;
    }

    /**
     * Sets the stdout port.
     *
     * @param stdoutPort the stdout port number
     */
    public void setStdoutPort(int stdoutPort) {
        this.stdoutPort = stdoutPort;
    }

    /**
     * Gets the process ID.
     *
     * @return the process ID
     */
    public long getPid() {
        return pid;
    }

    /**
     * Sets the process ID.
     *
     * @param pid the process ID
     */
    public void setPid(long pid) {
        this.pid = pid;
    }

    /**
     * Gets the start timestamp.
     *
     * @return the timestamp in milliseconds since epoch
     */
    public long getTimestamp() {
        return timestamp;
    }

    /**
     * Sets the start timestamp.
     *
     * @param timestamp the timestamp in milliseconds since epoch
     */
    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    /**
     * Creates a builder for constructing SessionMetadata instances.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builder for creating SessionMetadata instances.
     */
    public static class Builder {

        private String modelPath;
        private int port;
        private int stdoutPort;
        private long pid;
        private long timestamp;

        public Builder modelPath(String modelPath) {
            this.modelPath = modelPath;
            return this;
        }

        public Builder port(int port) {
            this.port = port;
            return this;
        }

        public Builder stdoutPort(int stdoutPort) {
            this.stdoutPort = stdoutPort;
            return this;
        }

        public Builder pid(long pid) {
            this.pid = pid;
            return this;
        }

        public Builder timestamp(long timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public SessionMetadata build() {
            return new SessionMetadata(modelPath, port, stdoutPort, pid, timestamp);
        }
    }

    @Override
    public String toString() {
        return (
            "SessionMetadata{" +
            "modelPath='" +
            modelPath +
            '\'' +
            ", port=" +
            port +
            ", stdoutPort=" +
            stdoutPort +
            ", pid=" +
            pid +
            ", timestamp=" +
            timestamp +
            '}'
        );
    }
}
