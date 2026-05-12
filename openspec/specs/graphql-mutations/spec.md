# graphql-mutations Specification

## Purpose
TBD - created by archiving change add-mutation-element-return. Update Purpose after archive.
## Requirements
### Requirement: Mutation Element Return
The GraphQL mutation response SHALL include an optional `element` field that returns the created or updated object's properties.

#### Scenario: Create mutation returns element with name
- **GIVEN** the CLI is connected to a model server
- **WHEN** user executes a create mutation requesting `element { name _type }`
- **THEN** the response includes the created element's `name` and `_type` values

#### Scenario: Create mutation returns element with relationKind
- **GIVEN** the CLI is connected to a model server
- **WHEN** user creates a `OneWayRelationMember` with `relationKind: "ASSOCIATION"` and requests `element { attributes }`
- **THEN** the response includes `attributes` containing `"relationKind": "ASSOCIATION"`

#### Scenario: Update mutation returns modified element
- **GIVEN** an existing element in the model
- **WHEN** user updates the element and requests `element { name attributes }`
- **THEN** the response includes the element with its updated values

#### Scenario: Failed mutation returns null element
- **GIVEN** the CLI is connected to a model server
- **WHEN** a mutation fails (e.g., container not found)
- **THEN** the response has `success: false` and `element` is null

### Requirement: EsmElement Type Structure
The `EsmElement` type returned by mutations SHALL include core identification fields and an attributes map.

#### Scenario: Element type has fqn field
- **WHEN** user requests `element { fqn }` from a mutation
- **THEN** the response includes the element's fully qualified name

#### Scenario: Element type has _type field
- **WHEN** user requests `element { _type }` from a mutation
- **THEN** the response includes the element's EClass name (e.g., "EntityType", "DataMember")

#### Scenario: Element type has name field
- **WHEN** user requests `element { name }` from a mutation on an element with a name attribute
- **THEN** the response includes the element's name value

#### Scenario: Element type has attributes field
- **WHEN** user requests `element { attributes }` from a mutation
- **THEN** the response includes a JSON object containing all non-derived, non-transient attributes of the element

### Requirement: Backward Compatibility
The `element` field SHALL be optional, ensuring backward compatibility with existing clients.

#### Scenario: Mutation without element field works
- **WHEN** user executes a mutation without requesting the `element` field
- **THEN** the response includes only the existing fields (`success`, `fqn`, `type`, `message`)
- **AND** no errors occur

#### Scenario: Existing clients unaffected
- **GIVEN** an existing client that only requests `{ success fqn message }`
- **WHEN** the client executes a create mutation
- **THEN** the response matches the previous format exactly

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

### Requirement: Reference inputs fail loudly when they cannot be applied

The `create` and `update` mutations SHALL reject input that includes a
reference field (an `EReference` named on the EClass's input slot) whose
value cannot be applied to the corresponding `EReference` slot of the
target EObject, with `success: false` and a verbatim diagnostic in the
response `message` field. The mutation SHALL NOT apply any partial
writes when this occurs \u2014 no other attributes from the same input map
are persisted, the EObject is not added to its container (for
`create`), and the model is not marked dirty.

Two failure modes are covered by this requirement:

1. **Unresolved FQN.** The provided FQN string is not resolvable by
   `esmSchema.resolve(...)`. The diagnostic message MUST name the
   offending FQN, the attribute (input slot) name, and the host EClass,
   and SHOULD include the accepted FQN forms (`::`, `.`, `.inherited`)
   plus a pointer to the cross-model `resolve` query for verifying an
   FQN before retrying.
2. **Incompatible target type.** The FQN resolves but the target's
   `EClass` is not an instance of the declared reference type
   (`!ref.getEReferenceType().isInstance(target)`). The diagnostic
   message MUST name both the resolved `EClass` and the declared
   reference type, and SHOULD point the caller at the supertype the
   target must conform to.

The previous behaviour, in which both failure modes were silently
logged at WARN level while the mutation reported `success: true` and
the reference stayed `null` in memory, is removed. The visible signature
of the old bug \u2014 a saved DataColumn with no `dataFeature=` attribute
and an empty `name=""` that fails Maven validate downstream \u2014 no
longer reaches save in agent-driven mutation flows.

#### Scenario: Unresolved reference FQN on create

- **GIVEN** the ESM model contains
  `rackinspect::services::partner_service::Currency::Currency_Table`
- **WHEN** the client executes
  `mutation { create(input: { dataColumn: { container: "rackinspect::services::partner_service::Currency::Currency_Table", containment: "columns", dataFeature: "rackinspect::nonexistent#oops", label: "X" } }) { success message } }`
- **THEN** the response is `success: false` and `message` contains
  `"Could not resolve reference target 'rackinspect::nonexistent#oops'"`,
  the attribute name `dataFeature`, and the host EClass `DataColumn`
- **AND** no `DataColumn` is created in the model

#### Scenario: Incompatible reference target type on create

- **GIVEN** the same ESM model and container
- **WHEN** the client supplies a `dataFeature` FQN that resolves to a
  `TransferObjectType` (not a `DataFeatureReference`), e.g.
  `dataFeature: "rackinspect::services::partner_service::Currency"`
- **THEN** the response is `success: false` and `message` contains
  the resolved type `TransferObjectType`, the declared reference type
  `DataFeatureReference`, and the recommendation to provide a subtype
  of `DataFeatureReference`
- **AND** no `DataColumn` is created in the model

#### Scenario: Valid reference target is accepted

- **GIVEN** the same ESM model and a `DataMember` at
  `rackinspect::services::partner_service::Currency.formattedString`
- **WHEN** the client passes that FQN as `dataFeature` on a
  `DataColumn` create
- **THEN** the response is `success: true`, the response `fqn` follows
  the recursive `parent::name` form, and a subsequent `save` writes
  both `name="formattedString"` and `dataFeature="<idref>"` to the
  XMI for the new column

#### Scenario: Symmetric behaviour on update

- **GIVEN** an existing `DataColumn` at
  `rackinspect::services::partner_service::Currency::Currency_Table::code`
- **WHEN** the client executes
  `mutation { update(fqn: "...::Currency_Table::code", input: { dataFeature: "rackinspect::nonexistent#oops" }) { success message } }`
- **THEN** the response is `success: false` with the same diagnostic
  shape as for `create`, and the existing `dataFeature` reference on
  the `DataColumn` is left unchanged

