# Concurrency Tests (1000-1099)

Tests for parallel operations and thread safety. Use `--help` to discover exact command syntax.
Parallel **reads** on one model are supported; parallel **edits** are not (by design; parallel editing = copies + `merge`, see 1300/1350).
Run this group on its own demo copy (`clone-demo.sh 1000-concurrency`).

---

## Test 1001: Parallel Queries - Same Type

### Purpose
Verify multiple queries can run simultaneously

### Precondition
- Server running

### Action
Run several queries in parallel (background processes)

### Expected
- All queries complete
- All return correct results
- No interference

---

## Test 1002: Parallel Queries - Different Types

### Purpose
Verify queries to different types run concurrently

### Precondition
- Server running

### Action
Query different types in parallel

### Expected
- All queries succeed
- Results correct

---

## Test 1004: Query During Mutation

### Purpose
Verify queries work while mutation in progress

### Precondition
- Server running

### Action
Run mutation and query simultaneously

### Expected
- Query returns consistent state
- Mutation completes
- No deadlock

### Cleanup
Discard changes

---

## Test 1007: Multiple Clients Same Model

### Purpose
Verify multiple client processes can connect

### Precondition
- Server running

### Action
Run commands from multiple terminal sessions

### Expected
- All clients connect to same server
- Commands execute correctly
- Consistent view of model

---

## Test 1008: Status During Operation

### Purpose
Verify status can be queried during other operations

### Precondition
- Server running

### Action
Run long query and status check in parallel

### Expected
- Status returns
- Doesn't wait for query

---

## Test 1010: Save During Query

### Purpose
Verify save works while queries running

### Precondition
- Server running
- Dirty state
- Backup model

### Action
Start long query, then save

### Expected
- Both operations complete
- No deadlock
- Save persists correctly

### Cleanup
Restore model

---

## Test 1011: Discard During Query

### Purpose
Verify discard works while queries running

### Precondition
- Server running
- Dirty state

### Action
Start query, then discard

### Expected
- Both operations complete
- Model reverted after discard
- Query returns some result

---

## Test 1012: Rapid Start/Stop

### Purpose
Verify rapid server start/stop doesn't corrupt

### Precondition
- No server running

### Action
Rapidly start and stop server multiple times

### Expected
- Each cycle completes
- No orphan processes
- Sessions clean up properly

---

## Test 1013: Connection Pool Exhaustion

### Purpose
Verify handling of many concurrent connections

### Precondition
- Server running

### Action
Open many concurrent client connections

### Expected
- Handles gracefully
- Queues or rejects excess
- No crash
