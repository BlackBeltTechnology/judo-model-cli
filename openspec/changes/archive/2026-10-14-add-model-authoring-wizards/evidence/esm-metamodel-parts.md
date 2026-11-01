# ESM metamodel parts — feature backbone (auto-derived from esm.ecore)

Provenance for the CLI format doc: every concrete EClass and its features 
(C=containment child, R=cross-ref, A=attribute) with [lower..upper] and default.


## subpackage `esm`

### PlaceHolder
  (no own features)

## subpackage `esm::namespace`

### NamedElement : Element  (ABSTRACT)
  - A name: EString [1..1]
  - R appliedAnnotations: Annotation [0..*] opp=elements
  - A documentation: EString [0..1]

### Namespace : Element  (ABSTRACT)
  - C elements: NamespaceElement [0..*]

### Model : Namespace, NamedElement
  - A metaVersion: EString [1..1] = $VERSION_PLACEHOLDER$
  - C annotations: Annotation [0..*]
  - A advanced: EBoolean [0..1] = true
  - C mimeTypes: MimeType [0..*]
  - A version: EString [1..1] = $MODEL_VERSION_PLACEHOLDER$

### Package : Namespace, NamespaceElement
  (no own features)

### NamespaceElement : NamedElement  (ABSTRACT)
  (no own features)

### Element  (ABSTRACT)
  (no own features)

### Annotation
  - A name: EString [1..1]
  - A className: EString [0..1]
  - R elements: NamedElement [0..*] opp=appliedAnnotations

### MimeType
  - A type: EString [1..1]
  - A subType: EString [1..1]

## subpackage `esm::type`

### Primitive : DataType  (ABSTRACT)
  (no own features)

### CustomType : FlatPrimitiveType
  (no own features)

### StringType : FlatPrimitiveType
  - A maxLength: EInt [1..1]
  - A regExp: RegExp [0..1]

### NumericType : FlatPrimitiveType
  - A precision: EInt [1..1]
  - A scale: EInt [1..1]

### BooleanType : FlatPrimitiveType
  (no own features)

### EnumerationType : Primitive
  - C members: EnumerationMember [1..*]

### EnumerationMember : NamedElement
  - A ordinal: EInt [1..1]

### Type : NamespaceElement  (ABSTRACT)
  (no own features)

### DataType : Type  (ABSTRACT)
  (no own features)

### XMLType : FlatPrimitiveType
  - A xmlNamespace: XmlNamespace [1..1]
  - A xmlElement: XmlElement [1..1]

### Cardinality : Element  (ABSTRACT)
  - A lower: EInt [1..1] = 0
  - A upper: EInt [1..1] = -1

### PasswordType : FlatPrimitiveType
  (no own features)

### DateType : FlatPrimitiveType
  (no own features)

### TimestampType : FlatPrimitiveType
  - A baseUnit: DurationType [1..1] = second

### FlatPrimitiveType : Primitive  (ABSTRACT)
  (no own features)

### BinaryType : FlatPrimitiveType
  - R mimeTypes: MimeType [1..*]
  - A maxFileSize: ELong [1..1] = 0

### TimeType : FlatPrimitiveType
  - A baseUnit: DurationType [1..1] = second

## subpackage `esm::structure`

### EntityType : TransferObjectType
  - A abstract: EBoolean [1..1]
  - C constraints: InvariantConstraint [0..*]
  - C sequences: EntitySequence [0..*]

### TwoWayRelationMember : RelationFeature
  - R partner: TwoWayRelationMember [1..1]
  - A primary: EBoolean [1..1] = false

### PrimitiveTypedElement : QueryFeature  (ABSTRACT)
  - R dataType: Primitive [1..1]
  - A required: EBoolean [1..1]
  - A dataTypeName: EString [0..1]

### ReferenceTypedElement : Cardinality, ClassReference, QueryFeature  (ABSTRACT)
  - A createable: EBoolean [1..1] = false
  - A updateable: EBoolean [1..1] = false
  - A deleteable: EBoolean [1..1] = false
  - A exportable: EBoolean [0..1]
  - R staticCreateAccess: Access [0..1]

### StaticNavigation : NamespaceElement, ReferenceTypedElement
  - A getterExpression: ReferenceExpression [0..1]
  - R getterParameterType: TransferObjectType [0..1]

### StaticData : NamespaceElement, PrimitiveTypedElement
  - A getterExpression: DataExpression [1..1]
  - R getterParameterType: TransferObjectType [0..1]

### Class : Type  (ABSTRACT)
  - C relations: RelationFeature [0..*]
  - C attributes: DataFeature [0..*]
  - C generalizations: Generalization [0..*]
  - A createable: EBoolean [1..1] = false
  - A updateable: EBoolean [1..1] = false
  - A deleteable: EBoolean [1..1] = false
  - R queries: QueryFeature [0..*]

### RelationFeature : ReferenceTypedElement, RelationFeatureReference  (ABSTRACT)
  - A reverseCascadeDelete: EBoolean [1..1] = false
  - A defaultExpression: ReferenceExpression [0..1]
  - A rangeExpression: ReferenceExpression [0..1]
  - C inherited: InheritedRelationFeatureReference [0..1]
  - A relationKind: RelationKind [1..1] = ASSOCIATION
  - A memberType: MemberType [1..1] = STORED
  - A rangeType: RangeType [1..1] = ANY

### DataFeature : PrimitiveTypedElement, DataFeatureReference  (ABSTRACT)
  - A defaultExpression: DataExpression [0..1]
  - C inherited: InheritedDataFeatureReference [0..1]

### DataMember : DataFeature
  - R binding: DataFeature [0..1]
  - A getterExpression: DataExpression [0..1]
  - A identifier: EBoolean [1..1] = false
  - A memberType: MemberType [1..1] = STORED

### OneWayRelationMember : RelationFeature
  - R binding: RelationFeature [0..1]
  - A getterExpression: ReferenceExpression [0..1]

### Generalization : ClassReference
  (no own features)

### ClassReference : Element  (ABSTRACT)
  - R target: Class [1..1]

### Mapping : ClassReference
  - A filter: LogicalExpression [0..1]

### TransferObjectType : Class, MappedEntityInterface
  - C mapping: Mapping [0..1]
  - C operations: Operation [0..*]
  - C form: TransferObjectForm [0..1]
  - C table: TransferObjectTable [0..1]
  - C view: TransferObjectView [0..1]
  - R actorType: ActorType [0..1] opp=principal

### InvariantConstraint : NamedElement
  - A expression: LogicalExpression [1..1]

### Sequence : NamedElement  (ABSTRACT)
  - A initialValue: EInt [1..1] = 0
  - A increment: EInt [1..1] = 1
  - A maximumValue: EInt [0..1]
  - A cyclic: EBoolean [1..1] = false

### EntitySequence : Sequence
  (no own features)

### NamespaceSequence : Sequence, NamespaceElement
  (no own features)

### DataFeatureReference  (ABSTRACT)
  (no own features)

### InheritedDataFeatureReference : DataFeatureReference
  (no own features)

### RelationFeatureReference  (ABSTRACT)
  (no own features)

### InheritedRelationFeatureReference : RelationFeatureReference
  (no own features)

### MappedEntityInterface  (ABSTRACT)
  - R mappedEntity: EntityType [0..1]

### QueryFeature : NamedElement  (ABSTRACT)
  - R input: TransferObjectType [0..1]
  - A isQuery: EBoolean [1..1]

## subpackage `esm::accesspoint`

### ActorType : NamespaceElement
  - A realm: EString [1..1] = DEFAULT
  - C claims: Claim [0..*]
  - R principal: TransferObjectType [0..1] opp=actorType
  - C accesses: Access [0..*]
  - A anonymous: EBoolean [1..1] = true
  - C menuItems: MenuItem [0..*]
  - A kind: ActorKind [1..1] = HUMAN
  - A managed: EBoolean [1..1] = true
  - A isActiveExpression: LogicalExpression [0..1]
  - A defaultLanguage: EString [0..1] = en-US
  - A applicationLogo: EString [0..1]
  - A textPrimaryColor: EString [0..1] = #17191DFF
  - A textSecondaryColor: EString [0..1] = #434448FF
  - A primaryColor: EString [0..1] = #3C4166FF
  - A subtitleColor: EString [0..1] = #8C8C8C
  - A secondaryColor: EString [0..1] = #E7501DFF
  - A backgroundColor: EString [0..1] = #FAFAFAFF
  - A paperBackgroundColor: EString [0..1] = #FFFFFFFF
  - A applicationBackgroundImage: EString [0..1]
  - A applicationIcon: EString [0..1]
  - A applicationTitle: EString [0..1]
  - A supportGuestAccess: EBoolean [0..1] = false
  - A menuOrientation: MenuOrientation [0..1] = VERTICAL

### Claim : Element
  - A claimType: ClaimType [1..1] = UNDEFINED
  - R attribute: DataMember [1..1]

### Access : ReferenceTypedElement
  - A getterExpression: ReferenceExpression [0..1]
  - A accessType: AccessType [1..1] = ALL
  - R getterParameterType: TransferObjectType [0..1]

## subpackage `esm::measure`

### Measure : NamespaceElement
  - C units: Unit [0..*]
  - A symbol: EString [0..1]
  - C terms: MeasureDefinitionTerm [0..*]

### MeasuredType : NumericType
  - R storeUnit: Unit [1..1]

### Unit : NamedElement
  - A rateDividend: EDouble [1..1] = 1
  - A rateDivisor: EDouble [1..1] = 1
  - A symbol: EString [0..1]

### MeasureDefinitionTerm
  - A exponent: EInt [1..1] = 1
  - R unit: Unit [1..1]

### DurationUnit : Unit
  - A unitType: DurationType [1..1]

## subpackage `esm::operation`

### Parameter : ReferenceTypedElement
  - A rangeType: RangeType [1..1] = ANY
  - A rangeExpression: ReferenceExpression [0..1]
  - A wrapAsOptional: EBoolean [0..1] = true

### Operation : NamedElement, OperationReference, ParameterTypesInterface
  - C faults: Parameter [0..*]
  - C input: Parameter [0..1]
  - C output: Parameter [0..1]
  - A customImplementation: EBoolean [1..1] = true
  - A body: Script [0..1]
  - A stateful: EBoolean [1..1] = true
  - A operationType: OperationType [1..1] = INSTANCE
  - A binding: EString [1..1]
  - A initializer: EBoolean [1..1] = false
  - C inherited: InheritedOperationReference [0..1]

### OperationReference  (ABSTRACT)
  (no own features)

### InheritedOperationReference : OperationReference
  (no own features)

### ParameterTypesInterface  (ABSTRACT)
  - R inputType: TransferObjectType [0..1]
  - R outputType: TransferObjectType [0..1]

## subpackage `esm::ui`

### Group : Container, Component
  - A collapsible: EBoolean [0..1] = false

### Container : FormElement  (ABSTRACT)
  - A layout: Layout [1..1] = HORIZONTAL
  - C components: Component [0..*]
  - A horizontal: Horizontal [1..1] = LEFT
  - A vertical: Vertical [1..1] = TOP
  - A frame: EBoolean [1..1] = false
  - R performableActions: PerformableAction [0..*] opp=actionContainer

### Component : FormElement  (ABSTRACT)
  - A col: EInt [1..1] = 12
  - A stretch: Stretch [1..1] = NONE
  - A row: EInt [1..1] = 1
  - A fit: Fit [1..1] = LOOSE
  - R hiddenBy: DataFeature [0..1]
  - R enabledBy: DataFeature [0..1]

### Widget : Component  (ABSTRACT)
  - A onBlur: EBoolean [1..1] = false
  - R requiredBy: DataFeature [0..1]
  - R minValueBy: DataFeature [0..1]
  - R maxValueBy: DataFeature [0..1]

### DataField : Widget
  - R dataFeature: DataFeatureReference [1..1]
  - A enumWidget: EnumWidget [1..1] = COMBO
  - A textMultiLine: EBoolean [1..1] = false
  - A textMask: EString [0..1]
  - A textWidget: TextWidget [1..1] = INPUT
  - A booleanWidget: BooleanWidget [0..1] = CHECKBOX
  - A valueLabelPlacement: Placement [0..1] = DEFAULT
  - A formatValue: EBoolean [0..1] = true
  - A isTypeAheadField: EBoolean [0..1] = false
  - A tooltipText: EString [0..1]
  - A textCountCharacters: EBoolean [0..1] = false

### OperationForm : Widget, PerformableAction
  - A operation: EString [1..1]
  - A confirmationMessage: EString [0..1]
  - A confirmationType: ConfirmationType [1..1]
  - R confirmationCondition: DataFeature [0..1]
  - R postCallAccessNavigation: Access [0..1]
  - A generateActionsHook: EBoolean [0..1] = false
  - A generateVisualPropertiesHook: EBoolean [0..1] = false
  - A tooltipText: EString [0..1]

### TransferObjectTable : Tabular, VisualElement
  - A masterDetail: EBoolean [1..1]
  - A rowsPerPage: EIntegerObject [0..1] = 10
  - A crudOperationsDisplayed: EIntegerObject [0..1] = 1
  - A transferOperationsDisplayed: EIntegerObject [0..1] = 0
  - A selectorRowsPerPage: EIntegerObject [0..1]
  - A selectorDialogSize: DialogSize [0..1]
  - A representationComponent: EString [0..1]
  - A generateVisualPropertiesHook: EBoolean [0..1] = false
  - A generateActionsHook: EBoolean [0..1] = false
  - A actionColumnWidth: EIntegerObject [0..1]

### Column : VisualElement, AbstractColumnReference  (ABSTRACT)
  - A visible: EBoolean [1..1] = true
  - C columnReference: ColumnReference [0..1]
  - A sort: ColumnSort [1..1] = NONE
  - A sortPrecedence: EIntegerObject [0..1] = 0
  - A width: EString [0..1]
  - A formatValue: EBoolean [0..1] = true

### ReferenceField : Widget, PerformableAction  (ABSTRACT)
  - R relationFeature: RelationFeatureReference [1..1]

### TransferObjectView : Container
  - A titleFrom: TitleFrom [0..1] = LABEL
  - R titleAttribute: DataFeature [0..1]
  - A openInDialog: EBoolean [0..1]
  - A dialogSize: DialogSize [0..1]
  - R additionalMaskFeatures: DataFeature [0..*]
  - A autoCloseOnSave: EBoolean [0..1]
  - A generateActionsHook: EBoolean [0..1] = false
  - A generateVisualPropertiesHook: EBoolean [0..1] = false

### TransferObjectForm : Container
  - A dialogSize: DialogSize [0..1]
  - A autoOpenAfterCreate: EBoolean [0..1]
  - A generateVisualPropertiesHook: EBoolean [0..1] = false
  - A generateActionsHook: EBoolean [0..1] = false

### DataColumn : Column
  - R dataFeature: DataFeatureReference [1..1]

### RelationColumn : Column
  - R relationFeature: RelationFeatureReference [1..1]
  - R dataFeatureOfRelationFeature: DataFeatureReference [1..1]

### Tabular : VisualElement  (ABSTRACT)
  - C columns: Column [0..*]
  - R additionalMaskFeatures: DataFeature [0..*]
  - A countRows: EBoolean [0..1]
  - A checkboxSelection: CheckboxSelection [0..1] = ENABLED
  - C rowOperations: TableOperation [0..*]
  - C tableOperations: TableOperation [0..*]
  - A isInlineEditable: EBoolean [0..1]
  - C filters: Filter [0..*]

### SwitchView : Component  (ABSTRACT)
  - C tabs: Group [0..*]
  - A orientation: TabOrientation [0..1]

### TabularReferenceField : Tabular, ReferenceField
  - A smallTable: EBoolean [0..1] = false
  - A representationComponent: EString [0..1]
  - A buttonStyle: EString [0..1]
  - A rowsPerPage: EIntegerObject [0..1] = 10
  - A crudOperationsDisplayed: EIntegerObject [0..1] = 1
  - A transferOperationsDisplayed: EIntegerObject [0..1] = 0
  - A selectorRowsPerPage: EIntegerObject [0..1] = 10
  - A autocompleteRows: EIntegerObject [0..1] = 10
  - A selectorDialogSize: DialogSize [0..1]
  - A actionColumnWidth: EIntegerObject [0..1]

### VisualElement : NamedElement  (ABSTRACT)
  - A label: EString [0..1]
  - A iconName: EString [0..1]
  - A customImplementation: EBoolean [0..1]
  - A subTheme: EString [0..1]

### FormElement : VisualElement  (ABSTRACT)
  (no own features)

### TextField : Widget
  - A text: EString [0..1]

### ActionButton : Widget, PerformableAction
  - A action: Action [1..1] = VIRTUAL

### Divider : Widget
  (no own features)

### Placeholder : Widget
  (no own features)

### Icon : Widget
  (no own features)

### TabBar : SwitchView
  (no own features)

### Stepper : SwitchView
  (no own features)

### MenuItem : VisualElement  (ABSTRACT)
  - A hidden: EBoolean [1..1] = false
  - R menuGroup: MenuItemGroup [0..1] opp=menuItems
  - R enabledBy: DataFeature [0..1]
  - R hiddenBy: DataFeature [0..1]

### MenuItemAccess : MenuItem
  - R access: Access [0..1]

### ColumnReference : AbstractColumnReference
  (no own features)

### AbstractColumnReference  (ABSTRACT)
  (no own features)

### MenuItemGroup : MenuItem
  - R menuItems: MenuItem [0..*] opp=menuGroup

### ActionGroup : Widget, PerformableAction
  - C actions: PerformableAction [0..*]
  - A featuredActions: EInt [1..1] = 0
  - A isFloatingActionButton: EBoolean [0..1] = false
  - A alignment: ActionGroupAlignment [0..1] = BOTTOM_RIGHT

### PerformableAction  (ABSTRACT)
  - R actionContainer: Container [0..1] opp=performableActions

### TableOperation : VisualElement
  - A isBulk: EBoolean [0..1]
  - C operationForm: OperationForm [1..1]
  - R operation: Operation [1..1]

### Filter : VisualElement, AbstractFilterReference  (ABSTRACT)
  - C filterReference: FilterReference [0..1]
  - A fit: Fit [1..1] = LOOSE
  - A multiValue: EBoolean [0..1] = false
  - A stretch: Stretch [1..1] = NONE
  - A col: EInt [1..1] = 12
  - A range: EBoolean [0..1] = false
  - A alwaysShown: EBoolean [0..1] = false
  - A row: EInt [1..1] = 1
  - A defaultOperation: FilterOperationType [0..1]

### AbstractFilterReference  (ABSTRACT)
  (no own features)

### FilterReference : AbstractFilterReference
  (no own features)

### DataFilter : Filter
  - R dataFeature: DataFeatureReference [1..1]

### MenuItemOperation : MenuItem
  - C operationForm: OperationForm [1..1]
  - R targetOperation: Operation [1..1]
  - R targetAccess: Access [0..1]
  - R targetTransferObjectType: TransferObjectType [1..1]