# CLI Mutation & Edge Case Test Results - 2025-12-14

## Summary
- **Total Tests**: 22
- **Passed**: 18
- **Failed**: 2
- **Issues Found**: 2

## BUGS FOUND

### BUG #1: ConcurrentModificationException on CREATE with Missing Name
- **Severity**: HIGH
- **Test**: 503
- **Description**: Creating an EntityType without a `name` field causes a `ConcurrentModificationException` in `EsmFqnResolverImpl.rebuildCache()`
- **Impact**: Leaves corrupted entity in memory (entity with empty name), corrupts model state
- **Stack trace**: `java.util.ConcurrentModificationException` at `EsmFqnResolverImpl.java:238`
- **Reproduction**:
  ```graphql
  mutation { create(type: "EntityType", input: { namespace: "rackinspect::entities" }) { success fqn message } }
  ```

### BUG #2: UPDATE Description Returns "No attributes were updated"
- **Severity**: MEDIUM
- **Test**: 507
- **Description**: Updating the `description` field returns success but message says "No attributes were updated"
- **Possible Cause**: `description` field not properly mapped in update handler
- **Reproduction**:
  ```graphql
  mutation { update(fqn: "rackinspect::entities::TestEntity", input: { description: "Updated description" }) { success fqn message } }
  ```

---

## CREATE Mutation Tests (500-series)

### Test 501: CREATE - Basic Entity
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "TestEntity", namespace: "rackinspect::entities" }) { success fqn message type } }`
- **Output**: `success: true, fqn: "rackinspect::entities::TestEntity"`
- **Notes**: Works correctly, triggers validation warnings (expected for incomplete entity)

### Test 502: CREATE - With Description
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "TestEntityFull", namespace: "rackinspect::entities", description: "A test entity" }) { success fqn message } }`
- **Output**: `success: true, fqn: "rackinspect::entities::TestEntityFull"`

### Test 503: CREATE - Missing Name (Edge Case)
- **Status**: FAIL - BUG
- **Command**: `mutation { create(type: "EntityType", input: { namespace: "rackinspect::entities" }) { success fqn message } }`
- **Output**: `ConcurrentModificationException`, `success: false, message: "Create failed: null"`
- **Notes**: Leaves corrupted entity in memory

### Test 504: CREATE - Invalid Type (Edge Case)
- **Status**: PASS
- **Command**: `mutation { create(type: "NonExistentType", input: { name: "Test", namespace: "rackinspect::entities" }) { success fqn message } }`
- **Output**: `success: false, message: "Unknown type: NonExistentType"`

### Test 505: CREATE - Invalid Namespace (Edge Case)
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "Test", namespace: "invalid::namespace::path" }) { success fqn message } }`
- **Output**: `success: false, message: "Namespace not found: invalid::namespace::path"`

---

## UPDATE Mutation Tests (507-510)

### Test 507: UPDATE - Change Description
- **Status**: FAIL - BUG
- **Command**: `mutation { update(fqn: "rackinspect::entities::TestEntity", input: { description: "Updated description" }) { success fqn message } }`
- **Output**: `success: true, message: "No attributes were updated"`
- **Notes**: Returns success but doesn't update description

### Test 508: UPDATE - Rename Entity
- **Status**: PASS
- **Command**: `mutation { update(fqn: "rackinspect::entities::TestEntity", input: { name: "RenamedEntity" }) { success fqn message } }`
- **Output**: `success: true, fqn: "rackinspect::entities::RenamedEntity", message: "Updated 1 attribute(s)"`

### Test 510: UPDATE - Non-Existent FQN (Edge Case)
- **Status**: PASS
- **Command**: `mutation { update(fqn: "rackinspect::entities::DoesNotExist", input: { description: "test" }) { success fqn message } }`
- **Output**: `success: false, message: "Element not found: rackinspect::entities::DoesNotExist"`

---

## DELETE Mutation Tests (511-514)

### Test 511: DELETE - Simple Delete
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "rackinspect::entities::RenamedEntity") { success deletedFqn message } }`
- **Output**: `success: true, deletedFqn: "rackinspect::entities::RenamedEntity"`

### Test 512: DELETE - With Force Flag
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "rackinspect::entities::TestEntityFull", force: true) { success deletedFqn message } }`
- **Output**: `success: true, deletedFqn: "rackinspect::entities::TestEntityFull"`

### Test 513: DELETE - Non-Existent FQN (Edge Case)
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "rackinspect::entities::DoesNotExist") { success deletedFqn message } }`
- **Output**: `success: false, message: "Element not found: rackinspect::entities::DoesNotExist"`

### Test 514: DELETE - Empty FQN (Edge Case)
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "") { success deletedFqn message } }`
- **Output**: `success: false, message: "Element not found: "`

---

## Query Edge Case Tests

### Query Test 1: Empty Type
- **Status**: PASS
- **Command**: `{ esm { count(type: "") } }`
- **Output**: `count: 0`

### Query Test 2: Non-Existent Type
- **Status**: PASS
- **Command**: `{ esm { count(type: "FakeType") } }`
- **Output**: `count: 0`

### Query Test 3: SQL Injection Attempt
- **Status**: PASS (Safe)
- **Command**: `{ esm { count(type: "EntityType; DROP TABLE users;") } }`
- **Output**: `count: 0`
- **Notes**: Safely handled, no injection vulnerability

### Query Test 4: Special Characters in Type
- **Status**: PASS
- **Command**: `{ esm { count(type: "Entity<>Type") } }`
- **Output**: `count: 0`

### Query Test 5: Malformed GraphQL
- **Status**: PASS (Proper error)
- **Command**: `{ esm { count(type: "EntityType" }`
- **Output**: `"Invalid syntax with offending token '}' at line 1 column 34"`

### Query Test 6: Unknown Field
- **Status**: PASS (Proper error)
- **Command**: `{ esm { unknownField } }`
- **Output**: `"Field 'unknownField' in type 'ESMQuery' is undefined"`

### Query Test 7: Unicode in Query
- **Status**: PASS
- **Command**: `{ esm { count(type: "日本語Type") } }`
- **Output**: `count: 0`

### Query Test 8: Null Argument
- **Status**: PASS
- **Command**: `{ esm { count(type: null) } }`
- **Output**: `count: 3773`
- **Notes**: Returns total element count when type is null (valid behavior)

---

## Dirty State Tests (600-series)

### Test 601: Verify Dirty State After Mutations
- **Status**: PASS
- **Output**: `Unsaved Changes: YES`

### Test 602: Entity Count Before Discard
- **Status**: PASS
- **Output**: `count: 60` (59 original + 1 corrupted from Bug #1)

### Test 603: Entity Count After Discard
- **Status**: PASS
- **Output**: `count: 59` (back to original)

### Test 604: Server Status After Discard
- **Status**: PASS
- **Output**: `Unsaved Changes: no`

---

## Schema Discovery Notes

### EsmInput Fields
```
name: String
namespace: String
description: String
createable: Boolean
updateable: Boolean
deleteable: Boolean
```

### EsmMutationResult Fields (CREATE/UPDATE)
```
success: Boolean!
fqn: String
message: String
type: String
```

### EsmDeleteResult Fields
```
success: Boolean!
deletedFqn: String
message: String
```

**Note**: DELETE result uses `deletedFqn` not `fqn` - inconsistent with CREATE/UPDATE

---

## Recommendations

1. **Fix Bug #1**: Add validation BEFORE creating element to prevent ConcurrentModificationException
2. **Fix Bug #2**: Ensure `description` field is properly updated in UPDATE mutation handler
3. **Schema Consistency**: Consider using same `fqn` field name in all mutation results
4. **Validation**: Add early validation for required fields before modifying model
