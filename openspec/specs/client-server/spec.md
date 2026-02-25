# client-server Specification

## Purpose
The CLI uses a thin-client / persistent-server architecture where `JudoModelClient` forwards commands over TCP to a `JudoModelServer` daemon that holds models in memory for fast repeated operations.

## Architecture
- `JudoModelClient` — Entry point. Parses `--model-path` (or auto-discovers from `./model/`), ensures a server daemon is running, forwards CLI arguments over a localhost TCP socket, and streams output back to the terminal.
- `JudoModelServer` — Long-lived daemon spawned as a separate JVM process. Loads EMF models, dispatches commands via Picocli, and returns results over the socket.
- `ServerManager` — Static utility managing session lifecycle. Sessions stored at `~/.judo/sessions/{sha256-hash}/session.json` containing port, pid, modelPath, timestamp.
- Communication is line-based text over localhost TCP. The server accepts `PING` (responds `PONG`) and `SHUTDOWN` control messages.

## Requirements

### Requirement: Model path discovery
The client SHALL auto-discover the ESM model file from `./model/*.model` when `--model-path` is not specified.

#### Scenario: Auto-discover model in project root
- **GIVEN** the current directory contains `model/myproject.model`
- **WHEN** `judo-cli graphql '{ _models { name } }'` is invoked without `-m`
- **THEN** the client discovers and uses `model/myproject.model`

#### Scenario: Explicit model path
- **GIVEN** a model file at `/tmp/test.model`
- **WHEN** `judo-cli -m /tmp/test.model graphql '{ _models { name } }'` is invoked
- **THEN** the client uses the specified path

### Requirement: Server lifecycle management
The client SHALL ensure a server daemon is running for the resolved model path before forwarding commands.

#### Scenario: First command starts server
- **GIVEN** no server is running for `model.model`
- **WHEN** any command is invoked with `-m model.model`
- **THEN** the client spawns a new `JudoModelServer` process, waits for it to become ready (PING/PONG), and forwards the command

#### Scenario: Subsequent commands reuse server
- **GIVEN** a server is already running for `model.model` (session.json exists with valid port/pid)
- **WHEN** another command is invoked with `-m model.model`
- **THEN** the client connects to the existing server without spawning a new process

### Requirement: Session hash isolation
The server manager SHALL compute a unique session directory per model path using SHA-256 hashing (first 8 hex chars).

#### Scenario: Different models get different sessions
- **GIVEN** two model files at different paths
- **WHEN** commands are invoked for each
- **THEN** each gets its own session directory under `~/.judo/sessions/`

### Requirement: Command forwarding
The client SHALL forward all remaining CLI arguments to the server over the TCP socket and stream the server's response to stdout.

#### Scenario: GraphQL query forwarded
- **GIVEN** a running server for `model.model`
- **WHEN** `judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'`
- **THEN** the arguments `graphql { esm { count(type: "EntityType") } }` are sent to the server and the JSON response is printed to stdout

### Requirement: Idle timeout
The server SHALL automatically shut down after an idle timeout (configurable via `--idle-timeout`, default 30 minutes) when no commands are received.

#### Scenario: Server shuts down after idle period
- **GIVEN** a running server with `--idle-timeout 5` (5 minutes)
- **WHEN** no commands are received for 5 minutes
- **THEN** the server shuts down and cleans up its session file

### Requirement: Server stop with dirty check
The `server stop` command SHALL warn about unsaved changes unless `--force` is specified.

#### Scenario: Stop with unsaved changes
- **GIVEN** a server with dirty (unsaved) ESM changes
- **WHEN** `server stop` is invoked without `--force`
- **THEN** the server reports unsaved changes and refuses to stop

#### Scenario: Force stop
- **GIVEN** a server with dirty ESM changes
- **WHEN** `server stop --force` is invoked
- **THEN** the server shuts down discarding unsaved changes
