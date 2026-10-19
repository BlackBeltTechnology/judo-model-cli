# Test Results - 2026-01-12

## Summary
- **Total**: 6 tests
- **Passed**: 6
- **Failed**: 0
- **Skipped**: 0
- **Test Category**: Race Condition Fix (stop + immediate query)

## Bug Description

When running `server stop --force && graphql '...'`, the query would fail with "Failed to start or connect to server" due to a race condition:

1. Client sends SHUTDOWN to old server
2. Old server begins shutdown (takes up to 5 seconds)
3. Client's `isDaemonRunning()` finds session, process alive, but server not responding
4. First call returns `true` (PING briefly succeeds during shutdown)
5. `getRunningDaemon()` calls `isDaemonRunning()` AGAIN (TOCTOU race)
6. Second call fails, cleans up session, returns `false`
7. Client gets empty session, fails

## Fixes Applied

### Fix 1: PID-aware session cleanup (ServerManager.java)
- Added `cleanupSessionIfOwned(Path modelPath, long currentPid)` method
- Server cleanup only deletes session file if PID matches current process
- Prevents old server from deleting new server's session during shutdown race

### Fix 2: Single check in ensureServerRunning (JudoModelClient.java)
- Changed from `isDaemonRunning()` + `getRunningDaemon()` to single `getRunningDaemon()` call
- Eliminates TOCTOU race between the two checks

### Fix 3: Retry on connection failure (JudoModelClient.java)
- Modified `call()` to retry if `forwardToServer()` returns -1 (connection refused)
- Modified `forwardToServer()` to return -1 on `ConnectException` instead of 1
- Up to 2 retry attempts with session cleanup between attempts

## Test Results

### Test 1: Cold Start
- **Status**: PASS
- **Command**: `server stop --force && graphql '{ _models { name } }'`
- **Expected**: Server starts and returns models
- **Actual**: Server started, returned all 5 models in 2.27s

### Test 2: Warm Query
- **Status**: PASS
- **Command**: `graphql '{ esm { entitytypes { totalCount } } }'`
- **Expected**: Fast response with correct count
- **Actual**: Returned totalCount: 72 in 0.48s

### Test 3: Query Command with Pluralization
- **Status**: PASS
- **Command**: `query asm EClass --limit 2`
- **Expected**: Field name `eclasses` (not `eclasss`)
- **Actual**: Response shows `"eclasses"` with totalCount: 1057

### Test 4: Pattern Filtering
- **Status**: PASS
- **Command**: `graphql '{ esm { entitytypes(where: {name: {startsWith: "User"}}) { ... } } }'`
- **Expected**: Find entities starting with "User"
- **Actual**: Found 4 entities: User, UserAddress, UserEmail, UserPhone

### Test 5: Stop + Immediate Query (Critical)
- **Status**: PASS
- **Command**: `server stop --force && graphql '{ esm { packages { totalCount } } }'`
- **Expected**: Query succeeds after server restart
- **Actual**: Query succeeded with totalCount: 18
- **Debug Output**:
  ```
  [DEBUG] Checking if server is running... (attempt 1)
  [DEBUG] Server already running on port 38197
  [DEBUG] Connection refused - server may be down
  [DEBUG] Server connection failed, cleaning up and retrying...
  [DEBUG] Checking if server is running... (attempt 2)
  [INFO] Starting server...
  [DEBUG] Server running on port 44563
  ```

### Test 6: Multiple Rapid Cycles
- **Status**: PASS
- **Command**: 3 cycles of `server stop --force && graphql '...'`
- **Expected**: All cycles succeed
- **Actual**: All 3 cycles completed successfully

## Files Changed

1. **ServerManager.java**
   - Added `cleanupSessionIfOwned(Path, long)` method (lines 194-213)

2. **JudoModelServer.java**
   - Changed `cleanup()` to use `cleanupSessionIfOwned()` with current PID (lines 1181-1184)

3. **JudoModelClient.java**
   - Simplified `ensureServerRunning()` to use single `getRunningDaemon()` call (lines 292-300)
   - Added retry loop in `call()` with up to 2 attempts (lines 200-226)
   - Modified `forwardToServer()` to return -1 on `ConnectException` (lines 463-466)

## Conclusion

The race condition has been fixed. The CLI now handles the "stop + immediate query" scenario gracefully by:
1. Preventing old servers from deleting new servers' session files
2. Detecting connection failures and retrying with a fresh server start
