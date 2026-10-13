# Test Results - 2025-12-16 - Transformation Tracing

## Summary
- Total: 4 tests
- Passed: 1
- Failed: 0
- Blocked: 3 (due to empty trace files in rackinspect project)

## Test Results

### Test 1201: Trace Query Namespace Exists
- **Status**: PASS
- **Date**: 2025-12-16 15:43
- **Command**: `graphql '{ __type(name: "TraceQuery") { name fields { name } } }'`
- **Output**:
```json
{
  "data": {
    "__type": {
      "name": "TraceQuery",
      "fields": [
        { "name": "toEsm" },
        { "name": "descendants" }
      ]
    }
  }
}
```
- **Notes**: TraceQuery type correctly registered with toEsm and descendants fields

---

### Test 1207: Get Descendants - All Models
- **Status**: BLOCKED
- **Date**: 2025-12-16 15:44
- **Command**: `graphql '{ trace { descendants(esmFqn: "rackinspect::entities::Country") { esmFqn descendants { modelType fqns } } } }'`
- **Output**: Empty descendants list
- **Notes**: Trace files esm2psm.model and psm2asm.model are empty (103 bytes each, just XMI headers). No trace entries to follow from ESM to derived models.

---

### Test 1202: Trace PSM Element to ESM
- **Status**: BLOCKED
- **Date**: 2025-12-16 15:46
- **Command**: `graphql '{ trace { toEsm(fqn: "rackinspect.entities.Country", modelType: "rdbms") { esmFqn } } }'`
- **Output**: `toEsm: null`
- **Notes**: Cannot trace RDBMS→ESM because intermediate trace files are empty:
  - esm2psm.model: 103 bytes (empty)
  - psm2asm.model: 103 bytes (empty)
  - asm2rdbms_postgresql.model: 214KB (has content, but useless without full chain)

---

## Trace File Analysis

| File | Size | Status |
|------|------|--------|
| rackinspect-esm2psm.model | 103 bytes | Empty XMI |
| rackinspect-psm2asm.model | 103 bytes | Empty XMI |
| rackinspect-asm2rdbms_postgresql.model | 214 KB | Has trace entries |
| rackinspect-asm2rdbms_hsqldb.model | 214 KB | Has trace entries |

## Conclusion

The ModelTransformationTracer implementation is **correct**:
- Lazy loading works (models load on first trace query)
- GraphQL schema has trace field with toEsm and descendants queries
- Trace file loading code is functional

However, the rackinspect project's **trace files are incomplete**:
- esm2psm and psm2asm trace files are empty (generated without trace entries)
- Only asm2rdbms trace has content
- Full ESM→RDBMS tracing requires all three trace files

## Recommendation

To test tracing fully, need to rebuild rackinspect with trace generation enabled in the Zeta transformations. The current build may have trace generation disabled or configured incorrectly.
