# Test Results - 2024-12-15 Edge Case Testing

## Summary
- Total: 7 tests
- Passed: 7
- Failed: 0
- Skipped: 0

## Test Environment
- CLI JAR: `/home/botond/judo-ng/models/model-cli/model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar`
- Model: `~/rackinspect/application/model/target/generated-resources/model/rackinspect-esm.model`
- Date: 2024-12-15 10:56 CET

---

## Test 1: Server Auto-Start
- **Status**: PASS
- **Date**: 2024-12-15 10:50
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH server status`
- **Output**:
  ```
  Server Status
  =============
  Running:      true
  Port:         37169
  Model Path:   /home/botond/rackinspect/application/model/target/generated-resources/model/rackinspect-esm.model
  ```
- **Notes**: Server auto-started on first command. Port dynamically assigned.

---

## Test 2: Entity Count Query
- **Status**: PASS
- **Date**: 2024-12-15 10:51
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ esm { entityTypes: count(type: "EntityType") } }'`
- **Output**:
  ```json
  {"data":{"esm":{"entityTypes":59}}}
  ```
- **Notes**: 59 EntityTypes in rackinspect model.

---

## Test 3: Model Listing
- **Status**: PASS
- **Date**: 2024-12-15 10:51
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ _models }'`
- **Output**:
  ```json
  {"data":{"_models":["asm","esm","psm","rdbms","ui"]}}
  ```
- **Notes**: All 5 models available via lazy loading.

---

## Test 4: Mutation and Dirty State
- **Status**: PASS
- **Date**: 2024-12-15 10:53
- **Command**: Create EntityType mutation
- **Output**:
  ```
  Unsaved Changes: YES
  Dirty File: .rackinspect-esm.model.dirty (971454 bytes)
  ```
- **Notes**: Dirty flag set immediately, dirty file persisted within 500ms.

---

## Test 5: Discard Functionality
- **Status**: PASS
- **Date**: 2024-12-15 10:54
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH discard --force`
- **Output**:
  ```
  Changes discarded, model reloaded from: .../rackinspect-esm.model
  ```
- **Notes**: Entity was removed, dirty file deleted, dirty flag cleared.

---

## Test 6: External File Change Detection (CRITICAL)
- **Status**: PASS (Behavior confirmed - DATA LOSS DOCUMENTED)
- **Date**: 2024-12-15 10:55
- **Steps**:
  1. Create entity via mutation → success
  2. Verify dirty state → YES
  3. `touch $MODEL_PATH` (simulate external save)
  4. Wait 2 seconds for file watcher
  5. Check dirty state → NO
  6. Query entity → NULL (lost)
- **Output**:
  ```
  Step 1: success: true, fqn: rackinspect::entities::ExternalChangeTestEntity
  Step 6: resolve: null
  ```
- **Critical Finding**: External file changes cause mutation data loss. Client received "success" but mutation was discarded when file watcher reloaded model.
- **Recommendation**: Users should not edit models in Designer and CLI simultaneously.

---

## Test 7: Concurrent Mutations
- **Status**: PASS
- **Date**: 2024-12-15 10:56
- **Command**: 3 parallel mutation commands
- **Output**: All 3 entities created successfully
  ```
  ConcurrentTestEntity1: exists
  ConcurrentTestEntity2: exists
  ConcurrentTestEntity3: exists
  ```
- **Notes**: Mutations serialized via ReentrantLock. No data corruption.

---

## Cleanup
All test entities discarded after testing. Model returned to clean state.

## Key Findings

1. **Server Management**: Auto-start works correctly, port is dynamically assigned
2. **Dirty State**: Properly tracked in memory and persisted to disk
3. **Concurrency**: Lock-based serialization prevents data corruption
4. **External Changes**: FILE WATCHER CAUSES DATA LOSS when editing from multiple tools
5. **GraphQL API**: Queries and mutations work as documented

## Recommendations

1. Add warning in status output when model was recently reloaded due to external change
2. Consider adding "last reload timestamp" to server status
3. Document the Designer/CLI conflict prominently in user documentation
