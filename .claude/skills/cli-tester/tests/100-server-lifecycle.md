# Server Lifecycle Tests (100-199)

Tests for server process management. Use `--help` to discover exact command syntax.

**Note**: The CLI uses a daemon architecture. The thin client auto-starts the server if not running.

---

## Test 101: Server Auto-Start

### Purpose
Verify server starts automatically on first command

### Precondition
- No server running for target model
- Session directory clean (~/.judo/sessions/)

### Action
Run any query command (e.g., `graphql '{ _models }'`)

### Expected
- Command succeeds
- Server process started in background
- Session directory created with port/PID in ~/.judo/sessions/{hash}/
- Daemon log created at ~/.judo/sessions/{hash}/daemon.log

### Verification
Run `server status` to verify running state

---

## Test 102: Server Status - Running

### Purpose
Verify status command reports running server correctly

### Precondition
- Server running for target model

### Action
Run `server status`

### Expected
- Shows "Running: true"
- Displays port number
- Shows model path
- Shows unsaved changes status (isDirty: false or true)

---

## Test 103: Server Status - JSON Output

### Purpose
Verify status can output JSON for scripting

### Precondition
- Server running

### Action
Run `server status --json`

### Expected
- Valid JSON output
- Contains: running, port, modelPath, isDirty, dirtyFilePath
- Parseable by jq

---

## Test 104: Server Stop - Clean

### Purpose
Verify server stops cleanly when no dirty state

### Precondition
- Server running
- No unsaved changes

### Action
Run `server stop`

### Expected
- Server process terminates
- Exit code 0
- Session directory cleaned up
- Daemon log retained

---

## Test 105: Server Stop - Force

### Purpose
Verify force stop works regardless of state

### Precondition
- Server running
- May have unsaved changes

### Action
Run `server stop --force`

### Expected
- Server terminates despite dirty state
- Exit code 0
- Dirty file may remain in model directory

---

## Test 106: Server Stop - Blocked When Dirty

### Purpose
Verify normal stop blocked when unsaved changes exist

### Precondition
- Server running
- Unsaved changes present (create an entity)

### Action
Attempt `server stop` (without --force)

### Expected
- Stop rejected with exit code 1
- Error message: "There are unsaved changes. Use --force to stop anyway, or 'save' first."
- Server remains running

---

## Test 107: Multiple Stop Attempts

### Purpose
Verify graceful handling of stopping already-stopped server

### Precondition
- Server not running

### Action
Run `server stop`

### Expected
- Graceful response: "No server is running."
- Exit code 0
- No error/crash

---

## Test 108: Server PID Accuracy

### Purpose
Verify reported PID matches actual process

### Precondition
- Server running

### Action
1. Get PID from `server status --json` (extract .pid field)
2. Verify process exists: `ps -p <pid>`

### Expected
- PID exists
- Process command is `java ... JudoModelServer`

---

## Test 109: Server Port Binding

### Purpose
Verify server binds to reported port

### Precondition
- Server running

### Action
1. Get port from `server status --json`
2. Verify port is listening: `netstat -an | grep <port>` or `lsof -i :<port>`

### Expected
- Port is in use
- Bound to localhost
- Accepts connections

---

## Test 110: Server Session Files

### Purpose
Verify session metadata files created correctly

### Precondition
- Server running

### Action
1. Compute session directory from model path hash
2. Check ~/.judo/sessions/{hash}/session.json

### Expected
- session.json exists
- Contains: modelPath, port, pid, timestamp
- Valid JSON format

---

## Test 111: Server Daemon Log

### Purpose
Verify daemon log file is created and populated

### Precondition
- Server running

### Action
Check ~/.judo/sessions/{hash}/daemon.log

### Expected
- Log file exists
- Contains server startup messages
- Shows loaded models

---

## Test 112: Server Startup Time

### Purpose
Verify server starts within reasonable time

### Precondition
- No server running

### Action
1. Time first command that triggers auto-start
2. Measure until command completes

### Expected
- Server ready within 5 seconds
- First command succeeds
- Subsequent commands are faster (server already loaded)

---

## Test 113: Server Idle Timeout - Default

### Purpose
Verify server shuts down after default idle period

### Precondition
- Server started with default settings

### Action
1. Run a command to start server
2. Wait 15+ minutes without activity
3. Check if server still running

### Expected
- Server automatically shuts down after 15 minutes idle
- Next command auto-starts new server

---

## Test 114: Server Idle Timeout - Custom

### Purpose
Verify custom idle timeout can be configured

### Precondition
- Server not running

### Action
1. Start server with `--idle-timeout 1` (1 minute)
2. Wait 2 minutes
3. Check status

### Expected
- Server shuts down after 1 minute of inactivity
- Session cleaned up

---

## Test 115: Server Idle Timeout - Disabled

### Purpose
Verify idle timeout can be disabled

### Precondition
- Server not running

### Action
Start server with `--idle-timeout 0`

### Expected
- Server does not auto-shutdown
- Remains running indefinitely until explicitly stopped

---

## Test 116: Model Path Auto-Discovery

### Purpose
Verify CLI discovers model file automatically

### Precondition
- Run from project root (where ./model/ directory exists)
- Exactly one .model file in ./model/ directory

### Action
Run any command without --model-path flag

### Expected
- Model file auto-discovered from ./model/
- Command succeeds
- Server starts with correct model

---

## Test 117: Model Path - Explicit

### Purpose
Verify explicit model path works

### Precondition
- Model file at known path

### Action
Run command with `--model-path /path/to/model.model`

### Expected
- Server starts with specified model
- Command succeeds

---

## Test 118: Database Provider Selection

### Purpose
Verify --db flag selects correct RDBMS model

### Precondition
- Multiple RDBMS models available (e.g., rdbms_postgresql.model, rdbms_hsqldb.model)

### Action
Run with `--db hsqldb`

### Expected
- Server loads hsqldb variant of RDBMS model
- GraphQL queries against rdbms model use hsqldb variant

---

## Test 119: Verbose Logging

### Purpose
Verify -v/--verbose flag enables DEBUG logging

### Precondition
- Server running

### Action
Run any command with `-v` flag

### Expected
- DEBUG level messages visible in output
- More detailed logging than default INFO level
