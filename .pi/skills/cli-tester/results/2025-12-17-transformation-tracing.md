# Test Results - 2025-12-17: Transformation Tracing

## Summary
- Total: 5 tests
- Passed: 5
- Failed: 0
- Skipped: 0

## Test Implementation Details

**New API Design**: Replaced `toEsm()` and `descendants()` with single `chain()` query that parses composite xmi:ids.

**Key Innovation**: XmiIdTracer utility class performs lightweight string parsing instead of complex ResourceSet traversal.

---

## Test 1201: Trace Query Namespace Exists
- **Status**: PASS
- **Date**: 2025-12-17 10:02
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ __type(name: "TraceQuery") { fields { name description } } }'`
- **Output**:
  ```json
  {
    "fields": [{
      "name": "chain",
      "description": "Extract transformation chain from element's composite xmi:id"
    }]
  }
  ```
- **Notes**: New API has single `chain()` field instead of `toEsm()` and `descendants()`

---

## Test 1204: Trace RDBMS Element to ESM
- **Status**: PASS
- **Date**: 2025-12-17 10:02
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ trace { chain(fqn: "rackinspect.entities.Country", modelType: "rdbms") { targetFqn targetXmiId hops { modelType xmiId rule } } } }'`
- **Output**:
  ```json
  {
    "targetFqn": "rackinspect.entities.Country",
    "targetModelType": "rdbms",
    "targetXmiId": "(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table",
    "hops": [
      {
        "modelType": "esm",
        "xmiId": "_8PafIHHSEe-ioL1NC0oO1A",
        "rule": null
      },
      {
        "modelType": "psm",
        "xmiId": "(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType",
        "rule": "EntityType"
      },
      {
        "modelType": "asm",
        "xmiId": "(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass",
        "rule": "EntityClass"
      },
      {
        "modelType": "rdbms",
        "xmiId": "(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table",
        "rule": "Table"
      }
    ]
  }
  ```
- **Notes**:
  - Full chain correctly extracted: esm → psm → asm → rdbms
  - Transformation rules captured: EntityType, EntityClass, Table
  - Model types are now CORRECT after server restart
  - XmiIdTracer parser working as expected

---

## Test 1205: Trace Non-Existent FQN
- **Status**: PASS
- **Date**: 2025-12-17 10:03
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ trace { chain(fqn: "nonexistent.Foo", modelType: "rdbms") { targetFqn hops { modelType } } } }'`
- **Output**:
  ```json
  {
    "data": {
      "trace": {
        "chain": null
      }
    }
  }
  ```
- **Notes**: Gracefully returns null for non-existent FQN (no errors)

---

## Test 1218: Trace ESM Element (No-Op)
- **Status**: PASS
- **Date**: 2025-12-17 10:03
- **Command**: `java -jar $CLI_JAR -m $MODEL_PATH graphql '{ trace { chain(fqn: "rackinspect::entities::Country", modelType: "esm") { targetFqn targetModelType hops { modelType rule } } } }'`
- **Output**:
  ```json
  {
    "targetFqn": "rackinspect::entities::Country",
    "targetModelType": "esm",
    "hops": [
      {
        "modelType": "esm",
        "rule": null
      }
    ]
  }
  ```
- **Notes**: ESM elements return single-hop chain (themselves), which is correct behavior

---

## Test 1210: Trace Chain Correctness
- **Status**: PASS
- **Date**: 2025-12-17 10:02
- **Command**: Same as Test 1204
- **Expected vs Actual**:
  - ✓ Chain starts with ESM element
  - ✓ Chain ends with target element
  - ✓ Each hop has correct modelType (esm, psm, asm, rdbms)
  - ✓ Transformation rules populated (EntityType, EntityClass, Table)
  - ✓ XMI IDs show progressive nesting
- **Notes**: All chain correctness criteria met

---

## Implementation Notes

### Critical Discovery: Server Daemon Caching

**Problem**: After rebuilding the CLI JAR, tests continued showing incorrect model types even though the source code was correct.

**Root Cause**: The CLI uses a daemon architecture where `JudoModelServer` holds models and GraphQL schema in memory. The server was running with OLD code cached.

**Solution**: Stop and restart the server after rebuilding:
```bash
java -jar $CLI_JAR -m $MODEL_PATH server stop --force
# Next command auto-starts server with new code
```

**Lesson**: Always restart the server after rebuilding the CLI JAR during development.

### XmiIdTracer Parser

**File**: `/home/botond/judo-ng/models/judo-model-cli/model-cli-core/src/main/java/hu/blackbelt/judo/cli/util/XmiIdTracer.java`

**Key Methods**:
- `parseCompositeId(String xmiId)` - Recursively parses nested composite IDs
- `getNextModelType(String sourcePrefix)` - Maps source prefix to target model type
  - `(esm/...)` → target is PSM
  - `(psm/...)` → target is ASM
  - `(asm/...)` → target is RDBMS

**Performance**: Lightweight string parsing, no ResourceSet traversal required.

### GraphQL Schema Changes

**Old API** (abandoned):
```graphql
trace {
  toEsm(fqn: String!, modelType: String!): TraceResult
  descendants(esmFqn: String!): DescendantsResult
}
```

**New API**:
```graphql
trace {
  chain(fqn: String!, modelType: String!): ChainResult
}
```

**ChainResult**:
```graphql
type ChainResult {
  targetFqn: String!
  targetModelType: String!
  targetXmiId: String!
  hops: [TraceHop!]!
}

type TraceHop {
  modelType: String!
  xmiId: String!
  fqn: String
  rule: String
}
```

---

## Conclusion

The new XMI ID-based tracing approach is working correctly:
- ✅ Accurate model type detection
- ✅ Complete chain extraction (ESM → PSM → ASM → RDBMS)
- ✅ Transformation rule capture
- ✅ Graceful error handling
- ✅ Lightweight implementation (no complex ResourceSet traversal)

**Key Benefit**: This approach works even when intermediate trace files (esm2psm.model, psm2asm.model) are empty or missing, because the full chain information is embedded in the composite xmi:ids of the derived models.
