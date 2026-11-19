# graphql-mutations Specification

## Purpose
Editing the ESM model from the CLI: flat commands (`create`, `update`, `delete`, `move`,
`relocate`, `fill`, `split`) and GraphQL mutations as an equal path, both delegating to `EsmUtils`
inside one `EsmEditingSession` transaction per command or document, with honest results,
`--schema` discovery, and a dirty session that `save` merges into the model file (no git).

## Requirements

### Requirement: Mutation Element Return

The GraphQL mutation response SHALL include an optional `element` field that returns the created or updated object's properties, and an optional `index` field giving the 0-based position of the affected element within its parent's containment list. For elements in single-valued containments, `index` SHALL be `0`. For elements not in a containment context (e.g., the model root), `index` SHALL be `null`.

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

#### Scenario: Create mutation returns index of new element

- **GIVEN** a `Group` containing `[c1, c2, c3]` under `components`
- **WHEN** user executes a create mutation requesting `index` with no
  positional input (default append)
- **THEN** the response has `index: 3`

#### Scenario: Move mutation returns resulting index

- **GIVEN** a `Group` containing `[c1, c2, c3, c4]` under `components`
- **WHEN** user executes
  `mutation { move(fqn: "M::services::P::G::c4", input: { index: 0 }) { index } }`
- **THEN** the response has `index: 0`

#### Scenario: Delete mutation does not populate index

- **WHEN** user executes a `delete` mutation requesting `index`
- **THEN** the response has `index: null` (the element no longer exists
  in any containment list)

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

The `element` field, the `index` field, and all positional inputs on `*CreateInput` SHALL be optional, ensuring backward compatibility with existing clients that do not request them or supply them.

#### Scenario: Mutation without element field works
- **WHEN** user executes a mutation without requesting the `element` field
- **THEN** the response includes only the existing fields (`success`, `fqn`, `type`, `message`)
- **AND** no errors occur

#### Scenario: Existing clients unaffected
- **GIVEN** an existing client that only requests `{ success fqn message }`
- **WHEN** the client executes a create mutation
- **THEN** the response matches the previous format exactly

#### Scenario: Create without positional inputs appends as before

- **GIVEN** any parent and any compatible `*CreateInput` that omits
  `index`, `before`, and `after`
- **WHEN** the client executes the create mutation
- **THEN** the new element is appended to the end of the parent's
  containment list, identical to behavior prior to this change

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

The CLI's required-attribute check (`EsmMutations.missingRequired`, run
after the element is built) SHALL apply the same derived-getter carve-out
that the schema-builder (`buildTypeSpecificInput`) and the write-applier
(`setAttributes`) already apply: a required EAttribute whose EClass declares a no-arg
getter EOperation override SHALL NOT be reported as missing when the
`create` input omits it. This guarantees the schema contract and the
runtime contract agree, so an input that the schema accepts is also
accepted by the validator.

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

#### Scenario: Required check does not require name for derived-name elements

- **GIVEN** a `DataField` element (EClass with `getName()` EOperation
  override) created from input containing only `container` and `dataFeature`
- **WHEN** `EsmMutations.missingRequired(element)` runs after construction
- **THEN** the method returns `null` (no error) and the `create` succeeds
- **AND GIVEN** an element of an EClass without a `getName` override
  (e.g. `EntityType`) whose required `name` is unset
- **WHEN** the check runs
- **THEN** it returns `error required field(s) missing on <EClass>: name`
  so the carve-out remains scoped to derived-getter classes only

### Requirement: Update mutation silently skips derived-name attributes

`EsmMutations.setAttributes` SHALL silently skip writes to EAttributes
that are shadowed by a no-arg EOperation override, treating them as no-op
rather than returning an error. The mutation SHALL still report
`success: true` and apply any other attribute changes in the same input.
Because `update` now uses a typed `*UpdateInput`, derived-name attributes
SHALL be omitted from the input type entirely; the silent-skip behavior
therefore only applies to writes routed through the legacy code path
during the transition and to direct `setAttributes` calls from other code
paths.

#### Scenario: Update with name on a DataColumn ignores it

- **GIVEN** an existing `DataColumn` at fqn
  `demo::services::OrderInfo::OrderTable::code` with `label = "Code"`
- **WHEN** the client executes
  `mutation { update(fqn: "demo::services::OrderInfo::OrderTable::code", input: { label: "Order Code" }) { success element { name label } } }`
- **THEN** the response has `success: true`, `element.name: "code"` (the
  derived getter result), and `element.label: "Order Code"`

#### Scenario: DataColumnUpdateInput has no name field

- **WHEN** the GraphQL schema is built and introspected via
  `__type(name: "DataColumnUpdateInput")`
- **THEN** the returned input type's fields do NOT include `name`
  (mirroring `DataColumnCreateInput`'s carve-out)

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
  `demo::services::partner_service::Currency::Currency_Table`
- **WHEN** the client executes
  `mutation { create(input: { dataColumn: { container: "demo::services::partner_service::Currency::Currency_Table", containment: "columns", dataFeature: "demo::nonexistent#oops", label: "X" } }) { success message } }`
- **THEN** the response is `success: false` and `message` contains
  `"Could not resolve reference target 'demo::nonexistent#oops'"`,
  the attribute name `dataFeature`, and the host EClass `DataColumn`
- **AND** no `DataColumn` is created in the model

#### Scenario: Incompatible reference target type on create

- **GIVEN** the same ESM model and container
- **WHEN** the client supplies a `dataFeature` FQN that resolves to a
  `TransferObjectType` (not a `DataFeatureReference`), e.g.
  `dataFeature: "demo::services::partner_service::Currency"`
- **THEN** the response is `success: false` and `message` contains
  the resolved type `TransferObjectType`, the declared reference type
  `DataFeatureReference`, and the recommendation to provide a subtype
  of `DataFeatureReference`
- **AND** no `DataColumn` is created in the model

#### Scenario: Valid reference target is accepted

- **GIVEN** the same ESM model and a `DataMember` at
  `demo::services::partner_service::Currency.formattedString`
- **WHEN** the client passes that FQN as `dataFeature` on a
  `DataColumn` create
- **THEN** the response is `success: true`, the response `fqn` follows
  the recursive `parent::name` form, and a subsequent `save` writes
  both `name="formattedString"` and `dataFeature="<idref>"` to the
  XMI for the new column

#### Scenario: Symmetric behaviour on update

- **GIVEN** an existing `DataColumn` at
  `demo::services::partner_service::Currency::Currency_Table::code`
- **WHEN** the client executes
  `mutation { update(fqn: "...::Currency_Table::code", input: { dataFeature: "demo::nonexistent#oops" }) { success message } }`
- **THEN** the response is `success: false` with the same diagnostic
  shape as for `create`, and the existing `dataFeature` reference on
  the `DataColumn` is left unchanged

### Requirement: Create mutation supports positional inputs

The system SHALL expose, on every type-specific `*CreateInput` produced by `EsmMutations.buildTypeSpecificInput`, three optional, mutually-exclusive positional fields:

- `index: Int` — 0-based insertion index in the chosen containment list.
- `before: String` — FQN of an existing sibling; the new element SHALL be inserted immediately before it.
- `after: String` — FQN of an existing sibling; the new element SHALL be inserted immediately after it.

When the input omits all three, behavior SHALL be unchanged from prior versions: the new element is appended to the end of the parent's containment list. When more than one is supplied, the mutation SHALL fail with `Container position is ambiguous: only one of index/before/after may be set`. When `before` or `after` is supplied and does not resolve to a sibling already contained by the parent under the same EReference, the mutation SHALL fail with `Sibling not found in container: <fqn>`. When `index` is negative or greater than the current list size, the mutation SHALL fail with `Index out of bounds: <index> (size=<size>)`. When the chosen containment EReference is single-valued (`isMany() == false`), positional inputs SHALL fail with `Position not applicable for single-valued containment: <refName>`.

For `create`, the new element is always inserted via direct `EList.add(targetIndex, element)` — the metamodel-native `moveUp`/`moveDown` reuse path applies only to `move`, `moveUp`, and `moveDown` operations on existing elements, because at create time the element does not yet exist in the list.

#### Scenario: Append (no positional input)

- **GIVEN** a `Group` at fqn `M::services::P::G` containing
  `[c1, c2, c3]` under the `components` containment
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x" } }) { fqn index } }`
- **THEN** the response has `index: 3`
- **AND** the parent's `components` order is `[c1, c2, c3, new]`

#### Scenario: Insert at explicit index

- **GIVEN** the same parent as above
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", index: 1 } }) { fqn index } }`
- **THEN** the response has `index: 1`
- **AND** the parent's `components` order is `[c1, new, c2, c3]`

#### Scenario: Insert before a named sibling

- **GIVEN** the same parent with `c2` at fqn
  `M::services::P::G::c2`
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", before: "M::services::P::G::c2" } }) { index } }`
- **THEN** the response has `index: 1`
- **AND** the parent's `components` order is `[c1, new, c2, c3]`

#### Scenario: Insert after a named sibling

- **GIVEN** the same parent
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", after: "M::services::P::G::c2" } }) { index } }`
- **THEN** the response has `index: 2`
- **AND** the parent's `components` order is `[c1, c2, new, c3]`

#### Scenario: Reject ambiguous position inputs

- **GIVEN** the same parent
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", index: 0, before: "M::services::P::G::c2" } }) { success message } }`
- **THEN** the response has `success: false` and
  `message: "Container position is ambiguous: only one of index/before/after may be set"`
- **AND** the parent's `components` order is unchanged

#### Scenario: Reject before with non-sibling FQN

- **GIVEN** the same parent and an unrelated element
  `M::entities::E#x` outside the parent's `components` list
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", before: "M::entities::E#x" } }) { success message } }`
- **THEN** the response has `success: false` and
  `message: "Sibling not found in container: M::entities::E#x"`

#### Scenario: Reject out-of-bounds index

- **GIVEN** the same parent (size 3)
- **WHEN** the client executes
  `mutation { create(input: { dataField: { container: "M::services::P::G", dataFeature: "M::entities::E#x", index: 7 } }) { success message } }`
- **THEN** the response has `success: false` and
  `message: "Index out of bounds: 7 (size=3)"`

#### Scenario: Reject position on single-valued containment

- **GIVEN** an `EntityType` whose `mapping` is a single-valued containment
  EReference
- **WHEN** the client executes a `create` of `Mapping` with `index: 0`
  on that container
- **THEN** the response has `success: false` and
  `message: "Position not applicable for single-valued containment: mapping"`

### Requirement: Move mutation reorders an element within its parent

The system SHALL expose a `move(fqn: String!, input: MoveInput!): MutationResult` mutation that reorders an element within its current parent's containment list without changing the parent or the EReference. `MoveInput` SHALL contain the same three mutually-exclusive optional positional fields as `*CreateInput`: `index`, `before`, `after`. The response `index` SHALL reflect the resulting 0-based position. The error contract for the three positional inputs SHALL match the `create` contract verbatim, with one addition: when the requested target index equals the current index (a no-op move), the mutation SHALL return `success: true` with the unchanged `index`.

#### Scenario: Move to explicit index

- **GIVEN** a `Group` at fqn `M::services::P::G` containing
  `[c1, c2, c3, c4]` under `components`
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::P::G::c4", input: { index: 1 }) { success index } }`
- **THEN** the response has `success: true` and `index: 1`
- **AND** the parent's `components` order is `[c1, c4, c2, c3]`

#### Scenario: Move before a sibling

- **GIVEN** the same parent
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::P::G::c4", input: { before: "M::services::P::G::c2" }) { index } }`
- **THEN** the response has `index: 1`
- **AND** the parent's `components` order is `[c1, c4, c2, c3]`

#### Scenario: No-op move returns success with unchanged index

- **GIVEN** the same parent
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::P::G::c2", input: { index: 1 }) { success index } }`
- **THEN** the response has `success: true` and `index: 1`
- **AND** the parent's `components` order is unchanged

#### Scenario: Move preserves xmiId

- **GIVEN** a `DataField` at fqn `M::services::P::G::c4` with xmiId `_abc123`
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::P::G::c4", input: { index: 0 }) { element { xmiId } } }`
- **THEN** the response has `element.xmiId: "_abc123"`

#### Scenario: Move rejects cross-parent attempt

- **GIVEN** two parents `M::services::P::G1` and `M::services::P::G2` with
  `M::services::P::G1::x` contained in `G1`
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::P::G1::x", input: { after: "M::services::P::G2::y" }) { success message } }`
- **THEN** the response has `success: false` and
  `message: "Sibling not found in container: M::services::P::G2::y"`

### Requirement: Delete preserves sibling order

`EsmMutations.removeFromContainer` SHALL invoke `EList.remove(element)` which preserves the relative order of all surviving siblings. The spec contracts this so future refactors cannot regress it.

#### Scenario: Survivors keep their order

- **GIVEN** a `Group` containing `[c1, c2, c3, c4]` under `components`
- **WHEN** the client executes
  `mutation { delete(fqn: "M::services::P::G::c2") { success } }`
- **THEN** the response has `success: true`
- **AND** the parent's `components` order is `[c1, c3, c4]` (relative
  order of survivors preserved)

### Requirement: Update input is typed, not JSON

The `update` mutation's `input` argument SHALL be a typed per-EClass `*UpdateInput` (e.g., `DataFieldUpdateInput`, `EntityTypeUpdateInput`) mirroring the structure of `*CreateInput` minus the `container`, `containment`, `index`, `before`, and `after` fields. Unknown input keys SHALL be rejected by GraphQL schema validation rather than silently dropped.

#### Scenario: Schema rejects unknown update key

- **GIVEN** a `DataField` at fqn `M::services::P::G::c1`
- **WHEN** the client executes
  `mutation { update(fqn: "M::services::P::G::c1", input: { label: "X", positionn: 0 }) { success } }`
  (note the typo `positionn`)
- **THEN** the request fails with a GraphQL validation error
  `Unknown field 'positionn' on input type 'DataFieldUpdateInput'`
- **AND** the `DataField`'s `label` is unchanged

#### Scenario: Typed update accepts known keys

- **GIVEN** a `DataField` at fqn `M::services::P::G::c1` with `label: "Old"`
- **WHEN** the client executes
  `mutation { update(fqn: "M::services::P::G::c1", input: { label: "New" }) { success element { label } } }`
- **THEN** the response has `success: true` and `element.label: "New"`

#### Scenario: UpdateInput rejects containment slots

- **GIVEN** an `EntityType` whose `attributes` is a many-valued containment
  EReference
- **WHEN** introspecting `__type(name: "EntityTypeUpdateInput")`
- **THEN** the returned input type does NOT include `attributes`
  (containment refs are not mutable via `update`)

### Requirement: Position-resolution error messages are normative

The four positional-input error messages SHALL be the exact strings listed below and SHALL be referenced from a single source location in `EsmMutations`. A unit test SHALL assert that the strings in the code match these spec strings verbatim.

- `"Container position is ambiguous: only one of index/before/after may be set"`
- `"Sibling not found in container: <fqn>"` (where `<fqn>` is the offending FQN)
- `"Index out of bounds: <index> (size=<size>)"` (where `<index>` and `<size>` are the offending values)
- `"Position not applicable for single-valued containment: <refName>"` (where `<refName>` is the EReference name)

#### Scenario: Error message string for ambiguity matches spec verbatim

- **WHEN** any mutation supplies more than one of `index`, `before`, `after`
- **THEN** the `message` field of the response equals
  `"Container position is ambiguous: only one of index/before/after may be set"`
  byte-for-byte

#### Scenario: Sibling-not-found includes the offending FQN

- **WHEN** a mutation supplies `before: "X::Y::Z"` where `X::Y::Z` is not
  a sibling
- **THEN** the `message` is exactly `"Sibling not found in container: X::Y::Z"`

#### Scenario: Index-out-of-bounds includes index and size

- **WHEN** a mutation supplies `index: 7` and the list has size 3
- **THEN** the `message` is exactly `"Index out of bounds: 7 (size=3)"`

### Requirement: Nested elements require an owning parent

A nested element (DataMember, relation, Operation, EnumerationMember, Access, Claim,
Unit, UI widget) SHALL be created only with `create -t <Type> --ns <parentFqn>` (or
`update <parentFqn> --add …`) where the parent's metamodel containment accepts the type.
A missing or incompatible parent SHALL fail with an `error` + `fix` line listing valid
parent types. Auto elements (Mapping, Generalization, Parameter, Inherited*Reference,
reverse TwoWayRelationMember, MenuItemAccess) SHALL NOT be `create -t` targets.

#### Scenario: Attribute without an owner is rejected
- **WHEN** the agent runs `create -t DataMember -n email` with no `--ns`
- **THEN** it fails with a fix line `create -t DataMember --ns <EntityType|TransferObjectType fqn> …`

### Requirement: Connectors are single-sided fields, never hand-created plumbing

Pure connector EObjects SHALL NOT be `create -t` targets and SHALL NOT be hand-wired
by the author. A connector — an EObject that exists only to wire two elements and
carries no meaningful properties of its own — SHALL instead be expressed as a
**single field on the meaningful owner**, set from **one side**; the CLI
auto-creates the connector and binds both ends. This applies to: `Parameter` (operation `input`/`output`/
`faults` — the field value is the target TO; a `fault` is just the error TO),
`Mapping` (TO `mapping.target`), `Generalization` (entity `superTypes` — NOT a
create target), the reverse `TwoWayRelationMember` (auto from the forward side),
`MenuItemAccess` (auto from `Access`), the `OperationForm` child of a
`TableOperation`, and all `Inherited*FeatureReference` / `ColumnReference` /
`FilterReference` (always AUTO). Real elements that carry their own properties
(DataMember, relations, Operation, Access, Claim, UI widgets) remain authored
elements whose reference fields are likewise set from one side.

#### Scenario: A fault is a single field that auto-creates its Parameter

- **WHEN** the client sets `faults:[ "M::err::E1" ]` (or `--set faults=M::err::E1`) on an operation
- **THEN** the `faults` `Parameter` (target=`M::err::E1`) is auto-created and contained in the operation
- **AND** the author never creates a `Parameter` nor sets its container

#### Scenario: Inheritance is a single-sided entity field, not a Generalization create

- **WHEN** the client sets `--set superTypes=M::e::Base` on entity `M::e::Sub`
- **THEN** the `Generalization` connector is auto-created and bound
- **AND** `Generalization` is NOT offered as a `create -t` target

### Requirement: Wizards auto-create all mandatory children and wiring

A wizard/update SHALL translate intent into the correct `EsmUtils` pipeline,
auto-creating all mandatory child elements and wiring. It SHALL NOT require the
author to manually create metamodel-internal children (Parameter, Mapping,
Generalization, Inherited* references, View/Form/Table) via separate containment
mutations.

#### Scenario: Operation added to a TO via update, output intent auto-wires children

- **GIVEN** a `TransferObjectType` at `M::svc::Order`
- **WHEN** the client runs `update("M::svc::Order", { add:{ operations:[{ name:"total", kind:FUNCTION, output:{ target:"M::dto::Money" } }] } })`
- **THEN** the operation is created with an `output` Parameter targeting `M::dto::Money`
- **AND** an `InheritedOperationReference` is auto-created
- **AND** `operationType` is set per the metamodel default for the container
- **AND** the result lists the operation FQN and the output Parameter FQN

#### Scenario: Operation with input and faults intent (inline at TO creation)

- **WHEN** the client creates `transferObject { name:"Order", operations:[{ name:"total", kind:FUNCTION, input:{ target:"M::dto::In", upper:1 }, faults:[{ target:"M::err::E1" }] }] }`
- **THEN** an `input` Parameter and one `faults` Parameter are auto-created with the given targets
- **AND** no `containment:` discriminator is required from the author

### Requirement: Create and update delegate to EsmUtils so autofill matches the Designer

Create/update operations SHALL delegate to the same `EsmUtils` factory pipelines
the Eclipse Designer uses (via the CLI's `EsmMutator`), so an agent inherits the
IDENTICAL auto-create and auto-fill cascades a human modeler gets, rather than a
re-implemented subset. The following cascades SHALL occur automatically (the
author never supplies the children):
- creating an `EntityType` auto-creates its self `Mapping` (target = itself) and
  defaults `createable`/`updateable`/`deleteable` off (`EsmUtils.createEntity`);
- creating a two-way relation auto-creates the reverse `TwoWayRelationMember` on
  the target and links both ends via `setPartner` (`createTwoWayRelation`);
- creating an operation with an output target auto-creates the `output` Parameter;
  a mapped operation binding auto-copies the input/output/fault Parameters and
  sets `operationType=MAPPED`, `binding=<operationName>` (`createOperationBinding`);
- `addAllPages` auto-creates the `<TO>_View_Edit` / `<TO>_Form` / `<TO>_Table`
  triplet with canonical names and labels (idempotent: returns existing);
- a populate verb mirrors `addFeaturesToRepresentations`, auto-filling pages with
  `DataField`/`TabularReferenceField` (view/form), `DataColumn`/`DataFilter`
  (table) and `OperationForm`s for all non-query members, with default icon,
  label and filter-operation-type applied;
- deriving a mapped TO from an entity auto-creates the mapping and
  `AttributeBinding`s for every entity attribute (today Designer-only
  `Services.addTransferObjectType` — EsmUtils gap G1.10).

**EsmUtils only, through a connector** (`DECISIONS.md` `[47]`, `[50]`). EVERY CLI action
(create, set/unset/add/remove/clear, delete, move, relocate, fill), whether sent as flat
flags or as a GraphQL mutation, SHALL be turned into a `MutationRequest` and performed
by the CLI's `EsmMutator` (in `judo-model-cli`) by calling `EsmUtils` functions only.
`judo-meta-esm` SHALL contain no CLI code and `judo-cli-api` SHALL NOT gain a mutation
contract. Functions EsmUtils lacks today SHALL be added to `EsmUtils` in the
`judo-meta-esm` release this change depends on; additions SHALL NOT change existing
EsmUtils behaviour. The implementation SHALL satisfy each EsmUtils function's Designer
preconditions (G4) before calling it, as the Designer does; these are intentional, not
defects. The CLI SHALL NOT re-implement model edits that EsmUtils provides.

**Rule questions come from the authoring API.** The CLI SHALL hold no ESM authoring rule
of its own. Allowed values (`getCandidates`, `getCandidateLabels`, `findCandidateByLabel`,
`getFeatureValue`), field metadata (`isFeatureApplicable`, `isFeatureEditable`,
`getApplicabilityCondition`, `isUnsettable`, `getMissingRequiredFeatures`, `hasDerivedName`,
`isNameFallback`, `getConnectorFeatures`, `getVirtualFeatures`), creation (`getCreatableTypes`,
`create`, `getCreationRoute`; `DEDICATED` routes through the EsmUtils creator the route names),
placement and fill SHALL come from these functions. The CLI keeps only lexical work: parsing,
name resolution, literal conversion with the feature's own data type, transactions and output.

#### Scenario: EsmUtils, not CLI code, performs the edit

- **WHEN** the agent creates an `EntityType`
- **THEN** `EsmMutator` calls `EsmUtils.create` (which runs `EsmUtils.createEntity`), and no reflective EMF create is used

#### Scenario: Entity create auto-self-maps

- **WHEN** the client creates an `EntityType` `M::e::User`
- **THEN** a `Mapping` with `target` = the entity itself is auto-created
- **AND** CRUD flags default to off, with no separate mapping mutation required

#### Scenario: Two-way relation auto-creates the reverse member

- **WHEN** the client creates a two-way relation from `M::e::Order` to `M::e::Customer`
- **THEN** the reverse `TwoWayRelationMember` is auto-created on `Customer`
- **AND** both members are linked as partners (eOpposite-equivalent)

#### Scenario: addAllPages produces the canonical triplet

- **WHEN** the client requests pages for a mapped TO `M::svc::Order`
- **THEN** `Order_View_Edit`, `Order_Form`, and `Order_Table` are created with canonical labels
- **AND** re-running returns the existing pages (idempotent), not duplicates

#### Scenario: Populate auto-fills a page from the TO's members

- **GIVEN** a mapped TO `M::svc::Order` with attributes, relations, and non-query operations
- **WHEN** the client populates its form/table/view
- **THEN** DataFields/TabularReferenceFields, DataColumns/DataFilters, and OperationForms are auto-created for the members
- **AND** default icon, label, and filter-operation-type are applied

#### Scenario: Mapped TO derived from an entity auto-binds attributes

- **WHEN** the client derives a mapped TO from entity `M::e::User`
- **THEN** the TO's mapping targets `User` and an attribute binding is auto-created for every entity attribute

#### Scenario: Row action of an embedded table accepts a row-TO boolean for hiddenBy

- **GIVEN** a row action of a `TabularReferenceField` whose row TO has a boolean member `isLocked`
- **WHEN** the agent runs `update <rowActionFqn> --set hiddenBy=isLocked`
- **THEN** the value is accepted, because `EsmUtils.getCandidates(rowAction, "hiddenBy")` contains it

#### Scenario: Feature-bound widgets are not created unbound

- **WHEN** the agent runs `create -t DataField --ns <groupFqn>`
- **THEN** it fails with exit 2, no exception text, and a `fix` line naming `update <groupFqn> --add feature --feature <name>` with the role from `EsmUtils.getCreationRoute`

#### Scenario: Dedicated route creates a measured type

- **WHEN** the agent runs `create -t MeasuredType --ns <pkgFqn> -n Mass --set storeUnit=<unitFqn> --set precision=15 --set scale=4`
- **THEN** the type is created through the creator named by `getCreationRoute(MeasuredType)` with all four values

#### Scenario: Decimal values use the feature's type

- **WHEN** the agent runs `create -t Unit --ns <measureFqn> -n gram --set rateDividend=0.001`
- **THEN** the unit is created with `rateDividend` 0.001

### Requirement: Every mutation uses an EsmEditingSession transaction

The CLI SHALL wrap the loaded ESM model in `EsmEditingSession`. Every flat mutating command
SHALL run its whole recipe in one `EsmEditingSession.execute(comment, work)` call. One GraphQL
document containing mutations SHALL run all of its mutations in one such call. The comment
SHALL be a non-blank, deterministic statement of the command's intent.

The CLI SHALL use the editing session and `EsmModelCompare`, not a CLI-owned EMF
`ChangeRecorder`, as follows:
- rollback: an exception or rejected validation SHALL roll back the complete
  `EsmEditingSession` step, the command exits non-zero, and the model is byte-identical to
  before;
- `--dry-run`: execute the complete step, compute and report its result, then call session
  `undo`; the model, comments and dirty state are unchanged when the command returns;
- the result: compare the pre-step and post-step model states with `EsmModelCompare.diff` and
  derive `created` (including auto-created children), `changed` (feature, old → new), and
  `removed` entries with FQN and EClass from the EMF Compare differences;
- dirty tracking, undo/redo and save boundaries SHALL use `EsmEditingSession`; `flush` follows
  a successful durable save.

#### Scenario: A failing step rolls back everything

- **WHEN** `update <fqn> --set label=Name --set dataFeature=foo` is run and `foo` is not a valid DataMember
- **THEN** neither `label` nor `dataFeature` is changed, the error and `valid` lines are printed, and the exit code is 2

#### Scenario: Auto-created children are reported

- **WHEN** `create -t EntityType --ns app::entities -n Partner` succeeds
- **THEN** the result lists the entity and its auto-created `Mapping` as created, each with its EClass

#### Scenario: Dry-run leaves no trace

- **WHEN** any mutation is run with `--dry-run`
- **THEN** the result shows what would change and the model and dirty state are unchanged

#### Scenario: Flat and GraphQL share the transaction contract

- **WHEN** a GraphQL document with three mutations fails on the third
- **THEN** the first two are rolled back by the same `EsmEditingSession` step

### Requirement: Save merges the unsaved state into the model file; the CLI never runs git

`save` SHALL merge the unsaved in-memory state into the model file: it SHALL compare the saved
file with the working state using `EsmModelCompare.diff`, print the folded
`EsmModelCompare.summarize` lines, and write the file. The CLI SHALL NOT invoke git or any other
version-control tool, SHALL NOT create commits, SHALL NOT need credentials, and SHALL NOT act as
a git merge driver; versioning is the user's job. The CLI SHALL NOT persist or replay
transaction journals and SHALL NOT create an Edapt sidecar history. `status` SHALL report the
same comparison as unsaved changes.

#### Scenario: Save reports and writes the unsaved changes

- **GIVEN** one or more successful unsaved mutation steps
- **WHEN** the CLI runs `save`
- **THEN** the model file is written and the output lists the folded FQN-based EMF Compare
  summary of what changed against the previously saved file
- **AND** the editing session is flushed only after the write succeeds

#### Scenario: Save inside a git work tree creates no commit

- **GIVEN** the model file is inside a git work tree
- **WHEN** the CLI runs `save`
- **THEN** HEAD, the index and the commit count are unchanged; only the model file is modified

#### Scenario: Status shows the unsaved changes

- **WHEN** the CLI runs `status` with unsaved edits
- **THEN** it lists the intent comments and the EMF Compare summary of the unsaved changes
  against the saved file, and runs no git command

### Requirement: Reordering respects EMF append-only list semantics

The system SHALL realize ordered-child reordering correctly even though creating a
child via the EMF pipeline appends to the end of the containing `EList`. A `move`
or `relocate` to an explicit `index`/`before`/`after` SHALL perform a true reorder
through the CLI's `EsmMutator`; where the underlying pipeline cannot reorder in
place, the system SHALL realize the target order by a delete-and-reinsert that
preserves `xmi:id` identity and inbound references. The result SHALL report the
final sibling order. Plain `create`/`add` without a position SHALL append to the
end (documented default).

#### Scenario: move to an index reorders rather than appends

- **GIVEN** a form whose children are `[a, b, c]`
- **WHEN** the client runs `move(c, { before:a })`
- **THEN** the final order is `[c, a, b]`, not `[a, b, c]`
- **AND** `c` keeps its original `xmi:id` and inbound references

#### Scenario: create without a position appends to the end

- **GIVEN** a form whose children are `[a, b]`
- **WHEN** a new child `d` is created with no index/before/after
- **THEN** the final order is `[a, b, d]`
- **AND** the result reports the final sibling order

### Requirement: The update wizard provides co-equal granular operations including move

The system SHALL treat bulk UI wizards and granular `update` operations as
co-equal front-ends over the same `EsmUtils` pipelines. `update <fqn>` SHALL be a
wizard whose body accepts operations mirroring the Designer's per-element actions:
`add` (create child widget/element), `move` (reorder a child by `index`/`before`/
`after`), `remove` (delete a child), and `set` (edit the element's own
properties). The `move` operation SHALL be available WITHIN the `update` wizard
body (not only as a standalone mutation), and multiple operations in one `update`
body SHALL apply in a single transaction.

#### Scenario: Batched add + move + set in one update

- **GIVEN** a form `M::svc::Order::Order_Form` with a `total` field
- **WHEN** the client runs `update("M::svc::Order::Order_Form", { add:{ dataField:{ feature:"discount" } }, move:{ target:"…Order_Form::discount", before:"…Order_Form::total" }, set:{ label:"Order form (edited)" } })`
- **THEN** the `discount` field is created, positioned before `total`, and the form's label is updated
- **AND** all three operations apply atomically

#### Scenario: update --schema lists legal operations for the element

- **WHEN** the client runs `update M::svc::Order::Order_Form --schema`
- **THEN** the response lists the `add` widget templates the form can contain, that it is orderable (`move`), its editable props (`set`), and `remove`

### Requirement: UI widget tree is fully editable under view/form/table

The system SHALL allow adding, reordering, editing, and deleting UI elements
within an existing view/form/table, matching the ESM `ui` subpackage widget tree
(Group, DataField, TextField, Divider, Icon, Placeholder, ActionButton,
ActionGroup, SwitchView/TabBar/Stepper, DataColumn, RelationColumn, DataFilter,
TableOperation, OperationForm, TabularReferenceField). Widgets SHALL be added via
`update <containerFqn> { add:{ <widget templates> } }` (groups nestable inline),
edited via `update <widgetFqn> { …props… }`, removed via `delete <widgetFqn>`,
and reordered via `move`. The judo-meta-ui generated model is out of scope.

#### Scenario: Add a group with nested fields to a form

- **GIVEN** a form at `M::svc::Order::Order_Form`
- **WHEN** the client runs `update("M::svc::Order::Order_Form", { add:{ group:{ layout:VERTICAL, components:[{ dataField:{ feature:"M::svc::Order::total" } }] } } })`
- **THEN** a Group is appended to the form's components with a nested DataField bound to `total`
- **AND** the result lists the group FQN and the field FQN

#### Scenario: Reorder a column in a table

- **GIVEN** a table with columns `[a, b, c]`
- **WHEN** the client runs `move("…Order_Table::c", { before:"…Order_Table::a" })`
- **THEN** the column order becomes `[c, a, b]`

### Requirement: EnumerationMember ordinal is auto-assigned when omitted

When creating an `EnumerationMember` without an `ordinal`, the system SHALL assign
the next free ordinal via `EsmUtils.getNextOrdinal` (smallest unused, collision-
and gap-safe) and SHALL NOT reject the create for the missing required attribute.
An explicitly supplied `ordinal` SHALL be honored.

#### Scenario: Auto-assign ordinal

- **GIVEN** an `EnumerationType` at `M::types::Status` with members at ordinals `[0,2]`
- **WHEN** the client creates `enumMember { container:"M::types::Status", name:"PENDING" }` with no ordinal
- **THEN** the member is created with `ordinal: 1` (smallest free)
- **AND** the create succeeds without a required-attribute error

#### Scenario: Honor explicit ordinal

- **WHEN** the client supplies `ordinal: 5`
- **THEN** the member is created with `ordinal: 5`

### Requirement: Canonical unique FQNs and ambiguous-match queries

The system SHALL assign every element a canonical FQN that is unique per element.
For elements whose name is non-unique among siblings (e.g. UI mirror nodes bound
to the same feature), the canonical FQN SHALL include an ordered positional
segment and/or `xmi:id` pin so that distinct elements have distinct FQNs.

A query for a non-canonical (ambiguous) FQN SHALL return ALL matching elements
ordered by containment/UI order, each annotated with its canonical, individually
addressable FQN and its `xmi:id`.

#### Scenario: Ambiguous FQN returns all ordered matches

- **GIVEN** an attribute `email` mirrored as a DataField in both `User_View_Edit` and `User_Form`
- **WHEN** the client queries the ambiguous FQN ending in `::email`
- **THEN** the response lists both matches in containment order
- **AND** each match carries a distinct canonical FQN and its `xmi:id`

#### Scenario: Canonical FQN addresses exactly one element

- **WHEN** the client mutates using a canonical (positional or id-pinned) FQN
- **THEN** exactly one element is targeted, regardless of name collisions

### Requirement: Actor wizard wires the principal bidirectionally

The `actor` wizard SHALL accept a `principal` intent (either `use: <existing TO fqn>`
or `create: { … transferObject template }`) and SHALL set `ActorType.principal`
via the typed setter so the `TransferObjectType.actorType` eOpposite is
auto-populated (both ends wired). Each supplied `claim` SHALL reference a
`DataMember` (`attribute`) contained by the principal TO; a claim whose attribute
is not on the principal SHALL be rejected with a clear message. When no principal
is supplied, the create SHALL succeed but the result SHALL warn that the actor is
not usable (a `warn` line).

#### Scenario: Actor with existing principal and claim

- **GIVEN** a mapped TransferObjectType `M::svc::AccessUser` with attribute `email`
- **WHEN** the client creates `actor { name:"Actor", realm:"PARKHERE", principal:{ use:"M::svc::AccessUser" }, claims:[{ claimType:EMAIL, attribute:"M::svc::AccessUser::email" }] }`
- **THEN** `ActorType.principal` points to `M::svc::AccessUser`
- **AND** `M::svc::AccessUser.actorType` points back to the actor (eOpposite set)
- **AND** the EMAIL claim is created referencing the principal's `email`

#### Scenario: Reject claim attribute not on principal

- **WHEN** a claim's `attribute` is not contained by the principal TO
- **THEN** the create SHALL fail with a message naming the principal and the offending attribute

#### Scenario: Actor without principal warns

- **WHEN** the client creates `actor { name:"Actor" }` with no principal
- **THEN** the result has `status: DONE`
- **AND** `message` warns the actor is not usable without a principal

### Requirement: move is retained as the primary ordering operation

The `move(fqn, { index | before | after })` mutation SHALL be retained. It is the
essential mechanism for ordering UI elements (components, columns, filters, tabs,
actions), whose render order is semantically meaningful. It SHALL be exposed BOTH
as a standalone mutation AND as a `move` operation inside the `update` wizard body
(see the update-wizard requirement above). Only the redundant `moveUp`/`moveDown`
sugar is removed (see below).

#### Scenario: move reorders a form component by absolute index

- **GIVEN** a form with components `[f1, f2, f3]`
- **WHEN** the client runs `move("…Order_Form::f3", { index: 0 })`
- **THEN** the form's component order becomes `[f3, f1, f2]`

#### Scenario: move remains available after moveUp/moveDown removal

- **WHEN** a client that previously used `moveUp(fqn)` calls `move(fqn, { before: <prevSiblingFqn> })`
- **THEN** the element is repositioned identically to the former `moveUp`

### Requirement: update is an atomic operation-bag with set/add/move/remove/sort/split

`update <fqn>` SHALL accept any mix of operations — `set` (edit own scalar/enum/
non-containment-ref props), `add` (create a child using the same templates as
`create`), `move` (reorder a child within this parent), `remove` (delete a direct
child), `sort` (normalize child order), `split` (UI: wrap a child in a split
Group) — applied in declaration order in a single transaction. On any operation
failure the entire `update` SHALL roll back with `status: FAILED` and a message
naming the offending operation; no partial application. `set` SHALL NOT modify
containment references (those are managed by `add`/`remove`/`relocate`).

#### Scenario: set edits properties only

- **WHEN** the client runs `update("M::e::User::email", { set:{ name:"emailAddress", required:true } })`
- **THEN** the attribute is renamed and marked required
- **AND** no child elements are created or removed

#### Scenario: failed operation rolls back the whole update

- **GIVEN** an `update` with a valid `add` followed by a `move` whose target does not exist
- **WHEN** the update is executed
- **THEN** `status` is `FAILED`, the message names the `move`, and the `add` is NOT applied

### Requirement: delete is reference-aware with cascade and dry-run

`delete <fqn>` SHALL, by default, refuse to delete an element that other elements
reference, failing with the list of referrers (computed via cross-reference
lookup). `delete <fqn> --cascade` SHALL additionally remove/clean dependents
(e.g. UI mirror widgets bound to a deleted attribute, OperationForms of a deleted
operation), mirroring `EsmUtils.deleteOperation`/`deleteAttribute`. `delete <fqn>
--dry-run` SHALL report what would be removed/cleaned without changing the model.
The result SHALL list every `removed` FQN and any `cleaned` references.

#### Scenario: delete blocked by referrers

- **GIVEN** attribute `M::e::User::email` referenced by a DataField and a DataColumn
- **WHEN** the client runs `delete("M::e::User::email")` without cascade
- **THEN** `status` is `FAILED` and the message lists the DataField and DataColumn referrers
- **AND** nothing is removed

#### Scenario: cascade delete cleans dependents

- **WHEN** the client runs `delete("M::e::User::email", { cascade:true })`
- **THEN** the attribute and its bound DataField and DataColumn are removed
- **AND** the result lists all removed FQNs

#### Scenario: dry-run reports without changing

- **WHEN** the client runs `delete("M::e::User::email", { dryRun:true })`
- **THEN** the result reports what would be removed and the model is unchanged

### Requirement: relocate moves an element to a new parent (cut and paste)

`relocate <fqn> --to <newParentFqn> [index|before|after]` SHALL change an
element's parent (cut from the current parent, paste into the target), distinct
from `move` (which only reorders within the current parent). The target parent
MUST accept the element's type (per the metamodel containment rules) and MUST NOT
be the element itself or a descendant. An optional position places the element in
the target's ordered list; default appends. The result SHALL return both the old
and new FQN and flag any references addressed by the old positional FQN. This verb
SHALL NOT be named `move`.

#### Scenario: relocate a field into a group

- **GIVEN** a field `M::a::Order::Order_Form::total` at the form root
- **WHEN** the client runs `relocate("M::a::Order::Order_Form::total", { to:"M::a::Order::Order_Form::Totals", before:"tax" })`
- **THEN** the field is removed from the form root and placed in the `Totals` group before `tax`
- **AND** the result returns `fromFqn` and `toFqn`

#### Scenario: relocate rejected for incompatible target

- **WHEN** the client attempts to relocate a `Component` into an `ActionGroup` (which only accepts PerformableActions)
- **THEN** `status` is `FAILED` and the message lists the legal target types

#### Scenario: relocate rejected for descendant target

- **WHEN** the client attempts to relocate a Group into one of its own descendants
- **THEN** `status` is `FAILED` with a cycle error

### Requirement: Errors are actionable, on stderr, with a non-zero exit and fail-fast

The CLI SHALL validate a mutation fully BEFORE applying any side effect, and on
failure SHALL emit a 2-part actionable error: a `error` line stating the problem
and a `fix` line giving a runnable `judo-cli` command that would resolve it (plus a
`why` citation when available). Errors SHALL be written to stderr with a non-zero
exit code; success SHALL use exit code zero. In `--json` mode an error SHALL be
`{ status:"error", error, fix, why, code }`. The model SHALL NOT be partially
mutated on a validation failure.

#### Scenario: Validation error names the fix command

- **GIVEN** a list `Access` whose target TO table has no columns
- **WHEN** the validation runs
- **THEN** stderr shows an `error` line (table needs ≥1 column) and a `fix` line with a runnable `create -t DataColumn …` command
- **AND** the exit code is non-zero and nothing was written

#### Scenario: Fail-fast before side effects

- **GIVEN** an `update` whose second operation is invalid
- **WHEN** the command is executed
- **THEN** no part of the update is applied and the error names the offending operation

### Requirement: Author flat per-element, mirroring the Designer (tree containment, not nested documents)

EVERY element — structural AND UI — SHALL be authored the same flat way: a
`create -t <Type> --ns <parentFqn> --set <field>=<value>...` (the “New child under
parent” action + the properties panel), edited later with `update <fqn> --set`.
This mirrors the JUDO Designer, whose properties window is FLAT (one element at a
time) and exposes the **COMPLETE** set of that element's attributes/settings, whose
containment is the tree, and which creates a child by select-parent -> New child ->
edit flat properties — with NO nested-document editing (the only Designer wizard is
New Project + a declarative template model; see `DECISIONS.md` “mirror the
Designer”). The per-type wizard SHALL expose that element's COMPLETE field set
(every attribute/setting the Designer properties window has), so the agent can fill
all of them in one `create` (or later via `update --set`); the real per-type field
lists are in `evidence/designer-property-panels.md`. `--schema` SHALL return this
complete form and SHALL mark state-conditional fields (e.g. fields that apply only
when `accessType==DERIVED`).
Containment SHALL be expressed by the parent FQN, NOT by a nested document. The
per-type field set SHALL mirror the element's Designer properties panel (including
conditional fields that apply only in certain states, e.g. mapped vs unmapped);
the agent discovers it via `--schema`. There SHALL be NO one-shot nested widget
document and NO polymorphic `oneOf`/`anyOf` input. The dynamic/recursive UI tree is
handled by incremental per-node creation under the tree plus next-step guidance —
not by a fixed upfront form and not by a nested payload. The agent SHALL NOT author
GraphQL. Bulk authoring uses `fill` (auto-populate a page from members) and the
optional declarative `apply --file` (template-model reconcile).

#### Scenario: A feature-bound widget is placed by feature, not by naming its EClass

- **WHEN** the agent adds the attribute `name` to a table
- **THEN** it runs `update app::svc::Partner::Partner_Table --add feature --feature app::svc::Partner::name`
- **AND** the CLI auto-selects the widget EClass (here `DataColumn`); the agent does not name `DataColumn`
- **AND** there is no nested `widgets:[...]` document

#### Scenario: A structural element is created the same flat way

- **WHEN** an entity needs attributes
- **THEN** the agent runs `create -t EntityType …` then flat `update <fqn> --add attribute --set …` calls
- **AND** containment is the parent FQN, not nesting

#### Scenario: Per-type fields mirror the Designer properties panel

- **WHEN** the agent runs `create -t <Type> --schema`
- **THEN** the fields offered match that element's Designer properties panel
- **AND** state-conditional fields are marked (e.g. mapped-only fields)

#### Scenario: Bulk scaffolding uses fill or apply, not a nested wizard

- **WHEN** the agent wants a whole page populated quickly
- **THEN** it runs `fill <toFqn>` (auto from members) or `apply --file <model>` (declarative)
- **AND** does not submit an imperative nested widget tree

### Requirement: Feature-bound widgets are placed by feature; the CLI auto-selects the EClass

Feature-bound UI widgets SHALL be created by placing a FEATURE into a container,
NOT by the agent naming the widget EClass — mirroring the Designer's "Feature from
transfer object" action. The command SHALL be `update <containerFqn> --add feature
--feature <featureFqn> [--as <role>]` (and `fill` for all features at once). The
feature source, the placeable features and the roles SHALL come from
`EsmUtils.getFeatureSource`, `getPlaceableFeatures` and `getPlacementRoles`, and the
widget SHALL be created by `EsmUtils.placeFeature`. `--as` names map to `PlacementRole`:
`field`, `action`, `column`, `relationColumn`, `filter`, `tableAction`, `rowAction`,
`bulkAction`. Without `--as`, a single offered role SHALL be used, and an attribute in a
table SHALL get the first role `getPlacementRoles` returns (`column`); an operation with
more than one offered role SHALL fail with exit 2 and a `valid` line of its roles. An `--as`
role the API does not offer for that feature SHALL fail with exit 2 and a `valid` line of the
offered roles. The agent SHALL NOT need to know or
name the widget EClasses (DataField, DataColumn, DataFilter, RelationColumn,
TabularReferenceField, OperationForm, TableOperation). Non-feature widgets (Group,
TabBar, Stepper, Divider, Icon, TextField, ActionGroup, ActionButton) remain
`create -t <Type>`.

`--feature` SHALL accept a LIST (`--feature name,vatId,active`) to place several
features in one call; `fill` places all. Features SHALL be referenced by SHORT NAME
resolved against the container's feature source — the full FQN is NOT required (only
to disambiguate). The placeable features SHALL be discoverable via
`update <containerFqn> --schema feature` (each with its roles) and enumerated inline in
`next:`. The result SHALL echo, per placed feature, the **resolved EClass + new FQN +
role**.

#### Scenario: An operation feature placed in a view becomes a button

- **WHEN** the agent runs `update <viewFqn> --add feature --feature <operationFqn>` for an operation `getPlaceableFeatures(view)` offers
- **THEN** the CLI auto-creates an `OperationForm` (a button) bound to that operation
- **AND** if the operation has an input TO the button opens that TO's form as a dialog; otherwise it is a plain button

#### Scenario: A form offers only static operations

- **WHEN** the agent runs `update <formFqn> --schema feature`
- **THEN** only STATIC operations are listed among the operations, as `getPlaceableFeatures(form)` returns

#### Scenario: The same feature auto-selects different EClasses by container

- **WHEN** an attribute feature is placed in a view vs a table
- **THEN** it becomes a `DataField` in the view and a `DataColumn` in the table
- **AND** the agent used the same `--add feature --feature <fqn>` form both times

#### Scenario: --as disambiguates only when the container allows multiple roles

- **WHEN** an attribute is placed in a table as a filter
- **THEN** the agent runs `--add feature --feature <fqn> --as filter` and a `DataFilter` is created
- **AND** without `--as` the default (a `DataColumn`, the first role `getPlacementRoles` returns) is created

#### Scenario: --as selects a non-default role

- **WHEN** an attribute is placed in a table with `--as filter`, and an operation with `--as rowAction`
- **THEN** a `DataFilter` and a row `TableOperation` are created
- **AND** without `--as` the attribute becomes a `DataColumn`, while the operation (several roles offered) fails with exit 2 and a `valid` line of the roles offered

#### Scenario: A list of features is placed in one call by short name

- **WHEN** the agent runs `update <viewFqn> --add feature --feature name,vatId,active`
- **THEN** three widgets are created, features resolved by short name against the view's feature source
- **AND** the result echoes each feature's resolved EClass + new FQN + role

#### Scenario: Placeable features are discoverable

- **WHEN** the agent runs `update <viewFqn> --schema feature`
- **THEN** it lists `getPlaceableFeatures(view)`, each tagged attribute/relation/operation with its roles

#### Scenario: Result echoes the auto-selected type

- **WHEN** an operation feature is placed in a view
- **THEN** the result reports `OperationForm` (the resolved EClass), the new FQN, and the role

### Requirement: --schema describes an element, its valid values and legal operations

`--schema` SHALL describe an element in three levels, creating or changing nothing:
- `create -t <Type> --schema` — the flat per-type field set: type, required/optional,
  default, enum literals, read-only/computed and state-conditional markers, legal parents;
  for a type that is not created directly, its `EsmUtils.getCreationRoute`;
- `create -t <Type> --ns <parentFqn> --schema` — the same, plus `valid:` values for each
  reference field, computed in that context (on an element created by `EsmUtils.create` in a
  step that is undone before the command returns, as `--dry-run` does);
- `update <fqn> --schema` — current values, `valid:` values, and the legal update
  operations (`--set/--unset/--add/--remove/--clear/--move`) for that element.

`--schema <field>` SHALL print the full valid list for one field (inline lists are capped
with `+N more`). Valid values SHALL be `EsmUtils.getCandidateLabels` for that element and
field, in the API's order. When `EsmUtils.getCandidates` is `Optional.empty()` the field takes
a free value and no `valid:` list is shown; when it is present but empty, `valid:` is shown
empty and every value is rejected. The state-conditional marker SHALL be the text of
`EsmUtils.getApplicabilityCondition` (no marker when it is empty); a field SHALL be shown
read-only when `EsmUtils.isFeatureEditable` is false, and `computed` SHALL follow
`EsmUtils.hasDerivedName` / `isNameFallback`. Virtual features (`getVirtualFeatures`) SHALL be
listed like real fields. `--json` SHALL emit `fields[{name,type,required,value,valid[],conditional}]`
and `ops[]`. There is no separate `--candidates` flag.

#### Scenario: Type-level schema
- **WHEN** the agent runs `create -t DataMember --schema`
- **THEN** `memberType` is shown as `enum(STORED|MAPPED|DERIVED|TRANSIENT)` and `getterExpression` as conditional with the text of `getApplicabilityCondition(DataMember, "getterExpression")`

#### Scenario: Context schema lists valid references
- **WHEN** the agent runs `create -t DataColumn --ns <tableFqn> --schema`
- **THEN** it shows the placement route for DataColumn
- **AND WHEN** the agent runs `create -t Unit --ns <measureFqn> --schema`
- **THEN** the `valid:` values equal `getCandidateLabels` of a Unit created under that measure, and the model is unchanged afterwards

#### Scenario: Element schema shows values and legal ops
- **WHEN** the agent runs `update <dataColumnFqn> --schema`
- **THEN** current values, valid values equal to `getCandidateLabels(column, field)`, `name` as computed, and ops without `--add` are shown

### Requirement: Every value is validated against the same valid set before writing

Every `--set`/`--add` value SHALL be checked against the same candidates `--schema` shows,
before any write, in two layers:
- the CLI's lexical layer: no `null` literal (`--set f=null` is an error; `--unset` clears and
  is allowed only where `EsmUtils.isUnsettable`), empty only for string attributes, literals
  converted with the feature's own data type, a reference token resolved by
  `EsmUtils.findCandidateByLabel` or else by an FQN that resolves to one of the candidates
  (FQN normalized or rejected; an ambiguous short name is rejected with the candidates' FQNs);
- the API layer: `EsmUtils.setValue`/`addValue` checks membership in the candidates (which
  already exclude `superTypes` cycles and anything EVL rejects) and the field metadata.
Fields SHALL be taken in command order, each validated against the state the earlier fields of the same command left (so `--set accessType=DERIVED --set getterExpression=…` works) and then written; every failure SHALL be reported and any failure SHALL fail the whole command with nothing written (the step is rolled back). A wrong value SHALL fail with exit 2, an `error`
line naming the field and the value and carrying the API's condition or rejection text when there
is one, a `valid` line with the (capped) valid labels when there are candidates, and a `fix` line
when a runnable command resolves it (otherwise a `why` line); nothing is written. Field names are
the CLI's (e.g. `mapping.target`, `input`, `output`), mapped to the API's feature names internally.

#### Scenario: Wrong reference is rejected with the valid set
- **WHEN** the agent runs `update <columnFqn> --set dataFeature=foo`
- **THEN** stderr shows an `error` line naming `dataFeature` and `foo` and a `valid` line with the (capped) `getCandidateLabels(column, "dataFeature")`, exit 2, nothing written

#### Scenario: Wrong enum literal
- **WHEN** the agent sets `--set memberType=COMPUTED`
- **THEN** it fails listing the literals of `getCandidates(attribute, "memberType")`

#### Scenario: Null, empty and cycles
- **WHEN** the agent runs `--set label=null`, `--set dataType=""` and `--set superTypes=<own subtype>`
- **THEN** each fails with exit 2 and an `error` line, and nothing is written

### Requirement: CLI results are honest and consistent with the model state (field-report fixes)

See `DECISIONS.md` `[44]` and `research/rackinspect-spike.md`. The CLI SHALL:
- run every read, `validate` and `transform` against the in-memory (dirty) model;
- store the base-file hash in the dirty overlay and refuse to load or mutate on mismatch,
  with a `fix` to save-and-rebase or `discard --force`;
- report the failing `save` phase with an exit code that matches what reached disk;
- apply every mutation atomically (two-phase, rollback on any error), list every rejected
  field, never skip a field silently, and print post-mutation validation as `warn`/`error`;
- distinguish null from empty: `--unset <f>` (eUnset), `--set f=""` (empty string, string
  attributes only), `--set f=null` is an error;
- support many-valued references via `--add`, `--remove`, `--clear`, and full replacement `--set f=a,b`;
- include esm2ui + UI EVL in `validate`/`transform` and name the failing constraint, stage and element; esm2ui + UI EVL is expensive (minutes on large models) and SHALL run only in `validate`/`transform` — every mutation runs only the quick local ESM EVL;
- accept a short name or an FQN for `OperationForm.operation`, storing the simple name;
- allow `--set name=` on fallback-name widgets and reject it with a fix on computed-name widgets;
- fail fast with candidates on a missing `-m`, and accept `id:<xmi:id>` wherever an FQN is accepted;
- remove inbound references on `delete --cascade`;
- restart the daemon when the jar version/hash changes (refuse while dirty).

#### Scenario: mutations run only the quick ESM EVL
- **WHEN** any mutation succeeds
- **THEN** only ESM EVL runs on the in-memory model; esm2ui and UI EVL do not run

#### Scenario: expensive validation steps can be skipped
- **WHEN** the agent runs `validate --skip esm2ui,transform`
- **THEN** only ESM EVL runs; the esm2ui/UI EVL and transform dry-run steps are skipped

#### Scenario: validate sees unsaved changes
- **GIVEN** an unsaved mutation that breaks a transform
- **WHEN** the agent runs `validate`
- **THEN** it fails with the stage and element, with a non-zero exit

#### Scenario: stale overlay is refused
- **GIVEN** a `.dirty` overlay whose base hash no longer matches the model file
- **WHEN** any command runs
- **THEN** it exits non-zero with `fix` lines for save-and-rebase or `discard --force`

#### Scenario: failed update changes nothing
- **WHEN** an `update` sets one valid and one invalid field
- **THEN** neither is applied, the exit is non-zero, and the invalid field is named

#### Scenario: null is not empty
- **WHEN** the agent runs `update <fqn> --unset hiddenBy` and `update <fqn> --set label=""`
- **THEN** `hiddenBy` is unset and `label` is the empty string, echoed as `did hiddenBy: unset` and `did label: ""`

### Requirement: Command surface — flat edits primary, GraphQL an equal path, query + graphql reads

(`DECISIONS.md` `[48]`, superseding the engine-only GraphQL of `[36]`.) Element type
SHALL be a parameter (`create -t <Type>`), not one command per type; each type's field
set is discovered via `--schema`. **Connections are typed reference fields** (e.g.
`mapping.target`, `dataFeature`), set like any other field; there is no `connect` verb.

Write (primary; one change per call):
- `create -t <Type> --ns <parentFqn> [-n <name>] [--set <field>=<value>]... [--index|--before|--after]`
- `update <fqn> [--set <field>=<value>]... [--unset <field>]... [--add <field>=<value>]... [--remove <field>=<value>]... [--clear <field>]...` (atomic)
- `delete <fqn> [--cascade] [--dry-run]`
- `move <fqn> (--index|--before|--after)` — reorder within the same parent
- `relocate <fqn> --to <newParentFqn> [--index|--before|--after]` — change parent
- `fill <toFqn> [--pages view,form,table]`

Write (equal path): `graphql` mutations SHALL run through the same recipe runner as the
flat commands and SHALL produce the same model state, result (`created`/`changed`/
`removed`) and errors. A document with several mutations SHALL apply atomically.

Read: `query <model> <Type> [--select] [--where] [--limit] [--offset] [--derived] [--brief]`
on esm/psm/asm/rdbms/ui, and `graphql` queries (cross-model schema, `trace`, Mermaid).
An unknown type, field, argument or operator SHALL be rejected with an `error` line and
a `valid` line and a non-zero exit, never answered with an empty result.

Lifecycle: `save` / `discard [--all] [--force]`, `validate`, `transform`.

All commands share `-m <model>` (required), `--json` and `--dry-run` (mutations).

#### Scenario: Element type is a parameter

- **WHEN** the agent creates any of the 66 element types
- **THEN** it runs `create -t <Type>` and sets that type's fields via `--set`, discovered via `--schema`
- **AND** there is no distinct command per type

#### Scenario: A connection is just a typed field

- **WHEN** the agent maps a TO to its entity
- **THEN** it sets the reference field `--set mapping.target=app::entities::Partner`
- **AND** there is no separate `connect` verb

#### Scenario: Flat and GraphQL mutations behave identically

- **WHEN** the same change is sent once as `update <fqn> --set label=Name` and once as a GraphQL `update` mutation
- **THEN** the resulting model, the result lines and any error are identical

#### Scenario: A multi-mutation GraphQL document is atomic

- **WHEN** a GraphQL document contains three mutations and the third is rejected
- **THEN** none of the three is applied and the error names the failing mutation

#### Scenario: Unknown query operator is rejected, not empty

- **WHEN** the agent queries with an unsupported filter (for example a `!=` or wildcard operator)
- **THEN** the command exits non-zero with an `error` line and a `valid` line listing the supported operators

#### Scenario: Global flags are uniform

- **WHEN** any mutating command is run with `--dry-run`
- **THEN** it validates and reports the effect without changing the model
- **AND** `--json` yields the schema-stable object form for that command

### Requirement: Connections are typed reference fields, validated at call time

The connection-first model SHALL be expressed as **typed reference fields** of the
wizards — not a `connect` verb and not free-text. Setting a reference field IS
making the connection. Each reference field SHALL have a fixed expected
target-type, VALIDATED AT CALL TIME (resolve the FQN against the live model; reject
a type-incompatible or prerequisite-missing target with a 2-part error — before any
write). The reference fields cover the JUDO connection graph: `mapping.target`
(TO->Entity), `dataFeature` (DataField/DataColumn->DataMember), `relationFeature`
(TabularReferenceField/RelationColumn->relation), `binding` (mapped Operation->
entity op), `operation` (OperationForm/TableOperation->Operation), `target`
(Access->TO; Parameter->TO), `principal` (Actor->TO), `access` (MenuItemAccess->
Access). These MAY be set at `create` (inline `--set`) or later via `update --set`.

#### Scenario: A connection is a filled reference field

- **WHEN** the agent runs `create -t TransferObjectType --ns app::svc -n Partner --set mapping.target=app::entities::Partner`
- **THEN** the TO is mapped to the entity (the connection) with no separate verb

#### Scenario: Type-incompatible reference is rejected at call time

- **WHEN** the agent sets `--set dataFeature=<a View fqn>` on a DataColumn
- **THEN** the command fails with a 2-part error (target is not a DataMember) and nothing is written

#### Scenario: Inspect an element

- **WHEN** the agent runs `query esm DataMember --where memberType=DERIVED` or the equivalent GraphQL query
- **THEN** it gets the same listing either way

### Requirement: fill populates a TO's pages from its members

`fill <toFqn> [--pages view,form,table]` SHALL auto-populate the named pages
(default all) from the TO's members via `EsmUtils.addFeaturesToRepresentations(to,
Set<PageKind>)`. Because that function skips pages that do not exist, each selected page
that does not yet exist SHALL be created first (`addView` / `addForm` / `addTable`, as
`addAllPages` names them); pages not selected SHALL be neither created nor changed. `fill`
SHALL be idempotent: members already placed SHALL NOT be duplicated.

#### Scenario: Fill creates and populates missing pages

- **GIVEN** a mapped TO with attributes and no pages
- **WHEN** the agent runs `fill <toFqn>`
- **THEN** the view/form/table are created and populated from the members
- **AND** re-running `fill` adds nothing (idempotent)

#### Scenario: Fill a single page

- **GIVEN** a TO with no pages
- **WHEN** the agent runs `fill <inputToFqn> --pages form`
- **THEN** only the form is created and populated; no view or table exists afterwards

#### Scenario: A field enabled by an earlier field of the same command
- **WHEN** the agent runs `create -t Access --ns <actor> --set target=<to> --set accessType=DERIVED --set getterExpression=<expr>`
- **THEN** the access is created DERIVED with the getter expression, exit 0

### Requirement: Dirty-state session with save and discard

Mutations SHALL apply to an in-memory model owned by `EsmEditingSession` and be tracked as
dirty until persisted. `save` SHALL write all pending mutations to the model file, report the
`EsmModelCompare` summary, then flush the session. If serializing or writing fails, the session
SHALL remain dirty and the failing phase SHALL be reported. The CLI never runs git. `discard` SHALL revert unsaved mutations (`--all` to reset,
`--from` to reload derived models from a path, `--force` to skip confirmation). A read or
mutation SHALL operate on the current in-memory (possibly dirty) state. No transaction journal
or Edapt history SHALL be persisted.

#### Scenario: Save persists pending mutations

- **GIVEN** several create/update commands have run without saving
- **WHEN** the agent runs `save`
- **THEN** the model file is written, the EMF Compare change summary is printed, the session is
  flushed, and no git command is run

#### Scenario: Discard reverts unsaved work

- **WHEN** the agent runs `discard --all --force`
- **THEN** the in-memory model returns to the last saved state and pending mutations are dropped

### Requirement: Every EsmUtils edit is visible in the mutation result

Writes SHALL go through `EsmUtils.setValue` / `addValue` / `removeValue`. Every `EditResult.changes` entry, follow-on changes included, SHALL appear in the diff-based result (output and `--json` unchanged). A rejection SHALL NOT surface as an exception: the CLI SHALL try every field, print one `error <field>: <rejection>` line per rejection, roll back the step and exit 2.

#### Scenario: Follow-on change is reported
- **WHEN** the agent sets `memberType=DERIVED` on a required attribute
- **THEN** the result's `changed` entries contain `memberType` and the follow-on `required` change that `EditResult.changes` lists

#### Scenario: Two rejected fields are both named
- **WHEN** the agent runs `update <attrFqn> --set getterExpression=x --set dataType=nope` on a `STORED` attribute
- **THEN** two `error` lines are printed, the first containing `getApplicabilityCondition(DataMember, "getterExpression")`, the exit is 2 and the model is byte-identical to before

#### Scenario: Designer-impossible writes are rejected
- **WHEN** the agent changes the operation of a table action, or sets any field reached through an `Inherited*Reference`
- **THEN** the write fails with exit 2 and the API's rejection text, nothing written

### Requirement: create, rename and relocate refuse a name already taken in the container
`create`, `update --set name=`, `relocate` and their GraphQL equivalents SHALL refuse a name that
another named element in the target container already has, as decided by judo-meta-esm's
`EsmUtils.isUniqueName` (case-insensitive). The step SHALL write nothing, exit 2, and name the
name and the container it is already used in.

#### Scenario: Second create with the same name
- **GIVEN** a member `code` exists in entity `Scratch`
- **WHEN** the agent creates another member `code` in `Scratch`
- **THEN** the exit is 2, the error names `code` and `Scratch`, and the model is unchanged

#### Scenario: Case-insensitive clash
- **GIVEN** a member `code` exists in `Scratch`
- **WHEN** the agent creates `Code` in `Scratch`
- **THEN** the create is refused

#### Scenario: Rename onto an existing name
- **GIVEN** members `code` and `label` exist in `Scratch`
- **WHEN** the agent renames `label` to `code`
- **THEN** the exit is 2 and nothing changes

#### Scenario: Relocate into a container that has the name
- **GIVEN** `Scratch` and `Other` each have a member `code`
- **WHEN** the agent relocates `Other`'s `code` into `Scratch`
- **THEN** the exit is 2 and both members stay where they were

#### Scenario: Mapped member created twice
- **GIVEN** a mapped transfer object that `create` filled with mapped member `title`
- **WHEN** the agent creates mapped member `title` in it again
- **THEN** the create is refused

### Requirement: An exact FQN that matches several elements is ambiguous
When an exact FQN given to a write command (`update`, `delete`, `move`, `relocate`, `fill`,
`split`, a GraphQL mutation) matches more than one element, the command SHALL NOT pick one. It
SHALL exit 2 with an `ambiguous` error that lists each candidate's `id:<xmi:id>`. The `id:` form
SHALL select exactly one element.

#### Scenario: Write on a duplicated FQN
- **GIVEN** a model loaded from disk with two members `code` in `Scratch`
- **WHEN** the agent runs `update`, `delete`, `move` or `relocate` on `Scratch.code`
- **THEN** each exits 2, lists both `id:` values, and neither member changes

#### Scenario: id selector picks one
- **GIVEN** the same model
- **WHEN** the agent runs `update id:<second xmi:id> --set required=true`
- **THEN** only the second member changes

### Requirement: move reports the moved element and its new position
`move` SHALL report the element given on the command line with its index before and after the
move. It SHALL NOT report siblings whose index changed only as a side effect. The GraphQL move
result SHALL carry the previous index as a field.

#### Scenario: Move to the end
- **GIVEN** a containment list `[c1, c2, c3]`
- **WHEN** the agent runs `move <parent>::c1 --index 2`
- **THEN** the output names `c1` with index 0 -> 2, and does not name `c2` or `c3`

#### Scenario: No-op move
- **WHEN** the agent moves an element to its current index
- **THEN** the output says the element is unchanged at that index

### Requirement: Deprecated options warn
A deprecated option that is still accepted SHALL print `warn <option> is deprecated: <reason>`
on stderr and keep the current behavior.

#### Scenario: validate --strict
- **WHEN** the agent runs `validate --strict`
- **THEN** stderr contains `warn --strict is deprecated` and the exit code is the same as `validate` without it
