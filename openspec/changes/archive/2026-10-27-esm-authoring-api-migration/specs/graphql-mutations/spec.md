## ADDED Requirements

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

## MODIFIED Requirements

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
