# Sweep — `judo-meta-esm/model` model behaviour (everything outside `EsmUtils`)

Scope: `/Users/bmiller/Projects/judo-ng/models/judo-meta-esm/model` — `src/main/java`,
`src/main/resources` (absent), `model/esm.ecore`, `model/esm.genmodel`,
`src/main/epsilon/validations`. **`EsmUtils.java` is excluded** (catalogued separately in
`esmutils-mutators.md`). No source was modified.

Method: 8 Java files read in full; `.ecore` + `.genmodel` parsed (ElementTree) to enumerate
every `eOperations`/`genOperations` body, every structural feature, `defaultValueLiteral`,
`eOpposite` and GenModel annotation; generation workflow (`src/workflow/generateModel.mwe2`)
and its generators (`eclipse/emf-genmodel-generator`, `eclipse/judo-genmodel-generator`) read
to determine what code is generated into `src-gen`.

## Counts

| Corpus | Count |
|---|---|
| Java classes in `model/src/main/java` (excl. `EsmUtils.java`) | **8** |
| Java classes that **mutate** the model | **0** |
| `eClassifiers` (EClasses) in `esm.ecore` | 139 |
| `eOperations` in `esm.ecore` | **228** |
| `genOperations` bodies in `esm.genmodel` | 220 |
| EOperations that **mutate** the model | **20** (+1 side-effecting getter) |
| EOperations flagged as mutators but pure (allocate local lists) | 4 |
| `defaultValueLiteral` defaults in `esm.ecore` | **101** |
| `eOpposite` pairs | 8 (4 pairs) |
| `transient` features | 4 |
| `derived="true"` / `unsettable="true"` features | **0 / 0** |
| GenModel custom `get`/`set` feature templates | 1 (`dataTypeName`) |
| EVL `context` files / `constraint` declarations | 65 / **199** |
| Generator workflows producing behaviour outside this module | 4 (EMF, helper, builder, runtimemodel) |

Key structural fact: **no model-mutating code is checked into `src/main/java` outside
`EsmUtils`.** All custom model behaviour is encoded declaratively in `esm.ecore`
(`eOperations` + defaults + `eOpposite`) and `esm.genmodel` (`body=` / `get=` templates),
then materialised into `src-gen` at build time (`.gitignore` excludes `src-gen`; it is
absent on disk). The catalogue below therefore records EOperation-level records, not Java
methods, for everything except the 8 hand-written classes.

---

## 1. Hand-written Java classes outside `EsmUtils` (8 files)

Path prefix: `model/src/main/java/`.

| Record | file:line | What it does | CLI guidance |
|---|---|---|---|
| `EsmClassOperations.EsmClassOperations(Class)` | `.../runtime/EsmClassOperations.java:42` | Ctor; binds `EsmModelCache` from the class's ResourceSet. | call (read model). |
| `EsmClassOperations.cachedValue` | `:47` | Memoises per-key `EList` results. | read-only; invalidated by cache notifications. |
| `EsmClassOperations.getAllAttributes/getInheritedAttributes` | `:59/:69` | Derived attribute lists (own + inherited, `UniqueEList`). | call; derived behaviour CLI must match. |
| `EsmClassOperations.getSuperClasses/getAllSuperClasses/getSelfAndAllSuperClasses` | `:80/:158/:171` | Generalization walk (transitive). | call. |
| `EsmClassOperations.getAllAttributeReferences/getAllInheritedAttributeReferences` | `:91/:103` | `DataFeatureReference` views (`.getInherited()`). | call. |
| `EsmClassOperations.getAllRelations/getInheritedRelations` | `:114/:124` | Derived relation lists. | call. |
| `EsmClassOperations.getAllRelationReferences/getAllInheritedRelationReferences` | `:135/:147` | `RelationFeatureReference` views. | call. |
| `EsmClassOperations.getSubClasses` | `:181` | **Inbound-reference scan**: `EcoreUtil.UsageCrossReferencer.find(clazz, resource)` filtered to `Generalization` containers. | call; only inbound-ref precedent in module (see G3.3). |
| `EsmClassOperations.getAllSubClasses/getSelfAndAllSubClasses` | `:195/:208` | Transitive sub-class walk. | call. |
| `EsmModelCache.CacheContentAdapterForResourceSet.notifyChanged` | `.../runtime/EsmModelCache.java:77` | **Post-mutation hook**: any EMF notification on a loaded EObject clears the whole cache. CLI mutations therefore auto-invalidate read caches. | rely on; but see `EsmFqnResolverImpl.invalidateCurrentCache`. |
| `EsmModelCache.getCache(ResourceSet)` / `getCache(EObject)` | `:111/:127` | Loading cache keyed by ResourceSet; `EsmModelCacheExpiration` sysprop (default 5 s). | call. |
| `EsmModelCache.clear` | `:156` | Clears all caches + reverse index + per-element caches. | callers may call after batch mutation. |
| `EsmModelCache.getClassCache` | `:167` | Per-cache-key `Map<Class,EList>`. | internal. |
| `EsmModelCache.getAllContentsForType(Class)` / `(EObject,Class)` | `:183/:211` | All instances of a type in the ResourceSet (cached). | call for bulk selection. |
| `EsmModelCache.getActorTypesForTransferObject` / `(EObject,…)` | `:230/:242` | **Reverse index** TOT → exposing ActorTypes (built from `computeExposedTypesForActor`). | call; derived access-control semantics. |
| `EsmModelCache.getExposedTypesForActor` | `:371` | Cached TOTs exposed by an actor (principal + accesses → relations + op in/out, recursive). | call. |
| `EsmModelCache.getExposedTypesFromAccessPoint` | `:385` | Cached TOTs reachable from an accesspoint via relations. | call. |
| `EsmModelCache.getExposedTypesForTransferObject` | `:423` | Cached TOTs exposed by a TOT. | call. |
| `EsmModelCache.getExposedRelationsFromAccessPoint` | `:443` | Cached relations exposed by an accesspoint. | call. |
| `EsmModelCache.getExposedOperationsFromAccessPoint` | `:465` | Cached ops exposed (incl. operation **output** types). | call. |
| `EsmFqnResolverImpl.bind/unbind/isBound` | `.../cli/EsmFqnResolverImpl.java:46/53/62` | Binds `FqnCache` to a ResourceSet; `unbind` invalidates. | call. |
| `EsmFqnResolverImpl.resolve/getFqnCollection/getFqn/findByPattern` | `:72/:80/:88/:96` | FQN lookup via `FqnCache`. | call. |
| `EsmFqnResolverImpl.resolveByXmiId` | `:104` | Resolves by XMI fragment across resources. | call. |
| `EsmFqnResolverImpl.invalidateCurrentCache` | `:126` | **Static post-mutation hook**: clears the bound resolver's FQN cache. | **CLI must call after mutations** (or rely on `EsmModelCache` notifications — FQN cache is separate). |
| `EsmFqnResolverImpl.computeFqn` | `:133` | **Encodes the FQN grammar** the CLI resolves/prints: `Model.name`; `MimeType.type/subType`; `NamespaceElement` FQName; `Operation` FQName; `Parameter` → `opFqn/input|output` or `opFqn/faults[<name>|i]`; relation/data members; `Access`; `Claim` → `container/attr/claimType`; inherited refs → `<fqn>.inherited`; `MeasureDefinitionTerm` → `measure.term[unit]`; `ClassReference` (incl. `Mapping`) → **empty**. | read-only contract; CLI must not invent FQNs for `ClassReference`. |
| `EsmValidatorImpl.validate` | `.../cli/EsmValidatorImpl.java:26` | Delegates to `EsmEpsilonValidator.validateEsm` with `calculateEsmValidationScriptURI()`; wraps failures as `CliValidationException`. | call after mutation. |
| `EsmEpsilonValidator.validateEsm` (×3 overloads) | `.../runtime/EsmEpsilonValidator.java:~38/49/58` | Runs `esm.evl` under Epsilon; **injects `EsmUtils` instance as EVL context `esmUtils`**; `commit()` on exit. | call; EVL contract in §7. |
| `EsmEpsilonValidator.calculateEsmValidationScriptURI` | `:107` | Resolves `validations/` inside jar/bundle/dir. | call. |
| `EsmResourceImpl.EsmResourceImpl(URI)` | `.../runtime/EsmResourceImpl.java:29` | Save options: `OPTION_DECLARE_XML`, `OPTION_ENCODING=UTF-8`, **`OPTION_KEEP_DEFAULT_CONTENT=TRUE`** (defaults are serialised). | CLI save must use this resource. |
| `EsmResourceImpl.useUUIDs` | `:55` | **true** → every element gets/carries a UUID `xmi:id`; refs survive reorder/move. | CLI `move`/`relocate` rely on stable `xmi:id`. |
| `EsmResourceFactoryImpl.createResource` | `.../runtime/EsmResourceFactoryImpl.java:35` | Returns `EsmResourceImpl`. | infrastructure. |
| `Activator.*` | `.../eclipse/esm/Activator.java:40-66` | OSGi plugin lifecycle. | not relevant. |

---

## 2. Model-mutating functions encoded in `esm.ecore` / `esm.genmodel`

All are `eOperations`; the implementation body is a `genOperations body=` attribute in
`esm.genmodel`. `esm.ecore:NN` = EOperation declaration, `esm.genmodel:NN` = body.

| Record | file:line | What it changes | CLI guidance |
|---|---|---|---|
| `structure/Class.addGeneralization(superClass)` | `esm.ecore:223`, `esm.genmodel:260` | Creates a `Generalization`, `setTarget(superClass)`, adds to `Class.generalizations`. Returns it. **No cycle check.** | **Call it** — this is the metamodel-native `addSuperType` (G2.1). Add cycle/duplicate guard in `EsmUtils`/CLI. |
| `structure/TransferObjectType.setMappedEntity(newMappedEntity)` | `esm.ecore:325`, `esm.genmodel:380` | If null → `EcoreUtil.remove(mapping)`; else create `Mapping` if absent, `setMapping`, `mapping.setTarget(entity)`. **No attribute/relation purify cascade.** | **Call it** for `--set mapping.target` (G2.3). Purify cascade stays in `EsmUtils.purify*`. |
| `operation/Operation.setInputType(newInputType)` | `esm.ecore:576`, `esm.genmodel:627` | Null → `EcoreUtil.remove(input)`; else create/lookup `Parameter` named `"input"`, `lower=1`, `upper=1`, `setTarget`. | **Call it** for input wiring (G2.4). |
| `operation/Operation.setOutputType(newOutputType)` | `esm.ecore:580`, `esm.genmodel:633` | Same as above with `"output"`, `lower=1`, `upper=1`. | **Call it** for output wiring (G2.4). |
| `structure/TwoWayRelationMember.isVisible()` | `esm.ecore:151`, `esm.genmodel:171` | **Side-effecting getter**: if `primary` equals partner's `primary`, forces `this.primary=true`, `partner.primary=false`. | Beware: reading `isVisible()` mutates state. Prefer explicit `setPrimary` in CLI. |
| `structure/RelationFeature.moveUp()/moveDown()` | `esm.ecore:254/253`, `esm.genmodel:290/288` | Reorder inside `Class.relations` (`EList.move`). | **Call it** for reorder (G3.1). |
| `structure/DataFeature.moveUp()/moveDown()` | `esm.ecore:281/280`, `esm.genmodel:318/316` | Reorder inside `Class.attributes`. | **Call it** (G3.1). |
| `operation/Operation.moveUp()/moveDown()` | `esm.ecore:563/562`, `esm.genmodel:608/607` | Reorder inside `TransferObjectType.operations`. | **Call it** (G3.1). |
| `ui/Component.moveUp()/moveDown()` | `esm.ecore:660/661`, `esm.genmodel:823/824` | Reorder inside whichever parent containment: `SwitchView.tabs`, `Container.components`, or `ActionGroup.actions` (branch on container type). | **Call it** (G3.1). |
| `ui/Column.moveUp()/moveDown()` | `esm.ecore:782/781`, `esm.genmodel:923/922` | Reorder inside `Tabular.columns`. | **Call it** (G3.1). |
| `ui/Filter.moveUp()/moveDown()` | `esm.ecore:1107/1105`, `esm.genmodel:1144/1142` | Reorder inside `Tabular.filters`. | **Call it** (G3.1). |
| `ui/MenuItem.moveUp()/moveDown()` | `esm.ecore:995/996`, `esm.genmodel:1079/1080` | Reorder inside `MenuItemGroup.menuItems` or `ActorType.menuItems`; **skips group headers**: if the item landed on a `MenuItemGroup`, recurses `moveUp()`. | **Call it** (G3.1) — encodes menu ordering semantics. |
| `ui/Tabular.unsortAll()` | `esm.ecore:862`, `esm.genmodel:1003` | Sets every `Column.sort = NONE` (clears multi-column sort). | **Call it** — closest thing to `--unset` for sort state (G3.5). |

**Pure getters mis-flagged as mutators** (they allocate local `UniqueEList`s only — no model
write; listed so the sweep is auditable): `structure/Class.getAllFeatures` (`:226`),
`structure/TransferObjectType.getAllOperations` (`:331`), `…/getAllFeatures` (`:332`),
`…/getVisibleInheritedOperationReferences` (`:333`).

---

## 3. Read-only behaviour the CLI must respect (EPOperations, 208 pure)

Grouped; all are `esm.genmodel` `body=` getters/predicates. Representative records:

| Group | Records | Notes for CLI |
|---|---|---|
| FQN / naming | `NamedElement.getFQName/getSeparator/getElementByName/getUniqueName/getDisplayLabel/getAnnotationList` (`esm.genmodel:23-39`) | `getUniqueName(prefix)` appends `_2`, `_3` … avoiding case-insensitive sibling collisions — CLI unique-name creation should use it. `getFQName` walks `eContainer`; separator `::`. |
| Model/file defaults | `Model.getDefaultPrimitive` (`:51`) | Resolves `<model>::types::String`. |
| Identity | `Element.isIdentical(other)` (`:57`) | Compares `XMLResource` IDs (i.e. **UUID equality**). Reorder/move preserves identity. |
| Derived labels | `getDisplayLabel/getLineDisplayLabel/getQueryDisplayLabel/getCardinalityLabel/getCRUDLabel/getClassDisplayLabel/...` (~100 ops) | Presentation contract. CLI/format catalog should reuse them rather than re-deriving. |
| Cardinality | `Cardinality.getCardinalityLabel/getUpperLabel/getLowerLabel` (`:111-115`) | `upper=-1` → `*`. |
| CRUD / export | `ReferenceTypedElement.isCreateAllowed/isUpdateAllowed/isDeleteAllowed/isExportAllowed/getCRUDLabel` (`:197-207`) | `isExportAllowed` is a **compound rule** (accesspoint actor exposure, member types, mapping non-null, target mapping non-null). |
| Class graph | `Class.isMapped/isAbstract/getAllAttributes/getInheritedAttributes/getSuperClasses/getAllRelations/…/getSubClasses` (`:216-…`) | Backed by `EsmClassOperations` (§1). |
| TO mapping | `TransferObjectType.isMapped/isAccesspoint/isAbstract/getMappedEntity/getMappableAttributes/getMappableRelations/getMappableOperations/getOperationReferenceByName/getInheritedOperations/getVisibleInheritedOperations/getAllOperations/getAllFeatures` (`:371-394`) | `getMappable*` = target-side features **minus** already-valid mapped bindings — the exact candidate set a CLI "bind attribute" wizard needs. |
| Operation semantics | `Operation.isValidMapping/areParametersIdentical/isOperationCompatible/isOperationIdentical/getInputType/getOutputType/getMember` (`:600-…`) | Identity/compat rules used by override/inheritance UI. |
| Relation semantics | `RelationFeature.containerIsEntity/isReadOnly/isComposition/isAggregation/isAssociation/isValidMapping/isVisible/getSimpleDisplayLabel/getMember` (`:283-…`) | |
| Access / claims | `ActorType.getIdentifierClaim/isEffectiveAnonymous/isEffectiveManaged` (`:415-…`) | Claim fallback order: `USERNAME` then `EMAIL`. |
| UI/effective layout | `Container.getEffectiveLayout/getEffectiveJustify/getEffectiveAlign/getEffectiveFrame/includesFeature`, `Component.getEffectiveBasis/getEffectiveAlignSelf/getContainerLayout/getContainerAlign/isVerticalGrow/isHorizontalGrow`, `VisualElement.getRoot/getEffectiveLabel`, `Tabular*` `isTable/isTag/isCard/isNavigation/isButton/isPerformable/getColumnsOwner/getFiltersOwner`, `MenuItem*.getTargetName/getRelationName/getOperationName/getEffectiveLabel`, `Filter.getFilter`, `ColumnReference.getColumn` | Effective/derived layout + target resolution; CLI must read these, not recompute. |

---

## 4. Derived / unsettable / transient / opposite features

- `derived="true"`: **none**. `unsettable="true"`: **none**. `volatile="true"`: none.
- `transient="true"` (4): `structure/PrimitiveTypedElement.dataTypeName` (`esm.ecore:166`),
  `structure/MappedEntityInterface.mappedEntity` (`:396`), `operation/ParameterTypesInterface.inputType`
  (`:624`), `operation/ParameterTypesInterface.outputType` (`:626`). The `*Interface` ones are
  abstract interfaces whose real state lives on implementors (`TransferObjectType.mapping`,
  `Operation.input/output`).
- Custom GenModel feature template (1): `PrimitiveTypedElement.dataTypeName`
  — `esm.ecore:168-171` and `esm.genmodel:178-181` define
  `get="return this.getDataTypeNameImpl();"` and `set="// my impl"`. **`getDataTypeNameImpl()`
  is not declared anywhere in the module or repo** (grep whole `judo-ng` = 2 hits, both the
  templates). Treat `getDataTypeName` as unsafe to call; derive the name in the CLI/`EsmUtils`
  (or upstream a fix).
- `eOpposite` (4 pairs) — EMF keeps both ends in sync on plain setters, so **no custom helper
  is needed** for `setPrincipal`/`addGeneralization`-style linking:
  | A | B | esm.ecore |
  |---|---|---|
  | `NamedElement.appliedAnnotations` | `Annotation.elements` | `:25, :61` |
  | `TransferObjectType.actorType` | `ActorType.principal` | `:348, :431` |
  | `Container.performableActions` | `PerformableAction.actionContainer` | `:657, :1085` |
  | `MenuItem.menuGroup` | `MenuItemGroup.menuItems` | `:1002, :1020` |

---

## 5. Builders / factories with defaults (101 `defaultValueLiteral`)

No builder/factory Java is checked in (`src-gen` generated at build). Defaults are declared in
`esm.ecore` and applied by the **EMF-generated factory/impl** (and preserved by the generated
builders, which only set explicitly-provided features). Generator enforcement: the
`BuilderGeneratorWorkflow` emits `EsmBuilders` + `*Builder` that **check mandatory features
(`lowerBound>0` with no default) on `build()`**
(`eclipse/emf-genmodel-generator/.../ModelBuilderExtension.xtend:250`); it does **not** re-apply
defaults. CLI implication: rely on EMF defaults, but explicitly set every mandatory feature.

Complete default list (`esm.ecore:line = value`):

```
namespace/Model.metaVersion=$VERSION_PLACEHOLDER$ :36   namespace/Model.advanced=true :40
namespace/Model.version=$MODEL_VERSION_PLACEHOLDER$ :45
type/Cardinality.lower=0 :108   type/Cardinality.upper=-1 :110
type/TimestampType.baseUnit=second :120   type/TimeType.baseUnit=second :135
type/BinaryType.maxFileSize=0 :130
structure/TwoWayRelationMember.primary=false :156
structure/ReferenceTypedElement.createable=false :184  .updateable=false :187  .deleteable=false :190
structure/Class.createable=false :236  .updateable=false :239  .deleteable=false :242
structure/RelationFeature.reverseCascadeDelete=false :265  .relationKind=ASSOCIATION :271
    .memberType=STORED :273  .rangeType=ANY :275
structure/DataMember.identifier=false :298  .memberType=STORED :300
structure/Sequence.initialValue=0 :356  .increment=1 :358  .cyclic=false :362
accesspoint/ActorType.realm=DEFAULT :427  .anonymous=true :436  .kind=HUMAN :440  .managed=true :443
    .defaultLanguage=en-US :446
    .textPrimaryColor=#17191DFF :449  .textSecondaryColor=#434448FF :451  .primaryColor=#3C4166FF :453
    .subtitleColor=#8C8C8C :455  .secondaryColor=#E7501DFF :457  .backgroundColor=#FAFAFAFF :459
    .paperBackgroundColor=#FFFFFFFF :462  .supportGuestAccess=false :468  .menuOrientation=VERTICAL :470
accesspoint/Claim.claimType=UNDEFINED :474    accesspoint/Access.accessType=ALL :488
measure/Unit.rateDividend=1 :519  .rateDivisor=1 :522   measure/MeasureDefinitionTerm.exponent=1 :527
operation/Parameter.rangeType=ANY :551  .wrapAsOptional=true :554
operation/Operation.customImplementation=true :592  .stateful=true :596
    .operationType=INSTANCE :598  .initializer=false :603
ui/Container.layout=HORIZONTAL :646  .horizontal=LEFT :650  .vertical=TOP :652  .frame=false :655
ui/Component.col=12 :669  .stretch=NONE :671  .row=1 :673  .fit=LOOSE :675
ui/Widget.onBlur=false :687
ui/DataField.enumWidget=COMBO :701  .textMultiLine=false :704  .textWidget=INPUT :707
    .booleanWidget=CHECKBOX :709  .valueLabelPlacement=DEFAULT :711  .formatValue=true :713
    .isTypeAheadField=false :715  .textCountCharacters=false :719
ui/OperationForm.generateActionsHook=false :740  .generateVisualPropertiesHook=false :743
ui/TransferObjectTable.rowsPerPage=10 :760  .crudOperationsDisplayed=1 :763
    .transferOperationsDisplayed=0 :766  .generateVisualPropertiesHook=false :774  .generateActionsHook=false :777
ui/Column.visible=true :787  .sort=NONE :791  .sortPrecedence=0 :793  .formatValue=true :796
ui/TransferObjectView.titleFrom=LABEL :812  .generateActionsHook=false :821  .generateVisualPropertiesHook=false :824
ui/TransferObjectForm.generateVisualPropertiesHook=false :835  .generateActionsHook=false :838
ui/Tabular.checkboxSelection=ENABLED :870
ui/TabularReferenceField.smallTable=false :898  .rowsPerPage=10 :903  .crudOperationsDisplayed=1 :906
    .transferOperationsDisplayed=0 :909  .selectorRowsPerPage=10 :912  .autocompleteRows=10 :914
ui/ActionButton.action=VIRTUAL :980    ui/MenuItem.hidden=false :1000
ui/ActionGroup.featuredActions=0 :1047  .isFloatingActionButton=false :1050  .alignment=BOTTOM_RIGHT :1052
ui/Filter.fit=LOOSE :1111  .multiValue=false :1113  .stretch=NONE :1115  .col=12 :1117
    .range=false :1119  .alwaysShown=false :1121  .row=1 :1123
```

Notable: `Operation.customImplementation` **defaults to `true`** (EsmUtils only ever writes
`false`, matching G4.4) and `Operation.stateful=true`. `NumericType.precision/scale` are
mandatory **without** defaults (`esm.ecore:79-82`) — the CLI must always set them.
`EnumerationMember.ordinal` is mandatory without a default (`esm.ecore:96-97`, G1.4).

---

## 6. Generated code (produced by `src/workflow/generateModel.mwe2`, not in the module tree)

| Generated artefact | Producer | Behaviour the CLI depends on |
|---|---|---|
| `EsmFactory`/`*Factory`, `*Impl` | `EcoreGenerator` (`generateCustomClasses=false`) | Applies the 101 defaults; contains the 20 mutator bodies + 208 getters. |
| `hu…esm.<pkg>.util.builder.EsmBuilders` / `*Builder` | `BuilderGeneratorWorkflow` | `with<Feature>` + mandatory check on `build()`; sets only provided features. |
| `EsmModelHelper`, `EsmModelResourceSupport` | `HelperGeneratorWorkflow` | ResourceSet setup/save helper. |
| `EsmModel` (runtime) | `RuntimeModelGeneratorWorkflow` | Used by `EsmEpsilonValidator`/`EsmValidatorImpl`. |

CLI note: since ESM `src-gen` is untracked, the builders/factories are only available from the
built `hu.blackbelt.judo.meta.esm.model` artifact; the module source itself offers **no**
`create*` helpers.

---

## 7. Epsilon/EVL validation surface

65 EVL files / 199 `constraint` declarations under `src/main/epsilon/validations` (entry
`esm.evl`, per-package `_import*.evl`). They are **pure** — every `esmUtils.*` reference is a
getter/predicate (e.g. `getRate`, `parametersAreCompatible`, `getAllSuperTypes`,
`getAllDataMembers`, `getAllRelationFeatures`, `isRegex`, `getUnboundRequiredFeaturesOfMappingTarget`,
`getInheritedStaticOperationsByName`); no EVL constraint mutates. `EsmEpsilonValidator` injects
the `EsmUtils` instance as the `esmUtils` context, so the validation contract is
`EsmUtils`-driven, and the CLI must run EVL (`EsmValidatorImpl`) after mutations.

---

## 8. Gap verification (G1–G4 of `esmutils-gaps.md`)

Legend: **COVERED** = a model-module function already implements it; **PARTIAL** = a
metamodel-native building block exists but lacks part of the pipeline; **NOT COVERED** = nothing
outside `EsmUtils` implements it.

| Gap | Verdict outside `EsmUtils` | Evidence |
|---|---|---|
| **G1.1** `createPackage` | **NOT COVERED** | No `create*` EOperation; only EMF `NamespaceFactory.createPackage`. |
| **G1.2** `create<Kind>Type` (String/Numeric/…) | **NOT COVERED** | No custom creator; EMF `TypeFactory.createX` applies ecore defaults only (e.g. `NumericType.precision/scale` have no default → must be set). |
| **G1.3** `createEnumerationType` | **NOT COVERED** | EMF `TypeFactory` only; `EnumerationType.members` plain containment (`esm.ecore:85-89`). |
| **G1.4** add enum member + ordinal | **NOT COVERED** | No `addMember`/`getNextOrdinal` EOperation; `EnumerationMember.ordinal` mandatory, no default (`esm.ecore:96-97`). |
| **G1.5** Measure/Unit/DurationUnit/MeasuredType creators | **NOT COVERED** | No creators; `Unit.rateDividend/rateDivisor=1`, `MeasureDefinitionTerm.exponent=1` defaults exist; `getRate` is **EsmUtils-only** (not an EOperation). |
| **G1.6** `addClaim` | **NOT COVERED** | Only read helper `ActorType.getIdentifierClaim`; `Claim.claimType` default `UNDEFINED`. |
| **G1.7** MenuItemGroup / MenuItemOperation creators | **NOT COVERED** | Only `MenuItem.moveUp/moveDown`; no creator EOperations. |
| **G1.8** UI widget creators (Group/TabBar/TextField/…) | **NOT COVERED** | No `addGroup/addTabBar/…`; many widget defaults + effective-layout getters exist. |
| **G1.9** StaticData/Sequence/InvariantConstraint/Annotation creators | **NOT COVERED** | No creator EOperations. |
| **G1.10** mapped TO from entity (with bindings) | **NOT COVERED (partial building blocks)** | No creator; but `TransferObjectType.setMappedEntity`, `getMappableAttributes/Relations/Operations` supply the wiring primitives. |
| **G2.1** `--set superTypes=` (auto Generalization) | **COVERED (partial)** | `Class.addGeneralization(superClass)` creates+links `Generalization`. Missing: cycle/duplicate guard → keep in `EsmUtils`. |
| **G2.2** `--set principal=` (eOpposite) | **PARTIAL (no helper needed)** | No custom `setPrincipal`, but `TransferObjectType.actorType ↔ ActorType.principal` `eOpposite` (`esm.ecore:348,431`) makes the plain EMF setter bidirectional/maintained. |
| **G2.3** `--set mapping.target=` (+ purify) | **COVERED (partial)** | `TransferObjectType.setMappedEntity` creates/removes `Mapping` and sets target. Missing: attribute/relation purify cascade → `EsmUtils.purify*`. |
| **G2.4** input/output/faults wiring | **PARTIAL** | `Operation.setInputType/setOutputType` create/remove `Parameter` (`name`, `lower=1`, `upper=1`). Missing: `addFault`, `InheritedOperationReference` handling. |
| **G2.5** flags with no mutator | **NOT COVERED (EMF setters OK)** | Features are plain `eStructuralFeatures`; defaults in §5. Plain setters suffice. |
| **G3.1** `move` (reorder) | **COVERED (partial)** | `moveUp/moveDown` on `RelationFeature`, `DataFeature`, `Operation`, `ui.Component/Column/Filter/MenuItem` (+ `Tabular.unsortAll`). Missing: arbitrary-index `move(element,index)` and non-enumerated element kinds. |
| **G3.2** `relocate` (change parent) | **NOT COVERED** | No EOperation. |
| **G3.3** generic `delete` with inbound cleanup | **NOT COVERED** | No delete EOperation. Precedent only: `EsmClassOperations.getSubClasses` uses `EcoreUtil.UsageCrossReferencer.find` (inbound scan); `EcoreUtil.remove` used by `setMappedEntity/setInputType/setOutputType` for containment removal. |
| **G3.4** `delete --cascade` | **NOT COVERED** | Same as G3.3. |
| **G3.5** `--unset`/`--clear` with dependent cleanup | **NOT COVERED** | Only `ui/Tabular.unsortAll` (clears sort). |
| **G4.1–G4.4** EsmUtils bugs | **NOT COVERED (N/A)** | Bugs live entirely in `EsmUtils`; nothing in the model module addresses them. |

### Explicit "does it exist in the module?" probes

`createPackage`, `create<Kind>Type`, `createEnumerationType`, `addEnumerationMember`, `getNextOrdinal`,
`createMeasure`, `createUnit`, `addUnit`, `createMeasuredType`, `addClaim`, `createMenuItem`,
`addMenuItemGroup`, `addMenuItemOperation`, `createGroup`, `addTabBar`, `addGroup`, `createStaticData`,
`createEntitySequence`, `createInvariantConstraint`, `createAnnotation`, `createMappedTransferObject`,
`addSuperType`, `setPrincipal`, `setMapping`, `setInput`, `setOutput`, `addFault`, `getRate`,
`relocate`, `move` (generic), `delete`, `purify` → **0 occurrences** in `esm.ecore`/`esm.genmodel`/Java outside `EsmUtils`.
Found instead: `Class.addGeneralization` (addSuperType), `TransferObjectType.setMappedEntity` (setMapping),
`Operation.setInputType/setOutputType` (setInput/setOutput), `moveUp/moveDown` (move), plus the four
`eOpposite` pairs enabling `setPrincipal` via plain EMF setters.

---

## 9. Bottom line

- **20** genuine model-mutating EOperations exist outside `EsmUtils` (1 generalization linker,
  1 mapping linker, 2 operation I/O linkers, 14 `moveUp/moveDown` reorderers, 1 sort-clear,
  1 side-effecting `isVisible`). The CLI should **call these metamodel-native operations rather
  than re-implement** them (consistent with `openspec/specs/graphql-mutations`
  "Move operations reuse metamodel-native EOperations").
- The remaining 208 pure getters + `EsmClassOperations`/`EsmModelCache` are read/derived
  behaviour the CLI must consume, plus two post-mutation hooks:
  `EsmFqnResolverImpl.invalidateCurrentCache()` and `EsmModelCache`'s notification-driven clear.
- **Gaps already covered by model-module code outside `EsmUtils`:** G2.1 (partial),
  G2.3 (partial), G2.4 (partial), G3.1 (partial), G2.2 (no helper needed — EMF `eOpposite`).
- **Confirmed still open (must be upstreamed or kept as CLI fallback):** all of G1.1–G1.10,
  G3.2, G3.3, G3.4, G3.5, and all G4 bugs. Every `create*`, `relocate`, generic `delete`, and
  `unset` action named in `esmutils-gaps.md` has **no** implementation in the model module.
