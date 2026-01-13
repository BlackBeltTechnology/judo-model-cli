## Why

The GraphQL `where` clause currently supports:
- `eq` - exact match
- `contains` - substring match (equivalent to `%pattern%`)
- `startsWith` - prefix match (equivalent to `pattern%`)

Missing capabilities:
- `endsWith` - suffix match (equivalent to `%pattern`)
- `regex` - regular expression matching for complex patterns
- Case-insensitive variants for all operators

```graphql
# Currently works
{ esm { entitytypes(where: {name: {contains: "Address"}}) { items { fqn } } } }
{ esm { entitytypes(where: {name: {startsWith: "Base"}}) { items { fqn } } } }

# NOT supported - suffix matching
{ esm { entitytypes(where: {name: {endsWith: "Type"}}) { items { fqn } } } }

# NOT supported - regex
{ esm { entitytypes(where: {name: {regex: "^(User|Admin).*"}}) { items { fqn } } } }
```

## What Changes

- Add `endsWith` operator for suffix matching
- Add `regex` operator for regular expression matching
- Add case-insensitive variants: `icontains`, `istartsWith`, `iendsWith`, `iregex`

## Impact

- Affected specs: graphql-queries
- Affected code:
  - `GenericModelSchema.java` - Add `endsWith`, `regex`, and case-insensitive variants to StringFilterInput
  - Data fetchers - Implement pattern matching logic in filter evaluation
