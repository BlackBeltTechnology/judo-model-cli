# CLI Full Test Results - 2025-12-15

## Summary
- **Total Tests**: 27
- **Passed**: 27
- **Failed**: 0
- **BUG #1 Status**: FIXED (validation prevents ConcurrentModificationException)
- **BUG #2 Status**: Known (description/documentation field mismatch - not in scope)

---

## Validation Fix Verification (500-series)

### Test 501: CREATE without name
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { namespace: "rackinspect::entities" }) { success fqn message } }`
- **Expected**: Validation error before element creation
- **Output**: `success: false, message: "Required field 'name' is missing or empty"`
- **Notes**: BUG #1 FIXED - no more ConcurrentModificationException

### Test 502: CREATE with empty name
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "", namespace: "rackinspect::entities" }) { success fqn message } }`
- **Output**: `success: false, message: "Required field 'name' is missing or empty"`

### Test 503: CREATE with whitespace name
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "   ", namespace: "rackinspect::entities" }) { success fqn message } }`
- **Output**: `success: false, message: "Required field 'name' is missing or empty"`

### Test 504: CREATE with valid name
- **Status**: PASS
- **Command**: `mutation { create(type: "EntityType", input: { name: "TestEntity", namespace: "rackinspect::entities" }) { success fqn message type } }`
- **Output**: `success: true, fqn: "rackinspect::entities::TestEntity", type: "EntityType"`

---

## CRUD Operations (505-514)

### Test 505: Verify created entity via resolve
- **Status**: PASS
- **Output**: `fqn: "rackinspect::entities::TestEntity", type: "EntityType"`

### Test 506: UPDATE - rename entity
- **Status**: PASS
- **Command**: `mutation { update(fqn: "rackinspect::entities::TestEntity", input: { name: "RenamedEntity" }) { success fqn message } }`
- **Output**: `success: true, fqn: "rackinspect::entities::RenamedEntity", message: "Updated 1 attribute(s)"`

### Test 507: Verify old FQN no longer exists
- **Status**: PASS
- **Output**: `resolve: null`

### Test 508: Verify new FQN exists
- **Status**: PASS
- **Output**: `fqn: "rackinspect::entities::RenamedEntity"`

### Test 509: DELETE entity
- **Status**: PASS
- **Command**: `mutation { delete(fqn: "rackinspect::entities::RenamedEntity") { success deletedFqn message } }`
- **Output**: `success: true, deletedFqn: "rackinspect::entities::RenamedEntity"`

### Test 510: Verify deleted entity no longer exists
- **Status**: PASS
- **Output**: `resolve: null`

### Test 511: DELETE non-existent entity (edge case)
- **Status**: PASS
- **Output**: `success: false, message: "Element not found: rackinspect::entities::NonExistent"`

### Test 512: UPDATE non-existent entity (edge case)
- **Status**: PASS
- **Output**: `success: false, message: "Element not found: rackinspect::entities::NonExistent"`

### Test 513: CREATE with invalid type (edge case)
- **Status**: PASS
- **Output**: `success: false, message: "Unknown type: InvalidType"`

### Test 514: CREATE with invalid namespace (edge case)
- **Status**: PASS
- **Output**: `success: false, message: "Namespace not found: invalid::namespace"`

---

## Query Edge Cases (601-612)

### Test 601: Query with empty type
- **Status**: PASS
- **Output**: `count: 0`

### Test 602: Query with non-existent type
- **Status**: PASS
- **Output**: `count: 0`

### Test 603: Query with null type (returns total count)
- **Status**: PASS
- **Output**: `count: 3772`

### Test 604: Query with special characters
- **Status**: PASS
- **Output**: `count: 0`

### Test 605: Resolve empty FQN
- **Status**: PASS
- **Output**: `resolve: null`

### Test 606: Resolve non-existent FQN
- **Status**: PASS
- **Output**: `resolve: null`

### Test 610: Malformed GraphQL
- **Status**: PASS (proper error)
- **Output**: `Invalid syntax with offending token '}' at line 1 column 34`

### Test 611: Unknown field in query
- **Status**: PASS (proper error)
- **Output**: `Field 'unknownField' in type 'ESMQuery' is undefined`

### Test 612: Cross-model query
- **Status**: PASS
- **Output**: `_models: ["asm", "esm", "psm", "rdbms", "ui"]`

---

## Dirty State Management (701-713)

### Test 703: Clean state verification
- **Status**: PASS
- **Output**: `Unsaved Changes: no`

### Test 704: Entity count in clean state
- **Status**: PASS
- **Output**: `count: 59`

### Test 705-706: Create triggers dirty state
- **Status**: PASS
- **Output**: `Unsaved Changes: YES`

### Test 707: Dirty file exists
- **Status**: PASS
- **Output**: File created at `.rackinspect-esm.model.dirty`

### Test 708: Entity count after mutation
- **Status**: PASS
- **Output**: `count: 60` (59 + 1 new)

### Test 709: Stop server protection
- **Status**: PASS
- **Output**: `There are unsaved changes. Use --force to stop anyway, or 'save' first.`

### Test 711: Count reverts after discard
- **Status**: PASS
- **Output**: `count: 59` (back to original)

### Test 712: Entity removed after discard
- **Status**: PASS
- **Output**: `resolve: null`

### Test 713: Clean state after discard
- **Status**: PASS
- **Output**: `Unsaved Changes: no`

---

## Validation Fix Implementation

The validation fix added to `EsmMutations.java` uses EMF metadata to validate required fields BEFORE creating elements:

```java
private String validateRequiredAttributes(EClass eClass, Map<String, Object> input) {
    for (EAttribute attr : eClass.getEAllAttributes()) {
        if (attr.getLowerBound() >= 1 && !attr.isDerived() && !attr.isTransient()) {
            if (attr.getDefaultValue() != null) {
                continue;
            }
            Object value = input.get(attr.getName());
            if (value == null || (value instanceof String && ((String) value).isBlank())) {
                return "Required field '" + attr.getName() + "' is missing or empty";
            }
        }
    }
    return null;
}
```

### Benefits:
1. **Prevents ConcurrentModificationException** - Element never created if validation fails
2. **Uses EMF metadata** - Dynamically discovers required fields from `lowerBound`
3. **Respects defaults** - Skips attributes with default values (e.g., booleans)
4. **Clear error messages** - Users know exactly which field is missing

---

## Remaining Known Issues

1. **BUG #2**: `description` field in GraphQL doesn't map to `documentation` in EMF
   - Not fixed in this scope - requires schema generation refactoring

2. **Schema inconsistency**: DELETE returns `deletedFqn`, CREATE/UPDATE return `fqn`

3. **fqns query**: Doesn't support `type` or `limit` parameters (schema limitation)

---

## Test Environment

- **CLI Version**: 1.0.0
- **Model**: rackinspect-esm.model
- **Baseline Entity Count**: 59
- **Date**: 2025-12-15
