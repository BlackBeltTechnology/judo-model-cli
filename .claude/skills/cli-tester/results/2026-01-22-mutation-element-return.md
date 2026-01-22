# Test Results - 2026-01-22

## Summary
- **Total**: 3 tests
- **Passed**: 3
- **Failed**: 0
- **Skipped**: 0
- **Test Category**: Model Mutations - Element Return

## Test Results

### Test 7: Basic Element Return
- **Status**: PASS
- **Date**: 2026-01-22 06:42
- **Command**:
```bash
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    entityType: {
      container: "rackinspect::entities",
      name: "TestElementReturn"
    }
  }) {
    success
    fqn
    element {
      fqn
      name
      _type
    }
  }
}'
```
- **Expected**:
  - `success: true`
  - `element.name: "TestElementReturn"`
  - `element._type: "EntityType"`
- **Actual**:
```json
{
  "data" : {
    "create" : {
      "success" : true,
      "fqn" : "rackinspect::entities::TestElementReturn",
      "element" : {
        "fqn" : "rackinspect::entities::TestElementReturn",
        "name" : "TestElementReturn",
        "_type" : "EntityType"
      }
    }
  }
}
```
- **Notes**: Element returns all requested fields correctly

---

### Test 8: RelationKind in Attributes
- **Status**: PASS
- **Date**: 2026-01-22 06:43
- **Command**:
```bash
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    oneWayRelationMember: {
      container: "rackinspect::entities::Partner",
      name: "testRelationKindReturn",
      target: "rackinspect::entities::Address",
      relationKind: "ASSOCIATION"
    }
  }) {
    success
    element {
      name
      _type
      attributes
    }
  }
}'
```
- **Expected**:
  - `element.name: "testRelationKindReturn"`
  - `element._type: "OneWayRelationMember"`
  - `element.attributes` contains `"relationKind": "ASSOCIATION"`
- **Actual**:
```json
{
  "data" : {
    "create" : {
      "success" : true,
      "element" : {
        "name" : "testRelationKindReturn",
        "_type" : "OneWayRelationMember",
        "attributes" : {
          "lower" : 0,
          "upper" : -1,
          "name" : "testRelationKindReturn",
          "isQuery" : false,
          "createable" : false,
          "updateable" : false,
          "deleteable" : false,
          "exportable" : false,
          "reverseCascadeDelete" : false,
          "relationKind" : "ASSOCIATION",
          "memberType" : "STORED",
          "rangeType" : "ANY"
        }
      }
    }
  }
}
```
- **Notes**: `relationKind` correctly returned as "ASSOCIATION" in attributes. All other attributes also included.

---

### Test 9: Update Mutation Returns Element
- **Status**: PASS
- **Date**: 2026-01-22 06:44
- **Commands**:
```bash
# Step 1: Create element
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    entityType: {
      container: "rackinspect::entities",
      name: "TestUpdateReturn"
    }
  }) { success fqn }
}'

# Step 2: Update and verify element return
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  update(
    fqn: "rackinspect::entities::TestUpdateReturn",
    input: { documentation: "Updated documentation" }
  ) {
    success
    element {
      name
      _type
      attributes
    }
  }
}'
```
- **Expected**: `element.attributes` contains `"documentation": "Updated documentation"`
- **Actual**:
```json
{
  "data" : {
    "update" : {
      "success" : true,
      "element" : {
        "name" : "TestUpdateReturn",
        "_type" : "EntityType",
        "attributes" : {
          "name" : "TestUpdateReturn",
          "documentation" : "Updated documentation",
          "createable" : false,
          "updateable" : false,
          "deleteable" : false,
          "abstract" : false
        }
      }
    }
  }
}
```
- **Notes**: Update mutation correctly returns the element with the updated `documentation` attribute.

---

## Feature Implementation Summary

The `element` field has been successfully added to `EsmMutationResult`, allowing mutations to return the created or updated object's full structure.

### New GraphQL Schema

```graphql
type EsmElement {
  fqn: String
  _type: String
  name: String
  attributes: JSON
}

type EsmMutationResult {
  success: Boolean!
  fqn: String
  message: String
  type: String
  errors: [MutationError]
  element: EsmElement  # NEW
}
```

### Usage Examples

```graphql
# Create with element return
mutation {
  create(input: {
    entityType: { container: "ns", name: "MyEntity" }
  }) {
    success
    element { fqn name _type attributes }
  }
}

# Update with element return
mutation {
  update(fqn: "ns::MyEntity", input: { documentation: "..." }) {
    success
    element { name attributes }
  }
}
```

### Backward Compatibility
- ✅ The `element` field is optional - existing clients are unaffected
- ✅ Existing fields (`success`, `fqn`, `type`, `message`, `errors`) unchanged
