# EsmUtils mutator catalog

Source: `judo-meta-esm/model/src/main/java/hu/blackbelt/judo/meta/esm/runtime/EsmUtils.java` (7829 lines).

Designer refs: `CM` = `designer/.../EsmContextMenuActionProvider.java` (direct Java context-menu actions), `SV` = `designer/.../Services.java` (AQL service wrapper, 1:1 delegation unless noted), `OD` = `designer/description/esm.odesign` (Sirius tool/property that invokes the SV wrapper). Line numbers are from the current working tree.

## Counts

- `public static` declarations: 335 (3 constants, 1 nested class `Rate`, 331 methods)
- Mutating methods: **73** (overloads counted separately)
- Pure getters/predicates: **258** method declarations (232 distinct names)
- Mutators with no designer caller: sortModelElements, fixModel
- Mutators that are only called through a Services wrapper with no odesign/CM use: fixAttributeProperties, fixRelationProperties, fixTabularColumns, fixTabularFilters, fixReferences (indirect via copyContainer), copyContainers, operationToTableOperation (indirect via addOperationFormToTable*), setDefaultIcon x3 / setDefaultFilterOperationType (indirect via add*)

## Flags no EsmUtils mutator sets

These code-generation-relevant features are **never** written by any EsmUtils mutator, so a CLI must set them with plain feature setters or new helpers:
`confirmation`, `requiredBy`, `postCallAccessNavigation`, `identifier`, `isBulk` on an `Operation` (only `TableOperation.isBulk` is set), `Access` realm/navigation, `ActorType` kind/realm, `EntityType.optional`, `Parameter` on input for createOperation, `relationKind`/`memberType` on TwoWay relations, `reverseCascadeDelete` (only copied by replace*), and `lower` on new relations (EMF default). `hiddenBy`/`enabledBy` are only **re-resolved by name** in `fixReferences`; nothing creates them.

`customImplementation` is set only to `false`, in `createOperation` (and so in `createOperationBinding` and `overrideOperation`). `required` is set only in `createAttributeBinding` (copied from the entity attribute).

## Behaviour notes

- `createEntity` makes an EntityType that is **self-mapped** (`Mapping.target = itself`) with CRUD flags = false. `createAttribute` / `createOneWayRelation` on an entity set `binding = self`; on a plain TO they set `memberType = TRANSIENT` (and `relationKind = AGGREGATION` for relations).
- New relations, accesses and entities always start with `createable/updateable/deleteable = false`. Nothing in EsmUtils turns CRUD on; that is a manual edit.
- `createOperation(owner, null)` gives an "action" with no output. `createOperation(owner, target)` gives a "function" with output `[1..1]`. Operations on a non-entity TO are `STATIC`.
- `addFeaturesToRepresentations` needs view/form/table to exist first (call `addAllPages`/`fixTransferUi`). Otherwise it throws an NPE.
- `fixTabularColumns`/`fixTabularFilters` cast every element to `DataColumn`/`DataFilter`. A `RelationColumn` throws a `ClassCastException`.
- `createRelationBinding` adds to `relations` twice. EMF containment makes the second add a no-op.
- The Designer cascades go `delete*` → `deleteReference` → `purifyTransferObject` → `purifyAttribute`/`purifyRelation` → `fix*Properties`. CRUD and `memberType` get reset whenever a mapping goes away.


## Mutator table

| # | Method | Line | Signature | Creates | Sets (feature = value) | Gen-relevant flags | Designer action |
|---|---|---|---|---|---|---|---|
| 1 | `sortModelElements` | 2672 | `void sortModelElements(Namespace element)` | — | `namespace.elements`=sorted by type order then name, recursive | — | none |
| 2 | `addView` | 2685 | `TransferObjectView addView(TransferObjectType self)` | ui::TransferObjectView (self.view, containment) | `view.layout`=VERTICAL; `view.name`=<TO>_View_Edit; `view.label`=<TO> View / Edit; `self.view`=new view — *Idempotent: returns existing view if present.* | — | CM:3556 "Add View"; SV:2516 addView; OD:5254 "Add View" |
| 3 | `addForm` | 2704 | `TransferObjectForm addForm(TransferObjectType self)` | ui::TransferObjectForm (self.form) | `form.layout`=VERTICAL; `form.name`=<TO>_Form; `form.label`=<TO> Form — *Idempotent.* | — | CM:3569 "Add Form"; SV:2521; OD:5268 "Add Form" |
| 4 | `addTable` | 2721 | `TransferObjectTable addTable(TransferObjectType self)` | ui::TransferObjectTable (self.table) | `table.name`=<TO>_Table; `table.label`=<TO> Table — *Idempotent; no layout set.* | — | CM:3582 "Add Table"; SV:2526; OD:5282 "Add Table" |
| 5 | `addAllPages` | 2737 | `void addAllPages(TransferObjectType self)` | TransferObjectView; TransferObjectForm; TransferObjectTable (via addView/addForm/addTable) | — | — | CM:3595 "Add All Pages"; SV:2531; OD:5296 "Add All Pages" |
| 6 | `fixTransferUi` | 2743 | `void fixTransferUi(TransferObjectType self)` | view/form/table if missing (via addView/addForm/addTable) | `view.name/label`=<TO>_View_Edit / <TO> View / Edit (re-applied); `form.name/label`=<TO>_Form / <TO> Form; `table.name/label`=<TO>_Table / <TO> Table — *Renames pages after TO rename; always ensures all three pages exist.* | — | CM:797 "View/Edit Page", CM:816 "Form Page", CM:835 "Table Page", CM:2496/2514/2532 "Open View/Edit\|Form\|Table Page"; SV:235 updateRepresentations |
| 7 | `removeEmptyPages(TransferObjectType)` | 2783 | `void removeEmptyPages(TransferObjectType self)` | — | `self.view`=null if no components; `self.form`=null if no components; `self.table`=null if no columns | — | CM:3608 "Remove empty pages"; SV:2537; OD:5311 removeEmptyPagesFromTransferObject |
| 8 | `removeEmptyPages(Package)` | 2795 | `void removeEmptyPages(Package pkg)` | — | `(direct TO children)`=as removeEmptyPages(TO) — *Not recursive into sub-packages.* | — | CM:3623; SV:2539; OD:5325 removeEmptyPagesFromPackage |
| 9 | `removeEmptyPages(Model)` | 2802 | `void removeEmptyPages(Model model)` | — | `(all TOs in resource)`=as removeEmptyPages(TO) | — | CM:3636; SV:2541; OD:5339 removeEmptyPagesFromModel |
| 10 | `fixModel` | 2812 | `void fixModel(Model model)` | view/form/table for every TO lacking them | `(all TOs)`=fixTransferUi — *Adds pages to every TO in resource.* | — | none (not called by designer) |
| 11 | `sortClassFeatures` | 2891 | `void sortClassFeatures(Class clazz)` | — | `attributes`=sorted (DERIVED last, then name); `relations`=same; `operations (TO only)`=STATIC last, then name | — | CM:1864 "Sort attributes, relations and operations"; SV:1279; OD:5414 sortClassElements, OD:14070 |
| 12 | `createAccess` | 3237 | `Access createAccess(ActorType actor, TransferObjectType target)` | accesspoint::Access (actor.accesses); ui::MenuItemAccess (actor.menuItems) | `access.target`=target; `access.lower`=0; `access.upper`=-1; `access.createable`=false; `access.deleteable`=false; `access.updateable`=false; `access.name`=uniqueName(lowerFirst(target.name)); `menuItem.access`=access; `menuItem.name`=uniqueName("Menu"); `menuItem.label`=menuItem.effectiveLabel | createable, updateable, deleteable, lower, upper | SV:139 createAccess; OD:6205 "Access" tool |
| 13 | `deleteAccess` | 3274 | `boolean deleteAccess(Access access)` | — | `actor.menuItems`=remove MenuItemAccess referring to access (or with null access); `access`=removed | — | SV:144; OD:6368 deleteAccess |
| 14 | `createActor` | 3306 | `ActorType createActor(Namespace namespace)` | accesspoint::ActorType (namespace.elements) | `name`=uniqueName("Actor") — *No kind/realm/colors set (EMF defaults).* | — | SV:151; OD:6083 "Actor" createActorType |
| 15 | `createEntity` | 3319 | `EntityType createEntity(Namespace namespace)` | structure::EntityType (namespace.elements); structure::Mapping (entity.mapping, target=entity) | `name`=uniqueName("Entity"); `createable`=false; `updateable`=false; `deleteable`=false; `mapping.target`=entity (self-mapped) | createable, updateable, deleteable, mapping | SV:265 createEntity; OD:3371 "Entity" createEntityType |
| 16 | `createTransferObject` | 3341 | `TransferObjectType createTransferObject(Namespace namespace)` | structure::TransferObjectType (namespace.elements) | `name`=uniqueName("TransferObject") — *Unmapped; CRUD flags left at EMF defaults.* | — | SV:277; OD:5441 "Transfer object" |
| 17 | `createAttribute` | 3355 | `DataMember createAttribute(TransferObjectType owner)` | structure::DataMember (owner.attributes); structure::InheritedDataFeatureReference (attr.inherited) | `name`=uniqueName("attribute"); `dataType`=model.defaultPrimitive or first Primitive by FQName (returns null if none); `defaultExpression`=""; `getterExpression`=""; `binding`=self (if owner is EntityType); `memberType`=TRANSIENT (if owner not EntityType; entity keeps EMF default) — *required/identifier untouched.* | memberType, binding, dataType | CM:970 "Attribute"; SV:870; OD:393 "Attribute", OD:8275/13340 ClassTree CreateMenu::Attribute |
| 18 | `createQuery` | 3401 | `DataMember createQuery(TransferObjectType owner)` | DataMember via createAttribute; added also to owner.queries | `name`=uniqueName("query"); `memberType`=DERIVED; `isQuery`=true; `+`=createAttribute defaults | memberType, isQuery | SV:875; OD:1094 "Primitive query" (+purifyAttribute OD:1130) |
| 19 | `createOneWayRelation` | 3420 | `OneWayRelationMember createOneWayRelation(Class source, Class target)` | structure::OneWayRelationMember (source.relations); structure::InheritedRelationFeatureReference (rel.inherited) | `target`=target; `name`=uniqueName(lowerFirst(target.name)); `defaultExpression`=""; `getterExpression`=""; `rangeExpression`=""; `createable`=false; `updateable`=false; `deleteable`=false; `binding`=self (if source is EntityType); `memberType`=TRANSIENT (if source not EntityType); `relationKind`=AGGREGATION (if source not EntityType) — *lower/upper left at EMF defaults.* | createable, updateable, deleteable, memberType, relationKind, binding, rangeExpression | CM:1001 "One-way Relation..."; SV:930; OD:594 "Unidirectional", OD:8465/13525, OD:13931 "Relation" (TO) |
| 20 | `createComplexQuery` | 3457 | `OneWayRelationMember createComplexQuery(TransferObjectType owner)` | OneWayRelationMember owner->owner via createOneWayRelation; added to owner.queries | `name`=uniqueName("query"); `memberType`=DERIVED; `relationKind`=ASSOCIATION; `isQuery`=true; `+`=createOneWayRelation defaults | memberType, relationKind, isQuery, createable, updateable, deleteable | SV:882; OD:1205 "Complex query" (+purifyRelation OD:1241) |
| 21 | `createTwoWayRelation` | 3479 | `TwoWayRelationMember createTwoWayRelation(Class source, Class target)` | structure::TwoWayRelationMember rel (source.relations); structure::TwoWayRelationMember relBack (target.relations); 2x InheritedRelationFeatureReference | `rel.target`=target; `rel.primary`=true; `rel.name`=uniqueName(lowerFirst(target.name)); `rel.defaultExpression`=""; `rel.rangeExpression`=""; `rel.createable/updateable/deleteable`=false; `relBack.target`=source; `relBack.name`=uniqueName(lowerFirst(source.name)); `relBack.upper`=1; `relBack.defaultExpression/rangeExpression`=""; `relBack.createable/updateable/deleteable`=false; `rel.partner<->relBack.partner`=each other — *memberType/relationKind not set.* | primary, partner, upper, createable, updateable, deleteable, rangeExpression | CM:1033 "Bidirectional Relation..."; SV:939; OD:733 "Bidirectional", OD:8615/13670 |
| 22 | `createOperation` | 3528 | `Operation createOperation(TransferObjectType owner, Class outputTarget)` | operation::Operation (owner.operations); operation::Parameter output (if outputTarget!=null); operation::InheritedOperationReference (op.inherited) | `name`=uniqueName("action") if outputTarget null else uniqueName("function"); `output.name`=output; `output.target`=outputTarget; `output.lower`=1; `output.upper`=1; `binding`=""; `body`=""; `customImplementation`=false; `operationType`=STATIC if owner not EntityType (entity keeps EMF default) — *No input param; isBulk/confirmation untouched.* | customImplementation, operationType, output lower/upper, body, binding | CM:1154 "Operation" (outputTarget=self -> function); SV:856; OD:843 "Action" createOperation(null), OD:960 "Function" createOperation(target), OD:8714/8801/13766/13848 |
| 23 | `setNamespace` | 3570 | `boolean setNamespace(NamespaceElement element, Namespace target)` | — | `element container`=moved source.elements -> target.elements | — | CM:1753 "Move to..."; SV:577; OD:348 "Move element", OD:3274/3322 drop, OD:14545 Package property |
| 24 | `deleteOperation` | 3590 | `boolean deleteOperation(Operation operation)` | — | `operation`=removed; `OperationForm with null operationReference`=removed | — | CM:1716; SV:888; OD:3657/5790/13225 deleteOperation |
| 25 | `deleteAttribute` | 3612 | `boolean deleteAttribute(DataFeature dataFeature)` | — | `DataField/DataColumn/DataFilter/Claim referencing feature or its inherited ref`=removed; `dataFeature`=removed | — | CM:1686; SV:894; OD:3603/5732 deleteAttribute |
| 26 | `deleteRelation` | 3647 | `boolean deleteRelation(RelationFeature relationFeature)` | — | `ReferenceFields referencing rel/inherited (and partner/partner.inherited)`=removed; `partner (TwoWay)`=removed; `relationFeature`=removed | — | CM:1701; SV:945; OD:3588/5748/12996 |
| 27 | `deleteUnit` | 3700 | `boolean deleteUnit(Unit unit)` | — | `MeasureDefinitionTerm with unit`=removed; `unit`=removed | — | SV:965; OD:6512 deleteUnit (precondition not referred) |
| 28 | `deleteMeasure` | 3726 | `boolean deleteMeasure(Measure measure)` | — | `units`=deleteUnit each; `measure`=removed | — | SV:971; OD:6933 deleteMeasure |
| 29 | `fixAttributeProperties` | 3750 | `DataMember fixAttributeProperties(DataMember dataMember)` | — | `memberType`=MAPPED->TRANSIENT if owner unmapped; `binding`=null if owner unmapped or binding not in mapped entity attributes; `owner.queries`=remove member if isQuery | memberType, binding | SV:899 (wrapper only, no odesign ref); used by purifyAttribute |
| 30 | `purifyAttribute` | 3789 | `DataFeature purifyAttribute(DataFeature dataFeature)` | — | `self`=fixAttributeProperties; `DataMembers bound to it`=fixAttributeProperties; `DataField.dataFeature`=feature or feature.inherited (removed if no longer in owner); `DataColumn.dataFeature`=idem; `DataFilter.dataFeature`=idem | memberType, binding | SV:904; OD:1130 createPrimitiveQuery, OD:2842/4761 dropAttribute, OD:15869/17224 DataType property |
| 31 | `fixRelationProperties` | 3885 | `RelationFeature fixRelationProperties(RelationFeature rf)` | — | `relationKind`=AGGREGATION if source unmapped or target unmapped; `memberType`=TRANSIENT if target unmapped or (source unmapped & MAPPED); `binding`=null in those cases or if not in source entity relations; `createable/updateable/deleteable`=false if TRANSIENT; `source.queries`=remove if isQuery — *OneWayRelationMember only; no-op for TwoWay.* | memberType, relationKind, binding, createable, updateable, deleteable | SV:909 (wrapper only) |
| 32 | `purifyRelation` | 3953 | `RelationFeature purifyRelation(RelationFeature rf)` | — | `self`=fixRelationProperties; `OneWayRelationMembers bound to it`=fixRelationProperties; `TabularReferenceField.relationFeature`=rf or rf.inherited (removed if not in owner); `TRF columns/filters`=removed if not attributes of columnsOwner | memberType, relationKind, binding, createable, updateable, deleteable | SV:914; OD:1241 createComplexQuery, OD:4855 dropRelation |
| 33 | `purifyTransferObject` | 4053 | `TransferObjectType purifyTransferObject(TransferObjectType to)` | — | `createable/updateable/deleteable`=false if not mapped; `all attributes`=purifyAttribute; `all relations`=purifyRelation | createable, updateable, deleteable, memberType, relationKind, binding | SV:921; OD:1575 pasteClass, OD:1783/1803/1823 pasteMember, OD:3629 deleteInheritence, OD:3784 reconnectTargetEntityInheritance, +more |
| 34 | `setDefaultIcon(DataField)` | 4138 | `DataField setDefaultIcon(DataField dataField)` | — | `iconName`=by dataType: String=format-size, Numeric=numeric, Timestamp=calendar-clock, Time=clock-digital, Date=calendar-blank, Password=form-textbox-password, Boolean=toggle-switch, Enumeration=format-list-numbered, Binary=file-document-outline | iconName | SV:701 |
| 35 | `setDefaultIcon(DataColumn)` | 4154 | `DataColumn setDefaultIcon(DataColumn dataColumn)` | — | `iconName`=same table as DataField | iconName | SV:706 |
| 36 | `setDefaultIcon(DataFilter)` | 4170 | `DataFilter setDefaultIcon(DataFilter dataFilter)` | — | `iconName`=same table as DataField | iconName | SV:711 |
| 37 | `setDefaultFilterOperationType` | 4186 | `DataFilter setDefaultFilterOperationType(DataFilter dataFilter)` | — | `defaultOperation`=LIKE for String; EQUAL for Numeric/Timestamp/Time/Date/Password/Boolean/Enumeration/Binary | defaultOperation | SV:716 |
| 38 | `addDataField` | 4206 | `DataField addDataField(Container container, DataFeatureReference attrRef)` | ui::DataField (container.components) | `dataFeature`=attrRef.member if declared on root TO, else member.inherited; `iconName`=setDefaultIcon; `label`=effectiveLabel — *hiddenBy/enabledBy/requiredBy/col/row not set.* | iconName | CM:2583 "Feature from transfer object"; SV:767; OD:10362/11738 addFeatureFromTransferObject |
| 39 | `addDataColumn` | 4236 | `DataColumn addDataColumn(Tabular tabular, DataFeatureReference attrRef)` | ui::DataColumn (tabular.columns) | `dataFeature`=attrRef.member (no inherited switch); `iconName`=setDefaultIcon; `label`=effectiveLabel | iconName | CM:1187 "Column...", CM:2814; SV:776; OD:9599/10412/11454/12118 addColumnFromTransferObject |
| 40 | `addRelationColumn` | 4258 | `RelationColumn addRelationColumn(Tabular tabular, RelationFeatureReference relRef)` | ui::RelationColumn (tabular.columns) | `relationFeature`=relRef.member; `label`=effectiveLabel | — | CM:1224 "Relation column...", CM:2842; SV:785; OD:9627/10441/11482/12146 |
| 41 | `addDataFilter` | 4279 | `DataFilter addDataFilter(Tabular tabular, DataFeatureReference attrRef)` | ui::DataFilter (tabular.filters) | `dataFeature`=attrRef.member; `defaultOperation`=setDefaultFilterOperationType; `iconName`=setDefaultIcon; `label`=effectiveLabel | iconName, defaultOperation | CM:1332 "Filter..."; SV:808; OD:10044/12546 addFilterFromTransferObject |
| 42 | `addTabularReferenceField` | 4302 | `TabularReferenceField addTabularReferenceField(Container container, RelationFeatureReference relRef)` | ui::TabularReferenceField (container.components); DataColumn + DataFilter per target attribute (getAllAttributes) | `relationFeature`=member or member.inherited; `iconName`=table_rows; `label`=effectiveLabel; `col`=12; `representationComponent`="button" if association else "table"; `row`=4 if upper!=1 and aggregation | iconName, col, row, representationComponent | CM:2588 "Feature from transfer object"; SV:829; OD:10372/11748 |
| 43 | `addOperationForm` | 4356 | `OperationForm addOperationForm(Container container, OperationReference opRef)` | ui::OperationForm (container.components) | `operation`=opRef.member.name (string); `iconName`=chevron_right; `label`=effectiveLabel — *confirmation/postCallAccessNavigation/enabledBy not set.* | iconName | CM:2593; SV:838; OD:10382/11758 |
| 44 | `addOperationFormToActionGroup` | 4378 | `OperationForm addOperationFormToActionGroup(ActionGroup g, OperationReference opRef)` | ui::OperationForm (actionGroup.actions) | `operation`=opRef.member.name; `iconName`=chevron_right; `label`=effectiveLabel | iconName | SV:847; OD:10474 "Action from transfer object" |
| 45 | `operationToTableOperation` | 4399 | `TableOperation operationToTableOperation(OperationReference opRef, boolean isBulk)` | ui::TableOperation (detached); ui::OperationForm (tabOp.operationForm) | `tabOp.isBulk`=isBulk; `tabOp.operation`=opRef.member; `tabOp.name`=<op>TableOperation[Bulk]; `tabOp.label`=<op displayLabel>[ (BULK)]; `opForm.operation`=<op name>; `opForm.name`=<op>[Bulk]; `opForm.iconName`=chevron_right; `opForm.label`=effectiveLabel — *Not attached to any container; callers add it.* | isBulk, iconName | SV:1339 (wrapper; not wired in odesign) |
| 46 | `addOperationFormToTableActions` | 4436 | `TableOperation addOperationFormToTableActions(Tabular tabular, OperationReference opRef, boolean isBulk)` | TableOperation via operationToTableOperation (tabular.tableOperations) | `(see operationToTableOperation)`= | isBulk, iconName | CM:1371 "Action...", CM:1410 "Bulk Action..."; SV:1349; OD:9736/12239 (false), OD:9771/12274 (true) |
| 47 | `addOperationFormToTableRowActions` | 4453 | `TableOperation addOperationFormToTableRowActions(Tabular tabular, OperationReference opRef)` | TableOperation isBulk=false (tabular.rowOperations) | `isBulk`=false | isBulk, iconName | CM:1451 "Row Action..."; SV:1370; OD:9866/12368 |
| 48 | `copyColumns` | 4468 | `boolean copyColumns(Tabular tabular)` | EcoreUtil.copy of each target.table column not already present by name | `tabularReferenceField.columns`=+copies — *Only for TabularReferenceField.* | — | SV:1392; OD:9643/11498/11799 "All columns from transfer table" |
| 49 | `copyFilters` | 4507 | `boolean copyFilters(Tabular tabular)` | EcoreUtil.copy of target.table filters not present by name | `tabularReferenceField.filters`=+copies | — | SV:1397; OD:10060 "All filters from transfer table" |
| 50 | `copyContainers` | 4554 | `List<EObject> copyContainers(List<EObject> containers, Container toCopy)` | (per container) copyContainer | — | hiddenBy, enabledBy | SV:1180 (no odesign ref) |
| 51 | `copyContainer` | 4575 | `Container copyContainer(Container self, Container toCopy)` | deep copies of toCopy.components (View/Form) or of toCopy itself (Group) | `copies`=fixReferences(copy, rootTO); `self.components`=+copies | hiddenBy, enabledBy | CM:3159 "Copy elements from View/Form..."; SV:1186; OD:10980/11867 "Copy containers" |
| 52 | `fixTabularColumns` | 4662 | `Tabular fixTabularColumns(Tabular tabular, TransferObjectType type)` | — | `DataColumn.dataFeature`=re-resolved by name on type (removed if missing) — *Casts every column to DataColumn (ClassCastException on RelationColumn).* | — | SV:1216 (no odesign ref) |
| 53 | `fixTabularFilters` | 4691 | `Tabular fixTabularFilters(Tabular tabular, TransferObjectType type)` | — | `DataFilter.dataFeature`=re-resolved by name (removed if missing) | — | SV:1222 |
| 54 | `fixReferences` | 4719 | `void fixReferences(Component component, TransferObjectType type)` | — | `hiddenBy`=re-resolved by name on type (null if missing); `enabledBy`=idem; `DataField.dataFeature`=re-resolved; `ReferenceField.relationFeature`=re-resolved; `recursion`=SwitchView tabs, ActionGroup actions, Container components, TRF columns/filters — *requiredBy NOT re-resolved.* | hiddenBy, enabledBy | SV:1228; via copyContainer |
| 55 | `createAttributeBinding` | 4839 | `DataMember createAttributeBinding(TransferObjectType to, DataFeature dataFeature)` | DataMember via createAttribute (+InheritedDataFeatureReference) | `name`=dataFeature.name; `dataType`=dataFeature.dataType; `required`=dataFeature.required; `memberType`=MAPPED; `binding`=dataFeature; `getterExpression`=""; `defaultExpression`="" — *identifier not copied.* | memberType, binding, required, dataType | SV:595; OD:4745 dropAttribute, OD:4923 "Attribute from mapped entity", OD:5026 "Attributes from mapped entity" |
| 56 | `createRelationBinding` | 4887 | `OneWayRelationMember createRelationBinding(TransferObjectType to, RelationFeature rf)` | OneWayRelationMember via createOneWayRelation(to, rf.target) | `name`=rf.name; `lower`=rf.lower; `upper`=rf.upper; `memberType`=MAPPED; `binding`=rf; `getter/default/rangeExpression`=""; `createable/updateable/deleteable`=false (from createOneWayRelation); `relationKind`=AGGREGATION (from createOneWayRelation since TO source) — *Target is the entity relation target (caller usually retargets to a TO).* | memberType, binding, lower, upper, relationKind, createable, updateable, deleteable | SV:613; OD:2995 "Add transfer object", OD:4839 dropRelation, OD:4956 "Relation from mapped entity", OD:5057 "Relations from mapped entity" |
| 57 | `createOperationBinding` | 4940 | `Operation createOperationBinding(TransferObjectType to, Operation operation)` | Operation via createOperation(to,null); Parameter input (copy); Parameter output (copy); Parameter per fault (copy) | `name`=operation.name; `operationType`=MAPPED; `body`=""; `binding`=operation.name; `customImplementation`=false; `input.name`=input; `input.target/lower/upper`=copied; `output.name`=output; `output.target/lower/upper`=copied; `faults[].name/target/lower/upper`=copied | operationType, binding, customImplementation, input/output lower/upper | SV:631; OD:4792 dropOperation, OD:4989 "Operation from mapped entity", OD:5088 "Operations from mapped entity" |
| 58 | `addFeaturesToRepresentations` | 5064 | `boolean addFeaturesToRepresentations(TransferObjectType to)` | DataField in view+form, DataColumn+DataFilter in table (non-query attrs); TabularReferenceField in view+form (non-query rels); OperationForm in view (all ops) | `(see add* methods)`= — *NPE if view/form/table missing (call addAllPages first). Filter add is skipped if column already added (same includesFeature check).* | iconName, col, row, representationComponent, defaultOperation | CM:1905 "Add features to representations"; SV:737; OD:3062, OD:3099 "Add features to all representations" |
| 59 | `updateOperationMenuItemOperationName` | 5866 | `boolean updateOperationMenuItemOperationName(MenuItemOperation mio, Operation op)` | — | `mio.operationForm.name`=op.name; `mio.operationForm.operation`=op.name | — | SV:1328 updateOperartionMenuItemOperationName; OD:24409 MenuOperationItem Operation property |
| 60 | `updatePrimaryColor` | 6115 | `void updatePrimaryColor(ActorType actorType, String value)` | — | `primaryColor`=value | primaryColor | SV:177; OD:19564 |
| 61 | `updateSecondaryColor` | 6119 | `void updateSecondaryColor(ActorType actorType, String value)` | — | `secondaryColor`=value | secondaryColor | SV:182; OD:19580 |
| 62 | `updateTextPrimaryColor` | 6123 | `void updateTextPrimaryColor(ActorType actorType, String value)` | — | `textPrimaryColor`=value | textPrimaryColor | SV:187; OD:ActorType PropertiesGroup color picker |
| 63 | `updateTextSecondaryColor` | 6130 | `void updateTextSecondaryColor(ActorType actorType, String value)` | — | `textSecondaryColor`=value | textSecondaryColor | SV:192; OD:ActorType PropertiesGroup color picker |
| 64 | `updateBackgroundColor` | 6137 | `void updateBackgroundColor(ActorType actorType, String value)` | — | `backgroundColor`=value | backgroundColor | SV:197; OD:19628 |
| 65 | `updateSubtitleColor` | 6144 | `void updateSubtitleColor(ActorType actorType, String value)` | — | `subtitleColor`=value | subtitleColor | SV:202; OD:ActorType PropertiesGroup color picker |
| 66 | `updatePaperBackgroundColor` | 6148 | `void updatePaperBackgroundColor(ActorType actorType, String value)` | — | `paperBackgroundColor`=value | paperBackgroundColor | SV:210; OD:ActorType PropertiesGroup color picker |
| 67 | `deleteReference` | 6182 | `Boolean deleteReference(ClassReference classReference)` | — | `Mapping`=removed + purifyTransferObject(owner); `Access`=deleteAccess; `RelationFeature`=deleteRelation; `other`=EcoreUtil.remove — *Removing a Mapping cascades to CRUD=false and memberType TRANSIENT via purify.* | mapping, createable, updateable, deleteable, memberType | SV:679; OD:5716 deleteMapping |
| 68 | `deleteClass` | 6201 | `Boolean deleteClass(Class clazz)` | — | `attributes`=deleteAttribute each; `relations`=deleteRelation each; `ClassReferences targeting clazz (mappings, accesses, relations, params, generalizations)`=deleteReference; `superclasses`=purifyTransferObject; `clazz`=removed | createable, updateable, deleteable, memberType, relationKind, binding | CM:1609 "Delete <Type>"; SV:685; OD:3573 deleteEntityType, OD:5700 deleteTransferObjectType |
| 69 | `setEntityAbstract` | 6238 | `Boolean setEntityAbstract(EntityType entityType, Boolean value)` | — | `abstract`=value; `createable`=false when value=true; `RelationFeatures targeting TOs mapped to an abstract entity`=createable=false | abstract, createable | SV:690; OD:16998 EntityType "Abstract:" property |
| 70 | `deletePackage` | 6281 | `Boolean deletePackage(Package pkg)` | — | `sub-packages`=deletePackage; `classes`=deleteClass; `measures`=deleteMeasure; `pkg`=removed | — | CM:1656; SV:696; OD:4218 deletePackage |
| 71 | `overrideOperation` | 6310 | `Operation overrideOperation(TransferObjectType to, InheritedOperationReference inh)` | Operation via createOperation(to,null); input/output Parameters via setInputType/setOutputType | `name`=super.name; `operationType`=STATIC if super STATIC (else createOperation default); `inputType/input.lower/upper`=copied; `outputType/output.lower/upper`=copied; `customImplementation`=false — *Faults not copied.* | operationType, customImplementation, input/output lower/upper | SV:865; OD:3546/5667 InheritedOperationDoubleClick, OD:14896/15517 editOperationBody |
| 72 | `replaceOneWayRelation` | 6345 | `TwoWayRelationMember replaceOneWayRelation(OneWayRelationMember r)` | TwoWayRelationMember pair via createTwoWayRelation | `name/lower/upper/defaultExpression/rangeExpression`=copied; `createable/updateable/deleteable`=copied; `reverseCascadeDelete`=copied; `bindings/ReferenceField.relationFeature`=redirected to new rel; `old`=deleteRelation; `new`=purifyRelation — *Old ReferenceFields are redirected before delete so they survive.* | createable, updateable, deleteable, reverseCascadeDelete, lower, upper, partner | SV:952; OD:17700 OneWayRelation toolbar |
| 73 | `replaceTwoWayRelation` | 6405 | `OneWayRelationMember replaceTwoWayRelation(TwoWayRelationMember r)` | OneWayRelationMember via createOneWayRelation | `name/lower/upper/defaultExpression/rangeExpression`=copied; `createable/updateable/deleteable`=copied; `reverseCascadeDelete`=copied; `bindings/ReferenceField.relationFeature`=redirected; `old (+partner)`=deleteRelation; `new`=purifyRelation | createable, updateable, deleteable, reverseCascadeDelete, memberType, relationKind | SV:959; OD:18351 TwoWayRelation property |

## Pure getters / predicates (non-mutating)

isRegex, getNamespaceElementFQName, getModel, getTransferOperationFQName, getOneWayRelationFQName, getTwoWayRelationFQName, getDataMemberFQName, getAccessFQName, getAllSuperTypes, getAllDataMembers, getAllRelationFeatures, getAllDataMemberAndRelationFeatureNames, getAllOneWayRelationMembers, getUnboundRequiredFeaturesOfMappingTarget, isTargetOfRequiredRelation, getInheritedAttributeNames, getInheritedRelationNames, getInheritedStaticOperationNames, getInheritedNonStaticOperationNames, getInheritedOperationNames, getInheritedSequenceNames, getInheritedConstraintNames, getInheritedNamedElementNamesWithoutOperations, getInheritedNamedElementNamesWithOperations, getInheritedNonAbstractOperationsByName, getInheritedAbstractOperationsByName, getInheritedStaticOperationsByName, getInheritedNonStaticOperationsByName, getAllAbstractOperationsWithoutImplementation, getAllMultipleInheritedOperationsWithoutImplementation, getAllOperationsOfEntityType, getAllOperationsOfTransferObjectType, getAllOperations, getBoundOperationOfEntityTypeByName, getBoundOperationOfTransferObjectTypeByName, getUnboundOperationOfTransferObjectTypeByName, resolveBindingOfOperation, bindingParametersAreCompatible, parametersAreCompatible, getAllExposedTransferObjectTypesFromAccessPoint, getAllTransferObjectTypesExposedByTransferObjectType, getAllExposedRelationsFromAccessPoint, getAllDescendantsOfTransferObjectType, isUiInputType, isUiOutputType, isExposedByHumanActorKind, isExposedBySystemActorKind, getAllTransferObjectTypesExposedByActorType, getAllActorTypesOfTransferObjectType, isAggregatedByInputType, getAllTransferObjectTypesExposedByAccessPointRelations, getAllRelationFeaturesExposedByAccessPointRelations, getExposedRelationsFromAccessPointToTransferObjectType, getAllExposedTransferObjectTypesFromAccessPointIncludingOutputTypes, getAllExposedOperationsFromAccessPoint, getAllTermMeasures, getMeasure, getRate, getAllContents, isContainment, resolvePartner, isStored, getTabularOfRelation, isListSupported, isExportSupported, isComposition, isCreateSupported, isValidateCreateSupported, isRefreshSupported, isUpdateSupported, isValidateUpdateSupported, isDeleteSupported, isGetUploadTokenSupported, isSetReferenceSupported, isUnsetReferenceSupported, isAddReferenceSupported, isRemoveReferenceSupported, isGetRangeSupported, isGetTemplateSupported, getAllInnerFrameContainers, getAllDataFieldsOfContainer, getAllReferenceFieldsOfContainer, getAllOperationFormsOfContainer, getAllWidgetsOfContainer, getAllActionGroupsOfContainer, isEmptyPage, getApplicableAnnotations, getAllInstancesOf, getNamedMetaClasses, getUniqueName, isUniqueName, isUniqueNameInClass, getNextOrdinal, isReferred, getIconNameForDataType, getDefaultFilterOperationForDataType, getDataFeatureReferenceForType, getRelationFeatureReferenceForType, hasAttributeBinding, hasRelationBinding, hasOperationBinding, getMissingElementsFromView, getMissingElementsFromForm, getTransferObjectTypeAttributes, getTabularSelectableAttributes, getTransferObjectViewSelectableAttributes, getFilterOperationTypeCaption, getFilterOperationCandidates, getCompatibleTransferObjects, getAccessibleTransferObjects, getOwnerTransferObject, getTypedDataMembers, getBooleanDataMembers, getNumericDataMembers, getDateDataMembers, getTimestampDataMembers, getTimeDataMembers, getHiddenBy, getEnabledBy, getAvailableDataFieldMembers, getAvailableTabularReferenceFieldMembers, getAvailableRelationColumnMembers, getAvailableRelationColumnDataFeatures, getAvailableOperationFormMembers, getAvaliableActionContainers, getEntityType, isEntityAssignable, getAvaliableStaticCreateAccess, getAllDescendantsGroup, getSelectableMenuItemGroups, getSelectableOutputNavigationAccesses, getSelectableMenuItemOperationAccesses, getSelectableMenuItemOperationTransferObjects, getSelectableMenuItemOperations, availableOperationsForTable, availableBulkOperationsForTable, availableOperationsForTableRow, isOperationBulk, getAvailableConditionAttributes, getRepresentationTypes, getRepresentationTypesForTable, getTooltip, getTooltipForDataMember, getVisibleColumns, getVisibleFilters, toBooleanLabel, toOptionalName, toDisplayCase, isNameEmpty, getVisualElementDisplayLabel, isHumanActor, isInTransferObjectType, isAdvancedMode, isWidgetNotInTableOperation, isMappedAndReadOnly, isInEntityType, isMemberInTransferObjectType, isMemberInEntityType, isNotQueryInTransferObjectType, isNotQueryInEntityType, hasMemberType, isMappedAndEditable, isNotInTableOperation, isMemberQuery, isMemberNotQuery, hasOperationType, isOperationTypeStaticOrInstance, isMemberInitializer, isMemberRequired, isMemberIdentifier, isMemberLowerPositive, isMemberReverseCascadeDelete, getRelationBindingCandidates, getAttributeBindingCandidates, getTransferObjectTypesAndNamespaces, getEntityTypesAndNamespaces, getSortedPrimitives, getCardinalityOptions, getColumnDisplayLabel, getFilterDisplayLabel, getQueryFeatureQueryDisplayLabel, getMemberDisplayLabelWithContainer, getMemberQueryDisplayLabelWithContainer, getMemberSimpleDisplayLabelWithContainer, getMemberPropertiesLabel, getMemberCRUDLabel, getMemberPropertiesLabelSimple, getMemberPropertiesLabelDisplay, getPropertiesLabel, getPropertiesLabelEffective, getSupertypesLabel, getRelationTargetFQName, getRelationUpperLabelOrNA, getRelationLowerLabelOrNA, getRelationUpdateableOrNA, getRelationDeleteableOrNA, getRelationCreateableOrNA, getCascadeDeleteLabel, getPartnerLineDisplayLabel, getContextualName, getContextualDisplayLabel, getNonQueryRelations, getNonQueryAttributes, getInheritedNonQueryRelationReferences, getInheritedQueryRelationReferences, getInheritedNonQueryAttributeReferences, getInheritedQueryAttributeReferences, getContainersNamespacesAndTransferObjectTypes, getEntityTypesTransferObjectTypesAndNamespaces, getAccesspointTransferObjectTypes, getNonAccesspointTransferObjectTypesAndNamespaces, getMenuItemsWithoutGroup, getAllComponents, getDataFeatureReferenceMember, getRelationFeatureReferenceMember, getNamespaceElements, isContainerType, isTabularType, getRelationFeatureSimpleDisplayLabelIfApplicable, getDataMemberDisplayLabelIfApplicable, getWidgetMinValueBy, getWidgetMaxValueBy, getDataFeatureReferenceDescription, getRelationFeatureReferenceDescription, hasDataType, isContainerOrSwitchView, getContainerTransferObjectTypeFQName, hasRelationTarget, getNamedElementFQName, isTabularReferenceFieldWithTargetTable, getCopyContainersTreeChildren, getContainersSwitchViewsNamespacesAndTransferObjectTypes

## JSON

```json
[
  {
    "method": "sortModelElements",
    "line": 2672,
    "signature": "void sortModelElements(Namespace element)",
    "creates": [],
    "sets": {
      "namespace.elements": "sorted by type order then name, recursive"
    },
    "flagsTouched": [],
    "designerAction": "none",
    "category": "ordering",
    "notes": ""
  },
  {
    "method": "addView",
    "line": 2685,
    "signature": "TransferObjectView addView(TransferObjectType self)",
    "creates": [
      "ui::TransferObjectView (self.view, containment)"
    ],
    "sets": {
      "view.layout": "VERTICAL",
      "view.name": "<TO>_View_Edit",
      "view.label": "<TO> View / Edit",
      "self.view": "new view"
    },
    "flagsTouched": [],
    "designerAction": "CM:3556 \"Add View\"; SV:2516 addView; OD:5254 \"Add View\"",
    "category": "page",
    "notes": "Idempotent: returns existing view if present."
  },
  {
    "method": "addForm",
    "line": 2704,
    "signature": "TransferObjectForm addForm(TransferObjectType self)",
    "creates": [
      "ui::TransferObjectForm (self.form)"
    ],
    "sets": {
      "form.layout": "VERTICAL",
      "form.name": "<TO>_Form",
      "form.label": "<TO> Form"
    },
    "flagsTouched": [],
    "designerAction": "CM:3569 \"Add Form\"; SV:2521; OD:5268 \"Add Form\"",
    "category": "page",
    "notes": "Idempotent."
  },
  {
    "method": "addTable",
    "line": 2721,
    "signature": "TransferObjectTable addTable(TransferObjectType self)",
    "creates": [
      "ui::TransferObjectTable (self.table)"
    ],
    "sets": {
      "table.name": "<TO>_Table",
      "table.label": "<TO> Table"
    },
    "flagsTouched": [],
    "designerAction": "CM:3582 \"Add Table\"; SV:2526; OD:5282 \"Add Table\"",
    "category": "page",
    "notes": "Idempotent; no layout set."
  },
  {
    "method": "addAllPages",
    "line": 2737,
    "signature": "void addAllPages(TransferObjectType self)",
    "creates": [
      "TransferObjectView",
      "TransferObjectForm",
      "TransferObjectTable (via addView/addForm/addTable)"
    ],
    "sets": {},
    "flagsTouched": [],
    "designerAction": "CM:3595 \"Add All Pages\"; SV:2531; OD:5296 \"Add All Pages\"",
    "category": "page",
    "notes": ""
  },
  {
    "method": "fixTransferUi",
    "line": 2743,
    "signature": "void fixTransferUi(TransferObjectType self)",
    "creates": [
      "view/form/table if missing (via addView/addForm/addTable)"
    ],
    "sets": {
      "view.name/label": "<TO>_View_Edit / <TO> View / Edit (re-applied)",
      "form.name/label": "<TO>_Form / <TO> Form",
      "table.name/label": "<TO>_Table / <TO> Table"
    },
    "flagsTouched": [],
    "designerAction": "CM:797 \"View/Edit Page\", CM:816 \"Form Page\", CM:835 \"Table Page\", CM:2496/2514/2532 \"Open View/Edit|Form|Table Page\"; SV:235 updateRepresentations",
    "category": "page",
    "notes": "Renames pages after TO rename; always ensures all three pages exist."
  },
  {
    "method": "removeEmptyPages(TransferObjectType)",
    "line": 2783,
    "signature": "void removeEmptyPages(TransferObjectType self)",
    "creates": [],
    "sets": {
      "self.view": "null if no components",
      "self.form": "null if no components",
      "self.table": "null if no columns"
    },
    "flagsTouched": [],
    "designerAction": "CM:3608 \"Remove empty pages\"; SV:2537; OD:5311 removeEmptyPagesFromTransferObject",
    "category": "page",
    "notes": ""
  },
  {
    "method": "removeEmptyPages(Package)",
    "line": 2795,
    "signature": "void removeEmptyPages(Package pkg)",
    "creates": [],
    "sets": {
      "(direct TO children)": "as removeEmptyPages(TO)"
    },
    "flagsTouched": [],
    "designerAction": "CM:3623; SV:2539; OD:5325 removeEmptyPagesFromPackage",
    "category": "page",
    "notes": "Not recursive into sub-packages."
  },
  {
    "method": "removeEmptyPages(Model)",
    "line": 2802,
    "signature": "void removeEmptyPages(Model model)",
    "creates": [],
    "sets": {
      "(all TOs in resource)": "as removeEmptyPages(TO)"
    },
    "flagsTouched": [],
    "designerAction": "CM:3636; SV:2541; OD:5339 removeEmptyPagesFromModel",
    "category": "page",
    "notes": ""
  },
  {
    "method": "fixModel",
    "line": 2812,
    "signature": "void fixModel(Model model)",
    "creates": [
      "view/form/table for every TO lacking them"
    ],
    "sets": {
      "(all TOs)": "fixTransferUi"
    },
    "flagsTouched": [],
    "designerAction": "none (not called by designer)",
    "category": "page",
    "notes": "Adds pages to every TO in resource."
  },
  {
    "method": "sortClassFeatures",
    "line": 2891,
    "signature": "void sortClassFeatures(Class clazz)",
    "creates": [],
    "sets": {
      "attributes": "sorted (DERIVED last, then name)",
      "relations": "same",
      "operations (TO only)": "STATIC last, then name"
    },
    "flagsTouched": [],
    "designerAction": "CM:1864 \"Sort attributes, relations and operations\"; SV:1279; OD:5414 sortClassElements, OD:14070",
    "category": "ordering",
    "notes": ""
  },
  {
    "method": "createAccess",
    "line": 3237,
    "signature": "Access createAccess(ActorType actor, TransferObjectType target)",
    "creates": [
      "accesspoint::Access (actor.accesses)",
      "ui::MenuItemAccess (actor.menuItems)"
    ],
    "sets": {
      "access.target": "target",
      "access.lower": 0,
      "access.upper": -1,
      "access.createable": false,
      "access.deleteable": false,
      "access.updateable": false,
      "access.name": "uniqueName(lowerFirst(target.name))",
      "menuItem.access": "access",
      "menuItem.name": "uniqueName(\"Menu\")",
      "menuItem.label": "menuItem.effectiveLabel"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "lower",
      "upper"
    ],
    "designerAction": "SV:139 createAccess; OD:6205 \"Access\" tool",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "deleteAccess",
    "line": 3274,
    "signature": "boolean deleteAccess(Access access)",
    "creates": [],
    "sets": {
      "actor.menuItems": "remove MenuItemAccess referring to access (or with null access)",
      "access": "removed"
    },
    "flagsTouched": [],
    "designerAction": "SV:144; OD:6368 deleteAccess",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "createActor",
    "line": 3306,
    "signature": "ActorType createActor(Namespace namespace)",
    "creates": [
      "accesspoint::ActorType (namespace.elements)"
    ],
    "sets": {
      "name": "uniqueName(\"Actor\")"
    },
    "flagsTouched": [],
    "designerAction": "SV:151; OD:6083 \"Actor\" createActorType",
    "category": "structure",
    "notes": "No kind/realm/colors set (EMF defaults)."
  },
  {
    "method": "createEntity",
    "line": 3319,
    "signature": "EntityType createEntity(Namespace namespace)",
    "creates": [
      "structure::EntityType (namespace.elements)",
      "structure::Mapping (entity.mapping, target=entity)"
    ],
    "sets": {
      "name": "uniqueName(\"Entity\")",
      "createable": false,
      "updateable": false,
      "deleteable": false,
      "mapping.target": "entity (self-mapped)"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "mapping"
    ],
    "designerAction": "SV:265 createEntity; OD:3371 \"Entity\" createEntityType",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "createTransferObject",
    "line": 3341,
    "signature": "TransferObjectType createTransferObject(Namespace namespace)",
    "creates": [
      "structure::TransferObjectType (namespace.elements)"
    ],
    "sets": {
      "name": "uniqueName(\"TransferObject\")"
    },
    "flagsTouched": [],
    "designerAction": "SV:277; OD:5441 \"Transfer object\"",
    "category": "structure",
    "notes": "Unmapped; CRUD flags left at EMF defaults."
  },
  {
    "method": "createAttribute",
    "line": 3355,
    "signature": "DataMember createAttribute(TransferObjectType owner)",
    "creates": [
      "structure::DataMember (owner.attributes)",
      "structure::InheritedDataFeatureReference (attr.inherited)"
    ],
    "sets": {
      "name": "uniqueName(\"attribute\")",
      "dataType": "model.defaultPrimitive or first Primitive by FQName (returns null if none)",
      "defaultExpression": "\"\"",
      "getterExpression": "\"\"",
      "binding": "self (if owner is EntityType)",
      "memberType": "TRANSIENT (if owner not EntityType; entity keeps EMF default)"
    },
    "flagsTouched": [
      "memberType",
      "binding",
      "dataType"
    ],
    "designerAction": "CM:970 \"Attribute\"; SV:870; OD:393 \"Attribute\", OD:8275/13340 ClassTree CreateMenu::Attribute",
    "category": "structure",
    "notes": "required/identifier untouched."
  },
  {
    "method": "createQuery",
    "line": 3401,
    "signature": "DataMember createQuery(TransferObjectType owner)",
    "creates": [
      "DataMember via createAttribute; added also to owner.queries"
    ],
    "sets": {
      "name": "uniqueName(\"query\")",
      "memberType": "DERIVED",
      "isQuery": true,
      "+": "createAttribute defaults"
    },
    "flagsTouched": [
      "memberType",
      "isQuery"
    ],
    "designerAction": "SV:875; OD:1094 \"Primitive query\" (+purifyAttribute OD:1130)",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "createOneWayRelation",
    "line": 3420,
    "signature": "OneWayRelationMember createOneWayRelation(Class source, Class target)",
    "creates": [
      "structure::OneWayRelationMember (source.relations)",
      "structure::InheritedRelationFeatureReference (rel.inherited)"
    ],
    "sets": {
      "target": "target",
      "name": "uniqueName(lowerFirst(target.name))",
      "defaultExpression": "\"\"",
      "getterExpression": "\"\"",
      "rangeExpression": "\"\"",
      "createable": false,
      "updateable": false,
      "deleteable": false,
      "binding": "self (if source is EntityType)",
      "memberType": "TRANSIENT (if source not EntityType)",
      "relationKind": "AGGREGATION (if source not EntityType)"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "memberType",
      "relationKind",
      "binding",
      "rangeExpression"
    ],
    "designerAction": "CM:1001 \"One-way Relation...\"; SV:930; OD:594 \"Unidirectional\", OD:8465/13525, OD:13931 \"Relation\" (TO)",
    "category": "structure",
    "notes": "lower/upper left at EMF defaults."
  },
  {
    "method": "createComplexQuery",
    "line": 3457,
    "signature": "OneWayRelationMember createComplexQuery(TransferObjectType owner)",
    "creates": [
      "OneWayRelationMember owner->owner via createOneWayRelation; added to owner.queries"
    ],
    "sets": {
      "name": "uniqueName(\"query\")",
      "memberType": "DERIVED",
      "relationKind": "ASSOCIATION",
      "isQuery": true,
      "+": "createOneWayRelation defaults"
    },
    "flagsTouched": [
      "memberType",
      "relationKind",
      "isQuery",
      "createable",
      "updateable",
      "deleteable"
    ],
    "designerAction": "SV:882; OD:1205 \"Complex query\" (+purifyRelation OD:1241)",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "createTwoWayRelation",
    "line": 3479,
    "signature": "TwoWayRelationMember createTwoWayRelation(Class source, Class target)",
    "creates": [
      "structure::TwoWayRelationMember rel (source.relations)",
      "structure::TwoWayRelationMember relBack (target.relations)",
      "2x InheritedRelationFeatureReference"
    ],
    "sets": {
      "rel.target": "target",
      "rel.primary": true,
      "rel.name": "uniqueName(lowerFirst(target.name))",
      "rel.defaultExpression": "\"\"",
      "rel.rangeExpression": "\"\"",
      "rel.createable/updateable/deleteable": false,
      "relBack.target": "source",
      "relBack.name": "uniqueName(lowerFirst(source.name))",
      "relBack.upper": 1,
      "relBack.defaultExpression/rangeExpression": "\"\"",
      "relBack.createable/updateable/deleteable": false,
      "rel.partner<->relBack.partner": "each other"
    },
    "flagsTouched": [
      "primary",
      "partner",
      "upper",
      "createable",
      "updateable",
      "deleteable",
      "rangeExpression"
    ],
    "designerAction": "CM:1033 \"Bidirectional Relation...\"; SV:939; OD:733 \"Bidirectional\", OD:8615/13670",
    "category": "structure",
    "notes": "memberType/relationKind not set."
  },
  {
    "method": "createOperation",
    "line": 3528,
    "signature": "Operation createOperation(TransferObjectType owner, Class outputTarget)",
    "creates": [
      "operation::Operation (owner.operations)",
      "operation::Parameter output (if outputTarget!=null)",
      "operation::InheritedOperationReference (op.inherited)"
    ],
    "sets": {
      "name": "uniqueName(\"action\") if outputTarget null else uniqueName(\"function\")",
      "output.name": "output",
      "output.target": "outputTarget",
      "output.lower": 1,
      "output.upper": 1,
      "binding": "\"\"",
      "body": "\"\"",
      "customImplementation": false,
      "operationType": "STATIC if owner not EntityType (entity keeps EMF default)"
    },
    "flagsTouched": [
      "customImplementation",
      "operationType",
      "output lower/upper",
      "body",
      "binding"
    ],
    "designerAction": "CM:1154 \"Operation\" (outputTarget=self -> function); SV:856; OD:843 \"Action\" createOperation(null), OD:960 \"Function\" createOperation(target), OD:8714/8801/13766/13848",
    "category": "structure",
    "notes": "No input param; isBulk/confirmation untouched."
  },
  {
    "method": "setNamespace",
    "line": 3570,
    "signature": "boolean setNamespace(NamespaceElement element, Namespace target)",
    "creates": [],
    "sets": {
      "element container": "moved source.elements -> target.elements"
    },
    "flagsTouched": [],
    "designerAction": "CM:1753 \"Move to...\"; SV:577; OD:348 \"Move element\", OD:3274/3322 drop, OD:14545 Package property",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "deleteOperation",
    "line": 3590,
    "signature": "boolean deleteOperation(Operation operation)",
    "creates": [],
    "sets": {
      "operation": "removed",
      "OperationForm with null operationReference": "removed"
    },
    "flagsTouched": [],
    "designerAction": "CM:1716; SV:888; OD:3657/5790/13225 deleteOperation",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "deleteAttribute",
    "line": 3612,
    "signature": "boolean deleteAttribute(DataFeature dataFeature)",
    "creates": [],
    "sets": {
      "DataField/DataColumn/DataFilter/Claim referencing feature or its inherited ref": "removed",
      "dataFeature": "removed"
    },
    "flagsTouched": [],
    "designerAction": "CM:1686; SV:894; OD:3603/5732 deleteAttribute",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "deleteRelation",
    "line": 3647,
    "signature": "boolean deleteRelation(RelationFeature relationFeature)",
    "creates": [],
    "sets": {
      "ReferenceFields referencing rel/inherited (and partner/partner.inherited)": "removed",
      "partner (TwoWay)": "removed",
      "relationFeature": "removed"
    },
    "flagsTouched": [],
    "designerAction": "CM:1701; SV:945; OD:3588/5748/12996",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "deleteUnit",
    "line": 3700,
    "signature": "boolean deleteUnit(Unit unit)",
    "creates": [],
    "sets": {
      "MeasureDefinitionTerm with unit": "removed",
      "unit": "removed"
    },
    "flagsTouched": [],
    "designerAction": "SV:965; OD:6512 deleteUnit (precondition not referred)",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "deleteMeasure",
    "line": 3726,
    "signature": "boolean deleteMeasure(Measure measure)",
    "creates": [],
    "sets": {
      "units": "deleteUnit each",
      "measure": "removed"
    },
    "flagsTouched": [],
    "designerAction": "SV:971; OD:6933 deleteMeasure",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "fixAttributeProperties",
    "line": 3750,
    "signature": "DataMember fixAttributeProperties(DataMember dataMember)",
    "creates": [],
    "sets": {
      "memberType": "MAPPED->TRANSIENT if owner unmapped",
      "binding": "null if owner unmapped or binding not in mapped entity attributes",
      "owner.queries": "remove member if isQuery"
    },
    "flagsTouched": [
      "memberType",
      "binding"
    ],
    "designerAction": "SV:899 (wrapper only, no odesign ref); used by purifyAttribute",
    "category": "fix",
    "notes": ""
  },
  {
    "method": "purifyAttribute",
    "line": 3789,
    "signature": "DataFeature purifyAttribute(DataFeature dataFeature)",
    "creates": [],
    "sets": {
      "self": "fixAttributeProperties",
      "DataMembers bound to it": "fixAttributeProperties",
      "DataField.dataFeature": "feature or feature.inherited (removed if no longer in owner)",
      "DataColumn.dataFeature": "idem",
      "DataFilter.dataFeature": "idem"
    },
    "flagsTouched": [
      "memberType",
      "binding"
    ],
    "designerAction": "SV:904; OD:1130 createPrimitiveQuery, OD:2842/4761 dropAttribute, OD:15869/17224 DataType property",
    "category": "fix",
    "notes": ""
  },
  {
    "method": "fixRelationProperties",
    "line": 3885,
    "signature": "RelationFeature fixRelationProperties(RelationFeature rf)",
    "creates": [],
    "sets": {
      "relationKind": "AGGREGATION if source unmapped or target unmapped",
      "memberType": "TRANSIENT if target unmapped or (source unmapped & MAPPED)",
      "binding": "null in those cases or if not in source entity relations",
      "createable/updateable/deleteable": "false if TRANSIENT",
      "source.queries": "remove if isQuery"
    },
    "flagsTouched": [
      "memberType",
      "relationKind",
      "binding",
      "createable",
      "updateable",
      "deleteable"
    ],
    "designerAction": "SV:909 (wrapper only)",
    "category": "fix",
    "notes": "OneWayRelationMember only; no-op for TwoWay."
  },
  {
    "method": "purifyRelation",
    "line": 3953,
    "signature": "RelationFeature purifyRelation(RelationFeature rf)",
    "creates": [],
    "sets": {
      "self": "fixRelationProperties",
      "OneWayRelationMembers bound to it": "fixRelationProperties",
      "TabularReferenceField.relationFeature": "rf or rf.inherited (removed if not in owner)",
      "TRF columns/filters": "removed if not attributes of columnsOwner"
    },
    "flagsTouched": [
      "memberType",
      "relationKind",
      "binding",
      "createable",
      "updateable",
      "deleteable"
    ],
    "designerAction": "SV:914; OD:1241 createComplexQuery, OD:4855 dropRelation",
    "category": "fix",
    "notes": ""
  },
  {
    "method": "purifyTransferObject",
    "line": 4053,
    "signature": "TransferObjectType purifyTransferObject(TransferObjectType to)",
    "creates": [],
    "sets": {
      "createable/updateable/deleteable": "false if not mapped",
      "all attributes": "purifyAttribute",
      "all relations": "purifyRelation"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "memberType",
      "relationKind",
      "binding"
    ],
    "designerAction": "SV:921; OD:1575 pasteClass, OD:1783/1803/1823 pasteMember, OD:3629 deleteInheritence, OD:3784 reconnectTargetEntityInheritance, +more",
    "category": "fix",
    "notes": ""
  },
  {
    "method": "setDefaultIcon(DataField)",
    "line": 4138,
    "signature": "DataField setDefaultIcon(DataField dataField)",
    "creates": [],
    "sets": {
      "iconName": "by dataType: String=format-size, Numeric=numeric, Timestamp=calendar-clock, Time=clock-digital, Date=calendar-blank, Password=form-textbox-password, Boolean=toggle-switch, Enumeration=format-list-numbered, Binary=file-document-outline"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "SV:701",
    "category": "ui-default",
    "notes": ""
  },
  {
    "method": "setDefaultIcon(DataColumn)",
    "line": 4154,
    "signature": "DataColumn setDefaultIcon(DataColumn dataColumn)",
    "creates": [],
    "sets": {
      "iconName": "same table as DataField"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "SV:706",
    "category": "ui-default",
    "notes": ""
  },
  {
    "method": "setDefaultIcon(DataFilter)",
    "line": 4170,
    "signature": "DataFilter setDefaultIcon(DataFilter dataFilter)",
    "creates": [],
    "sets": {
      "iconName": "same table as DataField"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "SV:711",
    "category": "ui-default",
    "notes": ""
  },
  {
    "method": "setDefaultFilterOperationType",
    "line": 4186,
    "signature": "DataFilter setDefaultFilterOperationType(DataFilter dataFilter)",
    "creates": [],
    "sets": {
      "defaultOperation": "LIKE for String; EQUAL for Numeric/Timestamp/Time/Date/Password/Boolean/Enumeration/Binary"
    },
    "flagsTouched": [
      "defaultOperation"
    ],
    "designerAction": "SV:716",
    "category": "ui-default",
    "notes": ""
  },
  {
    "method": "addDataField",
    "line": 4206,
    "signature": "DataField addDataField(Container container, DataFeatureReference attrRef)",
    "creates": [
      "ui::DataField (container.components)"
    ],
    "sets": {
      "dataFeature": "attrRef.member if declared on root TO, else member.inherited",
      "iconName": "setDefaultIcon",
      "label": "effectiveLabel"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "CM:2583 \"Feature from transfer object\"; SV:767; OD:10362/11738 addFeatureFromTransferObject",
    "category": "ui",
    "notes": "hiddenBy/enabledBy/requiredBy/col/row not set."
  },
  {
    "method": "addDataColumn",
    "line": 4236,
    "signature": "DataColumn addDataColumn(Tabular tabular, DataFeatureReference attrRef)",
    "creates": [
      "ui::DataColumn (tabular.columns)"
    ],
    "sets": {
      "dataFeature": "attrRef.member (no inherited switch)",
      "iconName": "setDefaultIcon",
      "label": "effectiveLabel"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "CM:1187 \"Column...\", CM:2814; SV:776; OD:9599/10412/11454/12118 addColumnFromTransferObject",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "addRelationColumn",
    "line": 4258,
    "signature": "RelationColumn addRelationColumn(Tabular tabular, RelationFeatureReference relRef)",
    "creates": [
      "ui::RelationColumn (tabular.columns)"
    ],
    "sets": {
      "relationFeature": "relRef.member",
      "label": "effectiveLabel"
    },
    "flagsTouched": [],
    "designerAction": "CM:1224 \"Relation column...\", CM:2842; SV:785; OD:9627/10441/11482/12146",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "addDataFilter",
    "line": 4279,
    "signature": "DataFilter addDataFilter(Tabular tabular, DataFeatureReference attrRef)",
    "creates": [
      "ui::DataFilter (tabular.filters)"
    ],
    "sets": {
      "dataFeature": "attrRef.member",
      "defaultOperation": "setDefaultFilterOperationType",
      "iconName": "setDefaultIcon",
      "label": "effectiveLabel"
    },
    "flagsTouched": [
      "iconName",
      "defaultOperation"
    ],
    "designerAction": "CM:1332 \"Filter...\"; SV:808; OD:10044/12546 addFilterFromTransferObject",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "addTabularReferenceField",
    "line": 4302,
    "signature": "TabularReferenceField addTabularReferenceField(Container container, RelationFeatureReference relRef)",
    "creates": [
      "ui::TabularReferenceField (container.components)",
      "DataColumn + DataFilter per target attribute (getAllAttributes)"
    ],
    "sets": {
      "relationFeature": "member or member.inherited",
      "iconName": "table_rows",
      "label": "effectiveLabel",
      "col": 12,
      "representationComponent": "\"button\" if association else \"table\"",
      "row": "4 if upper!=1 and aggregation"
    },
    "flagsTouched": [
      "iconName",
      "col",
      "row",
      "representationComponent"
    ],
    "designerAction": "CM:2588 \"Feature from transfer object\"; SV:829; OD:10372/11748",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "addOperationForm",
    "line": 4356,
    "signature": "OperationForm addOperationForm(Container container, OperationReference opRef)",
    "creates": [
      "ui::OperationForm (container.components)"
    ],
    "sets": {
      "operation": "opRef.member.name (string)",
      "iconName": "chevron_right",
      "label": "effectiveLabel"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "CM:2593; SV:838; OD:10382/11758",
    "category": "ui",
    "notes": "confirmation/postCallAccessNavigation/enabledBy not set."
  },
  {
    "method": "addOperationFormToActionGroup",
    "line": 4378,
    "signature": "OperationForm addOperationFormToActionGroup(ActionGroup g, OperationReference opRef)",
    "creates": [
      "ui::OperationForm (actionGroup.actions)"
    ],
    "sets": {
      "operation": "opRef.member.name",
      "iconName": "chevron_right",
      "label": "effectiveLabel"
    },
    "flagsTouched": [
      "iconName"
    ],
    "designerAction": "SV:847; OD:10474 \"Action from transfer object\"",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "operationToTableOperation",
    "line": 4399,
    "signature": "TableOperation operationToTableOperation(OperationReference opRef, boolean isBulk)",
    "creates": [
      "ui::TableOperation (detached)",
      "ui::OperationForm (tabOp.operationForm)"
    ],
    "sets": {
      "tabOp.isBulk": "isBulk",
      "tabOp.operation": "opRef.member",
      "tabOp.name": "<op>TableOperation[Bulk]",
      "tabOp.label": "<op displayLabel>[ (BULK)]",
      "opForm.operation": "<op name>",
      "opForm.name": "<op>[Bulk]",
      "opForm.iconName": "chevron_right",
      "opForm.label": "effectiveLabel"
    },
    "flagsTouched": [
      "isBulk",
      "iconName"
    ],
    "designerAction": "SV:1339 (wrapper; not wired in odesign)",
    "category": "ui",
    "notes": "Not attached to any container; callers add it."
  },
  {
    "method": "addOperationFormToTableActions",
    "line": 4436,
    "signature": "TableOperation addOperationFormToTableActions(Tabular tabular, OperationReference opRef, boolean isBulk)",
    "creates": [
      "TableOperation via operationToTableOperation (tabular.tableOperations)"
    ],
    "sets": {
      "(see operationToTableOperation)": ""
    },
    "flagsTouched": [
      "isBulk",
      "iconName"
    ],
    "designerAction": "CM:1371 \"Action...\", CM:1410 \"Bulk Action...\"; SV:1349; OD:9736/12239 (false), OD:9771/12274 (true)",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "addOperationFormToTableRowActions",
    "line": 4453,
    "signature": "TableOperation addOperationFormToTableRowActions(Tabular tabular, OperationReference opRef)",
    "creates": [
      "TableOperation isBulk=false (tabular.rowOperations)"
    ],
    "sets": {
      "isBulk": false
    },
    "flagsTouched": [
      "isBulk",
      "iconName"
    ],
    "designerAction": "CM:1451 \"Row Action...\"; SV:1370; OD:9866/12368",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "copyColumns",
    "line": 4468,
    "signature": "boolean copyColumns(Tabular tabular)",
    "creates": [
      "EcoreUtil.copy of each target.table column not already present by name"
    ],
    "sets": {
      "tabularReferenceField.columns": "+copies"
    },
    "flagsTouched": [],
    "designerAction": "SV:1392; OD:9643/11498/11799 \"All columns from transfer table\"",
    "category": "ui",
    "notes": "Only for TabularReferenceField."
  },
  {
    "method": "copyFilters",
    "line": 4507,
    "signature": "boolean copyFilters(Tabular tabular)",
    "creates": [
      "EcoreUtil.copy of target.table filters not present by name"
    ],
    "sets": {
      "tabularReferenceField.filters": "+copies"
    },
    "flagsTouched": [],
    "designerAction": "SV:1397; OD:10060 \"All filters from transfer table\"",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "copyContainers",
    "line": 4554,
    "signature": "List<EObject> copyContainers(List<EObject> containers, Container toCopy)",
    "creates": [
      "(per container) copyContainer"
    ],
    "sets": {},
    "flagsTouched": [
      "hiddenBy",
      "enabledBy"
    ],
    "designerAction": "SV:1180 (no odesign ref)",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "copyContainer",
    "line": 4575,
    "signature": "Container copyContainer(Container self, Container toCopy)",
    "creates": [
      "deep copies of toCopy.components (View/Form) or of toCopy itself (Group)"
    ],
    "sets": {
      "copies": "fixReferences(copy, rootTO)",
      "self.components": "+copies"
    },
    "flagsTouched": [
      "hiddenBy",
      "enabledBy"
    ],
    "designerAction": "CM:3159 \"Copy elements from View/Form...\"; SV:1186; OD:10980/11867 \"Copy containers\"",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "fixTabularColumns",
    "line": 4662,
    "signature": "Tabular fixTabularColumns(Tabular tabular, TransferObjectType type)",
    "creates": [],
    "sets": {
      "DataColumn.dataFeature": "re-resolved by name on type (removed if missing)"
    },
    "flagsTouched": [],
    "designerAction": "SV:1216 (no odesign ref)",
    "category": "ui-fix",
    "notes": "Casts every column to DataColumn (ClassCastException on RelationColumn)."
  },
  {
    "method": "fixTabularFilters",
    "line": 4691,
    "signature": "Tabular fixTabularFilters(Tabular tabular, TransferObjectType type)",
    "creates": [],
    "sets": {
      "DataFilter.dataFeature": "re-resolved by name (removed if missing)"
    },
    "flagsTouched": [],
    "designerAction": "SV:1222",
    "category": "ui-fix",
    "notes": ""
  },
  {
    "method": "fixReferences",
    "line": 4719,
    "signature": "void fixReferences(Component component, TransferObjectType type)",
    "creates": [],
    "sets": {
      "hiddenBy": "re-resolved by name on type (null if missing)",
      "enabledBy": "idem",
      "DataField.dataFeature": "re-resolved",
      "ReferenceField.relationFeature": "re-resolved",
      "recursion": "SwitchView tabs, ActionGroup actions, Container components, TRF columns/filters"
    },
    "flagsTouched": [
      "hiddenBy",
      "enabledBy"
    ],
    "designerAction": "SV:1228; via copyContainer",
    "category": "ui-fix",
    "notes": "requiredBy NOT re-resolved."
  },
  {
    "method": "createAttributeBinding",
    "line": 4839,
    "signature": "DataMember createAttributeBinding(TransferObjectType to, DataFeature dataFeature)",
    "creates": [
      "DataMember via createAttribute (+InheritedDataFeatureReference)"
    ],
    "sets": {
      "name": "dataFeature.name",
      "dataType": "dataFeature.dataType",
      "required": "dataFeature.required",
      "memberType": "MAPPED",
      "binding": "dataFeature",
      "getterExpression": "\"\"",
      "defaultExpression": "\"\""
    },
    "flagsTouched": [
      "memberType",
      "binding",
      "required",
      "dataType"
    ],
    "designerAction": "SV:595; OD:4745 dropAttribute, OD:4923 \"Attribute from mapped entity\", OD:5026 \"Attributes from mapped entity\"",
    "category": "binding",
    "notes": "identifier not copied."
  },
  {
    "method": "createRelationBinding",
    "line": 4887,
    "signature": "OneWayRelationMember createRelationBinding(TransferObjectType to, RelationFeature rf)",
    "creates": [
      "OneWayRelationMember via createOneWayRelation(to, rf.target)"
    ],
    "sets": {
      "name": "rf.name",
      "lower": "rf.lower",
      "upper": "rf.upper",
      "memberType": "MAPPED",
      "binding": "rf",
      "getter/default/rangeExpression": "\"\"",
      "createable/updateable/deleteable": "false (from createOneWayRelation)",
      "relationKind": "AGGREGATION (from createOneWayRelation since TO source)"
    },
    "flagsTouched": [
      "memberType",
      "binding",
      "lower",
      "upper",
      "relationKind",
      "createable",
      "updateable",
      "deleteable"
    ],
    "designerAction": "SV:613; OD:2995 \"Add transfer object\", OD:4839 dropRelation, OD:4956 \"Relation from mapped entity\", OD:5057 \"Relations from mapped entity\"",
    "category": "binding",
    "notes": "Target is the entity relation target (caller usually retargets to a TO)."
  },
  {
    "method": "createOperationBinding",
    "line": 4940,
    "signature": "Operation createOperationBinding(TransferObjectType to, Operation operation)",
    "creates": [
      "Operation via createOperation(to,null)",
      "Parameter input (copy)",
      "Parameter output (copy)",
      "Parameter per fault (copy)"
    ],
    "sets": {
      "name": "operation.name",
      "operationType": "MAPPED",
      "body": "\"\"",
      "binding": "operation.name",
      "customImplementation": false,
      "input.name": "input",
      "input.target/lower/upper": "copied",
      "output.name": "output",
      "output.target/lower/upper": "copied",
      "faults[].name/target/lower/upper": "copied"
    },
    "flagsTouched": [
      "operationType",
      "binding",
      "customImplementation",
      "input/output lower/upper"
    ],
    "designerAction": "SV:631; OD:4792 dropOperation, OD:4989 \"Operation from mapped entity\", OD:5088 \"Operations from mapped entity\"",
    "category": "binding",
    "notes": ""
  },
  {
    "method": "addFeaturesToRepresentations",
    "line": 5064,
    "signature": "boolean addFeaturesToRepresentations(TransferObjectType to)",
    "creates": [
      "DataField in view+form, DataColumn+DataFilter in table (non-query attrs)",
      "TabularReferenceField in view+form (non-query rels)",
      "OperationForm in view (all ops)"
    ],
    "sets": {
      "(see add* methods)": ""
    },
    "flagsTouched": [
      "iconName",
      "col",
      "row",
      "representationComponent",
      "defaultOperation"
    ],
    "designerAction": "CM:1905 \"Add features to representations\"; SV:737; OD:3062, OD:3099 \"Add features to all representations\"",
    "category": "ui",
    "notes": "NPE if view/form/table missing (call addAllPages first). Filter add is skipped if column already added (same includesFeature check)."
  },
  {
    "method": "updateOperationMenuItemOperationName",
    "line": 5866,
    "signature": "boolean updateOperationMenuItemOperationName(MenuItemOperation mio, Operation op)",
    "creates": [],
    "sets": {
      "mio.operationForm.name": "op.name",
      "mio.operationForm.operation": "op.name"
    },
    "flagsTouched": [],
    "designerAction": "SV:1328 updateOperartionMenuItemOperationName; OD:24409 MenuOperationItem Operation property",
    "category": "ui",
    "notes": ""
  },
  {
    "method": "updatePrimaryColor",
    "line": 6115,
    "signature": "void updatePrimaryColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "primaryColor": "value"
    },
    "flagsTouched": [
      "primaryColor"
    ],
    "designerAction": "SV:177; OD:19564",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updateSecondaryColor",
    "line": 6119,
    "signature": "void updateSecondaryColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "secondaryColor": "value"
    },
    "flagsTouched": [
      "secondaryColor"
    ],
    "designerAction": "SV:182; OD:19580",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updateTextPrimaryColor",
    "line": 6123,
    "signature": "void updateTextPrimaryColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "textPrimaryColor": "value"
    },
    "flagsTouched": [
      "textPrimaryColor"
    ],
    "designerAction": "SV:187; OD:ActorType PropertiesGroup color picker",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updateTextSecondaryColor",
    "line": 6130,
    "signature": "void updateTextSecondaryColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "textSecondaryColor": "value"
    },
    "flagsTouched": [
      "textSecondaryColor"
    ],
    "designerAction": "SV:192; OD:ActorType PropertiesGroup color picker",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updateBackgroundColor",
    "line": 6137,
    "signature": "void updateBackgroundColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "backgroundColor": "value"
    },
    "flagsTouched": [
      "backgroundColor"
    ],
    "designerAction": "SV:197; OD:19628",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updateSubtitleColor",
    "line": 6144,
    "signature": "void updateSubtitleColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "subtitleColor": "value"
    },
    "flagsTouched": [
      "subtitleColor"
    ],
    "designerAction": "SV:202; OD:ActorType PropertiesGroup color picker",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "updatePaperBackgroundColor",
    "line": 6148,
    "signature": "void updatePaperBackgroundColor(ActorType actorType, String value)",
    "creates": [],
    "sets": {
      "paperBackgroundColor": "value"
    },
    "flagsTouched": [
      "paperBackgroundColor"
    ],
    "designerAction": "SV:210; OD:ActorType PropertiesGroup color picker",
    "category": "actor-theme",
    "notes": ""
  },
  {
    "method": "deleteReference",
    "line": 6182,
    "signature": "Boolean deleteReference(ClassReference classReference)",
    "creates": [],
    "sets": {
      "Mapping": "removed + purifyTransferObject(owner)",
      "Access": "deleteAccess",
      "RelationFeature": "deleteRelation",
      "other": "EcoreUtil.remove"
    },
    "flagsTouched": [
      "mapping",
      "createable",
      "updateable",
      "deleteable",
      "memberType"
    ],
    "designerAction": "SV:679; OD:5716 deleteMapping",
    "category": "delete",
    "notes": "Removing a Mapping cascades to CRUD=false and memberType TRANSIENT via purify."
  },
  {
    "method": "deleteClass",
    "line": 6201,
    "signature": "Boolean deleteClass(Class clazz)",
    "creates": [],
    "sets": {
      "attributes": "deleteAttribute each",
      "relations": "deleteRelation each",
      "ClassReferences targeting clazz (mappings, accesses, relations, params, generalizations)": "deleteReference",
      "superclasses": "purifyTransferObject",
      "clazz": "removed"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "memberType",
      "relationKind",
      "binding"
    ],
    "designerAction": "CM:1609 \"Delete <Type>\"; SV:685; OD:3573 deleteEntityType, OD:5700 deleteTransferObjectType",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "setEntityAbstract",
    "line": 6238,
    "signature": "Boolean setEntityAbstract(EntityType entityType, Boolean value)",
    "creates": [],
    "sets": {
      "abstract": "value",
      "createable": "false when value=true",
      "RelationFeatures targeting TOs mapped to an abstract entity": "createable=false"
    },
    "flagsTouched": [
      "abstract",
      "createable"
    ],
    "designerAction": "SV:690; OD:16998 EntityType \"Abstract:\" property",
    "category": "structure",
    "notes": ""
  },
  {
    "method": "deletePackage",
    "line": 6281,
    "signature": "Boolean deletePackage(Package pkg)",
    "creates": [],
    "sets": {
      "sub-packages": "deletePackage",
      "classes": "deleteClass",
      "measures": "deleteMeasure",
      "pkg": "removed"
    },
    "flagsTouched": [],
    "designerAction": "CM:1656; SV:696; OD:4218 deletePackage",
    "category": "delete",
    "notes": ""
  },
  {
    "method": "overrideOperation",
    "line": 6310,
    "signature": "Operation overrideOperation(TransferObjectType to, InheritedOperationReference inh)",
    "creates": [
      "Operation via createOperation(to,null)",
      "input/output Parameters via setInputType/setOutputType"
    ],
    "sets": {
      "name": "super.name",
      "operationType": "STATIC if super STATIC (else createOperation default)",
      "inputType/input.lower/upper": "copied",
      "outputType/output.lower/upper": "copied",
      "customImplementation": false
    },
    "flagsTouched": [
      "operationType",
      "customImplementation",
      "input/output lower/upper"
    ],
    "designerAction": "SV:865; OD:3546/5667 InheritedOperationDoubleClick, OD:14896/15517 editOperationBody",
    "category": "structure",
    "notes": "Faults not copied."
  },
  {
    "method": "replaceOneWayRelation",
    "line": 6345,
    "signature": "TwoWayRelationMember replaceOneWayRelation(OneWayRelationMember r)",
    "creates": [
      "TwoWayRelationMember pair via createTwoWayRelation"
    ],
    "sets": {
      "name/lower/upper/defaultExpression/rangeExpression": "copied",
      "createable/updateable/deleteable": "copied",
      "reverseCascadeDelete": "copied",
      "bindings/ReferenceField.relationFeature": "redirected to new rel",
      "old": "deleteRelation",
      "new": "purifyRelation"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "reverseCascadeDelete",
      "lower",
      "upper",
      "partner"
    ],
    "designerAction": "SV:952; OD:17700 OneWayRelation toolbar",
    "category": "structure",
    "notes": "Old ReferenceFields are redirected before delete so they survive."
  },
  {
    "method": "replaceTwoWayRelation",
    "line": 6405,
    "signature": "OneWayRelationMember replaceTwoWayRelation(TwoWayRelationMember r)",
    "creates": [
      "OneWayRelationMember via createOneWayRelation"
    ],
    "sets": {
      "name/lower/upper/defaultExpression/rangeExpression": "copied",
      "createable/updateable/deleteable": "copied",
      "reverseCascadeDelete": "copied",
      "bindings/ReferenceField.relationFeature": "redirected",
      "old (+partner)": "deleteRelation",
      "new": "purifyRelation"
    },
    "flagsTouched": [
      "createable",
      "updateable",
      "deleteable",
      "reverseCascadeDelete",
      "memberType",
      "relationKind"
    ],
    "designerAction": "SV:959; OD:18351 TwoWayRelation property",
    "category": "structure",
    "notes": ""
  }
]
```
