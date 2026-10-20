# Evidence — Designer properties window, per element (the wizard field sets)

The JUDO Designer gives **every element a properties window exposing ALL its
attributes/settings**, edited flat (one element at a time). That complete field set
**IS** the per-type wizard: `create -t <Type> --ns <parent> --set <field>=<value>...`
exposes exactly these fields (discovered via `--schema`); `update <fqn> --set`
edits them later. Extracted from `designer/description/esm.odesign` (Sirius/EEF,
~24,760 lines); line refs are `odesign:N`. Widget kind in parens; `ro` = read-only
(derived/list); `precond:` = field only visible in that state.

## TYPE layer  (odesign:16051-16766)
- **NumericType** [16073]: precision(Text) · scale(Text)
- **StringType** [16134]: maxLength(Text) · regExp(Text)
- **BinaryType** [16572]: maxUploadSize(Text)
- **CustomType** [16188]: xmlElement(Text) · xmlNamespace(Text)
- **DateType** [16533]: baseUnit(Select)
- **EnumerationType** [16264]: name(Text) · members(List, ro) · ordinal(Text)
- **EnumerationMember** [16495]: ordinal(Text)
- **Measure** [16734]: symbol(Text)
- **Unit** [16767]: symbol(Text) · rateDividend(Text) · rateDivisor(Text)

## STRUCTURE layer  (odesign:16966-18422)
- **EntityType** [16966]: Abstract(Radio) · Createable(Radio) · Updateable(Radio) · Deleteable(Radio) · SuperTypes(List, ro)
- **DataMember** (attribute) [17169]: Name(Text) · DataType(Select) · MemberType(Radio) · Required(Radio) · Identifier(Radio) · DefaultExpression(Custom/JQL) · GetterExpression(Custom/JQL)
- **OneWayRelationMember** [17460]: Name(Text) · Target(Label, ro) · Cardinality(Select) · MemberType(Radio) · Composition(Radio) · Createable(Radio) · Updateable(Radio) · Deleteable(Radio) · Exportable(Radio) · ReverseCascadeDelete(Radio) · RangeType(Radio) · StaticCreate(Select) · DefaultExpression(Custom) · GetterExpression(Custom) · RangeExpression(Custom)
- **TwoWayRelationMember** [18202]: (adds) DefaultExpression(Custom) · RangeExpression(Custom) · RangeType(Radio) · ReverseCascadeDelete(Radio)  *(plus the OneWay fields)*

## SERVICE layer  (odesign:18424-18916)
- **TransferObjectType** [18424]: filterExpression(Custom) · Mixins(List, ro)  *(mapping.target wired via the TO-attribute Binding / model relations)*
- **TransferObjectType DataMember** [18539]: Name(Text) · DataType(Select) · MemberType(Radio) · Required(Radio) · Binding(Select) · DefaultExpression(Custom)
- **TransferObjectType Relation** [18780]: Name(Text) · Target(Label, ro) · Cardinality(Select) · MemberType(Radio)

## OPERATION layer  (odesign:14589-15546)
- **Operation** [14782]: Name(Text) · OperationType(Radio) · Modifier(Radio) · Cardinality(Select) · customImplementation(Radio) · FeaturesAsOptional(Radio) · RangeType(Radio) · RangeExpression(Custom) · operationBody(Custom/JQL) · editOperationBody(Button) · faults(List, ro)
- **Parameter** [14589]: cardinality(Select) · target(ExtReference, ro)

## ACCESS layer  (odesign:19078-20080)
- **ActorType** [19078]: Identifier(Text) · Kind(Radio) · Managed(Radio) · Anonymous(Radio) · SupportGuestAccess(Radio) · Realm(Text) · Principal(Text) · DefaultLanguage(Text) · MenuOrientation(Radio) · Claims(List, ro) · IsActiveExpression(Custom) · ApplicationTitle(Text) · ApplicationLogo(Text) · ApplicationBackgroundImage(Text) · ApplicationIconPicker(Custom) · PrimaryColorPicker · SecondaryColorPicker · BackgroundColorPicker · PaperBackgroundColorPicker · PrimaryTextColorPicker · SecondaryTextColorPicker · SubtitleColorPicker (Custom color pickers)
- **Access** [19770]: Name(Text) · AccessType(Radio) · Target(Label, ro) · Createable(Radio) · Updateable(Radio) · Deleteable(Radio) · Exportable(Radio) · Cardinality(Select, precond: accessType==DERIVED) · GetterExpression(Custom, precond: accessType==DERIVED)
- **Claim** [19397]: claimType(Select) · attribute(Select)

## UI layer  (odesign:20198+)
- **Group** [20198]: Name(Text) · Label(Text) · SubTheme(Text) · IconPicker(Custom) · HiddenBy(Select) · EnabledBy(Select) · RequiredBy(Select) · CustomImplementation(Radio)
- **DataField / DataColumn / DataFilter / RelationColumn / TabularReferenceField / OperationForm / TableOperation / ActionGroup / ActionButton / MenuItem\*** — **NOT found** in the `.odesign` properties extensions. These UI widgets are edited via a different mechanism (likely EEF auto-generated from the metamodel, or a separate UI editor). For these, the wizard field set falls back to the **ecore features** in `evidence/esm-metamodel-parts.md` (e.g. DataField: dataFeature, enumWidget, textWidget, booleanWidget, textMask, formatValue, label, …).

## How this maps to the CLI
- Per-type wizard = the COMPLETE field set above (all attributes/settings). `--schema`
  returns this whole form for the type; the agent fills any subset with `--set`.
- **State-conditional fields** (e.g. Access `Cardinality`/`GetterExpression` only when
  `accessType==DERIVED`) → `--schema` marks them conditional; the `next` system can
  surface them once the triggering field is set.
- **read-only/derived** (SuperTypes, Target, faults, Claims, members) are NOT set
  directly — they reflect connections made via reference fields or generalizations.
- **Expression fields** (GetterExpression, DefaultExpression, RangeExpression,
  operationBody, filterExpression, IsActiveExpression) are JQL/JCL — see §JQL.

## UNCERTAIN / follow-up
- UI-widget property panels (DataField/DataColumn/…): not in `.odesign` extensions;
  confirm whether EEF auto-generates them from the metamodel or another editor owns
  them, then ground their wizard fields the same way (currently from ecore).
- `Generalization` and `Mapping` have no standalone panel (diagram/auto) — authored
  via the entity's SuperTypes and the TO's mapping/binding fields.
