## ADDED Requirements

### Requirement: Nested Collection Pagination
Multi-valued EReference fields SHALL support `limit` and `offset` arguments for server-side pagination of nested collections.

#### Scenario: Limit nested attributes
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes(limit: 5) { items { name } totalCount } } } } }`
- **THEN** the response includes at most 5 attributes per entity while `totalCount` reflects the total number of attributes

#### Scenario: Offset nested attributes
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes(offset: 10) { items { name } totalCount } } } } }`
- **THEN** the response skips the first 10 attributes per entity and returns the remainder

#### Scenario: Combined limit and offset on nested collection
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes(limit: 5, offset: 10) { items { name } totalCount } } } } }`
- **THEN** the response skips the first 10 attributes and returns at most 5 attributes per entity

#### Scenario: Pagination on nested relations
- **WHEN** user executes `{ esm { entitytypes { items { fqn relations(limit: 3) { items { name } totalCount } } } } }`
- **THEN** the response includes at most 3 relations per entity

#### Scenario: Pagination on deeply nested collections
- **WHEN** user executes `{ psm { entitytypes { items { operations(limit: 5) { items { name parameters(limit: 2) { items { name } totalCount } } } } } } }`
- **THEN** pagination applies correctly at each nesting level independently

#### Scenario: Default behavior without pagination arguments
- **WHEN** user executes a nested collection query without `limit` or `offset` arguments
- **THEN** all items are returned (existing behavior preserved)

### Requirement: Nested Collection Filtering
Multi-valued EReference fields SHALL support `where` arguments for server-side filtering of nested collections using the same filter operators available for top-level queries.

#### Scenario: Filter nested attributes by name
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes(where: {name: {contains: "id"}}) { items { name } totalCount } } } } }`
- **THEN** the response includes only attributes whose name contains "id"

#### Scenario: Filter nested attributes by required field
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes(where: {required: {eq: true}}) { items { name required } totalCount } } } } }`
- **THEN** the response includes only required attributes

#### Scenario: Filter nested relations by name pattern
- **WHEN** user executes `{ esm { entitytypes { items { fqn relations(where: {name: {startsWith: "customer"}}) { items { name } totalCount } } } } }`
- **THEN** the response includes only relations whose name starts with "customer"

#### Scenario: Filter with regex on nested collection
- **WHEN** user executes `{ psm { entitytypes { items { fqn operations(where: {name: {regex: "^get.*"}}) { items { name } totalCount } } } } }`
- **THEN** the response includes only operations matching the regex pattern

#### Scenario: Case-insensitive filter on nested collection
- **WHEN** user executes `{ esm { entitytypes { items { attributes(where: {name: {icontains: "EMAIL"}}) { items { name } } } } } }`
- **THEN** the response includes attributes matching "email", "Email", "EMAIL", etc.

#### Scenario: Multiple filter conditions on nested collection
- **WHEN** user executes `{ esm { entitytypes { items { attributes(where: {name: {contains: "name"}, required: {eq: true}}) { items { name required } } } } } }`
- **THEN** the response includes only attributes matching ALL filter conditions (AND logic)

#### Scenario: Filter on deeply nested collection
- **WHEN** user executes `{ psm { entitytypes { items { operations { items { parameters(where: {name: {eq: "input"}}) { items { name } } } } } } } }`
- **THEN** filtering applies correctly at the nested level

### Requirement: Combined Nested Pagination and Filtering
Multi-valued EReference fields SHALL support combining `where`, `limit`, and `offset` arguments in a single query.

#### Scenario: Filter then paginate nested collection
- **WHEN** user executes `{ esm { entitytypes { items { attributes(where: {required: {eq: true}}, limit: 5, offset: 0) { items { name } totalCount } } } } }`
- **THEN** filtering is applied first, then pagination, and `totalCount` reflects the filtered count

#### Scenario: Paginate filtered nested relations
- **WHEN** user executes `{ psm { entitytypes { items { operations(where: {name: {startsWith: "get"}}, limit: 10) { items { name } totalCount } } } } }`
- **THEN** the response includes at most 10 operations that start with "get", with accurate `totalCount`

#### Scenario: Filter and paginate at multiple nesting levels
- **WHEN** user executes `{ psm { entitytypes(where: {name: {contains: "User"}}, limit: 5) { items { fqn attributes(where: {required: {eq: true}}, limit: 3) { items { name } totalCount } } } } }`
- **THEN** filtering and pagination apply correctly at both the parent and nested levels independently