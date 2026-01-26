# Client-Server Communication Tests (300-399)

Tests for client-server interaction. Use `--help` to discover exact command syntax.

---

## Test 301: Client Connects to Running Server

### Purpose
Verify client connects to existing server

### Precondition
- Server already running for model

### Action
Run any command

### Expected
- Command succeeds
- Uses existing server (no new process)

---

## Test 302: Client Auto-Starts Server

### Purpose
Verify client starts server if none running

### Precondition
- No server running for model

### Action
Run any command

### Expected
- Server started automatically
- Command succeeds
- Session created

---

## Test 303: Client Handles Server Not Responding

### Purpose
Verify graceful handling when server unresponsive

### Precondition
- Session exists but server not responding (frozen/killed)

### Action
Run command

### Expected
- Timeout or detection
- Appropriate error message
- May restart server

---

## Test 304: Client Timeout Behavior

### Purpose
Verify client has reasonable timeout

### Precondition
- Server responding slowly or not at all

### Action
Run command

### Expected
- Times out eventually
- Doesn't hang forever
- Clear error message

---

## Test 305: Client Reconnection After Restart

### Purpose
Verify client works after server restart

### Precondition
- Server running
- Commands working

### Action
1. Stop server
2. Start server again
3. Run command

### Expected
- Command succeeds
- Client connects to new server instance

---

## Test 306: Command Forwarding Accuracy

### Purpose
Verify commands forwarded correctly to server

### Precondition
- Server running

### Action
Run command with specific arguments

### Expected
- Server receives exact arguments
- Response matches expected

---

## Test 307: Large Response Handling

### Purpose
Verify large query results transmitted correctly

### Precondition
- Model has many elements

### Action
Query all elements

### Expected
- Complete response received
- No truncation
- No memory issues

---

## Test 308: Binary/Special Characters in Response

### Purpose
Verify special characters in data handled correctly

### Precondition
- Model has elements with special characters in names/descriptions

### Action
Query those elements

### Expected
- Characters preserved correctly
- No encoding issues

---

## Test 309: Concurrent Client Requests

### Purpose
Verify multiple simultaneous client requests handled

### Precondition
- Server running

### Action
Run multiple commands in parallel

### Expected
- All commands complete
- Results are correct
- No interference

---

## Test 310: Client Error Propagation

### Purpose
Verify server errors propagated to client

### Precondition
- Server running

### Action
Run command that causes server-side error

### Expected
- Error returned to client
- Appropriate exit code
- Useful error message

---

## Test 311: Client Exit Codes

### Purpose
Verify appropriate exit codes for success/failure

### Precondition
- Server running

### Action
1. Run successful command, check exit code
2. Run failing command, check exit code

### Expected
- Success: exit code 0
- Failure: non-zero exit code

---

## Test 312: Connection Refused Handling

### Purpose
Verify handling when server port refuses connection

### Precondition
- Session claims server on port X
- Port X not actually listening

### Action
Run command

### Expected
- Detects connection refused
- May restart server or show error
