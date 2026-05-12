# graphql-mutations Specification

## Purpose
TBD - created by archiving change add-mutation-element-return. Update Purpose after archive.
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

### Requirement: MoveUp and MoveDown mutations

The system SHALL expose two thin-wrapper mutations for relative repositioning:

```graphql
moveUp(fqn: String!): MutationResult
moveDown(fqn: String!): MutationResult
```

Both SHALL operate on an element within its current parent's containment list. `moveUp` SHALL move the element one position toward index 0; `moveDown` SHALL move it one position toward `size-1`. At the boundary (`moveUp` at index 0, `moveDown` at index `size-1`), the mutation SHALL return `success: true` as a no-op with the unchanged `index`; it SHALL NOT propagate the `ArrayIndexOutOfBoundsException` that EMF's `BasicEList.move(-1, e)` would otherwise throw.

#### Scenario: moveUp moves one position toward index 0

- **GIVEN** a `Group` containing `[c1, c2, c3]`
- **WHEN** the client executes `mutation { moveUp(fqn: "M::services::P::G::c3") { index } }`
- **THEN** the response has `index: 1`
- **AND** the parent's `components` order is `[c1, c3, c2]`

#### Scenario: moveDown moves one position toward end

- **GIVEN** a `Group` containing `[c1, c2, c3]`
- **WHEN** the client executes `mutation { moveDown(fqn: "M::services::P::G::c1") { index } }`
- **THEN** the response has `index: 1`
- **AND** the parent's `components` order is `[c2, c1, c3]`

#### Scenario: moveUp at index 0 is a no-op

- **GIVEN** a `Group` containing `[c1, c2, c3]`
- **WHEN** the client executes `mutation { moveUp(fqn: "M::services::P::G::c1") { success index } }`
- **THEN** the response has `success: true` and `index: 0`
- **AND** the parent's `components` order is unchanged

#### Scenario: moveDown at last index is a no-op

- **GIVEN** a `Group` containing `[c1, c2, c3]`
- **WHEN** the client executes `mutation { moveDown(fqn: "M::services::P::G::c3") { success index } }`
- **THEN** the response has `success: true` and `index: 2`
- **AND** the parent's `components` order is unchanged

### Requirement: Move operations reuse metamodel-native EOperations when available

When the element's EClass declares both `moveUp()` and `moveDown()` no-arg EOperations (returning a compatible type), the CLI's `move`, `moveUp`, and `moveDown` mutations SHALL invoke those EOperations via `EObject.eInvoke()` rather than calling `EList.move(...)` directly. This guarantees the CLI's reorder semantics are identical to those exercised by the Sirius Designer's context-menu actions, including any non-obvious side effects encoded in the EOperation bodies (e.g., the `MenuItem` cross-group jump documented at `models/judo-meta-esm/model/model/esm.genmodel:1080-1081`).

For `move(input: { index | before | after })` on a reuse-eligible EClass, the implementation SHALL compute `delta = targetIndex - currentIndex` and chain `delta` calls to `moveDown()` (if positive) or `-delta` calls to `moveUp()` (if negative). The intermediate EMF notifications produced by each chained call SHALL fire — clients that need batched notifications must use their own batching mechanism.

The reuse path SHALL apply to (per `esm.genmodel`):
- `Component` — `Container.components`, `SwitchView.tabs`, `ActionGroup.actions`
- `Column` — `Tabular.columns`
- `Filter` — `Tabular.filters`
- `MenuItem` — `ActorType.menuItems`, `MenuItemGroup.menuItems`
- `DataFeature` — `Class.attributes`
- `RelationFeature` — `Class.relations`
- `Operation` — `TransferObjectType.operations`

For EClasses that do not declare `moveUp`/`moveDown` (notably `Parameter` on `Operation.faults` and `EnumerationMember` on `EnumerationType.members`), the CLI SHALL fall back to `((EList<EObject>) parent.eGet(ref)).move(targetIndex, element)` directly. When a future `judo-meta-esm` release adds native `moveUp`/`moveDown` to those EClasses, the CLI implementation SHALL transparently switch to the reuse path without code changes.

#### Scenario: Column move uses metamodel-native moveDown

- **GIVEN** a `Tabular` at fqn `M::services::S::T` containing columns
  `[col1, col2, col3]`
- **AND** the `Column` EClass declares `moveDown()` at `esm.ecore:783`
- **WHEN** the client executes
  `mutation { moveDown(fqn: "M::services::S::T::col1") { index } }`
- **THEN** the implementation invokes `col1.eInvoke(moveDown, emptyEList)`
  (the `Column.moveDown` EOperation defined in `esm.genmodel:923`), not
  `tabular.getColumns().move(1, col1)` directly
- **AND** the response has `index: 1`
- **AND** the parent's `columns` order is `[col2, col1, col3]`

#### Scenario: MenuItem moveUp at top of group jumps to previous outer sibling

- **GIVEN** an `ActorType` whose `menuItems` is `[A, G[B, C], D]` where
  `G` is a `MenuItemGroup` containing items `B` and `C`
- **WHEN** the client executes `mutation { moveUp(fqn: "M::Actor::B") { index } }`
- **THEN** the `MenuItem.moveUp` EOperation is invoked
  (`esm.genmodel:1080-1081`), which detects `B`'s position at the top of
  `G.menuItems` and jumps `B` *out* of `G` to the position before `G` in the
  outer `ActorType.menuItems` list
- **AND** the response has an `index` reflecting `B`'s new position in its
  *new* containing list (the outer `ActorType.menuItems`)
- **AND** the final structure is `ActorType.menuItems = [A, B, G[C], D]`

#### Scenario: Move on Parameter falls back to EList.move

- **GIVEN** an `Operation` at fqn `M::ops::Op` with
  `faults = [validation, notFound, conflict]`
- **AND** the `Parameter` EClass does NOT declare `moveUp`/`moveDown`
  (confirmed absent from `esm.ecore`)
- **WHEN** the client executes
  `mutation { move(fqn: "M::ops::Op/faults[conflict]", input: { index: 0 }) { index } }`
- **THEN** the implementation invokes
  `((EList<Parameter>) operation.eGet(opFaultsRef)).move(0, conflict)`
  directly (no EOperation call), because `lookupMoveOperation(Parameter.eClass)`
  returns empty
- **AND** the response has `index: 0`
- **AND** `operation.getFaults()` order is `[conflict, validation, notFound]`

#### Scenario: Absolute move via chained moveDown calls

- **GIVEN** a `Tabular` containing columns `[col1, col2, col3, col4]`
- **WHEN** the client executes
  `mutation { move(fqn: "M::services::S::T::col1", input: { index: 3 }) { index } }`
- **THEN** the implementation invokes `col1.eInvoke(moveDown, emptyEList)`
  three times (delta = 3 - 0 = +3)
- **AND** the response has `index: 3`
- **AND** the parent's `columns` order is `[col2, col3, col4, col1]`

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
