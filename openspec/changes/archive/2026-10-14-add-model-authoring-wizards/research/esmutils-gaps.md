# EsmUtils gaps — CLI actions with no EsmUtils pipeline (candidates to upstream)

Rule (DECISIONS [47], [50]): every CLI action calls an `EsmUtils` function through the
CLI's `EsmMutator`. Functions missing today are **added to `EsmUtils`** in the
`judo-meta-esm` release this change depends on: additions only, no change to existing
behaviour. G4 lists Designer preconditions that stay as they are.

Source: `esmutils-mutators.md` (73 mutators). Line numbers are `EsmUtils.java` /
Designer files at the time of research.

## G1 — create, no EsmUtils creator

| id | CLI action | Today (Designer) | Upstream proposal |
|---|---|---|---|
| G1.1 | `create -t Package` | `NamespaceFactory.createPackage` + unique name (DESIGNER:849/857) | `EsmUtils.createPackage(ns)` |
| G1.2 | `create -t StringType/NumericType/BooleanType/DateType/TimeType/TimestampType/BinaryType/PasswordType/XMLType/CustomType` | `TypeFactory` (Designer) | `EsmUtils.create<Kind>Type(ns)` with defaults |
| G1.3 | `create -t EnumerationType` | `TypeFactory.createEnumerationType` (DESIGNER:936) | `EsmUtils.createEnumerationType(ns)` |
| G1.4 | `create -t EnumerationMember` | Designer sets `ordinal=members.size()` (DESIGNER:1574); EsmUtils only has `getNextOrdinal` | `EsmUtils.addEnumerationMember(enum)` using `getNextOrdinal` |
| G1.5 | `create -t Measure/Unit/DurationUnit/MeasuredType` | generic (only `deleteUnit`/`deleteMeasure` exist) | `createMeasure`, `addUnit`, `createMeasuredType` |
| G1.6 | `create -t Claim` | generic | `EsmUtils.addClaim(actor, claimType, attribute)` (validate attribute on principal) |
| G1.7 | `create -t MenuItemGroup/MenuItemOperation` | generic (`createAccess` makes MenuItemAccess only) | `addMenuItemGroup`, `addMenuItemOperation` |
| G1.8 | `create -t Group/TabBar/Stepper/Divider/Icon/TextField/Placeholder/ActionGroup/ActionButton` | `UiFactory` in Designer (DESIGNER:2618-2960; auto label/icon) | `EsmUtils.addGroup/addTabBar/…` with the Designer defaults |
| G1.9 | `create -t StaticData/StaticNavigation/EntitySequence/NamespaceSequence/InvariantConstraint/Annotation` | generic | `create*` helpers |
| G1.10 | mapped TO from an entity (all attribute bindings) | `Services.addTransferObjectType` (Designer, DESIGNER:1874) — not in EsmUtils | `EsmUtils.createMappedTransferObject(ns, entity)` |

## G2 — wiring, no EsmUtils setter

| id | CLI action | Upstream proposal |
|---|---|---|
| G2.1 | `--set superTypes=` (auto Generalization) | `EsmUtils.addSuperType(entity, superEntity)` + cycle check |
| G2.2 | `--set principal=` (eOpposite `actorType`) | `EsmUtils.setPrincipal(actor, to)` |
| G2.3 | `--set mapping.target=` on an existing TO | `EsmUtils.setMapping(to, entity)` (+ purify cascade) |
| G2.4 | `--set input/output/faults=` on an existing operation | `EsmUtils.setInput/setOutput/addFault(op, to)` incl. InheritedOperationReference |
| G2.5 | flags no mutator sets: `confirmation`, `requiredBy`, `postCallAccessNavigation`, `identifier`, `lower` on relations, `customImplementation=true`, CRUD flags on, two-way `memberType`/`relationKind` | plain setters OK; upstream only where a cascade is needed (e.g. CRUD on → which ops/flags follow) |

## G3 — structure edits, no EsmUtils method

| id | CLI action | Upstream proposal |
|---|---|---|
| G3.1 | `move` (reorder in parent, keep xmi:id + refs) | `EsmUtils.move(element, index)` |
| G3.2 | `relocate` (change parent, type + cycle guard) | `EsmUtils.relocate(element, newParent, index)` |
| G3.3 | `delete` of UI widgets / Claim / MenuItems / types (only operation, attribute, relation, access, unit, measure, class, reference, package exist) | `EsmUtils.delete(element)` generic: remove inbound refs (UsageCrossReferencer) |
| G3.4 | `delete --cascade` removing inbound references for any element (root of field-report 0009/0013/0014) | same as G3.3 |
| G3.5 | `--unset` / `--clear` with dependent cleanup (e.g. clearing `mapping` → purify) | `EsmUtils.unset(element, feature)` running the matching purify |

## G4 — Designer preconditions the CLI must respect (NOT bugs, NOT upstream)

These are how EsmUtils is meant to be called from the Designer. The Designer always
satisfies the precondition (or never hits the case), so EsmUtils does not check it.
They are intentional and SHALL NOT be "fixed" upstream. The CLI recipe satisfies the
precondition before calling, exactly as the Designer does.

| # | EsmUtils behaviour | Designer usage / CLI recipe step |
|---|---|---|
| G4.1 | `addFeaturesToRepresentations` expects view/form/table to exist | Designer creates pages first; recipe runs `addAllPages` before it |
| G4.2 | `fixTabularColumns` expects no `RelationColumn` in the table | recipe calls it only in the Designer's situations (no RelationColumn present) |
| G4.3 | `fixReferences` does not re-link `requiredBy` | recipe re-links `requiredBy` itself when the CLI changed it |
| G4.4 | creators set `customImplementation=false` | Designer sets it later via the property panel; recipe sets it in a following step |

## Covered (delegate directly)
createEntity, createTransferObject, createAttribute, createQuery, createOneWayRelation,
createComplexQuery, createTwoWayRelation, createOperation, createActor, createAccess,
create{Attribute,Relation,Operation}Binding, addView/Form/Table/AllPages, fixTransferUi,
addDataField/DataColumn/RelationColumn/DataFilter/TabularReferenceField, addOperationForm*,
operationToTableOperation, addFeaturesToRepresentations, removeEmptyPages, sortClassFeatures,
setEntityAbstract, setNamespace, delete{Operation,Attribute,Relation,Access,Unit,Measure,
Class,Reference,Package}, purify*, fix*Properties, overrideOperation,
replace{OneWay,TwoWay}Relation, update*Color, updateOperationMenuItemOperationName.

## Sweep verification (research/sweep-designer.md, research/sweep-model.md)

- All 19 gaps G1–G4 confirmed (no EsmUtils method). Corrections:
  - G1.4: `getNextOrdinal` exists (EU:3126, 1-based first-free); the Designer context menu
    sets `ordinal = members.size()` (0-based) — inconsistent; upstream creator should use getNextOrdinal.
  - G1.8: Stepper is odesign-only; context-menu and odesign widget defaults disagree (`basis=30`).
- Partially covered by **ecore EOperations** (generated, in the model module) — call these instead
  of re-implementing, upstream only the missing cascade:
  - G2.1 `Class.addGeneralization` (no cycle guard)
  - G2.3 `TransferObjectType.setMappedEntity` (no purify cascade)
  - G2.4 `Operation.setInputType/setOutputType` (no addFault, no InheritedOperationReference)
  - G3.1 `moveUp/moveDown` on 7 element kinds (±1 only, no absolute index)
  - G2.2 `principal` ↔ `actorType` is an eOpposite: plain typed set keeps both ends.
- Nothing in `model/src/main/java` outside EsmUtils mutates the model.

## New gaps from the Designer sweep

| id | Gap |
|---|---|
| N1 | rename: raw `SetValue(name)` (odesign editLabel); no `EsmUtils.rename`, no page/ref cascade |
| N2 | split container H/V: logic duplicated in context menu (CM:2994/3028) and odesign |
| N3 | paste class/member: declarative only; `copyContainer` covers UI containers only |
| N4 | retarget relation/mapping/supertype: 12 reconnect tools raw `SetValue(target)`, no purify |
| N5 | absolute-index reorder (only ±1 EOperations) |
| N6 | widget creation defaults differ between context menu and odesign |
| N7 | odesign OperationForm creation sets `operation` string, ignoring `addOperationFormToActionGroup` |
| N8 | inbound-reference cleanup is Class-only; `getInverseReferences` private in Designer `Services` |
| N9 | Annotation delete is Designer-only (raw `EcoreUtil.delete`) |
