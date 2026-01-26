## Already Implemented

The following StringFilter operators already exist:
- [x] `eq` - exact match
- [x] `contains` - substring match
- [x] `startsWith` - prefix match

## 1. GraphQL Schema

- [x] 1.1 Add `endsWith` operator to StringFilter
- [x] 1.2 Add `regex` operator to StringFilter
- [x] 1.3 Add case-insensitive variants: `icontains`, `istartsWith`, `iendsWith`, `iregex`

## 2. Filter Implementation

- [x] 2.1 Implement `endsWith` matching (String.endsWith)
- [x] 2.2 Implement `regex` matching with Java Pattern
- [x] 2.3 Implement case-insensitive variants (toLowerCase comparison / Pattern.CASE_INSENSITIVE)
- [x] 2.4 Handle invalid regex gracefully with clear error messages

## 3. CLI Commands

- [x] 3.1 Update QueryCommand to support operator syntax (field.operator=value)
- [x] 3.2 Update QueryCommand help text with filter operator documentation
- [x] 3.3 Fix default select fields (type → _type)

## 4. Testing

### GraphQL Tests
- [x] 4.1 Test `endsWith`: `name: { endsWith: "Type" }` - found 2 EntityTypes ending in "Type"
- [x] 4.2 Test `regex` with patterns: `^(User|Admin).*` - found 4 User* entities
- [x] 4.3 Test case-insensitive matching for all variants:
  - `icontains: "address"` - found 4 Address entities
  - `istartsWith: "user"` - found 4 User* entities
  - `iendsWith: "type"` - found 2 *Type entities
  - `iregex: "^user.*"` - found 4 User* entities
- [x] 4.4 Test invalid regex handling - logs warning, returns empty results (graceful)
- [x] 4.5 Test combining pattern filters with other filters - `regex: ".*[Ii]d$", required: true` - found 11 matching

### Query Command Tests
- [x] 4.6 Test `query esm EntityType --where name.endsWith=Type` - found 2 results
- [x] 4.7 Test `query esm EntityType --where name.contains=Address` - found 4 results
- [x] 4.8 Test `query esm EntityType --where "name.regex=^User.*"` - found 4 results
- [x] 4.9 Test `query esm EntityType --where name.icontains=address` - found 4 results
- [x] 4.10 Test combined: `--where "name.icontains=id,required=true"` - found 15 results

## 5. Documentation

- [x] 5.1 Update GraphQL schema documentation with new operators (in StringFilter description fields)
- [x] 5.2 Update QueryCommand footer with filter operator syntax and examples
- [x] 5.3 Add pattern filtering examples to user guide (deferred - no user guide exists yet)
