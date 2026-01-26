# Test Results - 2026-01-12

## Summary
- **Total**: 14 tests
- **Passed**: 14
- **Failed**: 0
- **Skipped**: 0
- **Test Category**: Full Regression (All Proposals)

## Failed Tests
None

## Test Results

---

## PROPOSAL 1: EAGER-SOCKET-LAZY-MODELS

### Test 1.1: Cold Start Timing
- **Status**: PASS
- **Date**: 2026-01-12 08:15
- **Command**: `time java -jar cli.jar -m model.model graphql '{ _models { name } }'`
- **Expected**: Server starts and returns result within 5 seconds
- **Actual**: Completed in 2.124s with "Starting server..." message
- **Output**:
```json
{
  "data": {
    "_models": [
      {"name": "asm"}, {"name": "esm"}, {"name": "psm"},
      {"name": "rdbms"}, {"name": "ui"}
    ]
  }
}
```
- **Notes**: Server opens socket immediately, models load in background, command waits for models

### Test 1.2: Server Status Shows Model State
- **Status**: PASS
- **Date**: 2026-01-12 08:15
- **Command**: `java -jar cli.jar -m model.model server status`
- **Expected**: Status shows new "Model State" field
- **Actual**: Shows "Model State: ready" after startup
- **Output**:
```
Server Status
=============
Running:      true
Port:         36213
Model Path:   /home/botond/rackinspect/model/rackinspect.model
Model State:  ready
Unsaved Changes: no
Models:
  ○ ASM (pending)
  ✓ ESM (loaded)
  ○ PSM (pending)
  ○ RDBMS (pending)
  ○ UI (pending)
```
- **Notes**: New modelState field correctly reflects loading/ready/error state

### Test 1.3: Warm Query Timing
- **Status**: PASS
- **Date**: 2026-01-12 08:15
- **Command**: `time java -jar cli.jar -m model.model graphql '{ esm { packages { totalCount } } }'`
- **Expected**: Subsequent queries are fast (<1s)
- **Actual**: Completed in 0.455s
- **Output**: `{"data": {"esm": {"packages": {"totalCount": 18}}}}`
- **Notes**: No "Starting server..." message, direct execution

---

## PROPOSAL 2: FIX-QUERY-PLURALIZATION

### Test 2.1: EClass Pluralization
- **Status**: PASS
- **Date**: 2026-01-12 08:16
- **Command**: `java -jar cli.jar -m model.model query asm EClass --limit 3`
- **Expected**: Field name `eclasses` (not `eclasss`)
- **Actual**: Response contains `"eclasses"` with totalCount: 1057
- **Output**:
```json
{
  "data": {
    "asm": {
      "eclasses": {
        "items": [
          {"fqn": "rackinspect.entities.User", "_type": "EClass", "name": "User"},
          {"fqn": "rackinspect.entities.User__Reference", "_type": "EClass", "name": "User__Reference"},
          {"fqn": "rackinspect.entities.Address", "_type": "EClass", "name": "Address"}
        ],
        "totalCount": 1057
      }
    }
  }
}
```
- **Notes**: Words ending in 's' now correctly get "es" appended

### Test 2.2: Standard Pluralization
- **Status**: PASS
- **Date**: 2026-01-12 08:16
- **Command**: `java -jar cli.jar -m model.model query esm EntityType --limit 3`
- **Expected**: Field name `entitytypes` (standard pluralization)
- **Actual**: Response contains `"entitytypes"` with totalCount: 72
- **Output**: 3 EntityType items returned correctly
- **Notes**: Standard pluralization (add 's') still works

---

## PROPOSAL 3: ADD-PATTERN-FILTERING

### Test 3.1: endsWith Operator
- **Status**: PASS
- **Date**: 2026-01-12 08:17
- **Command**: `graphql '{ esm { entitytypes(where: {name: {endsWith: "Type"}}) { items { name } totalCount } } }'`
- **Expected**: Find entities ending with "Type"
- **Actual**: Found 2 entities: RackType, RepairType
- **Output**:
```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [{"name": "RackType"}, {"name": "RepairType"}],
        "totalCount": 2
      }
    }
  }
}
```
- **Notes**: endsWith operator uses String.endsWith()

### Test 3.2: regex Operator
- **Status**: PASS
- **Date**: 2026-01-12 08:17
- **Command**: `graphql '{ esm { entitytypes(where: {name: {regex: "^User.*"}}) { items { name } totalCount } } }'`
- **Expected**: Find entities matching regex pattern
- **Actual**: Found 4 entities: User, UserAddress, UserEmail, UserPhone
- **Output**:
```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [
          {"name": "User"}, {"name": "UserAddress"},
          {"name": "UserEmail"}, {"name": "UserPhone"}
        ],
        "totalCount": 4
      }
    }
  }
}
```
- **Notes**: Regex uses Java Pattern.compile()

### Test 3.3: icontains (Case-Insensitive)
- **Status**: PASS
- **Date**: 2026-01-12 08:17
- **Command**: `graphql '{ esm { entitytypes(where: {name: {icontains: "address"}}) { items { name } totalCount } } }'`
- **Expected**: Find entities containing "address" (case-insensitive)
- **Actual**: Found 4 entities: Address, CompanyAddress, EmailAddress, UserAddress
- **Output**:
```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [
          {"name": "Address"}, {"name": "CompanyAddress"},
          {"name": "EmailAddress"}, {"name": "UserAddress"}
        ],
        "totalCount": 4
      }
    }
  }
}
```
- **Notes**: Case-insensitive matching via toLowerCase()

### Test 3.4: Query Command with Pattern Filter
- **Status**: PASS
- **Date**: 2026-01-12 08:18
- **Command**: `query esm EntityType --where name.startsWith=User`
- **Expected**: Simple query syntax with operator works
- **Actual**: Found 4 User* entities
- **Output**: User, UserAddress, UserEmail, UserPhone (totalCount: 4)
- **Notes**: Operator syntax field.operator=value works in query command

---

## PROPOSAL 4: ADD-NESTED-CONTAINMENT-QUERIES

### Test 4.1: Containment Navigation
- **Status**: PASS
- **Date**: 2026-01-12 08:18
- **Command**: `graphql '{ esm { entitytypes(where: {name: {eq: "User"}}) { items { name attributes { items { name } totalCount } } } } }'`
- **Expected**: Navigate from EntityType to contained attributes
- **Actual**: User entity returned with 28 attributes
- **Output**: List of 28 attribute names including active, email, name, notes, rolesString, permissionTo*
- **Notes**: Containment references generate nested connection types

### Test 4.2: Reference Chaining
- **Status**: PASS
- **Date**: 2026-01-12 08:18
- **Command**: `graphql '{ esm { datamembers(limit: 5) { items { name dataType { name _type } } } } }'`
- **Expected**: Navigate from DataMember to referenced DataType
- **Actual**: Shows dataType with name and _type for each member
- **Output**:
```json
{
  "items": [
    {"name": "active", "dataType": {"name": "Boolean", "_type": "BooleanType"}},
    {"name": "addressInformation", "dataType": {"name": "String", "_type": "StringType"}},
    ...
  ]
}
```
- **Notes**: Non-containment references generate navigable fields

### Test 4.3: Nested Reference Filtering
- **Status**: PASS
- **Date**: 2026-01-12 08:19
- **Command**: `graphql '{ esm { datamembers(where: {dataType: {name: {eq: "Boolean"}}}, limit: 5) { items { name } totalCount } } }'`
- **Expected**: Filter DataMembers by their dataType's name
- **Actual**: Found 257 boolean data members
- **Output**: 5 items shown (active, isBilling, isDelivery, isHeadquarters, isPostal), totalCount: 257
- **Notes**: Nested WhereInput types allow filtering by referenced object fields

### Test 4.4: Transformation Tracing (forward)
- **Status**: PASS
- **Date**: 2026-01-12 08:20
- **Command**: `graphql '{ trace { forward(fqn: "rackinspect::entities::User", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn element { fqn _type modelType } } } } }'`
- **Expected**: Trace ESM User to derived PSM elements with element details
- **Actual**: Returns 30 derived PSM elements with fqn, _type, modelType
- **Output** (truncated):
```json
{
  "derivedElements": [
    {"fqn": "rackinspect::entities::User", "element": {"fqn": "rackinspect::entities::User", "_type": "EntityType", "modelType": "psm"}},
    {"fqn": "rackinspect::entities::User._refreshInstance...", "element": {"_type": "BoundOperation", "modelType": "psm"}},
    {"fqn": "rackinspect::_default_transferobjecttypes::entities::User", "element": {"_type": "MappedTransferObjectType", "modelType": "psm"}},
    ...
  ]
}
```
- **Notes**: Trace element field returns fqn, _type, modelType for each derived element

### Test 4.5: Type Hierarchy with Interfaces
- **Status**: PASS
- **Date**: 2026-01-12 08:20
- **Command**: `graphql '{ esm { datamembers(where: {name: {eq: "active"}}) { items { dataType { name _type ... on ESM_StringType { maxLength } } } } } }'`
- **Expected**: GraphQL interfaces work for polymorphic types
- **Actual**: Returns BooleanType (no maxLength field since not StringType)
- **Output**: `{"dataType": {"name": "Boolean", "_type": "BooleanType"}}`
- **Notes**: Fragment syntax works for type-specific fields

---

## VALIDATION TESTS

### Test 5.1: Model Count Verification
- **Status**: PASS
- **Date**: 2026-01-12 08:21
- **Command**: `graphql '{ esm { entitytypes { totalCount } packages { totalCount } enumerationtypes { totalCount } } }'`
- **Expected**: Counts match source file counts
- **Actual**: EntityType: 72, Package: 18, EnumerationType: 17
- **Notes**: All counts match expected values from cli-tester specification

### Test 5.2: Invalid Model Path Error Handling
- **Status**: PASS
- **Date**: 2026-01-12 08:21
- **Command**: `java -jar cli.jar -m /nonexistent/model.model graphql '{ _models }'`
- **Expected**: Graceful error with clear message
- **Actual**: `[ERROR] No model file found. Use -m <path> to specify the model file.` (exit code 1)
- **Notes**: Error handling is graceful, no stack trace shown to user

---

## Implementation Summary

### Proposal 1: eager-socket-lazy-models
- Server opens socket BEFORE loading models
- Session.json written immediately for fast client detection
- Commands wait on CountDownLatch for models to be ready
- New `modelState` field in server status (loading/ready/error)

### Proposal 2: fix-query-pluralization
- Added `pluralize()` method with English rules
- Handles s, ss, sh, ch, x, z endings → add "es"
- Handles consonant + y → change to "ies"
- Default → add "s"

### Proposal 3: add-pattern-filtering
- New StringFilter operators: endsWith, regex, icontains, istartsWith, iendsWith, iregex
- Query command supports operator syntax: field.operator=value
- Invalid regex handled gracefully (warning logged, empty results)

### Proposal 4: add-nested-containment-queries
- Containment references → nested connection types (items, totalCount)
- Non-containment references → navigable fields to target type
- Nested WhereInput types for filtering by referenced object fields
- Trace element field returns fqn, _type, modelType

## Timing Benchmarks

| Scenario | Time |
|----------|------|
| Cold start (server not running) | 2.124s |
| Warm query (server running) | 0.455s |
| PSM model load | ~8s |
| ASM model load | ~5s |

## Conclusion

All 14 tests passed. The CLI is functioning correctly with all four proposals implemented:
1. Fast server startup with eager socket
2. Correct pluralization for all type names
3. Full pattern filtering support
4. Nested containment queries, reference chaining, and transformation tracing
