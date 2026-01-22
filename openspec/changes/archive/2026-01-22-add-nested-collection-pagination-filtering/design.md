## Context

The JUDO Model CLI provides a GraphQL API for querying EMF models. Currently, top-level queries support `where`, `limit`, and `offset` arguments, but nested collections (multi-valued EReferences) do not. This creates an inconsistent API and forces clients to download entire nested collections even when only a subset is needed.

**Stakeholders**: CLI users querying large models with many nested elements (e.g., entities with 100+ attributes/operations)

**Constraints**:
- Must maintain backward compatibility - existing queries without arguments must work unchanged
- Must reuse existing filter infrastructure (WhereInput types, `applyWhereFiltersToEObjects()`)
- Must work across all models (ESM, PSM, ASM, RDBMS, UI)

## Goals / Non-Goals

**Goals**:
- Add `limit`, `offset`, and `where` arguments to all multi-valued EReference fields
- Ensure `totalCount` reflects filtered count (before pagination) for accurate client-side pagination UI
- Maintain consistent API behavior between top-level and nested queries

**Non-Goals**:
- Adding sorting/ordering to nested collections (separate feature)
- Optimizing EMF model loading (already handled by caching)
- Supporting nested filters within `where` arguments of nested collections (would be recursive)

## Decisions

### Decision 1: Reuse Existing WhereInput Types

**What**: Use the same `{Model}_{EClass}WhereInput` types already generated for top-level queries.

**Why**: Avoids code duplication and ensures consistent filter behavior. The `getOrBuildWhereInputType()` method already handles all EClass types.

**Alternatives considered**:
- Create separate nested filter types → Rejected: unnecessary complexity, harder to maintain
- No filtering for nested → Rejected: inconsistent with top-level API

### Decision 2: Filter Before Paginate

**What**: Apply filtering first, then offset, then limit. `totalCount` reflects post-filter, pre-pagination count.

**Why**: Standard pagination pattern expected by UI components. Users need to know total filtered results to build pagination controls.

**Alternatives considered**:
- Paginate then filter → Rejected: breaks pagination semantics
- Separate filteredCount and totalCount → Rejected: overcomplicates API

### Decision 3: Arguments on Connection Field (Not Items)

**What**: Place `where`, `limit`, `offset` on the connection field (e.g., `attributes(limit: 5)`) not on `items`.

**Why**: Consistent with GraphQL Relay connection spec and top-level query pattern. The connection represents the paginated, filtered view.

**Example**:
```graphql
{
  entitytypes {
    items {
      attributes(where: {required: {eq: true}}, limit: 5, offset: 10) {
        items { name }
        totalCount  # Count after filter, before pagination
      }
    }
  }
}
```

### Decision 4: Modify `addReferenceField()` Method

**What**: Update the existing method that builds multi-valued reference fields to add arguments.

**Why**: Single location change, maintains separation between single-valued and multi-valued reference handling.

**Implementation sketch**:
```java
// In addReferenceField(), for ref.isMany() branch:
typeBuilder.field(
    newFieldDefinition()
        .name(refName)
        .type(connectionType)
        .argument(newArgument().name("where").type(whereInputType).build())
        .argument(newArgument().name("limit").type(GraphQLInt).build())
        .argument(newArgument().name("offset").type(GraphQLInt).defaultValueProgrammatic(0).build())
        .build()
);
```

### Decision 5: Update Data Fetcher Inline

**What**: Modify the existing lambda data fetcher for multi-valued references to handle new arguments.

**Why**: Keeps related logic together. The data fetcher already has access to the EReference and can apply filters.

**Implementation sketch**:
```java
(DataFetcher<Map<String, Object>>) env -> {
    Map<String, Object> where = env.getArgument("where");
    Integer limit = env.getArgument("limit");
    Integer offset = env.getArgumentOrDefault("offset", 0);
    
    // Get raw list from EObject
    List<EObject> items = (List<EObject>) ctx.eObject().eGet(ref);
    Stream<EObjectContext> stream = items.stream()
        .map(obj -> new EObjectContext(obj, ctx.schema(), ctx.modelType()));
    
    // Apply where filters
    if (where != null && !where.isEmpty()) {
        stream = applyWhereFiltersToEObjects(stream, where, ctx.schema());
    }
    
    // Collect for counting
    List<EObjectContext> filtered = stream.collect(Collectors.toList());
    int totalCount = filtered.size();
    
    // Apply pagination
    Stream<EObjectContext> result = filtered.stream().skip(offset);
    if (limit != null && limit > 0) {
        result = result.limit(limit);
    }
    
    Map<String, Object> connection = new HashMap<>();
    connection.put("items", result.collect(Collectors.toList()));
    connection.put("totalCount", totalCount);
    return connection;
}
```

## Risks / Trade-offs

| Risk | Mitigation |
|------|------------|
| WhereInput type not available when building nested field | Ensure Phase 3 (WhereInput types) runs before Phase 5 (reference fields) in `buildModelQueryType()` |
| Performance with large nested collections + complex filters | Already mitigated by existing stream-based filtering; document that heavy filtering is CPU-bound |
| Breaking existing queries | All arguments optional with sensible defaults; test backward compatibility |

## Migration Plan

**No migration required** - this is a purely additive change:
1. Deploy new CLI with updated schema
2. Existing queries continue to work unchanged
3. Users can opt-in to new arguments as needed

**Rollback**: Revert to previous CLI version; no data changes involved.

## Open Questions

1. **Should we add `orderBy` argument?** - Deferred to separate proposal; requires additional schema complexity for sort direction and field selection.

2. **Performance threshold for very large collections?** - Current implementation collects to list for counting. For collections with 10K+ items, this could be slow. Monitor and optimize if needed (e.g., parallel streams, early termination for count-only queries).