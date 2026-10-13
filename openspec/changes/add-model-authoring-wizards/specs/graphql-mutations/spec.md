# graphql-mutations spec delta

> Living delta. Requirements are added as wizards are designed. Marked
> draft-evolving; not ready to implement.

## ADDED Requirements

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

#### Scenario: EsmUtils, not CLI code, performs the edit

- **WHEN** the agent creates an `EntityType`
- **THEN** `EsmMutator` calls `EsmUtils.createEntity`, and no reflective EMF create is used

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
  a successful durable save/commit.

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

### Requirement: Git versions and merges model states through EsmModelCompare

Git SHALL be the durable version store for saved ESM model states. The CLI SHALL NOT persist or
replay transaction journals and SHALL NOT create an Edapt sidecar history. For a save/commit,
the CLI SHALL compare the previous committed model state with the working state using
`EsmModelCompare.diff`; the commit message SHALL contain an intent section from the editing
session comments and a change section from `EsmModelCompare.summarize`.

For a model merge, the CLI merge driver SHALL load the git merge-base, ours and theirs as three
independent ESM resources and call `EsmModelCompare.merge(base, ours, theirs)`. It SHALL save
ours only after validation when no REAL conflicts remain. REAL conflicts SHALL be reported and
the conflicting mine values SHALL remain unchanged; transactions SHALL NOT be replayed.

#### Scenario: Save creates a model-aware version

- **GIVEN** one or more successful unsaved mutation steps
- **WHEN** the CLI saves and commits the model
- **THEN** the git commit message contains the step intent comments followed by the folded
  FQN-based EMF Compare summary
- **AND** the editing session is flushed only after the model and commit succeed

#### Scenario: Independent worktrees merge by model state

- **GIVEN** base, ours and theirs loaded from git and matched by stable `xmi:id`
- **WHEN** ours and theirs contain non-conflicting model changes
- **THEN** `EsmModelCompare.merge` applies the changes from theirs to ours and the CLI validates
  and saves the merged model

#### Scenario: Real conflict is preserved

- **WHEN** ours and theirs change the same model feature incompatibly
- **THEN** the CLI reports the REAL conflict, does not apply the conflicting theirs change, and
  exits non-zero without committing the merge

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
features SHALL be discoverable via `update <containerFqn> --schema feature` (the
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

- **WHEN** the agent runs `update <viewFqn> --schema feature`
- **THEN** it lists the owning TO's members not yet placed, each tagged attribute/relation/operation

#### Scenario: Result echoes the auto-selected type

- **WHEN** an operation feature is placed in a view
- **THEN** the result reports `OperationForm` (the resolved EClass), the new FQN, and the role (button/dialog)

### Requirement: --schema describes an element, its valid values and legal operations

`--schema` SHALL describe an element in three levels, creating or changing nothing:
- `create -t <Type> --schema` — the flat per-type field set: type, required/optional,
  default, enum literals, read-only/computed and state-conditional markers, legal parents;
- `create -t <Type> --ns <parentFqn> --schema` — the same, plus `valid:` values for each
  reference field, computed in that context;
- `update <fqn> --schema` — current values, `valid:` values, and the legal update
  operations (`--set/--unset/--add/--remove/--clear/--move`) for that element.

`--schema <field>` SHALL print the full valid list for one field (inline lists are capped
with `+N more`). Valid sets are context-scoped and deterministic: `dataType`→types;
`mapping.target`→EntityTypes; `dataFeature`/`relationFeature`→members of the owning TO
(or the relation's target TO in an embedded table); `operation`→operations of that TO
(simple names); `binding`→members/operations of the mapped entity; `target`/`principal`
→TransferObjectTypes; `hiddenBy`/`enabledBy`/`requiredBy`→boolean members of the same TO;
`superTypes`→EntityTypes excluding cycles; enums filtered as the Designer filters them
(e.g. `relationKind` by layer). `--json` SHALL emit
`fields[{name,type,required,value,valid[],conditional}]` and `ops[]`.
There is no separate `--candidates` flag.

#### Scenario: Type-level schema
- **WHEN** the agent runs `create -t DataMember --schema`
- **THEN** `memberType` is shown as `enum(STORED|MAPPED|DERIVED|TRANSIENT)` and `getterExpression` as conditional on `memberType=DERIVED`

#### Scenario: Context schema lists valid references
- **WHEN** the agent runs `create -t DataColumn --ns <tableFqn> --schema`
- **THEN** `dataFeature` shows `valid:` with the owning TO's DataMembers

#### Scenario: Element schema shows values and legal ops
- **WHEN** the agent runs `update <dataColumnFqn> --schema`
- **THEN** current values, valid values, `name` as computed, and ops without `--add` are shown

### Requirement: Every value is validated against the same valid set before writing

Every `--set`/`--add` value SHALL be checked against the valid set used by `--schema`
(same function) before any write: enum membership, reference resolvable + right type +
in scope, format (no `null`, empty only for strings, FQN normalized or rejected, no
`superTypes` cycle). A wrong value SHALL fail with exit 2, an `error` line naming the
field and value, and a `valid` line with the (capped) valid set; nothing is written.

#### Scenario: Wrong reference is rejected with the valid set
- **WHEN** the agent runs `update <columnFqn> --set dataFeature=foo`
- **THEN** stderr shows `error dataFeature 'foo' is not a DataMember of <TO>` and `valid name · vatId · active`, exit 2, nothing written

#### Scenario: Wrong enum literal
- **WHEN** the agent sets `--set memberType=COMPUTED`
- **THEN** it fails listing `STORED|MAPPED|DERIVED|TRANSIENT`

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

Mutations SHALL apply to an in-memory model owned by `EsmEditingSession` and be tracked as
dirty until persisted. `save` SHALL validate and write all pending mutations, create the durable
git model version using the session comments plus `EsmModelCompare` summary, then flush the
session and report the count. If writing or committing fails, the session SHALL remain dirty and
the failing phase SHALL be reported. `discard` SHALL revert unsaved mutations (`--all` to reset,
`--from` to reload derived models from a path, `--force` to skip confirmation). A read or
mutation SHALL operate on the current in-memory (possibly dirty) state. No transaction journal
or Edapt history SHALL be persisted.

#### Scenario: Save persists pending mutations

- **GIVEN** several create/update commands have run without saving
- **WHEN** the agent runs `save`
- **THEN** the model file is written, a git commit is created from the session intent comments
  and EMF Compare change summary, the session is flushed, and the result reports the number of
  changes

#### Scenario: Discard reverts unsaved work

- **WHEN** the agent runs `discard --all --force`
- **THEN** the in-memory model returns to the last saved state and pending mutations are dropped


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
