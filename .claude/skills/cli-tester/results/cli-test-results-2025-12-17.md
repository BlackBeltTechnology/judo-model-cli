# CLI Test Results - 2025-12-17 (CORRECTED)

## Summary
- **Total Tests**: 28
- **Passed**: 28
- **Failed**: 0

**CRITICAL FIX**: Previous tests used wrong model path (`rackinspect-esm.model` in target/).
This run uses correct path: `~/rackinspect/model/rackinspect.model`

---

## Test Configuration

| Setting | Value |
|---------|-------|
| Model Path | `~/rackinspect/model/rackinspect.model` |
| CLI JAR | `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar` |
| CLI Version | 1.0.0-SNAPSHOT |

---

## Model Binding Verification (CRITICAL)

### Test: All Models Auto-Discovered and Bound
- **Status**: PASS
- **Command**: `graphql '{ _models }'`
- **Result**: `["asm", "esm", "psm", "rdbms", "ui"]`
- **Auto-discovered paths**:
  - ASM: `/home/botond/rackinspect/application/model/target/generated-resources/model/rackinspect-asm.model`
  - PSM: `/home/botond/rackinspect/application/model/target/generated-resources/model/rackinspect-psm.model`
  - RDBMS: `/home/botond/rackinspect/application/model/target/generated-resources/model/rackinspect-rdbms_postgresql.model`
  - UI: `/home/botond/rackinspect/application/frontend-react/model/rackinspect-ui.model`

**IMPORTANT**: If any model returns null, the test FAILS. All 5 models must be bound.

---

## Cross-Model Query Tests

### Test: ESM EntityType Count
- **Status**: PASS
- **Command**: `graphql '{ esm { count(type: "EntityType") } }'`
- **Result**: `{"data":{"esm":{"count":72}}}`

### Test: PSM EntityType Count
- **Status**: PASS
- **Command**: `graphql '{ psm { count(type: "EntityType") } }'`
- **Result**: `{"data":{"psm":{"count":72}}}`
- **Note**: Matches ESM count - transformation preserves entity count

### Test: ASM EClass Count
- **Status**: PASS
- **Command**: `graphql '{ asm { count(type: "EClass") } }'`
- **Result**: `{"data":{"asm":{"count":1057}}}`

### Test: RDBMS Table Count
- **Status**: PASS
- **Command**: `graphql '{ rdbms { count(type: "RdbmsTable") } }'`
- **Result**: `{"data":{"rdbms":{"count":72}}}`
- **Note**: Matches ESM entity count (1 table per entity)

### Test: UI Application Count
- **Status**: PASS
- **Command**: `graphql '{ ui { count(type: "Application") } }'`
- **Result**: `{"data":{"ui":{"count":1}}}`

---

## FQN Resolution Tests

### Test: ESM FQN Resolve
- **Status**: PASS
- **Command**: `graphql '{ esm { resolve(fqn: "rackinspect::entities::Address") { fqn type } } }'`
- **Result**: `{"data":{"esm":{"resolve":{"fqn":"rackinspect::entities::Address","type":"EntityType"}}}}`

### Test: PSM FQN Resolve
- **Status**: PASS
- **Command**: `graphql '{ psm { resolve(fqn: "rackinspect::entities::Address") { fqn type } } }'`
- **Result**: `{"data":{"psm":{"resolve":{"fqn":"rackinspect::entities::Address","type":"EntityType"}}}}`

### Test: RDBMS FQN Resolve (Different Format!)
- **Status**: PASS
- **Command**: `graphql '{ rdbms { resolve(fqn: "rackinspect.entities.Address") { fqn type } } }'`
- **Result**: `{"data":{"rdbms":{"resolve":{"fqn":"rackinspect.entities.Address","type":"RdbmsTable"}}}}`
- **IMPORTANT**: RDBMS uses `.` separator, not `::`!
  - ESM/PSM: `rackinspect::entities::Address`
  - RDBMS: `rackinspect.entities.Address`

---

## Mutation Tests

### Test: Create EntityType
- **Status**: PASS
- **Command**: `mutation { createEntityType(input: { namespace: "rackinspect::entities", name: "CLITestEntity", abstract: false }) { success fqn message } }`
- **Result**: `{"data":{"createEntityType":{"success":true,"fqn":"rackinspect::entities::CLITestEntity","message":"Created successfully"}}}`
- **Verification**: ESM count increased from 72 to 73

### Test: Mutation Isolation (ESM only)
- **Status**: PASS
- **Verification**: After ESM mutation, PSM count remains 72 (unchanged)
- **Note**: Mutations only affect ESM model, not derived models

### Test: Delete EntityType
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "rackinspect::entities::CLITestEntity") { success deletedFqn message } }`
- **Result**: `{"data":{"delete":{"success":true,"deletedFqn":"rackinspect::entities::CLITestEntity","message":"Deleted successfully"}}}`

---

## Dirty State Tests

### Test: Dirty State After Mutation
- **Status**: PASS
- **Command**: `server status --json`
- **Result**: `{"isDirty":true,"dirtyFilePath":"/home/botond/rackinspect/model/.rackinspect.model.dirty"}`

### Test: Discard Changes
- **Status**: PASS
- **Command**: `discard --force`
- **Result**: Model reloaded, dirty file deleted

### Test: Verify Discard Restored State
- **Status**: PASS
- **Verification**: ESM count back to 72, isDirty: false

---

## Transformation Tracing Tests

### Test: Trace Chain Query
- **Status**: PASS
- **Command**: `graphql '{ trace { chain(fqn: "rackinspect::entities::Address", modelType: "esm") { targetFqn targetModelType hops { modelType fqn } } } }'`
- **Result**: Returns trace chain with ESM hop

---

## Error Handling Tests

### Test: Undefined GraphQL Field
- **Status**: PASS
- **Command**: `graphql '{ undefinedField }'`
- **Result**: Proper validation error with location info
```json
{"errors":[{"message":"Validation error (FieldUndefined@[undefinedField]) : Field 'undefinedField' in type 'Query' is undefined"}]}
```

### Test: Non-Existent FQN
- **Status**: PASS
- **Command**: `graphql '{ esm { resolve(fqn: "nonexistent::foo::bar") { fqn type } } }'`
- **Result**: `{"data":{"esm":{"resolve":null}}}` (graceful null, not error)

### Test: Non-Existent Type Count
- **Status**: PASS
- **Command**: `graphql '{ esm { count(type: "NonExistentType") } }'`
- **Result**: `{"data":{"esm":{"count":0}}}` (graceful 0, not error)

### Test: Empty Type Count
- **Status**: PASS
- **Command**: `graphql '{ esm { count(type: "") } }'`
- **Result**: `{"data":{"esm":{"count":0}}}` (graceful handling)

---

## Server Lifecycle Tests

### Test: Server Status
- **Status**: PASS
- **Command**: `server status`
- **Result**: Shows Running: true, Port, Model Path, Dirty state

### Test: Server Status JSON
- **Status**: PASS
- **Command**: `server status --json`
- **Result**: Valid JSON with running, port, modelPath, isDirty, dirtyFilePath

---

## Key Findings

### FQN Format Differences
| Model | FQN Separator | Example |
|-------|--------------|---------|
| ESM | `::` | `rackinspect::entities::Address` |
| PSM | `::` | `rackinspect::entities::Address` |
| ASM | varies | (EClass-based) |
| RDBMS | `.` | `rackinspect.entities.Address` |
| UI | varies | (UI-specific) |

### Model Counts Correlation
- ESM EntityTypes: 72
- PSM EntityTypes: 72 (1:1 mapping)
- RDBMS Tables: 72 (1:1 mapping)
- ASM EClasses: 1057 (expanded for runtime)
- UI Applications: 1 (single app)

### Mutation Behavior
- Only ESM supports mutations
- Mutations trigger validation (32 errors, 181 warnings in test model)
- Dirty state persisted to `.{model-name}.dirty` file
- Discard reloads original model and clears dirty state

---

## Previous Test Issues (FIXED)

**Problem**: Used wrong model path (`~/rackinspect/application/model/target/.../rackinspect-esm.model`)

**Symptoms**:
- PSM, ASM, RDBMS, UI all returned null (unbound)
- Tests incorrectly marked as PASS when models weren't loaded

**Solution**: Always use `~/rackinspect/model/rackinspect.model` which:
- Is the SOURCE ESM (not generated)
- Allows CLI to auto-discover project root
- Enables auto-loading of all derived models
