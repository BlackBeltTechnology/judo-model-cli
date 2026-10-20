# Session Management Tests (200-299)

Tests for session directory and file management. Use `--help` to discover exact command syntax.

---

## Test 201: Session Directory Created

### Purpose
Verify session directory created on server start

### Precondition
- No existing session for model
- Session base directory exists (~/.judo/sessions/)

### Action
Start server for model

### Expected
- Session directory created
- Path based on model hash

---

## Test 202: Session Contains Port File

### Purpose
Verify session stores port information

### Precondition
- Server running

### Action
Check session directory contents

### Expected
- Port number stored in session
- Port matches actual server port

---

## Test 203: Session Contains PID

### Purpose
Verify session stores process ID

### Precondition
- Server running

### Action
Check session directory contents

### Expected
- PID stored in session
- PID matches actual server process

---

## Test 204: Session Cleanup on Stop

### Purpose
Verify session cleaned up when server stops

### Precondition
- Server running with session

### Action
Stop server cleanly

### Expected
- Session directory removed or marked inactive
- No stale session data

---

## Test 205: Multiple Sessions - Different Models

### Purpose
Verify independent sessions for different models

### Precondition
- Two different model files available

### Action
1. Start server for model A
2. Start server for model B

### Expected
- Two separate session directories
- Each tracks its own server
- No interference between sessions

---

## Test 206: Session Hash Deterministic

### Purpose
Verify same model path always produces same session hash

### Precondition
- Clean session state

### Action
1. Start server for model, note session hash
2. Stop server, clean session
3. Start server for same model again

### Expected
- Same session hash/directory both times

---

## Test 207: Stale Session Detection

### Purpose
Verify stale sessions (dead PID) are detected

### Precondition
- Session exists with invalid/dead PID

### Action
Attempt to use CLI with stale session

### Expected
- Detects stale session
- Starts new server or cleans up

---

## Test 208: Session Recovery After Crash

### Purpose
Verify recovery when server crashed leaving session

### Precondition
- Kill server process abruptly
- Session files remain

### Action
Run command against same model

### Expected
- Detects crashed state
- Starts new server
- Session updated

---

## Test 209: Session Directory Permissions

### Purpose
Verify session directory has appropriate permissions

### Precondition
- Server running with session

### Action
Check session directory permissions

### Expected
- Owner read/write access
- No world access to sensitive data

---

## Test 210: Session Base Directory Creation

### Purpose
Verify base session directory created if missing

### Precondition
- ~/.judo/sessions/ does not exist

### Action
Start server

### Expected
- Base directory created
- Session directory created within

---

## Test 211: Session With Special Path Characters

### Purpose
Verify session handles model paths with spaces/special chars

### Precondition
- Model file at path with spaces or special characters

### Action
Start server for that model

### Expected
- Session created successfully
- Path handled correctly in hash

---

## Test 212: Session Log File

### Purpose
Verify server output captured in session

### Precondition
- Server running

### Action
Check session directory for log file

### Expected
- Log file exists
- Contains server startup info
- Useful for debugging
