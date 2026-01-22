# Design: Add Mutation Element Return

## Overview
This design extends the `EsmMutationResult` GraphQL type to include an optional `element` field that returns the created or updated EMF object's properties.

## Architecture

### Current State
```
EsmMutationResult
├── success: Boolean!
├── fqn: String
├── type: String
├── message: String
└── errors: [MutationError]
```

### Target State
```
EsmMutationResult
├── success: Boolean!
├── fqn: String
├── type: String
├── message: String
├── errors: [MutationError]
└── element: EsmElement          # NEW - optional, returns the mutated object
```

## Implementation Approach

### 1. Create Generic EsmElement Type
Reuse the existing generic element pattern from `CrossModelSchema.buildGenericElementType()`:

```java
GraphQLObjectType esmElementType = newObject()
    .name("EsmElement")
    .description("Generic ESM element with dynamic attributes")
    .field(newFieldDefinition().name("fqn").type(GraphQLString))
    .field(newFieldDefinition().name("_type").type(GraphQLString))
    .field(newFieldDefinition().name("name").type(GraphQLString))
    .field(newFieldDefinition().name("attributes").type(jsonType))  // All other attrs as JSON
    .build();
```

### 2. Extend Mutation Result Type
Add the `element` field to `EsmMutationResult` in `EsmMutations.buildMutationType()`:

```java
GraphQLObjectType mutationResultType = newObject()
    .name("EsmMutationResult")
    // ... existing fields ...
    .field(
        newFieldDefinition()
            .name("element")
            .type(esmElementType)  // Can be null on failure
            .description("The created or updated element")
            .build()
    )
    .build();
```

### 3. Return Element from Data Fetcher
Modify `handleCreate()` and `handleUpdate()` to include the element in the result:

```java
// In handleCreate() - after successful creation
EObject newElement = ... // already created

// Build element map for GraphQL
Map<String, Object> elementData = buildElementData(newElement, esmSchema);

return Map.of(
    "success", true,
    "fqn", fqn,
    "type", typeName,
    "message", "Created successfully",
    "element", elementData  // NEW
);
```

### 4. Element Data Builder
Create a helper method to convert EObject to GraphQL-friendly map:

```java
private Map<String, Object> buildElementData(EObject obj, GenericModelSchema schema) {
    Map<String, Object> result = new LinkedHashMap<>();

    // Core fields
    result.put("fqn", schema.getFqn(obj).orElse(null));
    result.put("_type", obj.eClass().getName());
    result.put("name", getAttributeValue(obj, "name"));

    // All attributes as JSON map
    Map<String, Object> attributes = new LinkedHashMap<>();
    for (EAttribute attr : obj.eClass().getEAllAttributes()) {
        if (!attr.isDerived() && !attr.isTransient()) {
            Object value = obj.eGet(attr);
            if (value != null) {
                if (value instanceof Enum<?>) {
                    attributes.put(attr.getName(), ((Enum<?>) value).name());
                } else {
                    attributes.put(attr.getName(), value);
                }
            }
        }
    }
    result.put("attributes", attributes);

    return result;
}
```

## Data Flow

```
1. User calls mutation: create(input: {...}) { success fqn element { name relationKind } }
                                                          │
2. handleCreate() creates EObject ──────────────────────┘
                    │
3. On success, buildElementData() extracts:
   - fqn from FqnResolver
   - _type from eClass().getName()
   - name from "name" attribute
   - attributes map from all EAttributes
                    │
4. GraphQL resolves requested fields from element map
                    │
5. Response includes element with requested fields
```

## Error Handling
- On mutation failure: `element` field is null (existing error handling unchanged)
- On success but element lost: Should not happen, but return null if it does
- Field not found in attributes: GraphQL returns null (standard behavior)

## Backward Compatibility
- **Fully backward compatible**: `element` field is optional/nullable
- Existing clients can ignore the field
- No breaking changes to existing API

## Testing Strategy

### Unit Test
Test `buildElementData()` method with various EObject types.

### Integration Test (via cli-tester)
```bash
# Create element and request element fields
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    oneWayRelationMember: {
      container: "rackinspect::entities::Partner",
      name: "testReturnElement",
      target: "rackinspect::entities::Address"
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

# Verify relationKind via attributes
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    oneWayRelationMember: {
      container: "rackinspect::entities::Partner",
      name: "testRelationKind",
      target: "rackinspect::entities::Address",
      relationKind: "ASSOCIATION"
    }
  }) {
    success
    element {
      name
      attributes
    }
  }
}'
# Expected: attributes contains {"relationKind": "ASSOCIATION", ...}

# Cleanup
java -jar $CLI_JAR -m $MODEL_PATH discard --force
```

## Alternatives Considered

### Alternative 1: Type-Specific Return Types
Create separate return types for each ESM element type (EntityTypeResult, DataMemberResult, etc.).

**Rejected:** Too complex, would require 60+ new types and complicate the schema significantly.

### Alternative 2: Inline All Fields in MutationResult
Add common fields like `name`, `relationKind` directly to `EsmMutationResult`.

**Rejected:** Would bloat the type with fields that only apply to certain element types.

### Alternative 3: Use Existing ESM_* Types from Query Schema
Reference the typed objects built by `CrossModelSchema.buildObjectTypeForEClass()`.

**Considered for future:** Would provide better type safety but requires significant refactoring to share types between query and mutation schemas.

## Future Enhancements
1. **Typed element field:** Could use union type for better introspection
2. **Reference expansion:** Include referenced objects in element response
3. **Before/after diff:** Show what changed in update mutations
