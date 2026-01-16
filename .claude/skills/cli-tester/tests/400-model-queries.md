# Model Query Tests (400-499)

Tests for read-only model queries via GraphQL. Use `--help` to discover exact command syntax.

**Note**: All queries use the `graphql` command. Legacy `query` command may exist for backward compatibility.

> **IMPORTANT - ILLUSTRATIVE EXAMPLES**
>
> GraphQL examples in this file are **illustrative only**. The schema evolves.
> Always use `--introspect` or `graphql '{ __schema { queryType { fields { name } } } }'` to discover current syntax.
>
> **Stable core queries** (always work):
> - `{ _models }` - List loaded models
> - `{ _modelInfo(model: "esm") { ... } }` - Model metadata
> - GraphQL introspection queries (`__schema`, `__type`)
>
> **Type-specific queries** (may change):
> - Examples like `esm { entitytypes(...) }` are illustrative
> - Field names reflect the EClass types in the model
> - Use introspection to discover available fields

---

## Basic Query Tests (401-419)

### Test 401: List Available Models

**Purpose**: Verify listing of loaded models/schemas

**Action**:
```graphql
{ _models { name loaded } }
```

**Expected**:
- Returns JSON with model names and load status
- Includes: esm (always loaded)
- May include: psm, asm, rdbms, ui (lazy-loaded)

---

### Test 402: List Available Types via Introspection

**Purpose**: Verify listing of types within a model via GraphQL introspection

**Action**:
```graphql
{ __schema { queryType { fields { name } } } }
```

**Expected**:
- Returns GraphQL schema structure
- Shows esm, psm, asm, rdbms, ui, _models, trace query fields

---

### Test 403: Query Total Count

**Purpose**: Verify counting elements of a specific type using totalCount

**Action**:
```graphql
{ esm { entitytypes { totalCount } } }
```

**Expected**:
- Returns: `{"data": {"esm": {"entitytypes": {"totalCount": 72}}}}`
- totalCount reflects actual element count

---

### Test 404: Query Items with Fields

**Purpose**: Verify retrieving ESM entities with specific fields

**Action**:
```graphql
{ esm { entitytypes(limit: 5) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns array of items with fqn and name
- totalCount shows full count regardless of limit

---

### Test 405: Query with Field Selection

**Purpose**: Verify selecting specific fields in GraphQL

**Action**:
```graphql
{ esm { entitytypes(limit: 3) { items { fqn } } } }
```

**Expected**:
- Only fqn field returned per item
- No name or other fields in response

---

### Test 406: Query with Pagination - Limit

**Purpose**: Verify limiting result count

**Action**:
```graphql
{ esm { entitytypes(limit: 5) { items { fqn } totalCount } } }
```

**Expected**:
- Returns exactly 5 items
- totalCount still shows full count (e.g., 72)

---

### Test 407: Query with Pagination - Offset

**Purpose**: Verify skipping initial results

**Action**:
```graphql
{ esm { entitytypes(offset: 10, limit: 5) { items { fqn name } } } }
```

**Expected**:
- First 10 elements skipped
- Returns 5 elements starting from position 11

---

### Test 408: Query with Limit and Offset Combined

**Purpose**: Verify pagination with both parameters

**Action**:
```graphql
{ esm { entitytypes(limit: 3, offset: 5) { items { fqn name } } } }
```

**Expected**:
- Skips first 5 elements
- Returns next 3 elements

---

### Test 409: Resolve by FQN

**Purpose**: Verify resolving single element by FQN

**Action**:
```graphql
{ esm { resolve(fqn: "rackinspect::entities::Address") { fqn name _type } } }
```

**Expected**:
- Returns single element with fqn, name, _type fields
- _type shows "EntityType"

---

### Test 410: Resolve Non-Existent FQN

**Purpose**: Verify handling of unknown FQN

**Action**:
```graphql
{ esm { resolve(fqn: "nonexistent::Entity") { fqn } } }
```

**Expected**:
- Returns null
- No error, valid JSON

---

### Test 411: Query Returns Valid JSON

**Purpose**: Verify JSON output format parseable by jq

**Action**:
```bash
graphql -q '{ _models { name } }' | jq '.data._models[].name'
```

**Expected**:
- jq parses successfully
- Returns model names

---

### Test 412: Query from File

**Purpose**: Verify reading query from file

**Precondition**: Create file `query.graphql` with query content

**Action**:
```bash
graphql --file query.graphql
```

**Expected**:
- Query read and executed from file
- Same result as inline query

---

### Test 413: Query Empty Result

**Purpose**: Verify handling when no matches

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "NonExistentEntity"}}) { items { fqn } totalCount } } }
```

**Expected**:
- Empty items array: `[]`
- totalCount: 0
- Not an error

---

### Test 414: GraphQL Introspection

**Purpose**: Verify GraphQL schema introspection

**Action**:
```graphql
{ __schema { types { name kind } } }
```

**Expected**:
- Returns all types in schema
- Includes ESM_*, PSM_*, Query, Mutation types

---

### Test 415: GraphQL Schema Export

**Purpose**: Verify --schema flag exports SDL

**Action**:
```bash
graphql --schema
```

**Expected**:
- Outputs GraphQL SDL (Schema Definition Language)
- Contains type definitions

---

### Test 416: Query Multiple Models

**Purpose**: Verify cross-model queries in single request

**Action**:
```graphql
{
  esm { entitytypes { totalCount } }
  psm { entitytypes { totalCount } }
}
```

**Expected**:
- Both models queried in single request
- Both return valid counts (72 each)

---

### Test 417: Lazy Model Loading

**Purpose**: Verify models load on-demand when first queried

**Action**:
1. Fresh server: `{ _models { name loaded } }` - PSM shows loaded: false
2. Query PSM: `{ psm { entitytypes { totalCount } } }`
3. Check again: `{ _models { name loaded } }` - PSM shows loaded: true

**Expected**:
- PSM loads only when queried
- Subsequent queries use cached model

---

### Test 418: Query Syntax Error Handling

**Purpose**: Verify clear error messages for invalid GraphQL

**Action**:
```graphql
{ invalid syntax }
```

**Expected**:
- Returns errors array
- Clear message about undefined field
- Valid JSON error format

---

### Test 419: Query Unknown Field Error

**Purpose**: Verify handling of non-existent fields

**Action**:
```graphql
{ esm { entitytypes { items { nonexistentField } } } }
```

**Expected**:
- Returns validation error
- Message indicates undefined field

---

## Filter Tests (420-439)

### Test 420: Filter - Equals (eq)

**Purpose**: Verify exact match filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "Address"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns only entity named "Address"
- totalCount: 1

---

### Test 421: Filter - Contains

**Purpose**: Verify substring match filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {contains: "User"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities containing "User" in name
- Includes: User, UserAddress, UserEmail, UserPhone

---

### Test 422: Filter - StartsWith

**Purpose**: Verify prefix filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {startsWith: "A"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities starting with "A"
- Includes: Address, AssessmentSheet, Attachment

---

### Test 423: Filter - EndsWith

**Purpose**: Verify suffix filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {endsWith: "Data"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities ending with "Data"
- Includes: CompanyData

---

### Test 424: Filter - Regex

**Purpose**: Verify regular expression filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {regex: "^[A-C].*"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities matching regex pattern
- Names starting with A, B, or C

---

### Test 425: Filter - Case Insensitive Contains (icontains)

**Purpose**: Verify case-insensitive substring match

**Action**:
```graphql
{ esm { entitytypes(where: {name: {icontains: "user"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities containing "user" (case-insensitive)
- Matches User, UserAddress, etc.

---

### Test 426: Filter - Case Insensitive StartsWith (istartsWith)

**Purpose**: Verify case-insensitive prefix filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {istartsWith: "address"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities starting with "address" (case-insensitive)
- Matches Address

---

### Test 427: Filter - Case Insensitive EndsWith (iendsWith)

**Purpose**: Verify case-insensitive suffix filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {iendsWith: "ADDRESS"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities ending with "address" (case-insensitive)
- Matches Address, UserAddress, CompanyAddress

---

### Test 428: Filter - Case Insensitive Regex (iregex)

**Purpose**: Verify case-insensitive regex filtering

**Action**:
```graphql
{ esm { entitytypes(where: {name: {iregex: "^user.*"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities matching case-insensitive regex
- Matches User, UserAddress, etc.

---

### Test 429: Filter - Boolean Equals

**Purpose**: Verify boolean field filtering

**Action**:
```graphql
{ esm { entitytypes(where: {abstract: {eq: true}}) { items { fqn name abstract } totalCount } } }
```

**Expected**:
- Returns only abstract entities
- May be empty if no abstract entities exist

---

### Test 430: Filter - Boolean False

**Purpose**: Verify filtering for false boolean values

**Action**:
```graphql
{ esm { entitytypes(where: {abstract: {eq: false}}, limit: 5) { items { fqn name abstract } totalCount } } }
```

**Expected**:
- Returns non-abstract entities
- abstract field shows false

---

### Test 431: Filter on FQN Field

**Purpose**: Verify filtering on FQN

**Action**:
```graphql
{ esm { entitytypes(where: {fqn: {contains: "entities::User"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities with "entities::User" in FQN
- Includes User, UserAddress, UserEmail, UserPhone

---

### Test 432: Filter on _type Field

**Purpose**: Verify filtering on type discriminator

**Action**:
```graphql
{ esm { datamembers(where: {_type: {eq: "StoredDataMember"}}, limit: 5) { items { fqn name _type } totalCount } } }
```

**Expected**:
- Returns only StoredDataMember instances
- _type field equals "StoredDataMember"

---

### Test 433: Filter - Empty Result

**Purpose**: Verify filter returning no matches

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "ThisEntityDoesNotExist"}}) { items { fqn } totalCount } } }
```

**Expected**:
- items: []
- totalCount: 0

---

### Test 434: Filter with Pagination

**Purpose**: Verify filters work with pagination

**Action**:
```graphql
{ esm { entitytypes(where: {name: {startsWith: "C"}}, limit: 2, offset: 1) { items { fqn name } totalCount } } }
```

**Expected**:
- Filter applied first
- Then pagination (skip 1, take 2)
- totalCount shows filtered total

---

### Test 435: Multiple Filters on Different Fields

**Purpose**: Verify combining filters on different fields (implicit AND)

**Action**:
```graphql
{ esm { datamembers(where: {name: {eq: "name"}, fqn: {contains: "entities"}}, limit: 5) { items { fqn name } totalCount } } }
```

**Expected**:
- Both conditions must match
- Returns data members named "name" in entities package

---

### Test 436: Filter on Nested Connection Count

**Purpose**: Verify querying elements by related element count

**Action**:
```graphql
{ esm { entitytypes(limit: 5) { items { fqn name attributes { totalCount } } } } }
```

**Expected**:
- Each entity shows attribute count
- Can be used to find entities with many/few attributes

---

### Test 437: Complex Regex Pattern

**Purpose**: Verify complex regex patterns

**Action**:
```graphql
{ esm { entitytypes(where: {name: {regex: "^(User|Company).*$"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities starting with "User" OR "Company"
- Uses alternation in regex

---

### Test 438: Filter by Documentation Field

**Purpose**: Verify filtering on documentation/description

**Action**:
```graphql
{ esm { entitytypes(where: {documentation: {contains: "address"}}) { items { fqn name documentation } } } }
```

**Expected**:
- Returns entities with "address" in documentation
- May be empty if no documentation contains that text

---

### Test 439: Wildcard-like Regex

**Purpose**: Verify regex for wildcard matching

**Action**:
```graphql
{ esm { entitytypes(where: {name: {regex: ".*Sheet$"}}) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns entities ending with "Sheet"
- Matches AssessmentSheet, etc.

---

## Nested Query Tests (440-459)

### Test 440: Entity with Attributes

**Purpose**: Verify nested query for entity attributes

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "Address"}}) { items {
  fqn name
  attributes { items { fqn name } totalCount }
} } } }
```

**Expected**:
- Returns Address entity with all its attributes
- Shows attribute fqn, name
- totalCount shows number of attributes

---

### Test 441: Entity with Relations

**Purpose**: Verify nested query for entity relations

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "Address"}}) { items {
  fqn name
  relations { items { fqn name relationKind memberType } totalCount }
} } } }
```

**Expected**:
- Returns Address entity with all its relations
- Shows relation details including kind and type

---

### Test 442: Entity with Attributes and Relations Combined

**Purpose**: Verify multiple nested collections in one query

**Action**:
```graphql
{ esm { entitytypes(where: {name: {startsWith: "A"}}, limit: 2) { items {
  fqn name
  attributes { items { fqn name } totalCount }
  relations { items { fqn name } totalCount }
} totalCount } } }
```

**Expected**:
- Returns 2 entities starting with "A"
- Each has both attributes and relations nested

---

### Test 443: Package with Elements

**Purpose**: Verify nested query for package contents

**Action**:
```graphql
{ esm { packages(where: {name: {eq: "types"}}) { items {
  fqn name
  elements { items { fqn name _type } totalCount }
} } } }
```

**Expected**:
- Returns types package
- Shows all type definitions (Boolean, String, Integer, etc.)

---

### Test 444: DataMember with DataType

**Purpose**: Verify nested reference query

**Action**:
```graphql
{ esm { datamembers(where: {name: {eq: "name"}}, limit: 3) { items {
  fqn name
  dataType { fqn name _type }
} totalCount } } }
```

**Expected**:
- Returns data members named "name"
- Each shows its data type (typically String)

---

### Test 445: Entity with Generalizations

**Purpose**: Verify inheritance hierarchy query

**Action**:
```graphql
{ esm { entitytypes(limit: 5) { items {
  fqn name
  generalizations { items { fqn } totalCount }
} } } }
```

**Expected**:
- Returns entities with their generalizations (superclasses)
- Shows inheritance relationships

---

### Test 446: Entity with Operations

**Purpose**: Verify nested query for entity operations

**Action**:
```graphql
{ esm { entitytypes(limit: 3) { items {
  fqn name
  operations { items { fqn name } totalCount }
} } } }
```

**Expected**:
- Returns entities with their operations
- Shows operation names

---

### Test 447: Entity with Constraints

**Purpose**: Verify nested query for entity constraints

**Action**:
```graphql
{ esm { entitytypes(limit: 3) { items {
  fqn name
  constraints { items { fqn name } totalCount }
} } } }
```

**Expected**:
- Returns entities with their invariant constraints
- Shows constraint details

---

### Test 448: Entity with All Nested Collections

**Purpose**: Verify comprehensive nested query

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "User"}}) { items {
  fqn name abstract
  attributes { totalCount }
  relations { totalCount }
  operations { totalCount }
  generalizations { totalCount }
  constraints { totalCount }
  sequences { totalCount }
} } } }
```

**Expected**:
- Returns User entity with counts of all nested collections
- Provides overview of entity structure

---

### Test 449: Three-Level Nesting

**Purpose**: Verify deep nesting capability

**Action**:
```graphql
{ esm { packages(where: {name: {eq: "entities"}}) { items {
  fqn name
  elements { items {
    fqn name _type
  } totalCount }
} } } }
```

**Expected**:
- Package -> elements -> element details
- Three levels of nesting works

---

### Test 450: Nested Query with Filter on Parent

**Purpose**: Verify parent filter applies correctly

**Action**:
```graphql
{ esm { entitytypes(where: {name: {contains: "User"}}) { items {
  fqn name
  attributes { items { fqn name } }
} totalCount } } }
```

**Expected**:
- Filter applies to parent (entities containing "User")
- All matching entities return with their full attribute lists

---

### Test 451: EnumerationType with Literals

**Purpose**: Verify nested query for enum values

**Action**:
```graphql
{ esm { enumerationtypes(limit: 3) { items {
  fqn name
  literals { items { fqn name ordinal } totalCount }
} totalCount } } }
```

**Expected**:
- Returns enum types with their literals
- Shows literal names and ordinal values

---

### Test 452: TransferObjectType with Attributes

**Purpose**: Verify TO type nested query

**Action**:
```graphql
{ esm { transferobjecttypes(limit: 3) { items {
  fqn name
  attributes { items { fqn name } totalCount }
} totalCount } } }
```

**Expected**:
- Returns transfer object types with attributes
- Shows TO structure

---

### Test 453: Model Element Annotations

**Purpose**: Verify annotation queries

**Action**:
```graphql
{ esm { entitytypes(limit: 3) { items {
  fqn name
  appliedAnnotations { items { fqn } totalCount }
} } } }
```

**Expected**:
- Returns entities with applied annotations
- Shows annotation usage

---

### Test 454: Nested Query Returning Empty

**Purpose**: Verify empty nested results

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "AssessmentSheet"}}) { items {
  fqn name
  relations { items { fqn } totalCount }
} } } }
```

**Expected**:
- Returns entity with empty relations
- totalCount: 0, items: []

---

### Test 455: Multiple Entities with Nested Data

**Purpose**: Verify batch nested queries

**Action**:
```graphql
{ esm { entitytypes(where: {name: {startsWith: "User"}}) { items {
  fqn name
  attributes { items { fqn name } }
  relations { items { fqn name } }
} totalCount } } }
```

**Expected**:
- Returns all User* entities (User, UserAddress, UserEmail, UserPhone)
- Each has complete nested structure

---

### Test 456: Relation Details

**Purpose**: Verify detailed relation information

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: "Address"}}) { items {
  relations { items {
    fqn name lower upper
    relationKind memberType rangeType
    createable updateable deleteable
  } }
} } } }
```

**Expected**:
- Returns relation cardinality (lower, upper)
- Shows relation kind, member type, range type
- Shows CRUD flags

---

### Test 457: Attribute Details

**Purpose**: Verify detailed attribute information

**Action**:
```graphql
{ esm { datamembers(limit: 5) { items {
  fqn name
  lower upper
  createable updateable
  dataType { fqn name _type }
} } } }
```

**Expected**:
- Returns attribute cardinality
- Shows CRUD flags
- Includes data type reference

---

### Test 458: Cross-Model Nested Query

**Purpose**: Verify nested queries across model boundaries

**Action**:
```graphql
{
  esm { entitytypes(limit: 2) { items { fqn name attributes { totalCount } } } }
  psm { entitytypes(limit: 2) { items { fqn name } } }
}
```

**Expected**:
- ESM entities with nested attributes
- PSM entities in same query
- Both return correctly

---

### Test 459: Packages Hierarchy

**Purpose**: Verify package namespace query

**Action**:
```graphql
{ esm { packages { items {
  fqn name
  elements { totalCount }
} totalCount } } }
```

**Expected**:
- Returns all packages
- Each shows element count
- Provides namespace overview

---

## Advanced Query Tests (460-479)

### Test 460: Large Result Set

**Purpose**: Verify performance on large queries

**Action**:
```graphql
{ esm { datamembers { items { fqn name } totalCount } } }
```

**Expected**:
- Returns 1000+ data members
- Completes in reasonable time (< 10 seconds)
- No timeout or memory issues

---

### Test 461: Complex Multi-Model Query

**Purpose**: Verify complex cross-model query

**Action**:
```graphql
{
  esm {
    entitytypes { totalCount }
    packages { totalCount }
    enumerationtypes { totalCount }
    transferobjecttypes { totalCount }
  }
  psm {
    entitytypes { totalCount }
  }
}
```

**Expected**:
- All counts returned correctly
- ESM: entities=72, packages=18, enums=17, TOs=209
- PSM: entities=72

---

### Test 462: Query All Element Types

**Purpose**: Verify all ESM element types queryable

**Action**:
```graphql
{ esm {
  entitytypes { totalCount }
  transferobjecttypes { totalCount }
  enumerationtypes { totalCount }
  packages { totalCount }
  datamembers { totalCount }
  onewaymembers { totalCount }
  twowaymembers { totalCount }
} }
```

**Expected**:
- All element types return counts
- No query errors

---

### Test 463: RDBMS Model Query

**Purpose**: Verify RDBMS model queries

**Precondition**: Use --db flag to load RDBMS

**Action**:
```graphql
{ rdbms { rdbmstables { items { fqn name } totalCount } } }
```

**Expected**:
- Returns RDBMS tables
- Shows table names and FQNs

---

### Test 464: Filter Combinations

**Purpose**: Verify multiple filter combinations

**Action**:
```graphql
{ esm {
  a: entitytypes(where: {name: {startsWith: "A"}}) { totalCount }
  b: entitytypes(where: {name: {startsWith: "B"}}) { totalCount }
  c: entitytypes(where: {name: {startsWith: "C"}}) { totalCount }
} }
```

**Expected**:
- Multiple aliased queries work
- Each filter independent
- All return correct counts

---

### Test 465: Type Introspection

**Purpose**: Verify GraphQL type introspection

**Action**:
```graphql
{ __type(name: "ESM_EntityType") {
  name kind
  fields { name type { name kind } }
} }
```

**Expected**:
- Returns ESM_EntityType structure
- Lists all available fields
- Shows field types

---

### Test 466: Input Type Introspection

**Purpose**: Verify filter input type structure

**Action**:
```graphql
{ __type(name: "StringFilter") {
  inputFields { name type { name } }
} }
```

**Expected**:
- Returns StringFilter options
- Includes: eq, contains, startsWith, endsWith, regex
- Includes: icontains, istartsWith, iendsWith, iregex

---

### Test 467: Connection Type Introspection

**Purpose**: Verify connection type structure

**Action**:
```graphql
{ __type(name: "ESM_EntityTypeConnection") {
  fields { name type { name kind } }
} }
```

**Expected**:
- Shows items and totalCount fields
- items is list type
- totalCount is scalar Int

---

### Test 468: Query with Variables

**Purpose**: Verify GraphQL variables support

**Action**:
```bash
graphql 'query($name: String!) { esm { entitytypes(where: {name: {eq: $name}}) { items { fqn } } } }' --vars '{"name": "Address"}'
```

**Expected**:
- Variable substitution works
- Returns Address entity

---

### Test 469: Query with Variables from File

**Purpose**: Verify reading variables from file

**Precondition**: Create vars.json with `{"name": "User"}`

**Action**:
```bash
graphql --file query.graphql --variables-file vars.json
```

**Expected**:
- Variables loaded from file
- Query executes with variable values

---

### Test 470: Multiple Regex Filters

**Purpose**: Verify multiple regex patterns

**Action**:
```graphql
{ esm {
  users: entitytypes(where: {name: {regex: "^User.*"}}) { totalCount }
  addresses: entitytypes(where: {name: {regex: ".*Address$"}}) { totalCount }
  company: entitytypes(where: {name: {regex: "^Company.*"}}) { totalCount }
} }
```

**Expected**:
- All regex filters work independently
- Returns correct counts for each pattern

---

### Test 471: Filter on Integer Fields

**Purpose**: Verify numeric field filtering

**Action**:
```graphql
{ esm { datamembers(where: {upper: {eq: 1}}, limit: 5) { items { fqn name lower upper } } } }
```

**Expected**:
- Returns data members with upper bound = 1
- Numeric comparison works

---

### Test 472: Query PSM Entities

**Purpose**: Verify PSM model queries

**Action**:
```graphql
{ psm { entitytypes(limit: 5) { items { fqn name } totalCount } } }
```

**Expected**:
- Returns PSM entity types
- Count matches ESM (72)

---

### Test 473: Query UI Model

**Purpose**: Verify UI model queries

**Action**:
```graphql
{ ui { pages { totalCount } } }
```

**Expected**:
- Returns UI page count
- UI model loads lazily

---

### Test 474: All Models Summary

**Purpose**: Verify all-models overview query

**Action**:
```graphql
{ _models { name loaded } }
```

**Expected**:
- Lists all 5 models: esm, psm, asm, rdbms, ui
- Shows load status for each

---

### Test 475: Query Performance Baseline

**Purpose**: Establish performance baseline

**Action**:
```bash
time graphql '{ esm { entitytypes { items { fqn name } totalCount } } }'
```

**Expected**:
- Completes in < 2 seconds
- Returns all 72 entities

---

### Test 476: Stress Test - Repeated Queries

**Purpose**: Verify stability under repeated queries

**Action**:
```bash
for i in {1..10}; do
  graphql '{ esm { entitytypes { totalCount } } }'
done
```

**Expected**:
- All 10 queries succeed
- Consistent results
- No memory leaks or degradation

---

### Test 477: Empty Filter Value

**Purpose**: Verify handling of empty filter values

**Action**:
```graphql
{ esm { entitytypes(where: {name: {eq: ""}}) { items { fqn } totalCount } } }
```

**Expected**:
- Returns empty result or entities with empty name
- No error

---

### Test 478: Special Characters in Filter

**Purpose**: Verify filter escaping

**Action**:
```graphql
{ esm { entitytypes(where: {name: {contains: "::"}}) { items { fqn } totalCount } } }
```

**Expected**:
- Handles special characters correctly
- Returns expected results or empty

---

### Test 479: Unicode in Filter

**Purpose**: Verify unicode character handling

**Action**:
```graphql
{ esm { entitytypes(where: {documentation: {contains: "é"}}) { items { fqn } } } }
```

**Expected**:
- Unicode characters handled correctly
- No encoding errors

---

## Transformation Tracing Queries (480-489)

### Test 480: Forward Trace ESM to PSM

**Purpose**: Verify forward transformation tracing

**Action**:
```graphql
{ trace { forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "psm") {
  sourceFqn
  derivedElements { fqn type }
} } }
```

**Expected**:
- Returns derived PSM elements
- Shows transformation results

---

### Test 481: Backward Trace PSM to ESM

**Purpose**: Verify backward transformation tracing

**Action**:
```graphql
{ trace { backward(fqn: "rackinspect::entities::Country", sourceModel: "psm", targetModel: "esm") {
  targetFqn
  hops { modelType fqn rule }
} } }
```

**Expected**:
- Returns transformation chain
- Shows ESM source element

---

### Test 482: Trace Non-Existent Element

**Purpose**: Verify graceful handling of invalid FQN

**Action**:
```graphql
{ trace { forward(fqn: "nonexistent::Element", sourceModel: "esm", targetModel: "psm") {
  sourceFqn
} } }
```

**Expected**:
- Returns null
- No error

---

### Test 483: Trace to RDBMS

**Purpose**: Verify tracing to RDBMS model

**Precondition**: Load RDBMS model with --db flag

**Action**:
```graphql
{ trace { forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "rdbms") {
  sourceFqn
  derivedElements { fqn type }
} } }
```

**Expected**:
- Returns RDBMS table/field elements
- Shows database mapping

---

### Test 484: Trace Schema Introspection

**Purpose**: Verify trace query types

**Action**:
```graphql
{ __type(name: "TraceQuery") {
  fields { name args { name type { name } } }
} }
```

**Expected**:
- Shows forward and backward trace fields
- Lists arguments: fqn, sourceModel, targetModel

---

### Test 485: Multiple Traces in One Query

**Purpose**: Verify batch tracing

**Action**:
```graphql
{
  country: trace { forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn } } }
  address: trace { forward(fqn: "rackinspect::entities::Address", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn } } }
}
```

**Expected**:
- Both traces execute
- Results returned independently

---

## Error Cases (490-499)

### Test 490: Invalid Model Name

**Purpose**: Verify error for invalid model

**Action**:
```graphql
{ invalid { entitytypes { totalCount } } }
```

**Expected**:
- Returns validation error
- Field 'invalid' is undefined

---

### Test 491: Invalid Field on Type

**Purpose**: Verify error for undefined field

**Action**:
```graphql
{ esm { entitytypes { items { invalidField } } } }
```

**Expected**:
- Returns validation error
- Lists undefined field

---

### Test 492: Invalid Filter Operator

**Purpose**: Verify error for invalid filter

**Action**:
```graphql
{ esm { entitytypes(where: {name: {invalidOp: "test"}}) { totalCount } } }
```

**Expected**:
- Returns validation error
- Unknown input field

---

### Test 493: Type Mismatch in Filter

**Purpose**: Verify error for wrong filter type

**Action**:
```graphql
{ esm { entitytypes(where: {name: 123}) { totalCount } } }
```

**Expected**:
- Returns type mismatch error
- Expected object type for filter

---

### Test 494: Negative Pagination

**Purpose**: Verify error for negative offset/limit

**Action**:
```graphql
{ esm { entitytypes(limit: -5) { totalCount } } }
```

**Expected**:
- Returns error or ignores invalid value
- No crash

---

### Test 495: Excessive Pagination

**Purpose**: Verify handling of large pagination values

**Action**:
```graphql
{ esm { entitytypes(offset: 1000000) { items { fqn } totalCount } } }
```

**Expected**:
- Returns empty items (offset exceeds count)
- totalCount still correct

---

### Test 496: Malformed GraphQL

**Purpose**: Verify syntax error handling

**Action**:
```graphql
{ esm { entitytypes {
```

**Expected**:
- Returns parse error
- Clear error message

---

### Test 497: Missing Required Argument

**Purpose**: Verify error for missing required arg

**Action**:
```graphql
{ trace { forward(fqn: "test") { sourceFqn } } }
```

**Expected**:
- Returns error about missing arguments
- sourceModel, targetModel required

---

### Test 498: Empty Query

**Purpose**: Verify empty query handling

**Action**:
```graphql
{ }
```

**Expected**:
- Returns error or empty result
- No crash

---

### Test 499: Query Timeout Behavior

**Purpose**: Verify timeout handling

**Action**: Query that would take very long (hypothetical)

**Expected**:
- Server responds within timeout
- Clear error if timeout exceeded
