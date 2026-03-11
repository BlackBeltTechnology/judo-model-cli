## Architecture Overview

### Current Flow (Problematic)

```
JudoModelClient                           JudoModelServer
     │                                          │
     ├─ startServerProcess() ──────────────────►│
     │                                          ├─ loadModels() [BLOCKS 1-3s]
     │  ┌─────────────────────────────┐         │   ├─ Load ESM
     │  │ WAIT LOOP:                  │         │   ├─ Setup loaders
     │  │  - Tail daemon.log          │         │   └─ Create GraphQL schema
     │  │  - Check isDaemonRunning()  │◄──FAIL──┤
     │  │    (PING times out)         │         │
     │  │  - Sleep 100ms              │         ├─ serverSocket = new ServerSocket()
     │  └─────────────────────────────┘         ├─ writeSessionFiles()
     │                                          ├─ startDaemonComponents()
     │◄─────────── PING succeeds ───────────────┤
     ├─ forwardToServer() ─────────────────────►│
     │◄─────────── Result ──────────────────────┤
```

### Proposed Flow (Fix 4)

```
JudoModelClient                           JudoModelServer
     │                                          │
     ├─ startServerProcess() ──────────────────►│
     │                                          ├─ serverSocket = new ServerSocket() [IMMEDIATE]
     │                                          ├─ writeSessionFiles() [IMMEDIATE]
     │                                          ├─ running.set(true)
     │                                          ├─ Start ACCEPT LOOP in main thread
     │  ┌─────────────────────────────┐         │
     │  │ Check isDaemonRunning()     │◄──OK────┤ (PING works immediately)
     │  └─────────────────────────────┘         │
     ├─ forwardToServer() ─────────────────────►│
     │                                          │   ┌───────────────────────────┐
     │         [CLIENT WAITS]                   │   │ BACKGROUND: loadModels()  │
     │                                          │   │  - Load ESM               │
     │                                          │   │  - Setup loaders          │
     │                                          │   │  - Create GraphQL schema  │
     │                                          │   │  - modelsReady.set(true)  │
     │                                          │   └───────────────────────────┘
     │                                          ├─ executeCommand() waits for modelsReady
     │◄─────────── Result ──────────────────────┤
```

## Key Design Decisions

### 1. Model Loading Synchronization

Use a `CountDownLatch` or `CompletableFuture` to signal when models are ready:

```java
private final CountDownLatch modelsReady = new CountDownLatch(1);

// In background thread:
loadModels();
modelsReady.countDown();

// In executeCommand():
modelsReady.await(); // Blocks until models loaded
```

**Why CountDownLatch?**
- Simple, one-time signal
- Thread-safe
- No polling needed
- Commands naturally block until ready

### 2. Error Handling During Loading

If model loading fails:
1. Log the error
2. Set an error flag
3. Commands that need models return error immediately
4. Server continues running for `server status` etc.

```java
private volatile Throwable modelLoadError = null;

// In executeCommand():
if (modelLoadError != null) {
    LOG.error("Models failed to load: {}", modelLoadError.getMessage());
    return 1;
}
```

### 3. Commands That Don't Need Models

Some commands should work immediately without waiting:
- `server status` - Show server state
- `server stop` - Stop server
- `--help` - Show help

```java
private boolean requiresModels(String[] args) {
    if (args.length == 0) return false;
    String cmd = args[0];
    return !Set.of("server", "--help", "-h").contains(cmd);
}
```

### 4. Client Simplification

Remove log file tailing entirely:

```java
// OLD (complex, racy):
while (true) {
    // Tail log file
    // Check isDaemonRunning()
    // Sleep
}

// NEW (simple):
startServerProcess(modelFile);
Thread.sleep(200); // Brief pause for socket to open
while (!ServerManager.isDaemonRunning(modelFile)) {
    Thread.sleep(100);
}
return ServerManager.getRunningDaemon(modelFile);
```

Or even simpler - just try to connect with retries:

```java
startServerProcess(modelFile);
for (int i = 0; i < 50; i++) { // 5 seconds max
    if (ServerManager.isDaemonRunning(modelFile)) {
        return ServerManager.getRunningDaemon(modelFile);
    }
    Thread.sleep(100);
}
throw new RuntimeException("Server failed to start");
```

### 5. Progress Feedback (Optional Enhancement)

For better UX, print a simple message:

```java
// In client, after starting server:
System.err.println("Starting server...");

// Server startup will block on first command,
// but user knows something is happening
```

## Thread Safety Considerations

1. **modelsReady latch**: Thread-safe by design
2. **modelLoadError**: volatile for visibility
3. **crossModelSchema**: Set once during loading, read-only after
4. **modelSchemaRegistry**: Already thread-safe for reads

## Backward Compatibility

- No protocol changes (PING/PONG/EXEC unchanged)
- No session.json format changes
- Commands behave identically (just faster startup)
- Log file still written (for debugging) but not tailed

## Testing Strategy
Use cli-tester to test, always.

1. **Unit test**: Verify modelsReady latch works correctly
2. **Integration test**: Start server, send command before models ready, verify it waits
3. **Manual test**: Run `time java -jar cli.jar graphql '{_models}'` and verify fast startup
