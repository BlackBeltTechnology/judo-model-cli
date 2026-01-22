## Context

JUDO metamodels are EMF (Eclipse Modeling Framework) models defined in `.ecore` files. Each EClass has:

- **EAttributes**: Scalar values (String, Boolean, Int, etc.)
- **EReferences**: Relationships to other EObjects
  - `containment=true`: Parent owns children (e.g., `Class.attributes` owns `DataFeature` instances)
  - `containment=false`: Association/reference (e.g., `DataMember.dataType` points to a `Primitive`)

Currently, `GenericModelSchema` only generates GraphQL fields for EAttributes. This proposal extends it to generate fields for EReferences.

## Goals / Non-Goals

**Goals:**
- Expose containment EReferences as nested collection fields
- Expose non-containment EReferences as navigable reference fields
- Support reference chaining (e.g., `attribute.dataType.maxLength`)
- Handle multi-valued references (upperBound=-1) as lists
- Handle single-valued references as nullable objects
- Add `element` field to TraceHop and DerivedElement returning the resolved EObject
- Enable structural feature queries on traced elements

**Non-Goals:**
- Bi-directional navigation via `eOpposite`
- Cross-model reference navigation (use trace queries instead)
- Write operations on nested elements (use existing mutation commands)
- Changing how trace matching works (still uses XMI ID parsing)
- Adding new trace query types (chain, fromEsm, forward remain the same)

## EMF Structural Feature Types

From `../../models/judo-meta-esm/model/model/esm.ecore`:

| Feature Type | EMF Type | GraphQL Mapping | Example |
|--------------|----------|-----------------|---------|
| Scalar | EAttribute | Field returning scalar | `name: String` |
| Containment (single) | EReference containment=true, upperBound=1 | Nested object | `mapping: Mapping` |
| Containment (multi) | EReference containment=true, upperBound=-1 | Connection type | `attributes: DataFeatureConnection` |
| Reference (single) | EReference containment=false, upperBound=1 | Nested object | `dataType: Primitive` |
| Reference (multi) | EReference containment=false, upperBound=-1 | Connection type | `queries: QueryFeatureConnection` |

## Decisions

### Decision 1: Connection Pattern for Multi-Valued References
All multi-valued EReferences (upperBound=-1) use the connection pattern:

```graphql
type ESM_Class {
  # Containment: Class owns these
  attributes: ESM_DataFeatureConnection
  relations: ESM_RelationFeatureConnection

  # Non-containment: References to other elements
  queries: ESM_QueryFeatureConnection
}

type ESM_DataFeatureConnection {
  items: [ESM_DataFeature]
  totalCount: Int
}
```

**Rationale:** Consistent with existing top-level collection pattern, supports pagination.

### Decision 2: Direct Object for Single-Valued References
Single-valued EReferences (upperBound=1) return the object directly:

```graphql
type ESM_DataMember {
  # Single-valued reference to type
  dataType: ESM_Primitive

  # Single-valued containment
  inherited: ESM_InheritedDataFeatureReference
}
```

**Rationale:** Simpler access pattern, no need for connection wrapper.

### Decision 3: Reference Chaining via Lazy Resolution
References are resolved lazily, allowing unlimited chaining:

```graphql
{ esm { datamembers { items {
  name
  dataType {
    name
    # If dataType is StringType, can access:
    maxLength
  }
} } } }
```

**Rationale:** GraphQL naturally supports this; just need proper data fetchers.

### Decision 4: Handle EMF Type Hierarchy
EReferences often have abstract types (e.g., `dataType: Primitive`). Use GraphQL interfaces/unions:

```graphql
interface ESM_Primitive {
  name: String
  fqn: String
}

type ESM_StringType implements ESM_Primitive {
  name: String
  fqn: String
  maxLength: Int  # Type-specific field
}

type ESM_NumericType implements ESM_Primitive {
  name: String
  fqn: String
  precision: Int
  scale: Int
}
```

**Rationale:** Proper type modeling, allows type-specific field access with `... on Type` fragments.

### Decision 5: No Arbitrary Depth Limit
No artificial depth limit is imposed on query nesting.

**Rationale:** GraphQL resolves lazily - the query itself defines exactly how deep to traverse. There's no infinite recursion risk since depth is bounded by the explicit query structure. EMF handles circular references gracefully, and this is a developer CLI tool, not a public API requiring DoS protection.

### Decision 6: Nested Reference Filtering
Reference fields use nested filter types that allow filtering by any field of the referenced object.

```graphql
input ESM_DataMemberWhereInput {
  fqn: StringFilter
  name: StringFilter
  required: BooleanFilter
  dataType: ESM_PrimitiveWhereInput  # nested filter for reference
}

input ESM_PrimitiveWhereInput {
  fqn: StringFilter
  name: StringFilter
  maxLength: IntFilter  # type-specific field
}
```

**Example queries:**
```graphql
# Filter by referenced object's fqn
{ esm { datamembers(where: { dataType: { fqn: { eq: "demo::types::String" } } }) {
  items { name dataType { fqn name } }
} } }

# Filter by referenced object's name
{ esm { datamembers(where: { dataType: { name: { eq: "String" } } }) {
  items { name dataType { fqn name } }
} } }

# Filter by referenced object's attributes
{ esm { datamembers(where: { dataType: { maxLength: { gt: 100 } } }) {
  items { name dataType { fqn name maxLength } }
} } }

# Combined filters
{ esm { datamembers(where: {
  dataType: { name: { startsWith: "S" }, maxLength: { gte: 255 } }
}) {
  items { name dataType { fqn name maxLength } }
} } }
```

**Rationale:** Consistent with nested query structure. Allows powerful filtering without requiring users to know FQNs - can filter by name, type-specific attributes, or any other field.

## Key ESM Structural Features to Expose

From `esm.ecore`, key containments and references:

### Class (EntityType, TransferObjectType)
| Feature | Type | Containment | Multi |
|---------|------|-------------|-------|
| `attributes` | DataFeature | Yes | Yes |
| `relations` | RelationFeature | Yes | Yes |
| `generalizations` | Generalization | Yes | Yes |
| `operations` | Operation | Yes | Yes |
| `queries` | QueryFeature | No | Yes |
| `mapping` | Mapping | Yes | No |

### DataMember (extends DataFeature)
| Feature | Type | Containment | Multi |
|---------|------|-------------|-------|
| `dataType` | Primitive | No | No |
| `binding` | DataFeature | No | No |
| `inherited` | InheritedDataFeatureReference | Yes | No |

### RelationFeature (OneWayRelationMember, TwoWayRelationMember)
| Feature | Type | Containment | Multi |
|---------|------|-------------|-------|
| `target` | Class | No | No |
| `partner` | TwoWayRelationMember | No | No |
| `inherited` | InheritedRelationFeatureReference | Yes | No |

### Generalization
| Feature | Type | Containment | Multi |
|---------|------|-------------|-------|
| `target` | Class | No | No |

## Risks / Trade-offs

| Risk | Mitigation |
|------|------------|
| Schema size explosion | Generate types on-demand, cache aggressively |
| Circular references | EMF handles cycles; GraphQL resolves lazily |
| Performance with deep chains | Lazy fetchers, batch loading where possible |
| Abstract type complexity | Use interfaces with concrete implementations |

## Trace Integration

### Decision 7: Consistent Trace Query API

Rename and unify trace query signatures for consistency:

| Current | New | Signature |
|---------|-----|-----------|
| `chain` | `backward` | `fqn, sourceModel, targetModel` |
| `forward` | `forward` | `fqn, sourceModel, targetModel` |
| `fromEsm` | *(removed)* | Redundant - use `forward` with `sourceModel: "esm"` |

**Unified API:**
```graphql
{ trace {
  # Backward: trace from derived element back to source
  backward(fqn: "T_CUSTOMER", sourceModel: "rdbms", targetModel: "esm") {
    hops { modelType fqn rule element { ... } }
  }

  # Forward: trace from source to all derived elements
  forward(fqn: "demo::entities::Customer", sourceModel: "esm", targetModel: "rdbms") {
    derivedElements { fqn type rule element { ... } }
  }
} }
```

**Return types:**
- `backward` returns `hops` - one element per model level in the transformation chain
- `forward` returns `derivedElements` - many elements of different types (tables, fields, FKs, etc.)

### Current Trace Types

```graphql
type TraceHop {
  modelType: String    # "esm", "psm", "asm", "rdbms", "ui"
  xmiId: String        # Raw XMI ID
  fqn: String          # Resolved FQN (if available)
  rule: String         # Transformation rule
  # MISSING: element field
}

type DerivedElement {
  fqn: String          # FQN in target model
  xmiId: String        # Composite XMI ID
  type: String         # EClass name (e.g., "RdbmsTable")
  rule: String         # Transformation rule
  # MISSING: element field
}
```

### Decision 8: Direct Type Resolution for Trace Elements

Add `element` field to TraceHop and DerivedElement that returns existing model-specific types. No new interface needed - types already have `fqn` and `type` fields.

```graphql
type TraceHop {
  modelType: String
  xmiId: String
  fqn: String
  rule: String
  element: <resolved dynamically>  # NEW: Returns existing model-specific type
}

type DerivedElement {
  fqn: String
  xmiId: String
  type: String
  rule: String
  element: <resolved dynamically>  # NEW: Returns existing model-specific type
}
```

### Decision 9: Element Nullability

The `element` field returns `null` if resolution fails (e.g., model not loaded). This is the default GraphQL behavior - no special handling needed.

### Decision 10: No Caching Required

The entire model is already in memory via EMF ResourceSet. Data fetchers return references to existing EObjects - no additional caching layer needed.

### Implementation Approach

**Data Fetcher:**
```java
codeRegistry.dataFetcher(
    coordinates("DerivedElement", "element"),
    (DataFetcher<EObject>) env -> {
        DerivedElement derived = env.getSource();
        return derived.getResolvedElement();
    }
);
```

**Type Resolver:**
```java
GraphQLTypeResolver typeResolver = env -> {
    EObject element = (EObject) env.getObject();
    String modelType = determineModelType(element);
    String eClassName = element.eClass().getName();
    String graphqlTypeName = modelType.toUpperCase() + "_" + eClassName;
    return (GraphQLObjectType) env.getSchema().getType(graphqlTypeName);
};
```

### Example Trace Queries

**Forward trace: ESM entity to RDBMS (what was derived?):**
```graphql
{ trace { forward(fqn: "rackinspect::entities::Address", sourceModel: "esm", targetModel: "rdbms") {
  sourceFqn
  derivedElements {
    fqn
    type
    rule
    element {
      ... on RDBMS_RdbmsTable {
        sqlName
        fields { items { sqlName columnType mandatory } }
        foreignKeys { items { sqlName referenceTable { sqlName } } }
      }
    }
  }
} } }
```

**Backward trace: RDBMS to ESM (where did this come from?):**
```graphql
{ trace { backward(fqn: "T_ADDRESS", sourceModel: "rdbms", targetModel: "esm") {
  targetFqn
  hops {
    modelType
    fqn
    rule
    element {
      ... on ESM_EntityType { abstract attributes { items { name required } } }
      ... on PSM_EntityType { attributes { items { name } } }
      ... on RDBMS_RdbmsTable { sqlName fields { totalCount } }
    }
  }
} } }
```

## Decisions on Scope

### eOpposite Navigation: Not Supported
Navigating from child to parent via `eOpposite` (e.g., DataMember → owning EntityType) is out of scope. Users can query from the parent level if needed. This keeps the schema simpler.

### Cross-Model References: Use Trace Queries
Navigating from ESM elements to their PSM/RDBMS derivations is handled by trace queries (`fromEsm`, `forward`), not nested queries. This maintains clear separation of concerns.
