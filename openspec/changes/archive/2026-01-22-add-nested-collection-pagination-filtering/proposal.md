## Why

Currently, nested collections in GraphQL queries (e.g., `entity.attributes`, `entity.relations`) do not support `limit`, `offset`, or `where` arguments. This forces users to retrieve all nested items and filter/paginate client-side, which is inefficient for entities with many attributes, relations, or operations. Top-level queries already support these features, creating an inconsistent API experience.

## What Changes

- **Add `limit` and `offset` arguments** to all multi-valued reference (EReference) fields in the GraphQL schema
- **Add `where` argument** to all multi-valued reference fields, using the same filter input types already generated for top-level queries
- **Update data fetchers** for nested collections to apply filtering and pagination server-side
- **Maintain backward compatibility** - all arguments are optional with sensible defaults (no limit, offset=0, no filter)

## Impact

- **Affected specs**: `graphql-queries`
- **Affected code**:
  - `CrossModelSchema.java` - `addReferenceField()` method needs to add arguments and update data fetcher
  - `getOrBuildConnectionType()` - may need adjustment if connection types need to be model-specific for where input references
- **Performance**: Positive impact - reduces data transfer when users only need a subset of nested items
- **Breaking changes**: None - all new arguments are optional