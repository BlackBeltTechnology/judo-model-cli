## ADDED Requirements

### Requirement: CreateInput excludes derived-name attributes

`EsmMutations.buildTypeSpecificInput` SHALL omit any EAttribute that is
shadowed by a no-arg EOperation override (the genmodel-derived getter
pattern) from the generated `<Type>CreateInput` slot. As a consequence,
the `<Type>CreateInput` slots for `DataColumn`, `RelationColumn`,
`DataFilter`, `DataField`, `ReferenceField`, `OperationForm`, and
`TableOperation` SHALL NOT include a `name` input field.

#### Scenario: DataColumnCreateInput has no name field

- **WHEN** the GraphQL schema is built and introspected via
  `__type(name: "DataColumnCreateInput")`
- **THEN** the returned input type's fields do NOT include `name`
- **AND** the input type still includes `container`, `containment`,
  `dataFeature`, `label`, `iconName`, `visible`, `sort`, `sortPrecedence`,
  `width`, and `formatValue`

#### Scenario: EntityTypeCreateInput is unaffected

- **WHEN** the GraphQL schema is built and introspected via
  `__type(name: "EntityTypeCreateInput")`
- **THEN** the returned input type still includes `name` (EntityType has
  no `getName` EOperation override)

### Requirement: Create mutation succeeds for derived-name elements

A `create` mutation targeting a derived-name element type SHALL succeed
without requiring a `name` input field, computing the resulting element's
name from its bound feature reference. The response `fqn` SHALL follow
the judo-ng `<parentFqn>::<effectiveName>` recursive convention so that
the element is addressable by the same form used elsewhere in the
project (UI metamodel `getFQName()`, ETL `fqName()`).

#### Scenario: Create DataColumn by binding to a DataMember

- **GIVEN** the ESM model contains `Tabular` whose recursive FQN is
  `demo::services::OrderInfo::OrderTable` and a `DataMember`
  `demo::entities::Order#code`
- **WHEN** the client executes
  `mutation { create(input: { dataColumn: { container: "demo::services::OrderInfo::OrderTable", dataFeature: "demo::entities::Order#code", label: "Code" } }) { success fqn type element { name } } }`
- **THEN** the response has `success: true`,
  `fqn: "demo::services::OrderInfo::OrderTable::code"`,
  `type: "DataColumn"`, and `element.name: "code"`

#### Scenario: Create DataFilter without explicit name

- **GIVEN** the ESM model contains the same Tabular and DataMember
- **WHEN** the client executes
  `mutation { create(input: { dataFilter: { container: "demo::services::OrderInfo::OrderTable", dataFeature: "demo::entities::Order#code" } }) { fqn element { name } } }`
- **THEN** the response has
  `fqn: "demo::services::OrderInfo::OrderTable::codeFilter"` and
  `element.name: "codeFilter"`

### Requirement: Update mutation silently skips derived-name attributes

`EsmMutations.setAttributes` SHALL silently skip writes to EAttributes
that are shadowed by a no-arg EOperation override, treating them as no-op
rather than returning an error. The mutation SHALL still report
`success: true` and apply any other attribute changes in the same input.

#### Scenario: Update with name on a DataColumn ignores it

- **GIVEN** an existing `DataColumn` at fqn
  `demo::services::OrderInfo::OrderTable::code` with `label = "Code"`
- **WHEN** the client executes
  `mutation { update(fqn: "demo::services::OrderInfo::OrderTable::code", input: { name: "ignored", label: "Order Code" }) { success element { name label } } }`
- **THEN** the response has `success: true`, `element.name: "code"` (not
  `"ignored"`), and `element.label: "Order Code"`

### Requirement: Rebinding via update returns new derived FQN

The mutation result `fqn` SHALL reflect the new derived FQN when the input
to `update(fqn, input)` includes the binding reference of a derived-name
element (`dataFeature`, `relationFeature`, or `operation`) and the new
value resolves to a different bound member/operation; no separate
"rebind" verb SHALL be required.

#### Scenario: Rebinding a DataColumn updates the response FQN

- **GIVEN** a `DataColumn` at fqn
  `demo::services::OrderInfo::OrderTable::code`
- **WHEN** the client executes
  `mutation { update(fqn: "demo::services::OrderInfo::OrderTable::code", input: { dataFeature: "demo::entities::Order#externalCode" }) { fqn element { name } } }`
- **THEN** the response has
  `fqn: "demo::services::OrderInfo::OrderTable::externalCode"` and
  `element.name: "externalCode"`

### Requirement: Delete mutation works on derived-name elements

The generic `delete(fqn, force)` mutation SHALL accept the recursive
`parent::name` FQN format and remove the element from its containing
parent.

#### Scenario: Delete a DataColumn by derived FQN

- **GIVEN** a `DataColumn` at fqn
  `demo::services::OrderInfo::OrderTable::code`
- **WHEN** the client executes
  `mutation { delete(fqn: "demo::services::OrderInfo::OrderTable::code") { success deletedFqn } }`
- **THEN** the response has `success: true` and
  `deletedFqn: "demo::services::OrderInfo::OrderTable::code"`
- **AND** subsequent queries for that fqn return no item
