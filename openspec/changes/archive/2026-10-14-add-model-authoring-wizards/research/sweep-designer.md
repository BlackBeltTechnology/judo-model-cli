# Designer sweep — every model-changing Designer action → Java method

Research sweep of the **Designer** modules (every directory under
`models/judo-meta-esm/` other than `model/`). Read-only; no source modified.
Purpose: for every Designer action that mutates the ESM model, record the label/id,
its `file:line`, the Java (or declarative) method it calls, and whether that
method lives in `EsmUtils` or is **Designer-only** (i.e. a candidate to move into
`EsmUtils`). Then verify against `esmutils-gaps.md` (G1–G4).

Source refs used below:

| key | file |
|---|---|
| `CM` | `models/judo-meta-esm/designer/src/main/java/hu/blackbelt/judo/meta/esm/designer/EsmContextMenuActionProvider.java` (3658 lines) |
| `SV` | `models/judo-meta-esm/designer/src/main/java/hu/blackbelt/judo/meta/esm/designer/Services.java` (2544 lines) |
| `OD` | `models/judo-meta-esm/designer/description/esm.odesign` (24729 lines) |
| `EU` | `models/judo-meta-esm/model/src/main/java/hu/blackbelt/judo/meta/esm/runtime/EsmUtils.java` (7829 lines) |
| `GEN` | `models/judo-meta-esm/model/model/esm.genmodel` (EOperation bodies) |

Designer directories inspected (all non-`model/`): `designer/`,
`designer-wizard/`, `designer-defaultmodelfactory/`,
`designer-templatemodel-default/`, `designer-templatemodel-empty/`,
`designer-eclipse-runtime/`, `designer-feature/`.
`TypeFactory`, `NamespaceFactory`, `UiFactory` referenced from `CM` are **generated
EMF factories** (`hu.blackbelt.judo.meta.esm.{type,namespace,ui}`, produced from
`esm.ecore` at build time — not present in the working tree, no `src-gen`).

Action surfaces that change the model:

1. **CM** — Model Explorer context menu (Java, the only place Designer writes the
   model imperatively from a menu).
2. **SV** — AQL service facade invoked from `OD` (the `ownedJavaExtensions` entry
   `hu.blackbelt.judo.meta.esm.designer.Services`). 1:1 `EsmUtils` delegation
   **except** `addTransferObjectType` (+ `createActor`/`updateRepresentations`,
   which delegate but add Sirius representations).
3. **OD** — Sirius declarative tools: `NodeCreationDescription` /
   `ContainerCreationDescription` / `EdgeCreationDescription` / `DeleteElementDescription`
   / `ContainerDropDescription` / `PasteDescription` / `ReconnectEdgeDescription` /
   `DirectEditLabel` / `OperationAction` popup menus / Properties view.
4. **Wizard / project scaffolding** — `designer-wizard`, `designer-eclipse-runtime`.

---

## A. Model Explorer context menu (`CM`)

One row per menu action. `CM:Lstart` = line of the `create…Action` method; the
method column gives the invoked call **and its line** (the `EsmUtils.*`/factory
call inside `run()`).

### A1. Create (structural)

| Action label (id) | designer file:line | method called (file:line) | location | notes |
|---|---|---|---|---|
| `Package` | `CM:849` `createAddPackageAction` | `NamespaceFactory.eINSTANCE.createPackage()` (`CM:856`) → `setName` (`CM:863`) | **Designer-only** | creates `namespace::Package`; name = unique `"package"` via `hasElementWithName` (`CM:878`); `parent.getElements().add`. No EsmUtils creator. |
| `Entity` | `CM:889` `createAddEntityAction` | `Services.createEntity` (`CM:895`) → `EsmUtils.createEntity` (`EU:3319`) + `updateRepresentations` (`SV:230`) | EsmUtils (+Sirius) | covered. SV adds Sirius trees. |
| `Transfer Object` | `CM:909` `createAddTransferObjectTypeAction` | `Services.createTransferObject` (`CM:916`) → `EsmUtils.createTransferObject` (`EU:3341`) + `updateRepresentations` | EsmUtils (+Sirius) | covered. |
| `Enumeration` | `CM:933` `createAddEnumerationAction` | `TypeFactory.eINSTANCE.createEnumerationType()` (`CM:940`) → `setName` (`CM:947`) | **Designer-only** | creates `type::EnumerationType`; unique `"enumeration"`; no defaults besides name. |
| `Attribute` | `CM:964` `createAddAttributeAction` | `EsmUtils.createAttribute` (`CM:970`, `EU:3355`) | EsmUtils | covered. |
| `One-way Relation...` | `CM:988` `createAddOneWayRelationAction` | `EsmUtils.createOneWayRelation` (`CM:1001`, `EU:3420`) | EsmUtils | covered. |
| `Bidirectional Relation...` | `CM:1020` `createAddBidirectionalRelationAction` | `EsmUtils.createTwoWayRelation` (`CM:1033`, `EU:3479`) | EsmUtils | covered. |
| `Operation` | `CM:1148` `createAddOperationAction` | `EsmUtils.createOperation(parent, parent)` (`CM:1154`, `EU:3528`) | EsmUtils | covered (creates "function" w/ output). |
| `Enum Member` | `CM:1562` `createAddEnumMemberAction` | `TypeFactory.eINSTANCE.createEnumerationMember()` (`CM:1569`) → `setName` (`CM:1576`), **`setOrdinal(members.size())` (`CM:1577`)** | **Designer-only** | creates `type::EnumerationMember`; ordinal = `members.size()` (0-based). `EsmUtils.getNextOrdinal` (`EU:3126`) exists but returns first *unused positive* ordinal (1-based) — **CM diverges from both EsmUtils and OD**. |
| `Column...` | `CM:1173` `createAddColumnAction` | `EsmUtils.addDataColumn` (`CM:1187`, `EU:4236`) | EsmUtils | covered. |
| `Relation column...` | `CM:1210` `createAddRelationColumnAction` | `EsmUtils.addRelationColumn` (`CM:1224`, `EU:4258`) | EsmUtils | covered. |
| `Filter...` | `CM:1318` `createAddFilterAction` | `EsmUtils.addDataFilter` (`CM:1332`, `EU:4279`) | EsmUtils | covered. |
| `Action...` (table) | `CM:1355` `createAddTableActionAction` | `EsmUtils.availableOperationsForTable` (`CM:1361`, `EU:5878`) + `EsmUtils.addOperationFormToTableActions` (`CM:1371`, `EU:4436`) | EsmUtils | covered. |
| `Bulk action...` | `CM:1394` `createAddTableBulkActionAction` | `EsmUtils.availableBulkOperationsForTable` (`CM:1400`, `EU:5920`) + `EsmUtils.addOperationFormToTableActions` (`CM:1410`) | EsmUtils | covered. |
| `Row action...` | `CM:1435` `createAddRowActionAction` | `EsmUtils.availableOperationsForTableRow` (`CM:1441`, `EU:5972`) + `EsmUtils.addOperationFormToTableRowActions` (`CM:1451`, `EU:4453`) | EsmUtils | covered. |
| `Add transfer object` | `CM:1874` `createAddTransferObjectAction` | `Services.addTransferObjectType(entity, namespace)` (`CM:1882`, `SV:634`) | **Designer-only** | see B1 — creates `structure::Mapping`, sets `target`, copies all attribute bindings via `EsmUtils.createAttributeBinding`. |
| `Feature from transfer object` | `CM:2546` `createAddFeatureFromTOAction` | `EsmUtils.getMissingElementsFromView` (`CM:2554`, `EU:5000`) + `EsmUtils.addDataField` (`CM:2583`, `EU:4206`) / `addTabularReferenceField` (`CM:2588`, `EU:4302`) / `addOperationForm` (`CM:2593`, `EU:4356`) | EsmUtils | covered; dialog only in CM. |
| `Column from transfer object` | `CM:2756` `createAddColumnFromTOAction` | `EsmUtils.addDataColumn` (`CM:2814`) | EsmUtils | covered. |
| `Relation column from transfer object` | `CM:2828` `createAddRelationColumnFromTOAction` | `EsmUtils.addRelationColumn` (`CM:2842`) | EsmUtils | covered. |
| `Action from transfer object` | `CM:2852` `createAddActionFromTOAction` | **`UiFactory.eINSTANCE.createOperationForm()`** (`CM:2913`) → `setOperation(name)`, `setIconName("chevron_right")`, `setLabel(effectiveLabel)`, `actionGroup.getActions().add` | **Designer-only** | creates `ui::OperationForm`; note: sets `operation` to the op **name string**, not a reference. |
| `Add View / Form / Table / All Pages` | `CM:3551/3564/3577/3590` | `EsmUtils.addView` (`EU:2685`) / `addForm` (`EU:2704`) / `addTable` (`EU:2721`) / `addAllPages` (`EU:2737`) | EsmUtils | covered. |
| `Remove empty pages` | `CM:3603/3616/3631` | `EsmUtils.removeEmptyPages` (`EU:2783/2795/2802`) | EsmUtils | covered. |
| `Add features to representations` | `CM:1898` | `EsmUtils.addFeaturesToRepresentations` (`CM:1905`, `EU:5064`) | EsmUtils | covered. |
| `Open View/Form/Table Page` (from type/sibling) | `CM:790/809/828`, `CM:2490/2508/2526` | `EsmUtils.fixTransferUi` (`CM:797/816/835/2496/2514/2532`, `EU:2743`) + `Services.navigateTo*Tree` | EsmUtils (+Sirius) | page creation via `fixTransferUi`. |

### A2. Create — UI widgets / containers (**the G1.8 surface**)

All are **Designer-only**; they build `ui::*` via `UiFactory` and push into
`container.getComponents()` (or parent list). Defaults set are listed so they can
be lifted into `EsmUtils.add<Widget>(container)`.

| Action label | designer file:line | method called (file:line) | defaults set |
|---|---|---|---|
| `Text` | `CM:2607` `createAddTextAction` | `UiFactory.createTextField()` (`CM:2613`) | `name`=unique `"text"` (`getUniqueComponentName`, `CM:3193`); `label`=`name`; add to `components` |
| `Divider` | `CM:2627` `createAddDividerAction` | `UiFactory.createDivider()` (`CM:2633`) | `name`=unique `"divider"`; add to `components` |
| `Icon` | `CM:2646` `createAddIconAction` | `UiFactory.createIcon()` (`CM:2652`) | `name`=unique `"icon"`; `iconName`=`"texture"`; add |
| `Placeholder` | `CM:2664` `createAddPlaceholderAction` | `UiFactory.createPlaceholder()` (`CM:2670`) | `name`=unique `"placeholder"`; add |
| `ActionGroup` | `CM:2683` `createAddActionGroupAction` | `UiFactory.createActionGroup()` (`CM:2689`) | `name`=unique `"actionGroup"`; `label`=`name`; `iconName`=`"chevron-down"`; add |
| `Action button` | `CM:2704` `createAddActionButtonAction` | `UiFactory.createActionButton()` (`CM:2710`) | `name`=unique `"actionButton"`; `label`=`name`; add |
| `Action button` (in ActionGroup) | `CM:2724` `createAddActionButtonToActionGroupAction` | `UiFactory.createActionButton()` (`CM:2732`) | `name`=unique among `actionGroup.getActions()`; `label`=`name`; add to `actions` |
| `Group` | `CM:2934` `createAddGroupAction` | `UiFactory.createGroup()` (`CM:2939`) | `name`=unique `"group"`; add to `components` |
| `Group` (in SwitchView) | `CM:2950` `createAddGroupToSwitchViewAction` | `UiFactory.createGroup()` (`CM:2955`) | `name`=unique among `switchView.getTabs()`; add to `tabs` |
| `Tabs` | `CM:2976` `createAddTabsAction` | `UiFactory.createTabBar()` (`CM:2981`) | `name`=unique `"tabs"`; add |
| `Split horizontally` | `CM:2994` `createSplitHorizontallyAction` | `EsmUtils.getAllComponents` (`CM:2999`) + `UiFactory.createGroup()` ×2 (`CM:3005`, `CM:3017`) | clears container, `layout`=`Layout.VERTICAL`, two Groups `Top`/`Bottom` with `stretch`=`Stretch.BOTH`, existing children re-added to `Top` |
| `Split vertically` | `CM:3028` `createSplitVerticallyAction` | `EsmUtils.getAllComponents` (`CM:3033`) + `UiFactory.createGroup()` ×2 (`CM:3039`, `CM:3051`) | `layout`=`Layout.HORIZONTAL`, Groups `Left`/`Right`, `stretch`=`BOTH` |
| `Copy elements from View/Form...` | `CM:3064` `createCopyElementsAction` | `EsmUtils.copyContainer` (`CM:3159`, `EU:4575`) | EsmUtils (covered) |

There is **no `Stepper` CM action** — `ui::Stepper` is only created by OD
(`OD:10764`). G1.8 lists Stepper among the CM creators; it is not one.

### A3. Delete

| Action label | designer file:line | method called (file:line) | location | notes |
|---|---|---|---|---|
| `Delete Entity` / `Delete Transfer Object` | `CM:1601` `createDeleteTypeAction` | `EsmUtils.deleteClass` (`CM:1609`, `EU:6201`) | EsmUtils | covered. |
| `Delete Package` | `CM:1648` | `EsmUtils.deletePackage` (`CM:1656`, `EU:6281`) | EsmUtils | covered. |
| `Delete Attribute` | `CM:1680` | `EsmUtils.deleteAttribute` (`CM:1686`, `EU:3612`) | EsmUtils | covered. |
| `Delete Relation` | `CM:1695` | `EsmUtils.deleteRelation` (`CM:1701`, `EU:3647`) | EsmUtils | covered. |
| `Delete Operation` | `CM:1710` | `EsmUtils.deleteOperation` (`CM:1716`, `EU:3590`) | EsmUtils | covered. |
| `Delete Enumeration` | `CM:1618` | **`EcoreUtil.delete(enumType, true)`** (`CM:1624`) | **Designer-only** | no `EsmUtils.delete`; raw EcoreUtil, no inbound-ref cleanup. |
| `Delete Annotation` | `CM:1633` | **`EcoreUtil.delete(annotation, true)`** (`CM:1639`) | **Designer-only** | idem. |
| `Delete Actor` | `CM:1665` | **`EcoreUtil.delete(actor, true)`** (`CM:1671`) | **Designer-only** | idem. |
| `Delete Enum Member` | `CM:1725` | **`EcoreUtil.delete(member, true)`** (`CM:1731`) | **Designer-only** | idem. |
| `Delete Column` / `Filter` / `Action` (tabular child) | `CM:532` `addTabularChildActions` | **`EcoreUtil.delete(element, true)`** (`CM:555`) | **Designer-only** | generic delete for `Column`/`DataFilter`/`TableOperation`. |
| `Delete <VisualElement>` | `CM:2461` `addDeleteVisualElementAction` | **`EcoreUtil.delete(element, true)`** (`CM:2479`) | **Designer-only** | visual/UI element delete. |

### A4. Move / reorder / relocate

| Action label | designer file:line | method called (file:line) | location | notes |
|---|---|---|---|---|
| `Move element...` | `CM:1742` `createMoveElementAction` | `EsmUtils.setNamespace` (`CM:1753`, `EU:3570`) | EsmUtils | covered — moves a `Class` to another `Namespace`. |
| `Move Up` | `CM:3251` (`addMoveActions`; body `CM:3258`) | **raw `list.move(idx-1, idx)`** (`CM:3260`) | **Designer-only** | `list` = `getContainingList(element)` (`CM:3218`): `Container.components` / `SwitchView.tabs` / `ActionGroup.actions`. |
| `Move Down` | `CM:3269` (body `CM:3277`) | **raw `list.move(idx+1, idx)`** (`CM:3279`) | **Designer-only** | idem. |
| `Move to...` | `CM:3286` (body `CM:3455`) | **raw reparent**: `target.getTabs().add((Group)e)` (`CM:3461`), `target.getComponents().add((Component)e)` (`CM:3466`), `target.getActions().add((PerformableAction)e)` (`CM:3472`) | **Designer-only** | in-place list add = relocate; no `EcoreUtil` remove (EMF containment moves it); `EcoreUtil.isAncestor` used only as a dialog filter. |
| `Sort attributes, relations and operations` | `CM:1857` | `EsmUtils.sortClassFeatures` (`CM:1864`, `EU:2891`) | EsmUtils | covered. |

### A5. Open/navigate actions (no model change)

`Locate in Diagrams` (`CM:581`), `Open Menu Editor` (`CM:710/721`, Sirius
representation only), `Show all related entities/supertypes/subtypes/mapped
TOs…` (`CM:1915…2223`) — display-only, no model mutation. Listed here so the
"sweep" is closed.

---

## B. `Services.java` (AQL facade; `OD` calls these by name)

Most SV methods are 1:1 `EsmUtils` delegation (`checkLoaded` + delegate).
`SV` methods that mutate the model **and do not purely delegate**:

| method | designer file:line | method called | location | notes |
|---|---|---|---|---|
| `addTransferObjectType(EntityType, Namespace)` | `SV:634` | `createTransferObject` (→`EU:3341`) + **`StructureFactory.eINSTANCE.createMapping()`** (`SV:644`), `ns.getElements().add` (`SV:647`), `trObj.setName(getUniqueName(entity))` (`SV:648`), `mapping.setTarget(entity)` (`SV:650`), `trObj.setMapping(mapping)` (`SV:651`), loop `createAttributeBinding(trObj, df)` (`SV:660`, →`EU:4839`) | **Designer-only** | the *mapped TO* creator (G1.10). Called by `CM:1882` and by `OD:2954` (`entity.addTransferObjectType(diagram.target)`). |
| `createEntity` | `SV:261` | `EsmUtils.createEntity` (`SV:265`) + `updateRepresentations` (`SV:230`) | EsmUtils + Sirius | Sirius `ClassTree`/page trees created; no model write of its own. |
| `createTransferObject` | `SV:273` | `EsmUtils.createTransferObject` (`SV:277`) + `updateRepresentations` | EsmUtils + Sirius | idem. |
| `createActor` | `SV:147` | `EsmUtils.createActor` (`SV:151`) + `DialectManager…createRepresentation("Menu Table")` | EsmUtils + Sirius | idem. |
| `updateRepresentations` | `SV:230` | `EsmUtils.fixTransferUi` (`SV:235`) + `updateRepresentation` ×4 (Sirius trees) | EsmUtils + Sirius | Sirius-only side effects. |

SV methods with model writes but **no** `EsmUtils` delegation, from a full scan
(`Factory.eINSTANCE.create*` / `.add(` / `.set*` / `EcoreUtil.delete`): only
`addTransferObjectType` (above), plus `updateIconName`/`updateApplicationIcon`
(`SV:213/218`, plain `setIconName`/`setApplicationIcon` — pure setters) and
`deleteDiagram` (`SV:474`, deletes a Sirius `DSemanticDiagram`, not ESM model).
Everything else delegates to `EsmUtils`.

---

## C. `esm.odesign` declarative tools

The odesign does **not** use `ExternalJavaAction` for model change. The only
`ExternalJavaAction` (9 uses) is `name="open_script"`,
`id="hu.blackbelt.judo.jcl.ide.eclipse.sirius.scripteditor.ScriptEditorAction"`
(`OD:1851, 3518, 3549, 5621, 5670, 14899, 14914, 15520, 15535`) — opens the JCL
script editor, no mutation. The `ownedJavaExtensions` are `SV`
(`OD:14256`) and Sirius `StandardServices` (`OD:14259`).

Model change is expressed as EMF model-operations (`CreateInstance`, `SetValue`,
`RemoveElement`, `Unset`) or AQL calls into `SV`/`EU`.

### C1. Creation tools

| Tool (name / label) | odesign line | operation | location |
|---|---|---|---|
| `createAttribute` / `Attribute` | `OD:378` | `ChangeContext self.getDataFeatureReferenceMember()` + `container.createAttribute()` (SV→`EU:3355`) + `SetValue(name, required, binding)` | mixed: SV→EsmUtils + declarative defaults |
| `createOneWayAssociation` / `Unidirectional` | `OD:577` | `source.createOneWayRelation(target)` (SV→`EU:3420`) + `SetValue(name, binding)` | EsmUtils + declarative |
| `createTwoWayAssociation` / `Bidirectional` | `OD:717` | `source.createTwoWayRelation(target)` (SV→`EU:3479`) + `SetValue(name)` ×2 | EsmUtils + declarative |
| `createAction` / `Action` | `OD:827` | `self.createOperation(null)` (SV→`EU:3528`) + `SetValue(name)` | EsmUtils + declarative |
| `createFunction` / `Function` | `OD:943` | `source.createOperation(target)` (SV→`EU:3528`) + `SetValue(name)` | EsmUtils + declarative |
| `createPrimitiveQuery` / `Primitive query` | `OD:1080` | `container.createQuery()` (SV→`EU:3401`) + `purifyAttribute()` (`EU:purifyAttribute`) + `SetValue(name)` | EsmUtils + declarative |
| `createComplexQuery` / `Complex query` | `OD:1191` | `container.createComplexQuery()` (SV→`EU:3457`) + `purifyRelation()` + `SetValue(name)` | EsmUtils + declarative |
| `createEntityType` / `Entity` | `OD:3352` | `self.createEntity()` (SV→`EU:3319`) + `SetValue(name)` | EsmUtils |
| `createTransferObjectType` / `Transfer object` | `OD:5422` | `self.createTransferObject()` (SV→`EU:3341`) + `SetValue(name)` | EsmUtils |
| `createActorType` / `Actor` | `OD:6067` | `self.createActor()` (SV→`EU:3306`) + `SetValue(name)` | EsmUtils |
| `createEnumeration` / `Enumeration` | `OD:3792` | **`CreateInstance(type::EnumerationType)`** + `SetValue(name)` | **Designer-declarative** (no `EsmUtils.createEnumerationType`) |
| `createEnumerationMember` / `Literal` | `OD:3885` | **`CreateInstance(type::EnumerationMember)`** + `SetValue(ordinal = self.getNextOrdinal())` (`EU:3126`) + `SetValue(name)` | Designer-declarative + `EsmUtils.getNextOrdinal` |
| `createPackage` / `Package` | `OD:4128` | **`CreateInstance(namespace::Package)`** + `SetValue(name = getUniqueName('package'))` | **Designer-declarative** (no `EsmUtils.createPackage`) |
| `createMeasure` / `Measure` | `OD:6775` | **`CreateInstance(measure::Measure)`** + `SetValue(name, symbol)` | **Designer-declarative** (no `EsmUtils.createMeasure`) |
| `createMeasureDefinitionLink` / `Link` | `OD:6863` | **`CreateInstance(measure::MeasureDefinitionTerm)`** + `SetValue(unit, exponent)` | **Designer-declarative** (no `EsmUtils.addUnit`) |
| `createUnitTable` / `Units table` | `OD:6905` | table creation (declarative) | Designer-declarative |
| `createTransferObjectMapping` / `Mapping` | `OD:5519` | **`CreateInstance(structure::Mapping)`** + `SetValue(target)` | **Designer-declarative** (no `EsmUtils.setMapping`) |
| `createInheritance` / `Inheritance` | `OD:3449` | **`self.addGeneralization(target)`** → `structure.Class.addGeneralization` | **ecore EOperation** (`GEN:260`; body = `StructureFactory.createGeneralization` + `setTarget` + `getGeneralizations().add`) — not in `EsmUtils` |
| `createMixin` / `Mixin` | `OD:5552` | `self.addGeneralization(target)` | ecore EOperation (same) |
| `createAccess` / `Access` | `OD:6186` | `self.createAccess(target)` (SV→`EU:3237`) | EsmUtils |
| `createPrincipal` / `Principal` | `OD:6161` | **`SetValue(principal)`** (raw edge target) | **Designer-declarative** (no `EsmUtils.setPrincipal`) |

### C2. Delete tools

| Tool | odesign line | operation | location |
|---|---|---|---|
| `noDelete` | `OD:305` | none (delete disabled) | — |
| `deleteEntityType` | `OD:3562` | `element.deleteClass()` (SV→`EU:6201`) | EsmUtils |
| `deleteTransferObjectType` | `OD:5688` | `self.deleteClass()` | EsmUtils |
| `deletePackage` | `OD:4206` | `element.deletePackage()` (SV→`EU:6281`) | EsmUtils |
| `deleteAttribute` (entity) | `OD:3592` | `element…deleteAttribute()` (SV→`EU:3612`) | EsmUtils |
| `deleteAttribute` (TO) | `OD:5720` | idem | EsmUtils |
| `deleteRelation` (entity) | `OD:3577` | `…deleteRelation()` (SV→`EU:3647`) | EsmUtils |
| `deleteRelation` (TO) | `OD:5736` | idem | EsmUtils |
| `deleteOperation` (entity) | `OD:3646` | `…deleteOperation()` (SV→`EU:3590`) | EsmUtils |
| `deleteOperation` (TO) | `OD:5779` | idem | EsmUtils |
| `deleteMapping` | `OD:5704` | `self.deleteReference()` (SV→`EU:6182`) | EsmUtils |
| `deleteAccess` | `OD:6357` | `self.deleteAccess()` (SV→`EU:3274`) | EsmUtils |
| `deleteMeasure` | `OD:6921` | `self.deleteMeasure()` (SV→`EU:3726`) | EsmUtils |
| `deleteEnumeration` | `OD:3634` | **`RemoveElement`** (raw) | **Designer-declarative** — no `EsmUtils.delete` |
| `deleteInheritence` | `OD:3607` | **`RemoveElement`** + `superType…purifyTransferObject()` | Designer-declarative + `EU:purifyTransferObject` |
| `deleteMixin` | `OD:5752` | **`RemoveElement`** + `purifyTransferObject()` | idem |
| `deletePrincipal` | `OD:6325` | **`SetValue(principal, null)` + `RemoveElement`** | Designer-declarative |

### C3. Drop tools (drag-drop / relocate)

| Tool | odesign line | operation | location |
|---|---|---|---|
| `dropEntityTypeToPackage` | `OD:3254` | `self.setNamespace(newSemanticContainer…)` (SV→`EU:3570`) | EsmUtils |
| `dropEntityTypeRepresentationToDiagram` | `OD:3304` | `self.setNamespace(...)` | EsmUtils |
| `dropEnumerationToPackage` | `OD:3279` | `SetValue(elements)` raw | Designer-declarative |
| `dropTransferObjectTypeToPackage` | `OD:5344` | `SetValue(elements)` raw | Designer-declarative |
| `dropPackageToPackage` | `OD:4057` | `SetValue(elements)` raw | Designer-declarative |
| `dropActorTypeToPackage` | `OD:6398` | `SetValue(elements)` raw | Designer-declarative |
| `dropAttribute` (to TO) | `OD:4720` | `self.createAttributeBinding(member)` (`EU:4839`) + `purifyAttribute()` (`EU:purifyAttribute`) | EsmUtils |
| `dropOperation` (to TO) | `OD:4767` | `self.createOperationBinding(member)` (`EU:4940`) | EsmUtils |
| `dropRelation` (to TO) | `OD:4814` | `self.createRelationBinding(member)` (`EU:4887`) + `purifyRelation()` | EsmUtils |
| `dropAttribute` (entity, reorder in compartment) | `OD:2819` | `SetValue(attributes)` + `purifyAttribute()` | mixed |
| `dropOperation` | `OD:2897` | `SetValue(operations)` raw | Designer-declarative |
| `drop*RepresentationToDiagram` (ext/actor/package) | `OD:2847/3304/4103/6374/6423/4861/5369` | `SetValue(elements)` raw / `setNamespace` | mixed |

### C4. Paste tools

| Tool | odesign line | operation | location |
|---|---|---|---|
| `pasteClass` | `OD:1468` | **declarative copy**: `SetValue(elements)`, `RemoveElement` ×3, `SetValue(dataType)` + `self.getModel().getElementByName(...)` | **Designer-declarative** (no `EsmUtils.paste`) |
| `pasteMemberToEntity` | `OD:1637` | **declarative copy**: `SetValue(attributes/dataType/relations/operations)` + `RemoveElement` | Designer-declarative |
| `pasteMemberToTransferObject` | `OD:1726` | idem + `self.purifyTransferObject()` | Designer-declarative + `EU:purifyTransferObject` |
| `copyContainers` (popup) | `OD:10949`, `OD:11838` | `target.copyContainer(self)` (SV→`EU:4575`) | EsmUtils |

### C5. Reconnect (retarget) tools — 12 of them

| Tool(s) | odesign lines | operation | location |
|---|---|---|---|
| `reconnectTarget/ Source{OneWay,TwoWay}Relation`, `reconnectTarget/ SourceRelation` | `OD:3663, 3687, 3712, 3736, 5843, 5866` | **`SetValue(target)` / `SetValue(relations)`** (raw) | **Designer-declarative** — no `EsmUtils` retarget helper (only `replace*Relation` rebuilds) |
| `reconnectTargetEntityInheritance`, `reconnectTargetTransferObjectInheritance` | `OD:3761, 5819` | `SetValue(target)` + `purifyTransferObject()` | mixed |
| `reconnectTargetMapping` | `OD:5796` | **`SetValue(target)`** raw, **no purify** | Designer-declarative |
| `reconnectTargetOperation` / `reconnectSourceOperation` | `OD:1030, 1053` | `SetValue(target)` / `SetValue(operations)` raw | Designer-declarative |
| `reconnectAccess` | `OD:6449` | `SetValue(target)` raw | Designer-declarative |

### C6. Rename (`DirectEditLabel`) and reorder popups

| Tool | odesign line | operation | location |
|---|---|---|---|
| `editLabel` (direct edit ⇒ **rename**) | `OD:354` | **`SetValue(name, var:0)`** raw | **Designer-declarative** — no `EsmUtils.rename`; no page/ref cascade (unlike `fixTransferUi` which expects renames) |
| `moveUp` / `moveDown` popups | `OD:1360, 1400, 1440, 14726, 17151, 17434, 18054, 18521, 18754, 20112` (13+13 uses) | **`self.…moveUp()` / `moveDown()`** = ecore EOperation | **ecore EOperation** (`GEN:288, 316, 607`; body = `EList.move(index±1, this)`) — relative ±1 only; **not** in `EsmUtils` |
| `OrderItems:OrderFeatures` / `Sort attributes, relations and operations` | `OD:14060` | `sortClassFeatures()` (SV→`EU:2891`) | EsmUtils |

### C7. UI widget popup menus (`OperationAction` in `popupMenus`) — declarative twins of A2

`ClassTree::Class::CreateMenu` (`OD:8264, 12793, 13147, 13304, 13329`),
`CreateWidget` (`OD:10334, 11430, 11710, 12094`), `CreateContainer`
(`OD:10668, 11804`), `CreateColumn` (`OD:9575`), `Create operations...`
(`OD:9706, 9836, 12209, 12338`), `Create filter...` (`OD:10020, 12522`).

| Tool | odesign line | create / defaults | location |
|---|---|---|---|
| `createTextField` / `Text` | `OD:10480` | `CreateInstance(ui::TextField)`; `name`=`getUniqueName()`, `label`=`self.name` | Designer-declarative |
| `createDivider` | `OD:10512` | `CreateInstance(ui::Divider)`; `name` | Designer-declarative |
| `createIcon` | `OD:10539` | `CreateInstance(ui::Icon)`; `name`, `iconName="texture"` | Designer-declarative |
| `createPlaceholder` | `OD:10571` | `CreateInstance(ui::Placeholder)`; `name` | Designer-declarative |
| `createActionGroup` | `OD:10598` | `CreateInstance(ui::ActionGroup)`; `name`, `label=$name`, `iconName="chevron-down"` | Designer-declarative |
| `createActionButton` | `OD:10635` | `CreateInstance(ui::ActionButton)`; `name`, `label=$name` | Designer-declarative |
| `createGroup` | `OD:10669` | 2× `CreateInstance(ui::Group)`; `name`, `basis=30`, `label` (2nd = `name.toUpperFirst()`) | Designer-declarative |
| `createTabbar` / `Tabs` | `OD:10732` | `CreateInstance(ui::TabBar)`; `name`, `basis=30` | Designer-declarative |
| `createStepper` / `Stepper` | `OD:10764` | `CreateInstance(ui::Stepper)`; `name`, `basis=30` (precondition `… and false` ⇒ disabled) | Designer-declarative |
| `splitHorizontal` | `OD:10802` | `getAllComponents()`, `layout=VERTICAL`, 2× `CreateInstance(ui::Group)` `Top`/`Bottom` `stretch=BOTH`, move children | Designer-declarative |
| `splitVertical` | `OD:10873` | idem `HORIZONTAL`, `Left`/`Right` | Designer-declarative |

**Note:** the odesign uses `basis=30` on Group/TabBar/Stepper while the CM
`createAddGroupAction`/`createAddTabsAction` set **no** `basis` — CM and odesign
widget defaults already disagree.

### C8. Properties view (set / wire) — declarative

45 `properties:DialogModelOperation`, plus `TextDescription`/`SelectDescription`/
`RadioDescription`/`CheckboxDescription`/`ButtonDescription`/`ListDescription`
etc. These mutate via FMF `SetValue`/`Unset` or delegate to `SV` services
(`setNamespace`, `createAccess`, `setEntityAbstract`, `overrideOperation`,
`updateOperartionMenuItemOperationName`, `removeEmptyPages`,
`addFeaturesToRepresentations`, `copyColumns`, `copyFilters`,
`isReferred`-guarded deletes, …). Full op list from an AQL scan of the whole
odesign — mutating services reached: `addAllPages, addDataColumn, addDataField,
addDataFilter, addFeaturesToRepresentations, addForm, addOperationForm,
addOperationFormToActionGroup, addOperationFormToTableActions,
addOperationFormToTableRowActions, addRelationColumn, addTable,
addTabularReferenceField, addTransferObjectType, addView, copyColumns,
copyContainer, copyFilters, createAccess, createActor, createAttribute,
createAttributeBinding, createComplexQuery, createEntity, createOneWayRelation,
createOperation, createOperationBinding, createQuery, createRelationBinding,
createTransferObject, createTwoWayRelation, deleteAccess, deleteAttribute,
deleteClass, deleteMeasure, deleteOperation, deletePackage, deleteReference,
deleteRelation, deleteUnit, overrideOperation, purifyAttribute, purifyRelation,
purifyTransferObject, removeEmptyPages, replaceOneWayRelation,
replaceTwoWayRelation, setEntityAbstract, setNamespace, sortClassFeatures,
updateOperartionMenuItemOperationName`.
Of these only **`addTransferObjectType`** is Designer-only (B1); the rest
delegate to `EsmUtils`. Plus ecore EOperations `addGeneralization`,
`moveUp`, `moveDown`.

---

## D. Other Designer modules

| Module | file:line | what it does | location |
|---|---|---|---|
| `designer-wizard` | `EsmModelWizard.java:73` `performFinish` → `JudoModelingProjectWorkspaceConfigurator.run` | project scaffold; copies a **template `.model`** resource wholesale | not a per-element mutator |
| `designer-eclipse-runtime` | `JudoModelingProjectWorkspaceConfigurator.java:437, 456` | `newModel.setName(projectCreationData.getProjectName())` — **rename of the root Model** on project create | Designer-only (rename) |
| `designer-templatemodel-default` | `DefaultEsmTemplateModelProvider.java:40` | loads `model/DefaultModel.model` (static XMI) — the "fill/template" model | static resource, no Java mutator |
| `designer-templatemodel-empty` | `EmptyEsmTemplateModelProvider.java` | empty template | static resource |
| `designer-defaultmodelfactory` | `JudoDesignerDefaultResourceFactoryImpl.java:56` | XMI resource factory, no model write | — |
| `designer-eclipse-runtime/actions/*` | `SortModelActionDelegate`, `FixModelActionDelegate`, … | call `EsmUtils.sortModelElements` (`EU:2672`) / `fixModel` (`EU:2812`) via the generator/launcher | EsmUtils |
| `designer-wizard/WizardUtils.java` | — | viewpoint/project helpers only, no model write | — |

Not surveyed in depth (no ESM-model writes): `EsmNavigatorLabelProvider`,
`EsmNavigatorContentProvider`, `EsmItemProviderAdapterFactory`,
`VirtualFolder*`, `colorpicker/*`, `iconpicker/*`, launcher classes.

---

## Gap verification vs `esmutils-gaps.md`

Method-existence checks are direct greps of `EU` public API (284 public static
declarations; mutators only). "Confirmed" = the claimed `EsmUtils` method does
**not** exist and Designer does the work outside `EsmUtils`.

### G1 — create, no EsmUtils creator

| id | claim | verdict | evidence |
|---|---|---|---|
| G1.1 | `createPackage` missing; Designer does it | **CONFIRMED** | no `createPackage` in `EU`; `CM:856` `NamespaceFactory.createPackage`, `OD:4128` `CreateInstance(namespace::Package)`. |
| G1.2 | `create<Kind>Type` missing | **CONFIRMED** | no `createStringType/…/createCustomType` in `EU`. (No Designer Java creator either — only `createEnumerationType`.) |
| G1.3 | `createEnumerationType` missing (Designer `TypeFactory`) | **CONFIRMED** | no `createEnumerationType` in `EU`; `CM:940` `TypeFactory.createEnumerationType`, `OD:3792` `CreateInstance(type::EnumerationType)`. |
| G1.4 | Designer sets `ordinal=members.size()`; "EsmUtils only has `getNextOrdinal`" | **CONFIRMED (with correction)** | `CM:1577` `setOrdinal(members.size())` — confirmed. `EU:3126 getNextOrdinal` **does exist** (so "only has" is right about a creator, but note **ordinal semantics differ**: CM 0-based `size()` vs `getNextOrdinal` 1-based first-free vs `OD:3885` uses `getNextOrdinal`). No `EsmUtils.createEnumerationMember` / `addEnumerationMember`. |
| G1.5 | `createMeasure`/`addUnit`/`createMeasuredType` missing | **CONFIRMED** | `EU` has only `deleteUnit` (`EU:3700`) / `deleteMeasure` (`EU:3726`). `OD:6775`/`OD:6863` create via `CreateInstance`. |
| G1.6 | `addClaim` missing | **CONFIRMED** | no `addClaim` in `EU`; no Designer creator either. |
| G1.7 | `addMenuItemGroup`/`addMenuItemOperation` missing | **CONFIRMED** | only `createAccess` → `MenuItemAccess` (`EU:3237`); no group/operation adders (only getters `getMenuItemsWithoutGroup`, `getAllDescendantsGroup`, `getSelectableMenuItemOperations`). |
| G1.8 | `UiFactory` widget creators Designer-only | **CONFIRMED** | 11 CM widget actions (A2) + 11 odesign `OperationAction`s (C7) all `UiFactory`/`CreateInstance`; `EU` has no `addGroup/addTabBar/addStepper/addDivider/addIcon/addTextField/addPlaceholder/addActionGroup/addActionButton`. **Correction:** CM has **no Stepper** action (Stepper is OD-only), and CM/OD defaults for `basis` already disagree. |
| G1.9 | `createStaticData/StaticNavigation/EntitySequence/NamespaceSequence/InvariantConstraint/Annotation` missing | **CONFIRMED** | none present in `EU` (grep: `StaticData` 0, `EntitySequence` 0, `NamespaceSequence` 0, `InvariantConstraint` 0; `Annotation` only getters `getApplicableAnnotations`/`getInheritedConstraintNames`). |
| G1.10 | mapped TO via `Services.addTransferObjectType` not in EsmUtils | **CONFIRMED** | `SV:634` is the only Designer model-writer that is not an `EsmUtils` delegate (B1); called by `CM:1882` and `OD:2954`. |

### G2 — wiring, no EsmUtils setter

| id | claim | verdict | evidence |
|---|---|---|---|
| G2.1 | `addSuperType` missing; auto Generalization | **CONFIRMED (nuance)** | no `addSuperType`/`setSuperTypes` in `EU`. But the capability **exists as an ecore EOperation** `structure.Class.addGeneralization` (`GEN:260`, `OD:3449/5552`) — implemented in the genmodel body, not `EsmUtils`. So a CLI could reuse the EOperation rather than a new `EsmUtils.addSuperType`; no cycle-check exists anywhere. |
| G2.2 | `setPrincipal` missing | **CONFIRMED** | no `setPrincipal` in `EU`; `OD:6161` raw `SetValue(principal)`, `OD:6325` raw unset. |
| G2.3 | `setMapping` missing (+ purify cascade) | **CONFIRMED** | no `setMapping` in `EU`; `OD:5519` `CreateInstance(Mapping)+SetValue(target)`; `OD:5796 reconnectTargetMapping` raw `SetValue(target)` **with no purify** — so the Designer has no cascade either. |
| G2.4 | `setInput`/`setOutput`/`addFault` missing | **CONFIRMED** | no `setInput`/`setOutput`/`addFault` public methods (`EU:3541/4959` are `op.setOutput`/`op.setInput` **inside** `createOperation`, not standalone setters). |
| G2.5 | flags no mutator sets (`confirmation`, `requiredBy`, …) | **CONFIRMED** | `EU` contains **no** occurrence of `requiredBy` or (case-insens) `customImplementation` except the single `op.setCustomImplementation(false)` (`EU:3550`). The Designer also never sets them. |

### G3 — structure edits, no EsmUtils method

| id | claim | verdict | evidence |
|---|---|---|---|
| G3.1 | `move(element, index)` missing | **CONFIRMED (nuance)** | no `move`/`reorder` in `EU`. Designer reorder = raw `EList.move` in `CM:3260/3279` and ecore EOperations `moveUp`/`moveDown` (`GEN:288/316/607`, only ±1). No absolute-index `EsmUtils.move`. |
| G3.2 | `relocate(element, newParent, index)` missing (+ cycle guard) | **CONFIRMED** | no `relocate` in `EU`. Designer relocate = raw list `.add()` in `CM:3461/3466/3472` (`Move to...`) and raw `SetValue(elements)`/`setNamespace` in the drop tools. Cycle guard is only a **dialog filter** (`EcoreUtil.isAncestor`, `CM:3370`), not a model method. |
| G3.3 | generic `delete(element)` missing (UI widgets/Claim/MenuItems/types) | **CONFIRMED** | `EU` deletes are narrow: `deleteOperation/deleteAttribute/deleteRelation/deleteAccess/deleteUnit/deleteMeasure/deleteReference/deleteClass/deletePackage`. Designer deletes enumerations, annotations, actors, enum-members, tabular children, visual elements via **raw `EcoreUtil.delete(x, true)`** (`CM:555,1624,1639,1671,1731,2479`) and enumerations/mixins/principal via raw `RemoveElement` in `OD`. |
| G3.4 | `delete --cascade` removing inbound refs for any element | **CONFIRMED** | `EsmUtils.deleteClass`/`deleteReference` do the inbound-ref cleanup only for `Class` (there is a private `getInverseReferences` at `SV:2288`); no generic version. Raw `EcoreUtil.delete(…, true)` used elsewhere does **not** clean inbound refs. |
| G3.5 | `unset(element, feature)` missing | **CONFIRMED** | no `unset` in `EU`; `OD` uses EMF `Unset` (32 uses) or raw `SetValue(x, null)` (e.g. deletePrincipal). |

### G4 — EsmUtils bugs

| id | claim | verdict | evidence |
|---|---|---|---|
| G4.1 | `addFeaturesToRepresentations` NPE when view/form/table missing | **CONFIRMED** | `EU:5064+` dereferences `transferObject.getView()/getForm()/getTable()` with no null guard → NPE if a page is absent. |
| G4.2 | `fixTabularColumns` CCE with a `RelationColumn` | **CONFIRMED** | `EU:4662` casts every `Column` to `DataColumn` (`EU:4668`); a `RelationColumn` throws CCE. Same for `fixTabularFilters` (`EU:4691`). |
| G4.3 | `fixReferences` never re-links `requiredBy` | **CONFIRMED** | `EU:4719-4802` handles `hiddenBy`, `enabledBy`, `DataField`, `ReferenceField`, `ActionGroup`, `Container`, `TabularReferenceField` (columns/filters) — **no** `requiredBy`; `grep -i requiredby EU` = 0 hits. |
| G4.4 | `customImplementation` only ever set to `false` | **CONFIRMED** | `EU:3550` `op.setCustomImplementation(false)` is the only write in `EU`. |

**Wrong / mis-attributed gap claims:** none of G1–G4 is flatly wrong. Two need
correction: **G1.4** (`getNextOrdinal` exists and the odesign *does* use it — the
gap is only "no creator", plus the CM's `members.size()` ordinal is
inconsistent), and **G1.8** (Stepper is not a CM action). **G2.1/G3.1** have
existing ecore-EOperation implementations (`addGeneralization`,
`moveUp`/`moveDown`) that a CLI could reuse instead of a brand-new `EsmUtils`
method.

---

## NEW gaps (not in G1–G4)

| id | gap | Designer site | what is missing in `EsmUtils` |
|---|---|---|---|
| **N1** | **Rename** with no cascade | `OD:354 editLabel` (`SetValue(name)`); `JudoModelingProjectWorkspaceConfigurator.java:437/456` | no `EsmUtils.rename(element, name)`; nothing re-runs `fixTransferUi` (which expects `<TO>_View_Edit` names) or `fixReferences` after a rename. CLI `rename` has no pipeline. |
| **N2** | **Split container** | `CM:2994/3028`; `OD:10802/10873` | no `EsmUtils.splitContainer(container, orientation)`; logic (getAllComponents → clear → setLayout → 2 Groups w/ stretch → move children) is duplicated in CM and OD **and they disagree** (CM sets no `basis`; OD sets `basis`? — CM sets none, OD sets `stretch=BOTH` only; names differ `Top/Bottom` vs `Top/Bottom` ok, CM lacks OD's `basis`). |
| **N3** | **Copy/paste of classes & members** | `OD:1468 pasteClass`, `OD:1637`, `OD:1726` | no `EsmUtils.paste(target, copiedElement)`; `copyContainer` (`EU:4575`) covers **UI containers only**, not `Class`/`DataMember` paste (dataType re-resolution, dedup by name). |
| **N4** | **Retarget an existing relation/mapping/supertype** | `OD:3663…5866` (12 reconnect tools) | no `EsmUtils.reconnectTarget(element, newTarget)`; only `replaceOneWayRelation`/`replaceTwoWayRelation` (rebuild) exist. `reconnectTargetMapping` does a bare `SetValue(target)` with **no `purifyTransferObject`** — a latent bug the CLI must not copy. |
| **N5** | **Absolute-index reorder** | `CM:3260/3279` raw `EList.move`; `OD` `moveUp/moveDown` ±1 | no `EsmUtils.moveTo(element, index)`; only ±1 ecore EOperations. CLI `move --index` has no equivalent. |
| **N6** | **Widget defaults disagree** (CM vs OD vs none) | `CM:2939` (no `basis`) vs `OD:10669` (`basis=30`) | no single `EsmUtils` widget factory to own the defaults (also `Icon.iconName`, `ActionGroup.iconName`). |
| **N7** | **`ui::OperationForm` creation** | `CM:2913` (`UiFactory.createOperationForm` + `setOperation(name-string)`) | no `EsmUtils.addOperationFormToActionGroupByName`; `EU:4378 addOperationFormToActionGroup` exists but CM doesn't use it and sets the operation as a **string**. |
| **N8** | **Delete-with-inbound-refs is class-only** | (see G3.4) | `getInverseReferences` (`SV:2288`) is private in `Services`, not reusable from `EsmUtils`; generic `delete` would need it in `EU`. |
| **N9** | **`Annotation` create/delete** | none in CM except delete (`CM:1639` raw EcoreUtil) | verified absent from `EU` (`G1.9`), but worth calling out that **delete** of `Annotation` is also Designer-only, not just create. |

---

## Counts

- **Designer Java action-producing methods in `CM` that change the model:**
  **59** (machine-classified). Of these **38 touch `EsmUtils`** and **24 touch
  Designer-only mutation** (3 overlap = *mixed*: `createSplitHorizontallyAction`,
  `createSplitVerticallyAction` — `EsmUtils.getAllComponents` + `UiFactory`;
  `addMoveActions` = 3 menu actions — `EsmUtils.getModel` for the dialog + raw
  `EList.move` / raw reparent).
  Action-method breakdown: create/structure 15, UI-widget/container 15,
  delete 11, move/reorder 4, sort 1, pages/representation 10, add-TO 1,
  add-features 1, feature-from-TO 1, copy 1 (overlaps allowed across groups).
  User-visible menu actions ≈ 62 (helpers like `addMoveActions` = 3 actions,
  `createRemoveEmptyPagesAction` ×3 overloads, `addTabularChildActions` = 3 deletes).
- **CM Designer-only:** **24** action methods → `createAddPackageAction`,
  `createAddEnumerationAction`, `createAddEnumMemberAction`,
  `createAddTransferObjectAction`(→`SV`), the 12 widget/container creators
  (`Text, Divider, Icon, Placeholder, ActionGroup, ActionButton, ActionButton→AG,
  Group, Group→SwitchView, Tabs, SplitH, SplitV`; 2 of these *mixed*), the 6
  raw-`EcoreUtil.delete` paths (`Delete Enumeration, Annotation, Actor,
  Enum Member`, `addTabularChildActions`, `addDeleteVisualElementAction`) and
  `addMoveActions` (*mixed*).
- **`SV` Designer-only:** **1** (`addTransferObjectType`). **Eclipse-runtime
  Designer-only rename:** **1** (project configurator).
- **odesign model-changing tools:** **97 `ownedTools`** (5 node-create, 6
  container-create, 9 edge-create, **17 delete**, 12 reconnect, 22 container-drop,
  3 paste, 1 direct-edit, 8 GroupMenu, 7 DoubleClick, 3 TreeNav, 2 OperationAction,
  1 TableNav, 1 TableCreation) + **65 `menuItemDescriptions`** (OperationAction)
  in `popupMenus` (+ 17 `MenuItemDescriptionReference`), **45**
  `properties:DialogModelOperation`. Only **1** java action id
  (`ScriptEditorAction`, name `open_script`), non-mutating.
- **Gaps:** G1.1–G1.10 **all confirmed** (G1.4/G1.8 corrected), G2.1–G2.5 **all
  confirmed** (G2.1 has an ecore-EOperation caveat), G3.1–G3.5 **all confirmed**
  (G3.1 has the ecore-EOperation caveat), G4.1–G4.4 **all confirmed**.
  **0 wrong.** **9 new gaps** (N1–N9).
