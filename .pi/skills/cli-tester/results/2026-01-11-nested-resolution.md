# Test Results - 2026-01-11

## Summary
- **Total**: 7 tests
- **Passed**: 6
- **Failed**: 1
- **Skipped**: 0
- **Test Category**: Nested Resolution and Attribute Querying (openspec: add-nested-containment-queries)

## Failed Tests
- Test 5: Multi-level nesting - `attributes` returns `DataFeature` type which doesn't have `dataType` field (expected behavior - need to query `datamembers` directly)

## Test Results

### Test 1: Containment Query - entitytypes with attributes
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ esm { entitytypes(limit: 2) { items { fqn attributes { items { name required } totalCount } } } } }'`
- **Expected**: Response includes each EntityType with its contained DataFeature children
- **Actual**: Returned Address entity with 23 attributes, AssessmentSheet with 2 attributes
- **Notes**: Multi-valued containment works correctly with connection type (items + totalCount)

### Test 2: Reference Chaining - datamembers with dataType
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ esm { datamembers(limit: 5) { items { name dataType { name _type } } } } }'`
- **Expected**: Response includes each DataMember with its referenced Primitive type
- **Actual**: Returned datamembers with dataType name and _type (e.g., "Boolean"/"BooleanType", "String"/"StringType")
- **Notes**: Non-containment reference navigation works correctly

### Test 3: Nested Reference Filtering - filter by dataType.name
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ esm { datamembers(where: { dataType: { name: { eq: "Boolean" } } }, limit: 10) { items { name dataType { name } } totalCount } } }'`
- **Expected**: Response includes only DataMembers whose dataType has matching name
- **Actual**: Returned 257 DataMembers with Boolean dataType
- **Notes**: Nested filter by referenced object's field works correctly

### Test 4: Trace Forward with Element Field
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ trace { forward(fqn: "rackinspect::entities::Address", sourceModel: "esm", targetModel: "rdbms") { derivedElements { fqn type rule element { fqn _type modelType } } } } }'`
- **Expected**: Derived elements include resolved EObject with fqn, _type, modelType fields
- **Actual**: Returned 10 derived elements (RdbmsTable, RdbmsIdentifierField, RdbmsValueFields) with element field containing fqn, _type, modelType
- **Notes**: TraceElement type works correctly, element field resolves properly

### Test 5: Multi-level Nesting - entitytypes.attributes.dataType
- **Status**: FAIL
- **Date**: 2026-01-11
- **Command**: `graphql '{ esm { entitytypes(limit: 1) { items { fqn attributes { items { name dataType { name _type } } } } } } }'`
- **Expected**: Response includes attributes with their dataType
- **Actual**: Error: "Field 'dataType' in type 'ESM_DataFeature' is undefined"
- **Notes**: This is expected behavior - `attributes` returns `DataFeature` (abstract type) which doesn't have `dataType`. To query dataType, use `datamembers` directly. The schema correctly reflects EMF type hierarchy.

### Test 6: Backward Trace with Hops
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ trace { backward(fqn: "rackinspect.entities.Address", sourceModel: "rdbms", targetModel: "esm") { hops { modelType fqn element { fqn _type modelType } } } } }'`
- **Expected**: Trace backward through transformation chain with element resolution
- **Actual**: Returned 4 hops (esm -> psm -> asm -> rdbms) with element field resolved for esm and rdbms hops
- **Notes**: Backward trace API works correctly, element resolution returns null for intermediate models where element not found

### Test 7: Filter by Relation Target
- **Status**: PASS
- **Date**: 2026-01-11
- **Command**: `graphql '{ esm { onewayrelationmembers(where: { target: { fqn: { contains: "Partner" } } }, limit: 5) { items { name target { fqn } } totalCount } } }'`
- **Expected**: Response includes only relations whose target entity matches the filter
- **Actual**: Returned 7 relations targeting Partner or PartnerError entities
- **Notes**: Nested filter on relation target reference works correctly

## Verified Capabilities

| Feature | Status | Notes |
|---------|--------|-------|
| Containment reference navigation | WORKING | Multi-valued with connection type |
| Non-containment reference navigation | WORKING | Single-valued reference resolution |
| Reference chaining | WORKING | Navigate through references to target fields |
| Nested reference filtering | WORKING | Filter by any field of referenced objects |
| Trace forward with element | WORKING | TraceElement type with fqn, _type, modelType |
| Trace backward with hops | WORKING | Element resolution on hops |
| Type hierarchy via interfaces | WORKING | Abstract types correctly reflected in schema |

## Schema Notes

- `DerivedElement` uses `type` field (not `_type`)
- `TraceElement` uses `_type` field (to avoid conflicts with EMF references)
- `DataFeature` is abstract and doesn't include `dataType` - use `DataMember` for type-specific fields
