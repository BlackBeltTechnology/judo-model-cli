# Cross-Model FQN Resolution Tests (1200-1299)

Tests for resolving FQNs across different model types (ESM, PSM, ASM, RDBMS, UI).

**Key Feature**: The CLI supports FQN resolution in **all models**, not just ESM!

---

## Understanding XMI ID Traceability

JUDO models use a **nested XMI ID pattern** to maintain traceability across transformations:

| Model | XMI ID Pattern | Example |
|-------|----------------|---------|
| ESM | `_<uuid>` | `_kKzs0AuCEe6iTZ0mjWdZMg` |
| PSM | `(esm/<esm_id>)/Rule` | `(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/EntityType` |
| ASM | `(psm/<psm_id>)/Rule` | `(psm/(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/EntityType)/EntityClass` |
| RDBMS | `(asm/<asm_id>)/Rule` | `(asm/(psm/(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/EntityType)/EntityClass)/Table` |

This nesting allows **bidirectional traceability** from derived models back to the source ESM.

---

## FQN Formats by Model Type

Each model type has its own FQN format based on its naming conventions:

### ESM FQNs
- **Format**: `namespace::Element`
- **Example**: `rackinspect::entities::User`
- **Query**: `{ resolve(fqn: "rackinspect::entities::User") }`

### PSM FQNs
- **Format**: `namespace.Element`
- **Example**: `rackinspect.services.UserService`
- **Query**: `{ resolve(fqn: "rackinspect.services.UserService", model: "psm") }`

### RDBMS FQNs
- **Format**: `namespace.entities.Entity` (uses `name` attribute)
- **Example**: `rackinspect.entities.User`
- **Query**: `{ resolve(fqn: "rackinspect.entities.User", model: "rdbms") }`

### UI FQNs
- **Format**: `Actor/(esm/<id>)/Rule`
- **Example**: `Admin/(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/Page`
- **Query**: `{ resolve(fqn: "Admin/(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/Page", model: "ui") }`

---

## Test 1201: Resolve ESM Entity (Default)

### Purpose
Verify default model is ESM

### Precondition
- Server running
- ESM model loaded

### Action
```bash
graphql '{ resolve(fqn: "rackinspect::entities::User") { fqn type name } }'
```

### Expected
- Returns ESM entity
- Fields: `fqn`, `type` (EntityType), `name`

---

## Test 1202: Resolve PSM Entity

### Purpose
Verify PSM model resolution

### Precondition
- Server running
- PSM model loaded (lazy loads on first query)

### Action
```bash
graphql '{ resolve(fqn: "rackinspect.entities.User", model: "psm") { fqn type name } }'
```

### Expected
- Returns PSM EntityType
- FQN format: `rackinspect.entities.User`
- Type: `EntityType`

---

## Test 1203: Resolve RDBMS Table

### Purpose
Verify RDBMS model resolution

### Precondition
- Server running
- RDBMS model loaded

### Action
```bash
graphql '{ resolve(fqn: "rackinspect.entities.User", model: "rdbms") { fqn type name attributes } }'
```

### Expected
- Returns RDBMS table
- Type: `RdbmsTable`
- Attributes contain: `sqlName` (e.g., `"T_ENTITIES_USER"`)

---

## Test 1204: Resolve ASM Entity

### Purpose
Verify ASM model resolution

### Precondition
- Server running
- ASM model loaded

### Action
```bash
graphql '{ resolve(fqn: "rackinspect.entities.User", model: "asm") { fqn type name } }'
```

### Expected
- Returns ASM EntityClass
- Nested XMI ID traceable to ESM

---

## Test 1205: Resolve with Invalid Model Type

### Purpose
Verify error handling for unknown model type

### Action
```bash
graphql '{ resolve(fqn: "test", model: "invalid") { fqn } }'
```

### Expected
- GraphQL error response
- Error message: "No ModelSchema registered for model type: invalid"

---

## Test 1206: Resolve Non-Existent FQN

### Purpose
Verify null return for non-existent elements

### Action
```bash
graphql '{ resolve(fqn: "nonexistent::Entity", model: "esm") { fqn } }'
```

### Expected
- Returns `null` in data field
- No error (null is valid GraphQL response)

---

## Test 1207: Query All FQNs in RDBMS Model

### Purpose
Verify FQN listing works for RDBMS

### Action
```bash
graphql '{ rdbms { fqns } }'
```

### Expected
- Returns array of RDBMS FQNs
- Includes table names like `"rackinspect.entities.User"`
- Includes field names like `"rackinspect.entities.User#_id"`

---

## Test 1208: Query All FQNs in PSM Model

### Purpose
Verify FQN listing works for PSM

### Action
```bash
graphql '{ psm { fqns(pattern: ".*User.*") } }'
```

### Expected
- Returns filtered PSM FQNs
- Only includes elements matching pattern
- Format: `rackinspect.entities.User`, `rackinspect.services.UserService`

---

## Test 1209: Cross-Model Query in Single Request

### Purpose
Verify querying multiple models simultaneously

### Action
```bash
graphql '{
  esm: resolve(fqn: "rackinspect::entities::User", model: "esm") { fqn type }
  psm: resolve(fqn: "rackinspect.entities.User", model: "psm") { fqn type }
  rdbms: resolve(fqn: "rackinspect.entities.User", model: "rdbms") { fqn type }
}'
```

### Expected
- All three queries execute in single request
- Returns data for `esm`, `psm`, and `rdbms` fields
- Each has its own format

---

## Test 1210: Model-Specific Resolve (Nested Syntax)

### Purpose
Verify model-specific resolve field

### Action
```bash
graphql '{ psm { resolve(fqn: "rackinspect.entities.User") { fqn type } } }'
```

### Expected
- Resolves within PSM model context
- Same result as `resolve(fqn: "...", model: "psm")`

---

## Test 1211: RDBMS Field Resolution

### Purpose
Verify RDBMS fields can be resolved by FQN

### Action
```bash
graphql '{ resolve(fqn: "rackinspect.entities.User#_id", model: "rdbms") { fqn type attributes } }'
```

### Expected
- Returns RDBMS field
- Type: `RdbmsIdentifierField` or `RdbmsValueField`
- Attributes contain: `sqlName`, `rdbmsTypeName`

---

## Test 1212: Lazy Loading Verification

### Purpose
Verify models load on-demand

### Action
```bash
# First query - check loaded models
graphql '{ _models }'

# Second query - trigger PSM load
graphql '{ resolve(fqn: "test", model: "psm") { fqn } }'

# Third query - verify PSM now loaded
graphql '{ _models }'
```

### Expected
- First query shows only `["esm"]`
- PSM query triggers lazy load
- Third query shows `["esm", "psm"]`

---

## Test 1213: Resolve Pattern Matching

### Purpose
Verify FQN pattern search across models

### Action
```bash
graphql '{ rdbms { fqns(pattern: ".*User.*") } }'
```

### Expected
- Returns FQNs matching regex pattern
- Only RDBMS FQNs containing "User"

---

## Test 1214: RDBMS SQL Name Lookup

### Purpose
Verify RDBMS tables can be found by SQL name

### Precondition
- RDBMS resolver uses `name` attribute for FQN, not `sqlName`

### Action
Query by FQN (not SQL name)

### Expected
- Use `fqn: "rackinspect.entities.User"`, NOT `"T_ENTITIES_USER"`
- SQL name is in attributes, not the FQN

---

## Test 1215: Extract Embedded ESM ID from Derived Model

### Purpose
Verify XMI IDs contain traceable ESM IDs

### Action
1. Query RDBMS element
2. Check its XMI ID contains embedded ESM ID

### Expected
- RDBMS XMI ID: `(asm/(psm/(esm/_kKzs0AuCEe6iTZ0mjWdZMg)/...)/...)/Table`
- Can extract ESM ID: `_kKzs0AuCEe6iTZ0mjWdZMg`
- Can resolve back to ESM using extracted ID

---

## Test 1216: Cross-Model Count Comparison

### Purpose
Verify entity counts across model transformations

### Action
```bash
graphql '{
  esmCount: esm { count(type: "EntityType") }
  psmCount: psm { count(type: "EntityType") }
  rdbmsCount: rdbms { count(type: "RdbmsTable") }
}'
```

### Expected
- All counts returned in single response
- Counts may differ due to transformation rules
- Valid comparison of model sizes

---

## Test 1217: Model Schema Documentation Query

### Purpose
Verify GraphQL schema documents all models

### Action
```bash
graphql --schema
```

### Expected
- Shows documentation for all loaded models
- Lists available queries for each model
- Shows example queries

---

## Test 1218: Model Introspection

### Purpose
Verify GraphQL introspection works for all models

### Action
```bash
graphql --introspect
```

### Expected
- Full GraphQL schema in SDL format
- Includes types for all loaded models
- Shows `resolve` field with `model` parameter

---

## Test 1219: Trace Model Query

### Purpose
Verify trace model files can be queried

### Note
Trace models (`*-asm2rdbms_*.model`) map between transformation layers but are not directly queryable via GraphQL. They are XML files mapping source URIs to target URIs.

### Action
Inspect trace file directly:
```bash
head -20 application/model/target/generated-resources/model/rackinspect-asm2rdbms_postgresql.model
```

### Expected
- Shows `<trace:Trace>` elements
- sourceUri contains nested ESM IDs
- targetUri shows RDBMS element paths

---

## Test 1220: Model File Watching

### Purpose
Verify CLI detects when derived models are regenerated

### Precondition
- Server running
- Model files registered with file watcher

### Action
1. Note current RDBMS model timestamp
2. Trigger model regeneration (rebuild project)
3. Query RDBMS model

### Expected
- CLI detects file change
- Automatically reloads RDBMS model
- Fresh data returned

---

## Implementation Notes

### FQN Resolver Implementations

Each model has its own `FqnResolver` implementation:

- **EsmFqnResolverImpl** - Uses `::` separator, namespace hierarchy
- **PsmFqnResolverImpl** - Uses `.` separator, uses `PsmUtils.namespaceElementToString()`
- **AsmFqnResolverImpl** - Uses `.` separator, follows PSM conventions
- **RdbmsFqnResolverImpl** - Uses `.` separator, `#` for fields, uses `name` or `fullName` attribute
- **UiFqnResolverImpl** - Uses actor-scoped format with embedded ESM IDs

### Model Registry

The `ModelSchemaRegistry` provides:
- `resolve(modelType, fqn)` - Resolve within specific model
- `resolveAcrossModels(fqn)` - Try all models
- `getFqns(modelType)` - List all FQNs in a model
- `findByPattern(modelType, pattern)` - Regex search

### Lazy Loading

Models are loaded on-demand:
- **ESM** - Always loaded upfront
- **PSM, ASM, RDBMS, UI** - Loaded when first queried

This reduces startup time and memory usage.

---

## Common Pitfalls

### 1. Wrong FQN Separator

**Problem**: Using `::` for PSM/RDBMS queries
**Solution**: ESM uses `::`, PSM/ASM/RDBMS use `.`

### 2. Using SQL Names as FQNs

**Problem**: `{ resolve(fqn: "T_ENTITIES_USER", model: "rdbms") }`
**Solution**: Use logical name: `rackinspect.entities.User`

### 3. Forgetting Model Parameter

**Problem**: `{ resolve(fqn: "rackinspect.entities.User") }`
**Solution**: Defaults to ESM, use `model: "rdbms"` for other models

### 4. Not Waiting for Lazy Load

**Problem**: Query PSM immediately after server start
**Solution**: First PSM query triggers load, may take 1-2 seconds

---

## Performance Considerations

- **FQN Cache**: Each resolver maintains an in-memory cache
- **Lazy Loading**: Derived models load on first access
- **File Watching**: CLI monitors model files for changes
- **Concurrent Queries**: Multiple model queries execute in parallel

---

## Future Enhancements

Potential improvements:
1. **Trace-aware resolution** - Automatically follow trace mappings
2. **Bidirectional resolution** - Given RDBMS table, find ESM entity
3. **XMI ID extraction** - Helper to extract embedded ESM IDs
4. **Cross-model search** - Search FQN across all models at once
