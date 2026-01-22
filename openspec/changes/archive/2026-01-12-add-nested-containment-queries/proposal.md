## Why

### Model Queries
The GraphQL schema currently exposes only EAttribute fields (scalar values) on model elements but not EReference fields (structural features). EMF models like ESM have rich structural relationships:

- **Containment references** (parent-child): `Class.attributes`, `Class.relations`, `EnumerationType.members`
- **Non-containment references** (associations): `DataMember.dataType`, `RelationFeature.target`, `Generalization.target`

Users cannot navigate these relationships in GraphQL, forcing multiple queries and manual correlation:

```graphql
# DESIRED (not currently possible):
{ esm { entitytypes { items {
  fqn
  attributes { items { name dataType { name maxLength } } }
} } } }
```

### Trace Queries
Similarly, trace queries (`forward`, `backward`) return only metadata about traced elements (fqn, xmiId, type, rule). Users cannot query the actual structural features of traced elements:

```graphql
# DESIRED (not currently possible):
{ trace { forward(fqn: "demo::entities::Customer", sourceModel: "esm", targetModel: "rdbms") {
  derivedElements {
    fqn type rule
    element {
      ... on RDBMS_RdbmsTable { sqlName fields { items { sqlName } } }
    }
  }
} } }
```

## What Changes

### Core: Nested Structural Feature Navigation
- Extend GraphQL schema generation to include ALL EStructuralFeatures:
  - **EAttributes** (already supported) - scalar fields
  - **Containment EReferences** - nested collections (e.g., `attributes`, `relations`)
  - **Non-containment EReferences** - navigable references to other elements (e.g., `dataType`, `target`)
- Enable **reference chaining**: navigate through references to access target element fields
- Support both single-valued (`target`) and multi-valued (`upperBound=-1`) references

### Filtering: Nested Reference Filters
- Enable **nested reference filtering**: filter by any field of referenced objects (e.g., `where: { dataType: { name: { eq: "String" } } }`)

### Trace Integration: Element Field
- Extend `TraceHop` to include an `element` field returning the resolved EObject
- Extend `DerivedElement` to include an `element` field returning the resolved EObject
- Use GraphQL type resolver to return existing model-specific types (e.g., `RDBMS_RdbmsTable`)
- No new interface needed - existing model-specific types already have `fqn` and `type` fields

## Impact

- Affected specs: graphql-queries, trace-queries
- Affected code:
  - `GenericModelSchema.java` - Add EReference field generation for both containment and non-containment
  - `CrossModelSchema.java` - Update unified schema builder for nested types
  - `ModelSchemaRegistry.java` - Handle recursive type registration
  - `ModelTransformationTracer.java` - Add `element` field to TraceHop and DerivedElement types
- Affected metamodels (read-only): All judo-meta-* models (../../models/judo-meta-*)
