# Transformation Tracing Tests (1200-1299)

Tests for cross-model transformation tracing via `ModelTransformationTracer`. These tests verify the ability to trace elements between ESM and derived models (PSM, ASM, RDBMS, UI) using FQN-based identifiers.

**Requires**: Derived models must be built (PSM, ASM, RDBMS exist in `application/model/target/generated-resources/model/`)

> **IMPORTANT - ILLUSTRATIVE EXAMPLES**
>
> GraphQL examples below are illustrative. Use `--introspect` to discover current syntax.
>
> **Current trace API** (as of implementation):
> - `trace { chain(fqn, modelType) { ... } }` - Backward trace: extract transformation chain from xmi:id
> - `trace { fromEsm(fqn, targetModel) { ... } }` - Forward trace from ESM to derived models
> - `trace { forward(fqn, sourceModel, targetModel) { ... } }` - Forward trace from any model

---

## Test 1201: Trace Query Namespace Exists

### Purpose
Verify the `trace` query namespace is available in GraphQL schema

### Precondition
- Server running with model loaded
- Derived models available

### Action
Query GraphQL schema for trace type

### Expected
- Schema introspection shows `trace` field on Query type
- TraceQuery type has `chain`, `fromEsm`, and `forward` fields

---

## Test 1202: Trace PSM Element to ESM (Backward Trace)

### Purpose
Verify tracing a PSM element back to its ESM source using `chain`

### Precondition
- Server running
- PSM model loaded
- Known PSM FQN exists (e.g., entity type)

### Action
Execute trace query (ILLUSTRATIVE - use introspection for current syntax):
```graphql
{ trace { chain(fqn: "<psm-fqn>", modelType: "psm") { targetFqn targetXmiId hops { modelType xmiId fqn rule } } } }
```

### Expected
- Returns ChainResult with transformation chain
- hops[0] is ESM source element
- hops[last] is the PSM target element
- Each hop has modelType, xmiId, and rule

---

## Test 1203: Trace ASM Element to ESM (Two-Hop)

### Purpose
Verify tracing an ASM element back to ESM source (two-hop trace)

### Precondition
- Server running
- ASM model loaded

### Action
Execute trace query with ASM FQN (uses `.` separator and `#` for features):
```graphql
{ trace { chain(fqn: "rackinspect.entities.Country", modelType: "asm") { hops { modelType rule } } } }
```

### Expected
- Chain shows full path: esm → psm → asm
- hops array has 3 elements
- First hop modelType: "esm", rule: null
- Second hop modelType: "psm", rule: e.g., "EntityType"
- Third hop modelType: "asm", rule: e.g., "EntityClass"

---

## Test 1204: Trace RDBMS Element to ESM (Three-Hop)

### Purpose
Verify tracing an RDBMS table/column back to ESM source (three-hop trace)

### Precondition
- Server running
- RDBMS model loaded (requires `--db` option on server start)

### Action
Execute trace query with RDBMS FQN:
```graphql
{ trace { chain(fqn: "<rdbms-table-fqn>", modelType: "rdbms") { hops { modelType rule } } } }
```

### Expected
- Chain shows: esm → psm → asm → rdbms
- hops array has 4 elements
- Last hop rule indicates transformation rule (e.g., "Table", "Field")

---

## Test 1205: Trace Non-Existent FQN

### Purpose
Verify graceful handling when FQN doesn't exist in model

### Precondition
- Server running

### Action
Execute trace query with non-existent FQN

### Expected
- Returns null (not error)
- No crash or exception

---

## Test 1206: Trace Invalid Model Type

### Purpose
Verify error handling for invalid model type parameter

### Precondition
- Server running

### Action
Execute trace query with invalid modelType (e.g., "invalid")

### Expected
- Returns null or appropriate error
- Clear error message if applicable

---

## Test 1207: Forward Trace ESM to RDBMS

### Purpose
Verify finding all RDBMS elements derived from an ESM element (forward trace)

### Precondition
- Server running
- ESM element with derivatives in RDBMS

### Action
Execute forward trace query (ILLUSTRATIVE):
```graphql
{ trace { fromEsm(fqn: "rackinspect::entities::Country", targetModel: "rdbms") { 
  sourceFqn sourceXmiId targetModelType 
  derivedElements { fqn xmiId type rule } 
} } }
```

### Expected
- Returns ForwardTraceResult with derivedElements array
- Each element has fqn in RDBMS format
- type shows EClass (e.g., "RdbmsTable", "RdbmsField")
- rule shows transformation rule used

---

## Test 1208: Forward Trace from Any Model (Unified)

### Purpose
Verify the unified `forward` query works for tracing from any source model

### Precondition
- Server running
- PSM element with ASM/RDBMS derivatives

### Action
Execute unified forward trace query (ILLUSTRATIVE):
```graphql
{ trace { forward(fqn: "rackinspect::entities::Country", sourceModel: "psm", targetModel: "rdbms") { 
  sourceFqn sourceModelType targetModelType 
  derivedElements { fqn type } 
} } }
```

### Expected
- sourceModelType: "psm"
- targetModelType: "rdbms"
- derivedElements contains RDBMS elements derived from PSM source

---

## Test 1209: Forward Trace - Non-Existent ESM FQN

### Purpose
Verify handling when ESM element doesn't exist

### Precondition
- Server running

### Action
Query forward trace for non-existent ESM FQN

### Expected
- Returns null (element not found)
- No crash

---

## Test 1210: Trace Chain Correctness

### Purpose
Verify the transformation chain is correctly ordered and complete

### Precondition
- Server running
- RDBMS element traceable to ESM

### Action
Trace RDBMS element to ESM, examine chain

### Expected
- Chain starts with ESM element
- Chain ends with target element
- Each hop has correct modelType
- FQNs use model-native format per hop

---

## Test 1211: Rule Name Populated

### Purpose
Verify transformation rule names are captured in trace

### Precondition
- Server running
- Element with known transformation rule

### Action
Trace element, check ruleName field

### Expected
- ruleName is not null for transformed elements
- Rule name matches expected transformation (e.g., "esm2psm")

---

## Test 1212: M:N Trace Mapping

### Purpose
Verify handling of many-to-many trace relationships

### Precondition
- Server running
- Element that maps to multiple targets

### Action
Get descendants of ESM element that produces multiple ASM classes

### Expected
- All target elements listed in descendants
- No duplicates

---

## Test 1213: Trace Without Derived Models

### Purpose
Verify graceful handling when derived models not loaded

### Precondition
- Server running with ESM only (no PSM/ASM/RDBMS)

### Action
Attempt trace query

### Expected
- Returns null or empty result
- Clear indication that model not available

---

## Test 1214: Trace After Model Reload

### Purpose
Verify traces remain valid after model reload

### Precondition
- Server running
- Traces loaded
- Model reloaded (via discard or external change)

### Action
Execute trace query after reload

### Expected
- Trace still works correctly
- Results consistent with model state

---

## Test 1215: FQN Format Conversion

### Purpose
Verify correct FQN format per model type in trace results

### Precondition
- Server running

### Action
Trace element through multiple models

### Expected
- ESM FQN uses `::` separator (e.g., `demo::entities::Customer`)
- PSM FQN uses `::` separator
- ASM FQN uses `.` and `#` (e.g., `demo.entities.Customer#name`)
- RDBMS FQN uses fullName format (e.g., `T_CUSTOMER`)

---

## Test 1216: Trace Performance - Deep Chain

### Purpose
Verify reasonable performance for multi-hop traces

### Precondition
- Server running
- RDBMS model loaded (longest chain)

### Action
Trace multiple RDBMS elements to ESM

### Expected
- Completes in reasonable time
- No significant slowdown for repeated traces

---

## Test 1217: Forward Trace Count Consistency

### Purpose
Verify derivedElements count matches actual derivatives

### Precondition
- Server running
- Known ESM element with predictable derivatives

### Action
Query forward trace, count derivedElements

### Expected
- Count matches expected number of derivatives
- No missing or duplicate entries

---

## Test 1218: Trace ESM Element (No-Op)

### Purpose
Verify tracing an ESM element returns itself

### Precondition
- Server running

### Action
Query: `toEsm(fqn: "<esm-fqn>", modelType: "esm")`

### Expected
- Returns the same FQN as esmFqn
- Chain has single entry (the element itself)
- Or returns error/null indicating esm-to-esm trace not applicable

---

## Test 1219: GraphQL Error Handling

### Purpose
Verify GraphQL errors are properly formatted

### Precondition
- Server running

### Action
Send malformed trace query (missing required args)

### Expected
- GraphQL error response
- Clear error message about missing argument

---

## Test 1220: Trace Integration with Validation

### Purpose
Verify trace can be used to find ESM source of validation error

### Precondition
- Server running
- Model with validation issue in derived model

### Action
1. Validate model
2. Get FQN of failing element in derived model
3. Trace to ESM source

### Expected
- Successfully identifies ESM element causing the issue
- Agent can then modify ESM element to fix validation error
