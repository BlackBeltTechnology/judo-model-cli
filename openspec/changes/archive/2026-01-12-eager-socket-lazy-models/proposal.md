## Why

The server startup feels "janky" - users often perceive the server as starting twice. The root cause is a race condition in the client-server handshake:

1. Client starts server process
2. Server blocks on `loadModels()` (ESM loading takes 1-3 seconds)
3. Client polls `isDaemonRunning()` which sends PING - fails because socket not open yet
4. Client continues polling, tailing log file for progress
5. Server finishes loading, opens socket, writes session.json
6. Client finally connects

This creates:
- Unnecessary delays while client waits for session.json
- Log file tailing race conditions (file may not exist yet)
- Confusing output with duplicate messages
- Poor UX with no feedback during model loading

## What Changes

Restructure server startup to open the socket immediately and load models in background:

1. **Eager Socket Opening**: Server opens socket and writes session.json BEFORE loading models
2. **Background Model Loading**: ESM and derived models load asynchronously after socket is ready
3. **Command Blocking**: Commands that need models block until loading completes
4. **Remove Log Tailing**: Client connects via socket immediately instead of tailing log files

### New Startup Flow

```
Server Start:
1. Open ServerSocket (immediate)
2. Write session.json (immediate)
3. Start accepting connections (immediate)
4. Load models in background thread
5. Commands wait for models if needed

Client Connect:
1. Check isDaemonRunning() -> PING works immediately
2. Connect and forward command
3. Server blocks command until models ready
4. Return result
```

## Impact

- Affected code:
  - `JudoModelServer.java` - Restructure `call()` to open socket first, load models async
  - `JudoModelClient.java` - Simplify `ensureServerRunning()` to remove log tailing
  - `ServerManager.java` - May need status field in session.json (optional)
- Affected behavior:
  - Server responds to PING immediately after start
  - First command may block while models load (instead of client polling)
  - Cleaner startup output without duplicate log messages
