# Proposal: Add Mutation Element Return

## Change ID
`add-mutation-element-return`

## Summary
Extend the GraphQL mutation response types (`EsmMutationResult`) to optionally return the full object structure of the mutated element, not just metadata fields like `fqn`, `type`, and `message`.

## Problem Statement
Currently, after executing a create or update mutation, the CLI only returns:
```json
{
  "data": {
    "create": {
      "success": true,
      "fqn": "rackinspect::entities::TestEntity",
      "type": "EntityType",
      "message": "Created successfully"
    }
  }
}
```

Users cannot retrieve the actual object's properties (like `name`, `relationKind`, `required`, etc.) in the same request. This requires a separate query after each mutation to see the created/updated object's full state.

## Proposed Solution
Add an `element` field to `EsmMutationResult` that returns the created/updated object as a generic ESM element type, allowing users to request specific fields:

```graphql
mutation {
  create(input: {
    oneWayRelationMember: {
      container: "rackinspect::entities::Partner",
      name: "testRelation",
      target: "rackinspect::entities::Address"
    }
  }) {
    success
    fqn
    element {
      fqn
      name
      relationKind
      _type
    }
  }
}
```

Response:
```json
{
  "data": {
    "create": {
      "success": true,
      "fqn": "rackinspect::entities::Partner.testRelation",
      "element": {
        "fqn": "rackinspect::entities::Partner.testRelation",
        "name": "testRelation",
        "relationKind": "AGGREGATION",
        "_type": "OneWayRelationMember"
      }
    }
  }
}
```

## Scope
- **In Scope:**
  - Add `element` field to `EsmMutationResult` (create/update responses)
  - Use a union/interface type that covers all ESM element types
  - Support querying any attribute/reference available on the element
  - Update tests via cli-tester skill

- **Out of Scope:**
  - Delete mutations (element no longer exists)
  - Batch mutations
  - Returning multiple elements

## Files Affected
1. `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java` - Add element field and data fetcher
2. `src/main/java/hu/blackbelt/judo/cli/graphql/CrossModelSchema.java` - May need shared type definitions

## Design Considerations

### Option A: Generic Element Type (Recommended)
Add a generic `EsmElement` interface/type with common fields (`fqn`, `name`, `_type`) and an `attributes` JSON field for type-specific properties.

**Pros:** Simple, backward compatible, works with any ESM type
**Cons:** Less type-safe, requires JSON parsing for specific attributes

### Option B: Union of All ESM Types
Return the exact typed object (EntityType, DataMember, etc.) using a GraphQL union.

**Pros:** Full type safety, proper GraphQL introspection
**Cons:** Complex schema, may require significant refactoring

### Recommendation
Start with **Option A** for simplicity. The generic approach mirrors the existing `resolve` query pattern and avoids schema complexity.

## Validation Goal
After implementation, test with cli-tester to verify:
1. Create a `OneWayRelationMember` with known attributes
2. Request `element { name relationKind _type }` in mutation response
3. Verify `name` and `relationKind` are returned correctly
4. Discard changes

## Related
- Current `EsmMutationResult` definition in `EsmMutations.java:191-229`
- Test specification: `.claude/skills/cli-tester/tests/500-model-mutations.md`
