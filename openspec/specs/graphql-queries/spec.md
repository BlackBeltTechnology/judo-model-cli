# graphql-queries Specification

## Purpose
TBD - created by archiving change add-pattern-filtering. Update Purpose after archive.
## Requirements
### Requirement: GraphQL endsWith Filtering
The GraphQL `where` clause SHALL support suffix matching for string fields.

#### Scenario: Filter by suffix
- **WHEN** user executes `{ esm { entitytypes(where: {name: {endsWith: "Type"}}) { items { fqn } } } }`
- **THEN** the response includes all EntityTypes with names ending in "Type"

#### Scenario: Filter FQN by namespace suffix
- **WHEN** user executes `{ esm { datamembers(where: {fqn: {endsWith: "::name"}}) { items { fqn } } } }`
- **THEN** the response includes all DataMembers named "name"

### Requirement: GraphQL Regex Pattern Filtering
The GraphQL `where` clause SHALL support regular expression pattern matching for string fields.

#### Scenario: Regex pattern match
- **WHEN** user executes `{ esm { entitytypes(where: {name: {regex: "^(User|Admin).*"}}) { items { fqn } } } }`
- **THEN** the response includes all EntityTypes matching the regex pattern

#### Scenario: Regex with character classes
- **WHEN** user executes `{ esm { entitytypes(where: {name: {regex: ".*[0-9]+.*"}}) { items { fqn } } } }`
- **THEN** the response includes EntityTypes with numbers in their name

#### Scenario: Invalid regex handling
- **WHEN** user provides an invalid regex pattern like `{regex: "[invalid"}`
- **THEN** the API returns a clear error message indicating the regex syntax error

### Requirement: Case-Insensitive Pattern Matching
The GraphQL `where` clause SHALL provide case-insensitive variants of string operators.

#### Scenario: Case-insensitive contains (icontains)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {icontains: "address"}}) { items { fqn } } } }`
- **THEN** the response includes elements matching "Address", "ADDRESS", "address", etc.

#### Scenario: Case-insensitive startsWith (istartsWith)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {istartsWith: "user"}}) { items { fqn } } } }`
- **THEN** the response includes elements starting with "User", "USER", "user", etc.

#### Scenario: Case-insensitive endsWith (iendsWith)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {iendsWith: "type"}}) { items { fqn } } } }`
- **THEN** the response includes elements ending with "Type", "TYPE", "type", etc.

#### Scenario: Case-insensitive regex (iregex)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {iregex: "address"}}) { items { fqn } } } }`
- **THEN** the response includes elements matching regardless of case

### Requirement: Combine Pattern with Other Filters
Pattern operators SHALL be combinable with other filter operators.

#### Scenario: Regex with boolean filter
- **WHEN** user executes `{ esm { datamembers(where: {name: {regex: ".*[Ii]d$"}, required: {eq: true}}) { items { fqn } } } }`
- **THEN** the response includes only required DataMembers with names ending in "id" or "Id"

### Requirement: Containment Reference Navigation
The GraphQL API SHALL expose EMF containment EReferences as navigable fields, enabling users to query child elements within parent elements.

#### Scenario: Query entity attributes (multi-valued containment)
- **WHEN** user executes `{ esm { entitytypes { items { fqn attributes { items { name required } } } } } }`
- **THEN** the response includes each EntityType with its contained DataFeature children

#### Scenario: Query entity relations (multi-valued containment)
- **WHEN** user executes `{ esm { entitytypes { items { fqn relations { items { name lower upper } } } } } }`
- **THEN** the response includes each EntityType with its contained RelationFeature children

#### Scenario: Query single-valued containment
- **WHEN** user executes `{ esm { transferobjecttypes { items { fqn mapping { filter } } } } }`
- **THEN** the response includes each TransferObjectType with its single contained Mapping

### Requirement: Non-Containment Reference Navigation
The GraphQL API SHALL expose non-containment EReferences as navigable fields, enabling users to traverse associations between elements.

#### Scenario: Query attribute data type (single-valued reference)
- **WHEN** user executes `{ esm { datamembers { items { name dataType { name } } } } }`
- **THEN** the response includes each DataMember with its referenced Primitive type

#### Scenario: Query relation target (single-valued reference)
- **WHEN** user executes `{ esm { onewayrelationmembers { items { name target { fqn } } } } }`
- **THEN** the response includes each relation with its target Class

#### Scenario: Query generalization superclass
- **WHEN** user executes `{ esm { entitytypes { items { fqn generalizations { items { target { fqn } } } } } } }`
- **THEN** the response shows inheritance hierarchy via generalization targets

### Requirement: Reference Chaining
The GraphQL API SHALL support chaining through multiple references in a single query.

#### Scenario: Chain through attribute to type details
- **WHEN** user executes `{ esm { entitytypes { items { attributes { items { name dataType { name maxLength } } } } } } }`
- **THEN** the response includes attribute names with their type's name and maxLength (if StringType)

#### Scenario: Multi-level reference chain
- **WHEN** user executes a query traversing 3+ reference levels
- **THEN** all reference levels are resolved and included in response

### Requirement: Multi-Valued Reference Connection Type
Multi-valued EReferences (upperBound=-1) SHALL use the connection pattern with items and totalCount.

#### Scenario: Connection type for containments
- **WHEN** user queries `entitytypes { attributes { items { name } totalCount } }`
- **THEN** the response includes both the items array and totalCount integer

#### Scenario: Connection type for non-containment references
- **WHEN** user queries a multi-valued non-containment reference
- **THEN** the field returns a connection type with items and totalCount

### Requirement: EMF Type Hierarchy Support
The GraphQL API SHALL support EMF type hierarchies using GraphQL interfaces for abstract EClasses.

#### Scenario: Query abstract type with concrete fields
- **WHEN** user executes `{ esm { datamembers { items { dataType { name ... on ESM_StringType { maxLength } } } } } }`
- **THEN** the response includes common fields for all types and type-specific fields via fragments

#### Scenario: Interface fields available on all implementations
- **WHEN** user queries an interface field (e.g., `name` on `Primitive`)
- **THEN** the field is available regardless of concrete type

### Requirement: No Arbitrary Depth Limit
The GraphQL API SHALL NOT impose artificial depth limits on query nesting.

#### Scenario: Deep query traversal
- **WHEN** user executes a query with arbitrary nesting depth (e.g., 15+ levels)
- **THEN** the query executes successfully, traversing as deep as specified

#### Scenario: Circular reference handling
- **WHEN** user queries through a circular reference (e.g., entity → relation → target entity)
- **THEN** the query resolves without infinite loops, returning only explicitly requested fields

### Requirement: Nested Reference Filtering
The GraphQL API SHALL support filtering by any field of referenced objects using nested filter types.

#### Scenario: Filter by referenced object's fqn
- **WHEN** user executes `{ esm { datamembers(where: { dataType: { fqn: { eq: "demo::types::String" } } }) { items { name } } } }`
- **THEN** the response includes only DataMembers whose dataType has matching fqn

#### Scenario: Filter by referenced object's name
- **WHEN** user executes `{ esm { datamembers(where: { dataType: { name: { eq: "String" } } }) { items { name } } } }`
- **THEN** the response includes only DataMembers whose dataType has matching name

#### Scenario: Filter by referenced object's type-specific field
- **WHEN** user executes `{ esm { datamembers(where: { dataType: { maxLength: { gt: 100 } } }) { items { name } } } }`
- **THEN** the response includes only DataMembers whose dataType has maxLength > 100

#### Scenario: Combined nested filters
- **WHEN** user executes `{ esm { datamembers(where: { dataType: { name: { startsWith: "S" }, maxLength: { gte: 255 } } }) { items { name } } } }`
- **THEN** the response includes only DataMembers matching ALL filter conditions

#### Scenario: Filter on relation target
- **WHEN** user executes `{ esm { onewayrelationmembers(where: { target: { fqn: { contains: "Customer" } } }) { items { name } } } }`
- **THEN** the response includes only relations whose target entity matches the filter

### Requirement: Consistent Trace Query API
The trace API SHALL use consistent naming and signatures for forward and backward tracing.

#### Scenario: Rename chain to backward
- **WHEN** user executes `{ trace { backward(fqn: "T_CUSTOMER", sourceModel: "rdbms", targetModel: "esm") { ... } } }`
- **THEN** the query traces backward through the transformation chain

#### Scenario: Unified forward query
- **WHEN** user executes `{ trace { forward(fqn: "demo::entities::Customer", sourceModel: "esm", targetModel: "rdbms") { ... } } }`
- **THEN** the query returns all derived elements in target model

#### Scenario: Remove fromEsm query
- **WHEN** user attempts to use `fromEsm` query
- **THEN** the query is not available (use `forward` with `sourceModel: "esm"` instead)

### Requirement: TraceHop Element Resolution
The `TraceHop` type SHALL include an `element` field that returns the resolved EObject.

#### Scenario: Query hop element attributes
- **WHEN** user executes `{ trace { backward(...) { hops { modelType fqn element { fqn name type } } } } }`
- **THEN** each hop includes its resolved EObject with queryable `fqn`, `name`, and `type` fields

#### Scenario: Query type-specific hop attributes via fragment
- **WHEN** user executes `{ trace { backward(...) { hops { element { ... on ESM_EntityType { abstract attributes { items { name } } } } } } } }`
- **THEN** ESM hops return EntityType-specific fields including nested attributes

#### Scenario: Hop element resolution failure
- **WHEN** an element cannot be resolved (e.g., model not loaded)
- **THEN** the `element` field returns null and the hop still includes fqn/xmiId metadata

### Requirement: DerivedElement Element Resolution
The `DerivedElement` type SHALL include an `element` field that returns the resolved EObject.

#### Scenario: Query derived RDBMS table structure
- **WHEN** user executes `{ trace { forward(...) { derivedElements { fqn type element { ... on RDBMS_RdbmsTable { sqlName fields { items { sqlName } } } } } } } }`
- **THEN** derived RdbmsTable elements include their `sqlName` and nested `fields` collection

#### Scenario: Query derived element containments
- **WHEN** user queries a derived element's containment reference (e.g., `table.fields`)
- **THEN** the response includes the contained elements with their structural features

#### Scenario: Query derived element references
- **WHEN** user queries a derived element's non-containment reference (e.g., `foreignKey.referenceTable`)
- **THEN** the response includes the referenced element navigable for further queries

### Requirement: Polymorphic Element Type Resolution
The `element` field SHALL support polymorphic type resolution based on the actual EClass.

#### Scenario: Mixed element types in derivedElements
- **WHEN** forward trace returns elements of different EClasses (e.g., RdbmsTable, RdbmsValueField, RdbmsForeignKey)
- **THEN** each element can be queried with its type-specific fields using GraphQL fragments

#### Scenario: Type introspection on element
- **WHEN** user queries `{ trace { forward(...) { derivedElements { element { __typename } } } } }`
- **THEN** the response includes the GraphQL type name (e.g., "RDBMS_RdbmsTable")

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

### Requirement: Element count

`<model> { count }` SHALL give the number of all elements in the model, independent of earlier queries.
`count(type: "X")` SHALL give the same number as `totalCount` of the list of type X, subtypes included.
An unknown type name SHALL give an error.

#### Scenario: Count on a fresh server

- **WHEN** `{ esm { count(type: "EntityType") } }` is the first query of a server
- **THEN** the result equals `{ esm { entitytypes { totalCount } } }`

#### Scenario: Unknown type

- **WHEN** user executes `{ esm { count(type: "EntityTyp") } }`
- **THEN** the response has an error that names the unknown type
