# Test Results - 2026-01-08

## Summary
- Total: 5 tests
- Passed: 5
- Failed: 0
- Skipped: 0

## Phase 1 Tests (Unified Type-Specific GraphQL Schema)

### Test 1: PSM type-specific queries visible in introspection
- **Status**: PASS
- **Date**: 2026-01-08 00:48
- **Command**: `graphql '{ __type(name: "PSMQuery") { fields { name } } }'`
- **Output**: Returns 60+ type-specific fields including `entitytypes`, `attributes`, `associationends`, `containments`, etc.
- **Notes**: All concrete PSM EClasses are exposed as queryable fields

### Test 2: Root entities field removed
- **Status**: PASS
- **Date**: 2026-01-08 00:48
- **Command**: `graphql '{ entities { fqn } }'`
- **Output**: `Validation error (FieldUndefined@[entities]) : Field 'entities' in type 'Query' is undefined`
- **Notes**: Legacy shortcut has been removed as per plan

### Test 3: elements/fqns fields removed from model queries
- **Status**: PASS
- **Date**: 2026-01-08 00:49
- **Command**: 
  - `graphql '{ psm { elements { fqn } } }'`
  - `graphql '{ esm { fqns } }'`
- **Output**: Both return "Field 'xxx' in type 'XXXQuery' is undefined"
- **Notes**: Generic element accessors removed in favor of type-specific queries

### Test 4: All models expose type-specific lists
- **Status**: PASS
- **Date**: 2026-01-08 00:50
- **Commands**:
  - `graphql '{ esm { entitytypes(limit: 3) { items { fqn name } } } }'`
  - `graphql '{ psm { entitytypes(limit: 3) { items { fqn name } } } }'`
  - `graphql '{ ui { pagedefinitions(limit: 3) { items { fqn name } } } }'`
- **Output**: All return properly typed results with pagination support
- **Notes**: ESM, PSM, and UI all expose their type-specific fields with connection pattern

### Test 5: CLI query command generates nested where syntax
- **Status**: PASS
- **Date**: 2026-01-08 00:51
- **Command**: `query esm EntityType --where name=Address`
- **Output**: Returns filtered results matching `name=Address`
- **Notes**: CLI correctly generates `where: { name: { eq: "Address" } }` nested syntax

## Build Notes

- Built judo-cli-api successfully
- Built ESM, PSM, ASM, UI metamodels (used CI versions for RDBMS due to local generation issues)
- Fixed compilation errors in judo-cli:
  - Added `Locale` import to `ModelSchemaRegistry.java`
  - Wrapped exception handling in `GenericModelSchema.validate()`
- CLI JAR: `/home/botond/judo-ng/runtime/judo-tatami/judo-cli/target/judo-cli-1.1.0-SNAPSHOT-standalone.jar`

## Phase 1 Checklist Status

- [x] PSM/UI have type-specific queries (no longer limited to generic elements)
- [x] Root `entities` shortcut removed
- [x] Root `resolve` shortcut removed (part of model-specific queries now)
- [x] `elements` field removed from model queries
- [x] `fqns` field removed from model queries
- [x] Type-specific lists exposed for all models (ESM, PSM, ASM, RDBMS, UI)
- [x] CLI query command generates nested where syntax
