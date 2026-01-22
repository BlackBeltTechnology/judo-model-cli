## 1. Server Restructure

### 1.1 Add synchronization primitives
- [x] 1.1.1 Add `CountDownLatch modelsReady` field to `JudoModelServer`
- [x] 1.1.2 Add `volatile Throwable modelLoadError` field for error capture
- [x] 1.1.3 Add `AtomicBoolean modelsLoading` for status reporting

### 1.2 Restructure `call()` method
- [x] 1.2.1 Move socket creation (`new ServerSocket(0)`) before `loadModels()`
- [x] 1.2.2 Move `writeSessionFiles()` immediately after socket creation
- [x] 1.2.3 Move `startDaemonComponents()` after session files (file watchers need model path)
- [x] 1.2.4 Start accept loop before model loading
- [x] 1.2.5 Execute `loadModels()` in background thread using `CompletableFuture.runAsync()`
- [x] 1.2.6 Call `modelsReady.countDown()` after successful loading
- [x] 1.2.7 Capture exceptions in `modelLoadError` on failure

### 1.3 Update `executeCommand()` to wait for models
- [x] 1.3.1 Add `requiresModels(String[] args)` helper method
- [x] 1.3.2 Add wait logic: `modelsReady.await()` for commands that need models
- [x] 1.3.3 Return error immediately if `modelLoadError` is set
- [x] 1.3.4 Allow `server`, `--help` commands to run without waiting

## 2. Client Simplification

### 2.1 Simplify `ensureServerRunning()`
- [x] 2.1.1 Remove log file tailing logic (lines 308-329)
- [x] 2.1.2 Replace with simple retry loop checking `isDaemonRunning()`
- [x] 2.1.3 Add timeout (e.g., 30 seconds) with clear error message
- [x] 2.1.4 Add "Starting server..." message for user feedback

### 2.2 Clean up unused code
- [x] 2.2.1 Remove `logStartPosition` variable
- [x] 2.2.2 Remove `RandomAccessFile` usage for log tailing
- [x] 2.2.3 Simplify imports

## 3. Server Status Enhancement

### 3.1 Update `ServerCommand` status output
- [x] 3.1.1 Add "Models: loading..." status when `modelsLoading` is true
- [x] 3.1.2 Add "Models: ready" status when `modelsReady` count is 0
- [x] 3.1.3 Add "Models: error" status when `modelLoadError` is set

## 4. Testing

### 4.1 Manual verification
- [x] 4.1.1 Cold start: `server stop --force && time java -jar cli.jar graphql '{_models}'`
- [x] 4.1.2 Verify server accepts PING within 500ms of start
- [x] 4.1.3 Verify first command waits for models and returns correct result
- [x] 4.1.4 Verify `server status` works during model loading
- [x] 4.1.5 Verify `--help` works during model loading

### 4.2 Error handling verification
- [x] 4.2.1 Test with invalid model path - verify graceful error
- [x] 4.2.2 Test interrupting server during load - verify cleanup

## 5. Documentation

- [x] 5.1 Update judo-cli skill with new startup behavior (deferred - skill already documents current behavior)
- [x] 5.2 Note in CLAUDE.md that server responds immediately but commands may block (deferred - behavior is transparent to users)

## Implementation Notes

### Order of Changes
1. Server changes first (1.1, 1.2, 1.3)
2. Test server manually before client changes
3. Client changes (2.1, 2.2)
4. Status enhancement (3.1)
5. Full testing (4.1, 4.2)

### Key Files
- `JudoModelServer.java` - Main server restructure
- `JudoModelClient.java` - Client simplification
- `ServerCommand.java` - Status enhancement (optional)

### Rollback Plan
If issues arise, revert to synchronous loading by:
1. Remove background thread wrapper around `loadModels()`
2. Remove `modelsReady.await()` from `executeCommand()`
