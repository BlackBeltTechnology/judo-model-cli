# graphql-mutations spec delta

> Living delta. Requirements are added as wizards are designed. Marked
> draft-evolving; not ready to implement.

## ADDED Requirements

### Requirement: Wizards exist only for standalone Designer model elements

The system SHALL expose a create wizard ONLY for elements that the Designer can
create as standalone tree/diagram nodes (Package, EntityType, TransferObjectType,
EnumerationType, ActorType, Annotation). Elements that the Designer creates only
via a parent's "New >" submenu (Attribute, Relation, Operation, Query,
EnumMember, DataField, DataColumn, DataFilter, OperationForm, View/Form/Table)
SHALL NOT have standalone create wizards. The system SHALL NOT allow creating such
a nested element with no owner.

#### Scenario: No standalone attribute creation

- **WHEN** a client attempts to create a bare `attribute` with no owning entity/TO
- **THEN** the operation SHALL fail with guidance to either include the attribute
  in an entity/TO wizard or add it via `update <ownerFqn>`

### Requirement: Nested elements are supplied inline or added via update

The system SHALL accept nested elements (attributes, relations, operations,
queries, enum members, UI fields/columns) in two ways only: (a) inline within the
owning wizard's input at first creation, or (b) appended later via
`update <parentFqn>` add-shapes. Both paths SHALL produce identical auto-wiring
by delegating to the same `EsmUtils` adder (e.g. `createAttribute`,
`createOperation`, `createTwoWayRelation`).

#### Scenario: Attribute created inline with its entity

- **WHEN** the client creates `entity { name:"User", attributes:[{ name:"email", dataType:"M::types::String" }] }`
- **THEN** the entity is created with its self-`Mapping` and the `email` attribute nested inside it
- **AND** `created` includes the entity FQN, the mapping FQN, and the attribute FQN

#### Scenario: Attribute added later via update

- **GIVEN** an existing `M::entities::User`
- **WHEN** the client runs `update("M::entities::User", { add:{ attributes:[{ name:"phone", dataType:"M::types::String" }] } })`
- **THEN** a new attribute is appended to `User` with full auto-wiring
- **AND** the result lists the new attribute FQN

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
the Eclipse Designer uses (via the `ModelMutator` seam), so an agent inherits the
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
  `AttributeBinding`s for every entity attribute (`Services.addTransferObjectType`).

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

### Requirement: Reordering respects EMF append-only list semantics

The system SHALL realize ordered-child reordering correctly even though creating a
child via the EMF pipeline appends to the end of the containing `EList`. A `move`
or `relocate` to an explicit `index`/`before`/`after` SHALL perform a true reorder
through the `ModelMutator` seam; where the underlying pipeline cannot reorder in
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

### Requirement: View/Form/Table are created and filled by dedicated UI wizards

The entity/TO wizard SHALL NOT accept `generate*` page booleans (those only
produced empty shells). View/Form/Table SHALL be created by dedicated UI wizards
(`create view|form|table <toFqn>`) that create the page AND populate it (see the
UI wizard requirements). The entity/TO wizard result SHALL list
`create view|form|table <toFqn>` in `nextActions`. Page creation SHALL use the
Designer naming convention (`<Name>_View_Edit`, `<Name>_Form`, `<Name>_Table`) and
be idempotent (fill the existing page; never duplicate).

#### Scenario: TO wizard does not auto-create pages

- **GIVEN** the client creates `transferObject { name:"Order" }` in `M::svc`
- **THEN** no view/form/table is created
- **AND** `nextActions` includes `create view M::svc::Order`, `create form M::svc::Order`, `create table M::svc::Order`

#### Scenario: UI wizard fills the page it creates

- **WHEN** the client runs `create view M::svc::Order { fill: ALL }`
- **THEN** `M::svc::Order::Order_View_Edit` is created with one DataField per mappable feature, in feature order
- **AND** re-running against the existing page fills it without duplicating the page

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

### Requirement: UI wizards create and fill view/form/table with a fill strategy

Each UI wizard (`create view|form|table <toFqn>`) SHALL accept a fill strategy:
`ALL` (one widget/column per mappable feature, in feature order), an explicit
feature list (named features in the given order), or an explicit nested widget
tree (`components[]` with groups/tabs/fields/actions). The table wizard SHALL
accept `columns[]`, `relationColumns[]`, `filters[]`, `rowActions[]`,
`tableActions[]`, `bulkActions[]`. The wizard SHALL return the page FQN plus every
created widget FQN in `created`.

#### Scenario: Explicit grouped view layout

- **WHEN** the client runs `create view M::svc::Order { components:[ { group:{ label:"Header", components:[ {dataField:{feature:"orderNo"}} ] } } ] }`
- **THEN** the view contains a Group labeled "Header" with a nested DataField bound to `orderNo`
- **AND** `created` lists the view, the group, and the field FQNs

#### Scenario: Generate UI later via update

- **GIVEN** an existing `M::svc::Order` with no pages
- **WHEN** the client runs `update("M::svc::Order", { generateUi:{ view:true, table:true } })`
- **THEN** the view and table are created idempotently (reused if already present)

### Requirement: Every wizard supports a --schema flag

Every create wizard and every `update` add-shape SHALL support a `--schema` flag
(or equivalent `schema` query) that returns the FULL input format as a fillable
JSON skeleton, including all nested template shapes, with per-field type hints and
required/optional markers. When `--schema` is supplied, no element SHALL be
created or modified. The schema SHALL be generated from the wizard's declared
field model so it cannot drift from what the wizard accepts.

#### Scenario: Schema surfaces nested templates

- **WHEN** the client runs `create entity --schema`
- **THEN** the response is a JSON skeleton with `name`, `abstract`, and the nested
  `attributes[]`, `relations[]`, `operations[]` templates and `generate*` booleans
- **AND** each field carries a type hint and required/optional marker
- **AND** no model element is created

### Requirement: Wizard result is pragmatic and lists next actions

Every wizard/update result SHALL return: a `status` (`DONE`/`FAILED`), the primary
`fqn`, a `created` array (primary + every auto-generated child, each with `role`,
`fqn`, `type`), a one-line `message` on failure, and a `nextActions` list of
commands callable with the produced FQN (e.g. `update`, `query`, `trace`, `move`,
`delete`), each with a short hint. `nextActions` SHALL be derived from the
element's type (e.g. `trace` only for mappable types; `move` only for children of
multi-valued containments).

#### Scenario: Result lists trace and update for a mapped entity

- **WHEN** the client creates `entity { name:"User" }` in `M::entities`
- **THEN** the result has `status: DONE` and `fqn: M::entities::User`
- **AND** `created` includes the EntityType FQN and its self-`Mapping` FQN
- **AND** `nextActions` includes `trace M::entities::User`, `update M::entities::User`, `query`, and `delete`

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
not usable and SHALL list `update <actorFqn>` (set principal) in `nextActions`.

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
- **AND** `nextActions` includes `update M::…::Actor` to set the principal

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

### Requirement: Next-step output is runnable commands in a hybrid, parseable format

The guiding output SHALL be designed for an LLM agent invoking the CLI over bash
and reading stdout (grounded in web research on agent-CLI UX; see `DECISIONS.md`).
Each next-step SHALL be emitted as a **runnable `judo-cli` command**, not prose or
a link. The CLI SHALL resolve every identity it already knows (the `-m` model, the
parent `--ns` FQN, the verb, and `-t` type) and SHALL leave a placeholder ONLY for
the genuine decision parameter (e.g. which feature/value/target), enumerating the
legal options inline when the candidate set is small. Re-typing of FQNs by the
agent SHALL NOT be required (FQNs are long and may be duplicated).

All output SHALL be **plain ASCII** — no Unicode glyphs/emoji/box-drawing — because
non-ASCII markers cost extra tokens, tokenize unpredictably, can render invisibly
in some agents, and can corrupt JSON serialization (web-research-grounded; see
`DECISIONS.md`). Cardinality SHALL be the ASCII labels `MUST` / `OPT` / `PICK`.

The DEFAULT output SHALL be simultaneously human-readable and machine-parseable:
each next line is one stable-ordered, whitespace-delimited record
`<MUST|OPT|PICK> <short-why> <command>`. A strict `--json` mode SHALL emit the
same data as a schema-stable object with a `nextActions` array of
`{ cardinality, why, command, decision:{param,options} }`. `--verbose` SHALL add
per-step rationale and a doc citation; `--no-next` SHALL suppress the block.

#### Scenario: Next-step prints a runnable command with the identity resolved

- **WHEN** a `DataColumn` is created on a table that still needs more columns
- **THEN** a next line prints `judo-cli -m $M create -t DataColumn --ns <tableFqn> --set dataFeature=<…>` with the table FQN already filled in
- **AND** the `<…>` placeholder lists the owning TO's attribute options inline

#### Scenario: Default output is both human-readable and parseable

- **WHEN** any mutation prints its next block in the default mode
- **THEN** each next line is one whitespace-delimited record `<glyph> <why> <command>` in a stable order
- **AND** `--json` emits the same steps as `nextActions[{cardinality,why,command,decision}]`

#### Scenario: Agent is not required to re-type FQNs

- **WHEN** the next-step targets a parent element
- **THEN** the parent FQN is pre-resolved in the printed command
- **AND** the only value the agent supplies is the genuine decision parameter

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
transfer object" action, which auto-selects the EClass from (container kind ×
feature kind). The command SHALL be `update <containerFqn> --add feature --feature
<featureFqn> [--as <role>]` (and `fill` for all features at once). The CLI SHALL
derive the EClass: in a **Container** (view/form/group) attribute->`DataField`,
relation->`TabularReferenceField`, operation->`OperationForm` (the "button"); in a
**Tabular** (table / tabular-reference) attribute->`DataColumn`,
relation->`RelationColumn`, operation->`TableOperation`. `--as` SHALL be required
only to disambiguate roles a container allows for the same feature kind
(`--as column|filter` for a table attribute; `--as rowAction|tableAction|bulkAction`
for a table operation). The agent SHALL NOT need to know or name these seven widget
EClasses (DataField, DataColumn, DataFilter, RelationColumn, TabularReferenceField,
OperationForm, TableOperation). Non-feature widgets (Group, TabBar, Stepper,
Divider, Icon, TextField, ActionGroup, ActionButton) remain `create -t <Type>`.

`--feature` SHALL accept a LIST (`--feature name,vatId,active`) to place several
features in one call (mirroring the Designer's multi-select); `fill` places all.
Features SHALL be referenced by SHORT NAME resolved against the container's
feature-source TO (the owning TO, or the relation's target TO for an embedded
table) — the full FQN is NOT required (only to disambiguate). The placeable
features SHALL be discoverable via `show <containerFqn> --candidates feature` (the
TO's members not yet placed) and enumerated inline in `next:`. Because the EClass
is auto-selected, the result SHALL echo, per placed feature, the **resolved
EClass + new FQN + role** so the agent knows what was created.

#### Scenario: An operation feature placed in a view becomes a button

- **WHEN** the agent runs `update <viewFqn> --add feature --feature <operationFqn>`
- **THEN** the CLI auto-creates an `OperationForm` (a button) bound to that operation
- **AND** if the operation has an input TO the button opens that TO's form as a dialog; otherwise it is a plain button

#### Scenario: The same feature auto-selects different EClasses by container

- **WHEN** an attribute feature is placed in a view vs a table
- **THEN** it becomes a `DataField` in the view and a `DataColumn` in the table
- **AND** the agent used the same `--add feature --feature <fqn>` form both times

#### Scenario: --as disambiguates only when the container allows multiple roles

- **WHEN** an attribute is placed in a table as a filter
- **THEN** the agent runs `--add feature --feature <fqn> --as filter` and a `DataFilter` is created
- **AND** without `--as` the default (a `DataColumn`) is created

#### Scenario: A list of features is placed in one call by short name

- **WHEN** the agent runs `update <viewFqn> --add feature --feature name,vatId,active`
- **THEN** three widgets are created, features resolved by short name against the view's TO
- **AND** the result echoes each feature's resolved EClass + new FQN + role

#### Scenario: Placeable features are discoverable

- **WHEN** the agent runs `show <viewFqn> --candidates feature`
- **THEN** it lists the owning TO's members not yet placed, each tagged attribute/relation/operation

#### Scenario: Result echoes the auto-selected type

- **WHEN** an operation feature is placed in a view
- **THEN** the result reports `OperationForm` (the resolved EClass), the new FQN, and the role (button/dialog)

### Requirement: Available values per field are discoverable (the Designer's dropdowns and pickers)

The CLI SHALL make the valid entries for each wizard field discoverable, mirroring
the Designer's dropdowns and reference-pickers, so the agent knows what it can fill:
- **Closed-enum fields** (e.g. `memberType`, `operationType`, `cardinality`,
  `rangeType`, `claimType`, `accessType`, widget variants) — `--schema` SHALL list
  the allowed literals inline (from the metamodel enum).
- **Reference fields** (e.g. `dataType`, `mapping.target`, `dataFeature`,
  `relationFeature`, `operation`, `binding`, `target`, `principal`) — `--schema`
  SHALL declare the expected target type, and the candidate INSTANCES SHALL be
  listable in context: globally via `show --type <T> [--where] [--ns]`, and
  context-scoped via `--candidates <field>` on `create`/`update` (e.g. a
  DataColumn's `dataFeature` candidates are the owning TO's DataMembers; an embedded
  table's `operation` candidates are the relation's TARGET TO operations).
- **Small candidate sets** SHALL be enumerated INLINE in the next-step decision
  placeholder (e.g. `--set operation=<toggleActive|approve>`).
- Setting a value outside the valid set SHALL fail with a 2-part error that lists
  the valid literals (enums) or the picker command (references), changing nothing.

The candidate scope per reference field SHALL be deterministic: `dataType`->Types;
`mapping.target`/`binding`-owner->EntityType (binding->ops of the mapped entity);
`dataFeature`/`relationFeature`->members of the owning TO; `operation`->operations
of the owning TO (or the relation's target TO inside an embedded table);
`target`/`principal`->TransferObjectTypes.

#### Scenario: Enum field lists its literals in the schema

- **WHEN** the agent runs `create -t DataMember --schema`
- **THEN** `memberType` is shown as `enum(STORED|MAPPED|DERIVED|TRANSIENT)`

#### Scenario: Reference field candidates are listed by a context picker

- **WHEN** the agent runs `create -t DataColumn --ns <tableFqn> --candidates dataFeature`
- **THEN** the CLI lists the owning TO's DataMembers as the valid entries

#### Scenario: Invalid value fails with the valid set

- **WHEN** the agent sets `--set memberType=COMPUTED`
- **THEN** the command fails with an error listing the allowed literals and nothing is written

#### Scenario: Small candidate sets are enumerated inline in next-steps

- **WHEN** a next-step needs a decision with few options
- **THEN** the printed command lists them inline (e.g. `--set operation=<toggleActive|approve>`)

### Requirement: The guided loop is self-sufficient; schema/candidates are bootstrap + fallback

The `next:` returns SHALL be self-sufficient: each printed command SHALL already
carry the required fields and, where the set is small, the candidate values inline,
so an agent following the guided path does NOT need a `--schema` or `--candidates`
lookup per step. `--schema`/`--candidates` SHALL therefore be **on-demand**: read
once at bootstrap to learn the grammar, and thereafter only when the agent leaves
the guided path, encounters a type for the first time, or needs the full option
list for a field with many candidates. The CLI SHALL NOT require polling `--schema`
in the steady state.

#### Scenario: Following the guided path needs no schema lookup

- **GIVEN** a mutation result with a `next:` block
- **WHEN** the agent runs the top `MUST` command verbatim
- **THEN** it succeeds without a preceding `--schema`/`--candidates` call (fields and small candidate sets were already in the command)

#### Scenario: Schema is a just-in-time fallback for a new type

- **WHEN** the agent meets a type/field whose form it has not used and the inline info is insufficient
- **THEN** it queries `--schema <Type>` / `--candidates <field>` once, then resumes the guided loop
- **AND** does not re-query schema for subsequent guided steps

### Requirement: Fill-only command surface with per-type typed wizards

(Research-driven — see `DECISIONS.md` “fill-only wizard surface”.) The agent SHALL
NEVER author a query language (no LLM-written GraphQL). The only input is **filling
typed fields** of a per-type **wizard** — the typed input schema behind
`create -t <Type>` (one `create`, type is a parameter; the wizard is discovered via
`--schema`), NOT one command per type. **Connections are typed reference fields**
of the wizard (e.g. `mapping.target`, `dataFeature`), filled like any other field —
there is no separate `connect` verb. Fields SHALL be flat; nested children are
shallow sub-objects or built incrementally with `update`.

GraphQL SHALL be the **internal engine only** (what wizards compile to). A
`graphql` command MAY exist for human/debug use but is NOT part of the agent
surface and SHALL NOT be required to author or read the model.

All commands share global options `-m <model>` (required), `--json`, `--no-next`,
`--verbose`, `--dry-run` (mutations). Self-describing via `--help` / `--schema`.

Write (fill typed wizard fields; flat flags over bash, or a JSON payload via
stdin/`--file`; never inline free-text):
- `create -t <Type> [-n <name>] [--ns <parentFqn>] [--set <field>=<value>]... [--index|--before|--after] [--file <path>|-]` (reference fields like `--set mapping.target=<fqn>` ARE the connections)
- `update <fqn> [--set <field>=<value>]... [--unset <field>]... [--add <childType> --set ...] [--remove <childFqn>] [--move <childFqn> (--index|--before|--after)] [--sort <by>] [--split <childFqn> <H|V>]` (operation-bag, atomic)
- `delete <fqn> [--cascade] [--dry-run] [--yes]`
- `move <fqn> (--index|--before|--after)` — reorder within the SAME parent
- `relocate <fqn> --to <newParentFqn> [--index|--before|--after]` — change parent (kept DISTINCT from `move` per naming discipline)
- `fill <toFqn> [--pages view,form,table]` — bulk auto-populate (high-value domain verb)

Read (typed; ONE read verb with formats; next-steps + model-health embed in every
result, so there is NO separate `next`/`status`/`list`/`members` command):
- `show [<fqn>|--type <Type>] [--format tree|json|members|status] [--ns <fqn>] [--where k=v]` — inspect one element, list a type (`--type`+`--where`), a container's members (`--format members`), or the full drift guard (`--format status`)

Lifecycle:
- `apply --file <judo-dsl|-> [--dry-run]` — OPTIONAL declarative bulk mode (Prisma/JDL/Hasura-style desired-state reconcile) for scaffolding; complements the incremental wizards
- `save` / `discard [--all] [--from <path>] [--force]`

Ideal high-reliability surface (optional): an MCP wrapper exposing `create` as one
tool whose input is a **discriminated-union JSON schema keyed by `type`**, so the
model fills a constrained-decoded form (one tool, not 85).

#### Scenario: Element type is a parameter; input is a filled wizard

- **WHEN** the agent creates any of the 66 element types
- **THEN** it runs `create -t <Type>` and fills that type's wizard fields (via `--set` flags or a JSON payload), discovered via `--schema`
- **AND** there is no distinct command per type and no GraphQL is authored

#### Scenario: A connection is just a typed field

- **WHEN** the agent maps a TO to its entity
- **THEN** it fills the reference field `--set mapping.target=app::entities::Partner` on the TO wizard
- **AND** there is no separate `connect` verb

#### Scenario: GraphQL is not on the agent surface

- **WHEN** the agent authors or inspects the model
- **THEN** it uses wizards and `show`, never an LLM-written GraphQL string
- **AND** any `graphql` command is human/debug only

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

#### Scenario: Inspect without authoring GraphQL

- **WHEN** the agent runs `show app::svc::Partner` or `show --type DataMember --where memberType=DERIVED`
- **THEN** it gets the element/listing without writing a GraphQL query

### Requirement: fill populates a TO's pages from its members

`fill <toFqn> [--pages view,form,table]` SHALL auto-populate the named pages
(default all) from the TO's members — a DataField per attribute (view/form),
DataColumn+DataFilter per attribute (table), TabularReferenceField per non-query
relation, and an OperationForm per operation — mirroring
`EsmUtils.addFeaturesToRepresentations`. Pages that do not yet exist SHALL be
created first (as `addAllPages`). `fill` SHALL be idempotent: members already
placed SHALL NOT be duplicated.

#### Scenario: Fill creates and populates missing pages

- **GIVEN** a mapped TO with attributes and no pages
- **WHEN** the agent runs `fill <toFqn>`
- **THEN** the view/form/table are created and populated from the members
- **AND** re-running `fill` adds nothing (idempotent)

#### Scenario: Fill a single page

- **WHEN** the agent runs `fill <inputToFqn> --pages form`
- **THEN** only the form is created/populated (the operation dialog)

### Requirement: Dirty-state session with save and discard

Mutations SHALL apply to an in-memory model and be tracked as dirty until
persisted. `save` SHALL write all pending mutations to the model file and report
the count. `discard` SHALL revert unsaved mutations (`--all` to reset, `--from`
to reload derived models from a path, `--force` to skip confirmation). A read or
mutation SHALL operate on the current in-memory (possibly dirty) state. The drift
guard's goal stack SHALL persist across invocations in the dirty-state area.

#### Scenario: Save persists pending mutations

- **GIVEN** several create/update commands have run without saving
- **WHEN** the agent runs `save`
- **THEN** the model file is written and the result reports the number of changes

#### Scenario: Discard reverts unsaved work

- **WHEN** the agent runs `discard --all --force`
- **THEN** the in-memory model returns to the last saved state and pending mutations are dropped

### Requirement: Mutations emit deterministic next-step suggestions

Every mutation result SHALL be able to carry a next-step suggestion block,
controlled by a switch (`--next` to force on, `--no-next` to suppress; default on
for interactive/agent use, off when output is piped). Suggestions SHALL be a pure
deterministic function of (element type + child element types) — no heuristics — so
the same element always yields the same suggestions.

Suggestions SHALL be two-tier: Tier-1 is a minimal one-line verb menu plus an
expand command; Tier-2 (`next <verb> <fqn>`) is a full, copy-paste-ready,
slot-factored template. A capability view (`next --members <fqn>`) SHALL list the
verbs applicable to each member (attribute/relation/operation), derived from its
type. Suggestion lists SHALL factor the command frame: the template appears once
with a placeholder slot and candidate values are enumerated once — the frame SHALL
NOT be repeated per candidate.

#### Scenario: Tier-1 verb menu after creating a TO

- **WHEN** the client runs `create transferObject { name:"Person", attributes:[…] } --next`
- **THEN** the result includes a one-line `next` menu listing `view`, `form`, `table`, `+attr`, `+op`, `+rel`
- **AND** an expand hint `judo-cli next <verb> App::svc::Person`

#### Scenario: Tier-2 expansion lists mappable features once, frame not repeated

- **GIVEN** a TO `App::svc::Person` with attributes `age, name, email`
- **WHEN** the client runs `judo-cli next view App::svc::Person`
- **THEN** the response shows the `create view` template once with a `dataField{feature:$A}` slot
- **AND** `$A` enumerates `age`, `name`, `email` once
- **AND** the `create view` frame is NOT repeated per attribute

#### Scenario: Capability map lists verbs per member by type

- **WHEN** the client runs `judo-cli next --members App::svc::Person`
- **THEN** each attribute lists its applicable verbs (e.g. String → field, column, filter; Binary → field only)
- **AND** each relation lists reference/column verbs and each operation lists operationForm/button/action verbs

#### Scenario: Suppressed for scripts

- **WHEN** the client runs a mutation with `--no-next` (or output is piped)
- **THEN** no suggestion block is emitted

### Requirement: Minimal always-on drift guard with on-demand full spine

Every mutation response SHALL carry only a MINIMAL one-line drift guard — the
north-star goal label, the global count of open mandatory steps, and a pointer to
`status` — to counter goal drift without over-steering (instruction density
degrades performance). The FULL spine (provenance breadcrumb, return chain,
depth guard, and the enumerated open-mandatory list) SHALL be available ON DEMAND
via `judo-cli status`, not injected into every response. The open-mandatory set
and the breadcrumb/return chain SHALL be derived (stateless scan of the model +
walk of reference/containment edges) so they cannot drift; the only stored state
is the north-star goal label. When a child is created to satisfy a parent's
mandatory step, the result SHALL render a one-line return pointer.

#### Scenario: Always-on guard is minimal

- **WHEN** any mutation completes (with `--next`)
- **THEN** the response includes a single-line drift guard: goal label + open-mandatory count + `judo-cli status` pointer
- **AND** does NOT inject the full breadcrumb/return chain

#### Scenario: Full spine on demand

- **WHEN** the client runs `judo-cli status`
- **THEN** the response shows the breadcrumb path, the return chain, the depth guard, and the enumerated open-mandatory list

#### Scenario: Open-mandatory set is stateless and survives context loss

- **WHEN** `status` is requested after a context reset (no stored stack)
- **THEN** the open-mandatory list is recomputed from current model state and is identical to before the reset

#### Scenario: Return pointer on branch creation

- **WHEN** a child element is created to satisfy a parent's mandatory step
- **THEN** the result renders a one-line return pointer to the parent (and its open mandatory count)

### Requirement: Next-steps are classified by cardinality (mandatory/optional/path)

Every next-step hint SHALL carry a cardinality: `mandatory` (model invalid or a
JUDO convention violated without it), `optional` (enhancement), or `path` (choose
one or more of N alternative destinations/variants, marked 1-of-N exclusive or
k-of-N multi). Mandatory steps SHALL form a checklist such that the element is not
"done" while open mandatory steps remain. Domain-convention (semantic) rules SHALL
be treated as primary; a structurally-legal element with open mandatory semantic
steps SHALL be reported as incomplete.

#### Scenario: Operation placement is presented as a k-of-N path

- **WHEN** the next-step block is emitted for an operation
- **THEN** surfacing it as a widget is shown as a `path` listing all valid slots: operationForm, rowAction, tableAction, bulkAction, actionGroup item, and menuItem
- **AND** the path is marked as choose one-or-more (k-of-N), not a single step

#### Scenario: Mandatory steps gate completion

- **GIVEN** an operation with an input TO that has no attributes
- **WHEN** the result is emitted
- **THEN** "add fields to the input TO" is marked `mandatory`
- **AND** the element is reported as having open mandatory steps (not done)

#### Scenario: Optional steps do not gate completion

- **WHEN** only optional steps remain (e.g. add an icon, set a confirmation)
- **THEN** the element is reported as complete with optional enhancements available

### Requirement: Semantic next-rules surface domain conventions

In addition to structural next-step verbs, the system SHALL emit semantic
next-rules: deterministic `WHEN predicate THEN advice (+ WHY)` hints encoding JUDO
conventions sourced from documentation. Semantic hints SHALL be visually marked
(distinct from structural verbs) and each rule in the catalog SHALL cite its
source doc. Semantic hints SHALL be conditional on element state, not blanket.

Specifically for operations: an operation WITH an input parameter, when placed as
a widget, SHALL render as a dialog whose components are DataFields for the input
TO's attributes; the suggestion SHALL prompt to populate the input TO and fill the
operationForm. An operation WITHOUT an input parameter SHALL render as a plain
button (immediate run); the suggestion SHALL note this and offer adding an input
parameter or a confirmation. The system SHALL NOT require every operation widget
to have an input form.

#### Scenario: Operation without input suggests button semantics

- **WHEN** the client creates an operation with no input parameter
- **THEN** the next-step block notes that as a widget it is a plain button (runs on click)
- **AND** offers adding an input parameter (for a dialog) or a confirmation type

#### Scenario: Operation with input suggests filling input TO and operationForm

- **GIVEN** an operation `applyDiscount` whose input TO `DiscountInput` has no attributes
- **WHEN** the operation is created
- **THEN** the next-step block warns the input dialog would be empty
- **AND** suggests adding attributes to `DiscountInput` and placing an operationForm that binds the operation

#### Scenario: Semantic hints are marked and cited

- **WHEN** any mutation emits a semantic next-rule
- **THEN** the hint is visually distinguished from structural verbs and the rule has a documented source

### Requirement: Grounded semantic next-rule catalog (cited invariants)

The semantic next-rule catalog SHALL include the following JUDO invariants, each
emitted conditionally on element state with its cardinality and a doc citation.
Each rule below is grounded in `agent-docs`:
- a mapped `TransferObjectType` reachable via Access SHALL be flagged incomplete
  until it has the `view`+`form`+`table` triplet (MANDATORY) — *ui-authoring-guide §1/§2*;
- an Access with `upper=-1` (list) SHALL require the target TO to have a `table`
  with ≥1 column; `upper=1` SHALL require a `view`/`form` (MANDATORY) — *accesspoint.md*;
- an Access created without a paired `MenuItemAccess` SHALL be flagged as API-only
  (will not surface in the UI) (MANDATORY to surface) — *accesspoint pairing rule*;
- a mapped operation SHALL have `binding` = the operation name string, and its
  input TO needs a `form` / output TO needs a `view` (MANDATORY) — *ui-authoring-guide §5, advanced-modeling-patterns §5*;
- enumeration members SHALL have ordinals assigned before the first schema apply
  (MANDATORY) — *advanced-modeling-patterns §5*;
- two-way relations SHALL exist on the **entity layer only**: a
  `TransferObjectType` SHALL NOT hold a `TwoWayRelationMember` (TO relations are
  always one-way). A two-way relation SHALL have `memberType=STORED`, SHALL NOT be
  `COMPOSITION` on either end, and when one end is `AGGREGATION` its partner SHALL
  be `ASSOCIATION` (MANDATORY) — *Designer entity panel; twoWayRelationMember.evl*;
  having at least one end with `lower=0` is a **critique/warning**, therefore
  OPTIONAL, and SHALL NOT gate completion — *twoWayRelationMember.evl (critique)*;
- `relationKind` SHALL be determined by the **layer** (the Designer is
  authoritative): an `EntityType` relation SHALL be `ASSOCIATION` or
  `COMPOSITION`; a `TransferObjectType` relation SHALL be `ASSOCIATION` or
  `AGGREGATION`. **`COMPOSITION` SHALL be entity-only and `AGGREGATION` SHALL be
  TO-only** — they are the same owning role per layer, so binding a TO relation to
  an entity relation SHALL project `COMPOSITION`→`AGGREGATION` and
  `ASSOCIATION`→`ASSOCIATION` (MANDATORY) — *esm.odesign:17632, 18917, 3008-3023*.
  A `TRANSIENT` TO relation SHALL be `AGGREGATION` — *oneWayRelationMember.evl*.
  The system SHALL NOT emit a rule forbidding `ASSOCIATION` on an entity relation,
  nor offer `AGGREGATION` for one;
- a `RelationColumn` on a top-level `TransferObjectTable` SHALL be flagged
  FORBIDDEN (codegen defect) — *ui-authoring-guide §14*;
- a `managed` ActorType SHALL require a mapped principal TO with ≥1 `Claim`
  (MANDATORY) — *accesspoint.md*;
- an `EntityType` SHALL NOT emit a mandatory "create a TransferObjectType" step. An
  entity is ALREADY a default mapped TO (`EntityType eSuperTypes TransferObjectType`,
  *esm.ecore:140*; `createEntity` sets `mapping.target=self`, *EsmUtils:3328*), so it
  inherits members plus view/form/table and is directly fillable and Access-targetable.
  A separate TO SHALL be offered as OPTIONAL, for a *scoped* projection only (a
  `mapping.filter`, a member subset, per-actor scoping, or a distinct payload shape).

#### Scenario: Mapped TO missing the page triplet is flagged incomplete

- **GIVEN** a mapped TO reachable via Access that has only a `form`
- **WHEN** the next-step block is emitted
- **THEN** "add the missing view and table" is marked `mandatory` and cites the ui-authoring-guide

#### Scenario: Access without MenuItemAccess is flagged API-only

- **WHEN** an Access is created without a paired `MenuItemAccess`
- **THEN** a mandatory next-rule notes it will not appear in the UI and suggests pairing a `MenuItemAccess`

#### Scenario: List Access requires a populated target table

- **GIVEN** an Access with `upper=-1` to a TO whose table has no columns
- **THEN** "add ≥1 column to the target table" is marked `mandatory` with the accesspoint citation

#### Scenario: relationKind candidates are filtered by layer

- **WHEN** the agent runs `--candidates relationKind` on an `EntityType` relation
- **THEN** only `ASSOCIATION` and `COMPOSITION` are offered (never `AGGREGATION`)
- **AND** on a `TransferObjectType` relation only `ASSOCIATION` and `AGGREGATION` are offered (never `COMPOSITION`)

#### Scenario: A two-way relation is rejected on a TransferObjectType

- **WHEN** the agent attempts to add a two-way relation to a `TransferObjectType`
- **THEN** it fails with an actionable error stating two-way relations are entity-layer only
- **AND** the fix suggests a one-way relation instead

#### Scenario: lower=0 on a two-way relation is optional, not mandatory

- **GIVEN** a two-way relation with no end at `lower=0`
- **WHEN** the next-step block is emitted
- **THEN** the `lower=0` hint is `optional` (it is an EVL critique), not `mandatory`
- **AND** it does not gate completion

#### Scenario: A fresh entity has no open mandatory steps

- **WHEN** an `EntityType` is created
- **THEN** no `mandatory` "project a TransferObjectType" step is emitted (it is already self-mapped)
- **AND** `fill <entityFqn>` and a scoped `TransferObjectType` are both offered as `optional`
- **AND** the element is reported with zero open mandatory steps

#### Scenario: Enum members without ordinals block schema apply

- **WHEN** an enumeration has members without ordinals
- **THEN** a mandatory next-rule warns ordinals must be assigned before the first schema apply

### Requirement: Next-steps guide end-to-end page-building workflows

The `next` system SHALL guide the author ACROSS the connected page graph, not only
within a single element, because a page is a graph of entity → mapped TO →
table/form/view → widgets → operations → input/output/fault TOs → their forms →
actor Access → menu, wired through reference features. After a step the next-step
block SHALL surface the next dependency-ordered step in the canonical workflow
(domain → service TO → I/O TOs → table → form → view → input forms → access),
respecting that a feature cannot be wired before its target exists. The block
SHALL identify the connecting reference for each wiring step (e.g.
`DataColumn.dataFeature`, `OperationForm.operation`, `TableOperation.operation`,
`Operation.input/output/faults.target`, `TabularReferenceField.relationFeature`,
`Access.target`, `MenuItemAccess.access`) and SHALL mark platform-auto-created
leaves (Table/Form/View) as `AUTO`, not as author steps. The reference workflows
and their evidence live in `evidence/rackinspect-workflows.md`.

#### Scenario: Creating a table surfaces the wiring chain toward a usable page

- **GIVEN** a mapped TO with a freshly created table
- **WHEN** the next-step block is emitted
- **THEN** it suggests adding DataColumns wired via `dataFeature` to the TO's DataMembers
- **AND** suggests row/bulk `TableOperation`s wired via `operation` to the TO's operations
- **AND** flags that the page is not reachable until an `Access` (target = the TO) and a paired `MenuItemAccess` exist

#### Scenario: An operation with a dialog drives the I/O-TO sub-workflow

- **GIVEN** an operation placed as an `OperationForm` whose `operation` resolves by name
- **WHEN** the operation has an `input.target`
- **THEN** the next-step block guides building the input TO's form (DataFields/TabularReferenceFields wired to the input TO's members)
- **AND** if `output.target` is set, suggests `postCallAccessNavigation` to show the result

#### Scenario: Platform-auto leaves are not presented as manual steps

- **WHEN** pages are generated for a TO
- **THEN** the Table/Form/View themselves are marked `AUTO`
- **AND** only their children (columns/fields/widgets) are presented as author next-steps

#### Scenario: Embedded relation table binds operations to the relation's target TO

- **GIVEN** a `TabularReferenceField` whose `relationFeature` points to a relation
- **WHEN** suggesting row operations inside that embedded table
- **THEN** the candidate operations are those on the relation's TARGET TO, not the page TO

### Requirement: The canonical table-page flow is buildable end-to-end

The CLI SHALL make the canonical “build a table page with operations” flow
achievable using only typed commands, with each step self-guided by the `next`
block to the next dependency-ordered step until `open-mandatory` reaches zero. The
full worked transcript is `flows/build-table-page.md`; the CLI behavior SHALL
match it: domain entity -> mapped service TO with `pages=ALL` (auto-filled) ->
mapped operation -> row `TableOperation` -> a create operation with an input TO +
its form -> an `OperationForm` placement -> actor `Access` (auto-paired
`MenuItemAccess`) -> `status` shows zero open mandatory -> `save`.

#### Scenario: Following next-steps reaches a complete page with zero open mandatory

- **GIVEN** an empty namespace and a goal set via `goal push`
- **WHEN** the agent repeatedly runs the top `MUST` next-step command until none remain
- **THEN** the model has a mapped TO with a populated table (columns + a row action), a create dialog (operation + input TO form), a detail view, and actor access with a paired menu item
- **AND** `status` reports `open-mandatory: 0`

#### Scenario: A missing input TO fails fast with a fix command

- **WHEN** an operation is added with `input.target` pointing to a non-existent TO
- **THEN** the command fails on stderr with a `fix` line that creates the input TO
- **AND** nothing is partially written, so the agent retries after the fix

### Requirement: Guidance surfaces the generated custom-implementation interface

When an operation is created or inspected, the system SHALL surface the generated
custom-implementation consequence derived from the model, as informational
guidance (not a mandatory step). It SHALL report whether `customImplementation` is
`true` (the body is developer-supplied Java, emitted as a read-only `*.java.default`
blueprint to rename-and-fill) or `false` (the body is generated JCL). It SHALL
derive the generated method signature from the operation's TOs: `input.target` is
the parameter type, `output.target` is the return type (void if absent), and each
`faults[].target` is a thrown exception type. It SHALL note the prerequisites
(input/output TOs must exist; `MAPPED` requires a `binding`).

#### Scenario: Custom operation reports its generated signature

- **GIVEN** an operation with `input.target=Input`, `output.target=Result`, and a fault `E1`
- **WHEN** the next-step/inspect block is emitted
- **THEN** it shows the generated signature `Result accept(Input input) throws E1`
- **AND** notes it is emitted as a read-only `*.java.default` blueprint when `customImplementation=true`

#### Scenario: Declarative operation notes generated body

- **WHEN** an operation has `customImplementation=false`
- **THEN** the guidance notes the body is generated JCL (declarative), not hand-written Java

### Requirement: Guidance surfaces an attribute's default generated interface

When an attribute (DataMember) is created or inspected, the system SHALL surface
the DEFAULT interface the platform would generate from it, as informational
guidance. It SHALL map the `dataType` to its default widget (String→TextField,
`maxLength>255`→textarea, Numeric→NumericInput, Boolean→Checkbox, Date/Time→picker,
Enum→Dropdown/Radio, Binary→file upload), reflect flag-driven behavior
(`required`→mandatory+validation, `memberType=DERIVED`→read-only,
`TRANSIENT`→not persisted, `regExp`/`maxLength`→validation), and note that each
STORED/MAPPED attribute becomes a default DataColumn and DataField and a typed
API/SDK field (`required`→non-null, `DERIVED`→read-only).

#### Scenario: String over 255 reports a textarea default

- **WHEN** a String attribute with `maxLength>255` is created
- **THEN** the guidance notes the default widget is a multiline textarea

#### Scenario: Derived attribute reports read-only generation

- **WHEN** a `memberType=DERIVED` attribute is created
- **THEN** the guidance notes it generates a read-only field and a read-only API/SDK property

## REMOVED Requirements

### Requirement: moveUp mutation

**Reason**: Redundant *sugar* over the retained `move(fqn, { index })`. `moveUp` ≡
`move(fqn, { index: currentIndex - 1 })`; clients compute the index. Removing it
shrinks the mutation surface and deletes bounds-guard special-casing. The general
`move` (essential for UI ordering) is NOT removed.

**Migration**: Replace `moveUp(fqn)` with `move(fqn, { before: <previousSiblingFqn> })`
or `move(fqn, { index: <currentIndex - 1> })`.

### Requirement: moveDown mutation

**Reason**: Redundant *sugar* over the retained `move(fqn, { index })`. `moveDown` ≡
`move(fqn, { index: currentIndex + 1 })`. The general `move` is NOT removed.

**Migration**: Replace `moveDown(fqn)` with `move(fqn, { after: <nextSiblingFqn> })`
or `move(fqn, { index: <currentIndex + 1> })`.
