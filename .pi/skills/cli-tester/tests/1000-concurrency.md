# Concurrency Tests (1000-1099)

Tests for parallel operations and thread safety. Use `--help` to discover exact command syntax.
Parallel **reads** on one model are supported; parallel **edits** are not (1003/1005/1006/1009 retired).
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

## Test 1003: Parallel Mutations - Serialized

**RETIRED** - parallel edits on one model are not supported (one model = one session = one writer, DECISIONS [53]). Parallel editing = separate copies + `merge`: see `1300-merge.md` / `1350-merge-scenarios.md`. Do not run.

### Purpose
Verify mutations are properly serialized

### Precondition
- Server running

### Action
Run multiple create mutations in parallel

### Expected
- All mutations complete
- No data corruption
- Final count correct

### Cleanup
Discard changes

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

## Test 1005: No Data Corruption Under Load

**RETIRED** - parallel edits on one model are not supported (one model = one session = one writer, DECISIONS [53]). Parallel editing = separate copies + `merge`: see `1300-merge.md` / `1350-merge-scenarios.md`. Do not run.

### Purpose
Verify model integrity under concurrent access

### Precondition
- Server running

### Action
1. Run many mutations in parallel
2. Query final state
3. Verify count matches expected

### Expected
- Count is accurate
- No missing or duplicate elements
- No model corruption

### Cleanup
Discard changes

---

## Test 1006: Lock Prevents Race Conditions

**RETIRED** - parallel edits on one model are not supported (one model = one session = one writer, DECISIONS [53]). Parallel editing = separate copies + `merge`: see `1300-merge.md` / `1350-merge-scenarios.md`. Do not run.

### Purpose
Verify locking mechanism works

### Precondition
- Server running

### Action
Rapid successive mutations to same element

### Expected
- No race conditions
- Final state consistent
- All mutations applied in order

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

## Test 1009: Dirty State Under Concurrency

**RETIRED** - parallel edits on one model are not supported (one model = one session = one writer, DECISIONS [53]). Parallel editing = separate copies + `merge`: see `1300-merge.md` / `1350-merge-scenarios.md`. Do not run.

### Purpose
Verify dirty tracking works with concurrent mutations

### Precondition
- Server running
- State is clean

### Action
Run multiple mutations in parallel

### Expected
- Dirty state set
- All changes tracked
- Dirty file written correctly

### Cleanup
Discard changes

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
