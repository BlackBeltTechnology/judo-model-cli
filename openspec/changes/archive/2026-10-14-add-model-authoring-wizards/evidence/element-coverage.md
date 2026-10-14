# Element coverage — all 66 concrete EClasses, classified (the definitive gather)

The complete set of model objects the CLI must handle. **66 concrete EClasses**
(+36 abstract/interface, never instantiated) across 8 subpackages, derived from
`models/judo-meta-esm/model/model/esm.ecore`. Feature lists per class:
`evidence/esm-metamodel-parts.md`; Designer property panels:
`evidence/designer-property-panels.md`.

## Generic eObject create already covers ALL 66 (verified)
`GenericModelSchema.getConcreteEClasses()` (`judo-model-cli/.../GenericModelSchema.java:278`)
recursively scans every EPackage and `.filter(ec -> !ec.isAbstract() && !ec.isInterface())`
\u2014 a **metamodel-driven** list, no hardcoded per-type code. `EsmMutations` and
`CrossModelSchema` build the create/GraphQL surface from exactly this stream. So
**reflective `create -t <Type>` can already create any of the 66**; the wizard layer
adds, per type, the **field schema (the properties window)** + **classification** +
**next-steps** on top of that existing generic create. No type is missing.

## Classification (wizard kind)
- **STANDALONE** = own top-level `create` entry point + guided next-steps (a Designer "New" top-level element / namespace-level).
- **NESTED** = created under a parent (`create -t X --ns <parentFqn>` or `update <parent> --add`); not an orphan.
- **AUTO** = never hand-authored; created/wired by the platform (inherited refs, placeholders, auto-Mapping, internal column/filter refs).

| subpackage | EClass | kind | notes |
|---|---|---|---|
| esm | PlaceHolder | AUTO | internal placeholder node |
| namespace | Model | STANDALONE | root |
| namespace | Package | STANDALONE | namespace container |
| namespace | MimeType | STANDALONE | reusable; used by BinaryType |
| namespace | Annotation | NESTED | metadata on any element |
| type | StringType, NumericType, BooleanType, DateType, TimeType, TimestampType, BinaryType, PasswordType, XMLType, CustomType | STANDALONE | namespace-level reusable types |
| type | EnumerationType | STANDALONE | + members |
| type | EnumerationMember | NESTED | under EnumerationType (ordinal auto) |
| measure | Measure | STANDALONE | + units |
| measure | MeasuredType | STANDALONE | numeric bound to measure/unit |
| measure | Unit, DurationUnit, MeasureDefinitionTerm | NESTED | under Measure |
| structure | EntityType | STANDALONE | domain root (self-Mapping auto) |
| structure | TransferObjectType | STANDALONE | mapped/unmapped projection |
| structure | StaticData, StaticNavigation | STANDALONE | model-level derived constants/navigations |
| structure | NamespaceSequence | STANDALONE | namespace-level sequence |
| structure | DataMember | NESTED | attribute on entity/TO |
| structure | OneWayRelationMember, TwoWayRelationMember | NESTED | relation on entity/TO (reverse auto for two-way) |
| structure | Generalization | AUTO (from field) | inheritance via entity `superTypes` field; NOT a create target (pure single-ref connector) |
| structure | InvariantConstraint | NESTED | EVL rule on entity |
| structure | EntitySequence | NESTED | sequence on entity |
| structure | Mapping | AUTO | auto on entity; on TO set via `mapping.target` field |
| structure | InheritedDataFeatureReference, InheritedRelationFeatureReference | AUTO | proxy refs |
| operation | Operation | NESTED | method on entity/TO |
| operation | Parameter | AUTO/NESTED | via op `input`/`output`/`faults` fields |
| operation | InheritedOperationReference | AUTO | proxy ref |
| accesspoint | ActorType | STANDALONE | role / app entry |
| accesspoint | Access | NESTED | on actor (paired MenuItemAccess auto) |
| accesspoint | Claim | NESTED | on actor |
| ui | TransferObjectView, TransferObjectForm, TransferObjectTable | STANDALONE-on-TO | page roots (often AUTO via addAllPages/fill) |
| ui | Group, TabBar, Stepper, DataField, TextField, DataColumn, RelationColumn, DataFilter, TabularReferenceField, OperationForm, TableOperation, ActionGroup, ActionButton, Divider, Icon, MenuItemGroup, MenuItemAccess, MenuItemOperation | NESTED | widgets/menus under a parent container |
| ui | ColumnReference, FilterReference, Placeholder | AUTO | internal refs / placeholder |

## Tally
- **STANDALONE (own create entry + guided): ~24** \u2014 Model, Package, MimeType, 10 primitive types, EnumerationType, Measure, MeasuredType, EntityType, TransferObjectType, ActorType, StaticData, StaticNavigation, NamespaceSequence, View/Form/Table.
- **NESTED (created under a parent): ~32** \u2014 members, relations, operations, claims, access, enum members, units, generalizations, constraints, sequences, all UI widgets + menus, annotations.
- **AUTO (never authored): ~10** \u2014 PlaceHolder, Placeholder, 3 Inherited*References, Mapping (auto path), Parameter (via op fields), ColumnReference, FilterReference.

## Connectors = single-sided fields (no hand-wired plumbing)
Pure connector EObjects (no own props) are NOT create targets — they are auto-created
from a single field on the meaningful owner, set from one side:
- `Parameter` (op `input`/`output`/`faults`=the target TO; a fault is just the error TO)
- `Mapping` (TO `mapping.target`) · `Generalization` (entity `superTypes`)
- reverse `TwoWayRelationMember` (from the forward side) · `MenuItemAccess` (from `Access`)
- `OperationForm` child of `TableOperation` · `Inherited*Reference` · `Column`/`FilterReference`
Real elements keep their identity (DataMember, relations, Operation, Access, Claim,
UI widgets) — their reference fields are still set from one side.

## Confirmation
- All 66 are creatable today via the metamodel-driven generic `create` \u2014 nothing to "add" for coverage.
- The wizard work is **per-type field schema + classification + next-steps**, layered on the existing generic create.
- Per-type fields = the Designer properties window (`designer-property-panels.md`) for model elements; ecore features (`esm-metamodel-parts.md`) for UI widgets (whose `.odesign` panels weren't found \u2014 open follow-up).
- Earlier docs said "~85"; corrected to **66** throughout.
