# Test Results - 2025-12-17: Trace Factory Methods Implementation

## Summary
- **Total**: 2 tests
- **Passed**: 1 (partial)
- **Failed**: 1
- **Issue Found**: Models not available from Schema static getters when loading traces

## Changes Made
Implemented use of existing Tatami trace infrastructure:
1. Modified `ModelTransformationTracer` to use factory methods from tatami-base
2. Added dependencies: `judo-tatami-esm2psm`, `judo-tatami-psm2asm`, `judo-tatami-asm2rdbms`
3. Replaced manual trace loading with `Esm2PsmTransformationTrace.fromModelsAndTrace()`, etc.
4. Added chain traversal methods adapted from `TransformationTraceServiceImpl`

### Files Modified:
- `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/src/main/java/hu/blackbelt/judo/cli/graphql/ModelTransformationTracer.java`
- `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/pom.xml`
- `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/src/main/java/hu/blackbelt/judo/cli/JudoModelServer.java`

---

## Test 1201: Trace Query Namespace Exists
- **Status**: PASS
- **Date**: 2025-12-17 09:09
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ _models }'`
- **Output**:
  ```json
  {
    "data": {
      "_models": ["asm", "esm", "psm", "rdbms", "ui"]
    }
  }
  ```
- **Notes**: Basic GraphQL works, all models listed

---

## Test 1204: Trace RDBMS Element to ESM
- **Status**: FAIL - Models not loaded
- **Date**: 2025-12-17 09:10
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ trace { toEsm(fqn: "rackinspect.entities.Country", modelType: "rdbms") { esmFqn } } }'`
- **Output**:
  ```
  Loading transformation traces on demand...
  Loading trace esm2psm from .../rackinspect-esm2psm.model
  ESM or PSM model not loaded, cannot create trace
  Loading trace psm2asm from .../rackinspect-psm2asm.model
  PSM or ASM model not loaded, cannot create trace
  Loading trace asm2rdbms_postgresql from .../rackinspect-asm2rdbms_postgresql.model
  ASM or RDBMS model not loaded, cannot create trace
  Loaded 0 transformation traces

  {
    "data": {
      "trace": {
        "toEsm": null
      }
    }
  }
  ```
- **Notes**:
  - ✅ `trace` field exists in schema
  - ✅ Lazy loading triggered correctly
  - ✅ Trace files found at correct paths
  - ❌ `EsmModelSchema.getSharedModel()` returns null
  - ❌ `PsmModelSchema.getSharedModel()` returns null
  - ❌ `AsmModelSchema.getSharedModel()` returns null
  - ❌ `RdbmsModelSchema.getSharedModel()` returns null
  - **Root cause**: Models are not being stored in Schema static fields, or timing issue with lazy loading

---

## Analysis

### Problem Identified
The factory methods require model instances, but `EsmModelSchema.getSharedModel()` etc. return null. This suggests either:
1. Models are never stored in the Schema static fields
2. Lazy loading hasn't triggered yet when `ensureTracesLoaded()` is called
3. The Schema classes don't have the static getter/setter methods we expect

### Next Steps
1. Check if `EsmModelSchema.setSharedModel()` is called in `JudoModelServer`
2. Verify lazy loading order - ensure models are loaded before traces
3. Consider passing models directly to `ModelTransformationTracer` instead of using static getters
4. Alternative: Store model instances in `ModelTransformationTracer` when models are loaded

---

## Environment
- CLI JAR: `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar`
- Model: `~/rackinspect/model/rackinspect.model`
- Derived models: `~/rackinspect/application/model/target/generated-resources/model/`
