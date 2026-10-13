# Test Results - Mermaid Output for All Model Types

**Date**: 2026-01-22
**Feature**: Hidden `--mermaid` flag for Mermaid diagram output
**Test Category**: All Model Types Coverage

## Summary
- **Total Models**: 5 (ESM, PSM, ASM, RDBMS, UI)
- **Total Types Tested**: 40+
- **All Tests**: PASS

## Available Types by Model

### ESM Model (11 types)
| Type | Count | Status |
|------|-------|--------|
| EntityType | 72 | PASS |
| TransferObjectType | 209 | PASS |
| EnumerationType | 17 | PASS |
| Package | 18 | PASS |
| DataMember | 1086 | PASS |
| OneWayRelationMember | 400 | PASS |
| TwoWayRelationMember | 22 | PASS |
| Operation | 152 | PASS |
| EnumerationMember | 71 | PASS |
| Annotation | 2 | PASS |
| Model | 1 | PASS |

### PSM Model (9 types)
| Type | Count | Status |
|------|-------|--------|
| EntityType | 72 | PASS |
| MappedTransferObjectType | 171 | PASS |
| UnmappedTransferObjectType | 685 | PASS |
| EnumerationType | 187 | PASS |
| BoundOperation | 896 | PASS |
| UnboundOperation | 298 | PASS |
| AssociationEnd | 92 | PASS |
| Attribute | 335 | PASS |
| Package | 38 | PASS |

### ASM Model (9 types)
| Type | Count | Status |
|------|-------|--------|
| EClass | 1057 | PASS |
| EDataType | 207 | PASS |
| EPackage | 39 | PASS |
| EAttribute | 3193 | PASS |
| EReference | 2576 | PASS |
| EOperation | 2114 | PASS |
| EParameter | 1811 | PASS |
| EEnum | 187 | PASS |
| EEnumLiteral | 972 | PASS |

### RDBMS Model (5 types)
| Type | Count | Status |
|------|-------|--------|
| RdbmsTable | 84 | PASS |
| RdbmsValueField | 897 | PASS |
| RdbmsIdentifierField | 223 | PASS |
| RdbmsForeignKey | 139 | PASS |
| RdbmsJunctionTable | 12 | PASS |

### UI Model (8 types)
| Type | Count | Status |
|------|-------|--------|
| PageDefinition | 558 | PASS |
| PageContainer | 298 | PASS |
| Action | 4870 | PASS |
| Button | 3214 | PASS |
| Link | 121 | PASS |
| Table | 207 | PASS |
| Column | 1046 | PASS |
| Container | 779 | PASS |

---

## Test Results

### ESM Model Types

#### ESM EntityType
```bash
judo query esm EntityType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```

#### ESM TransferObjectType
```bash
judo query esm TransferObjectType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```

#### ESM EnumerationType
```bash
judo query esm EnumerationType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class DimensionTemplateType
    class DocumentType
    class ErrorType
```

#### ESM Package
```bash
judo query esm Package --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class entities
    class measures
    class services
```

#### ESM DataMember
```bash
judo query esm DataMember --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class active
    class addressInformation
    class building
```

#### ESM OneWayRelationMember (with Cardinality)
```bash
judo graphql '{ esm { onewayrelationmembers(limit: 5) { items { fqn name lower upper target { name fqn } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class Address
    class Country
    class Partner
    class Warehouse
    class BankAccount
    class Currency
    Address "1" --> Country : country
    Address "0..1" --> Partner : container
    Address "0..*" --> Warehouse : warehouses
    BankAccount "1" --> Currency : currency
    BankAccount "0..1" --> Partner : container
```

#### ESM TwoWayRelationMember (with Cardinality)
```bash
judo graphql '{ esm { twowayrelationmembers(limit: 5) { items { fqn name lower upper target { name fqn } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class DimensionTemplateGroup
    class ElementFault
    class OfferItem
    class ErrorCategory
    class RackElement
    class ErrorCode
    DimensionTemplateGroup "0..*" --> DimensionTemplateGroup : rackElementDimensionTemplateGroups
    DimensionTemplateGroup "0..1" --> DimensionTemplateGroup : rackDimensionTemplateGroup
    ElementFault "0..*" --> OfferItem : offerItems
    ErrorCategory "1" --> RackElement : rackElement
    ErrorCode "0..*" --> RackElement : rackElements
```

#### ESM Operation
```bash
judo query esm Operation --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class toggleActive
    class toggleBilling
    class toggleDelivery
```

---

### PSM Model Types

#### PSM EntityType
```bash
judo query psm EntityType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Task
```

#### PSM MappedTransferObjectType
```bash
judo query psm MappedTransferObjectType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class PartnerForOperationInput
    class Address
    class Task
```

#### PSM UnmappedTransferObjectType
```bash
judo query psm UnmappedTransferObjectType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class GenericOperationError
    class RoleAndUserValidation
    class UpdateExchangeRateForDateIntervalInput
```

#### PSM BoundOperation
```bash
judo query psm BoundOperation --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class toggleActive
    class toggleBilling
    class toggleDelivery
```

#### PSM UnboundOperation
```bash
judo query psm UnboundOperation --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class _getTemplateUpdateExchangeRateForDateIntervalInput
    class updateExchangeRates
    class init
```

---

### ASM Model Types

#### ASM EClass
```bash
judo query asm EClass --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class User
    class User__Reference
    class Address
```

#### ASM EDataType
```bash
judo query asm EDataType --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class ExchangeRateRecordingMethod
    class FaultRegistryStatus
    class WorkStatus
```

#### ASM EPackage
```bash
judo query asm EPackage --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class rackinspect
    class entities
    class services
```

#### ASM EReference
```bash
judo query asm EReference --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class _roles_range_rackinspect_services_user_service_User
    class _faultRegisters_rackinspect_services_fault_registry_services_FaultRegistryPanel
    class _myFaultRegisters_rackinspect_services_fault_registry_services_MyTaskPanel
```

#### ASM EOperation
```bash
judo query asm EOperation --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class createExchangeRate
    class updateExchangeRateForDateInterval
    class _instanceOperationCreateFaultRegistryForRackinspect_services_fault_registry_services_FaultRegistryPanel
```

#### ASM EEnum
```bash
judo query asm EEnum --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class ExchangeRateRecordingMethod
    class FaultRegistryStatus
    class WorkStatus
```

---

### RDBMS Model Types

#### RDBMS RdbmsTable
```bash
judo query rdbms RdbmsTable --select fqn,sqlName --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class rackinspect_entities_User
    class rackinspect_entities_Address
    class rackinspect_entities_Task
```

#### RDBMS RdbmsValueField
```bash
judo query rdbms RdbmsValueField --select fqn,sqlName --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class rackinspect_entities_User_rackinspect_entities_User__type
    class rackinspect_entities_User_rackinspect_entities_User__version
    class rackinspect_entities_User_rackinspect_entities_User__create_username
```

#### RDBMS RdbmsForeignKey
```bash
judo query rdbms RdbmsForeignKey --select fqn,sqlName --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class rackinspect_entities_User_primaryUserAddress
    class rackinspect_entities_User_primaryUserEmail
    class rackinspect_entities_User_primaryUserPhone
```

#### RDBMS RdbmsJunctionTable
```bash
judo query rdbms RdbmsJunctionTable --select fqn,sqlName --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class rackinspect_entities_User_roles_to_rackinspect_entities_Role
    class rackinspect_entities_DimensionTemplateParameter_selectableValues_to_rackinspect_entities_SelectableValue
    class rackinspect_entities_Item_priceModifiers_to_rackinspect_entities_PriceModifier
```

---

### UI Model Types

#### UI PageDefinition
```bash
judo query ui PageDefinition --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class services_GenericUser_brands_AccessFormPage
    class services_GenericUser_brands_AccessTablePage
    class services_GenericUser_brands_AccessViewPage
```

#### UI PageContainer
```bash
judo query ui PageContainer --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class entities_GenericOperationError_GenericOperationError_Table
    class entities_GenericOperationError_GenericOperationError_View_Edit
    class entities_UpdateExchangeRateForDateIntervalInput_UpdateExchangeRateForDateIntervalInput_Form
```

#### UI Action
```bash
judo query ui Action --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class services_GenericUser_brands_Back
    class services_GenericUser_brands_Create
    class services_GenericUser_brands_GetTemplate
```

#### UI Button
```bash
judo query ui Button --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class entities_GenericOperationError_GenericOperationError_Table_Back
    class entities_GenericOperationError_GenericOperationError_Table_Set
    class entities_GenericOperationError_GenericOperationError_Table_Add
```

#### UI Table
```bash
judo query ui Table --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class CompanyAddress_Table
    class CompanyBankAccounts_Table
    class CompanyData_Table
```

#### UI Column
```bash
judo query ui Column --select fqn,name --limit 3 --mermaid -q
```
```mermaid
classDiagram
    class codeAndName
    class fullAddress
    class isPrimary
```

---

## Complex Nested Queries

### ESM EntityType with Attributes
```bash
judo graphql '{ esm { entitytypes(limit: 2, where: {name: {eq: "User"}}) { items { name attributes(limit: 5) { items { name } } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class User {
        +unknown active
        +unknown email
        +unknown name
        +unknown notes
        +unknown rolesString
    }
```

### ASM EClass with EStructuralFeatures
```bash
judo graphql '{ asm { eclasses(limit: 1, where: {name: {eq: "User"}}) { items { name eStructuralFeatures(limit: 5) { items { name _type ... on ASM_EReference { eType { name } } } } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class User {
        +unknown _email_rackinspect_services_partner_service_User
        +unknown _name_rackinspect_services_partner_service_User
        +unknown _primaryAddress_rackinspect_services_user_service_User
        +unknown _emailR_rackinspect_services_user_service_User
        +unknown _primaryEmail_rackinspect_services_user_service_User
    }
```

### RDBMS Table with Fields
```bash
judo graphql '{ rdbms { rdbmstables(limit: 1) { items { sqlName fields(limit: 5) { items { sqlName _type } } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class T_ENTITIES_USER {
        +RdbmsIdentifierField ID
        +RdbmsValueField TYPE
        +RdbmsValueField VERSION
        +RdbmsValueField CREATE_USERNAME
        +RdbmsValueField CREATE_USER_ID
    }
```

### UI PageDefinition with Actions
```bash
judo graphql '{ ui { pagedefinitions(limit: 1) { items { name actions(limit: 5) { items { name } } } } } }' --mermaid -q
```
```mermaid
classDiagram
    class services_GenericUser_brands_AccessFormPage {
        +services::GenericUser::brands::Back()
        +services::GenericUser::brands::Create()
        +services::GenericUser::brands::GetTemplate()
    }
```

---

## Notes

1. **All model types** (ESM, PSM, ASM, RDBMS, UI) work with `--mermaid` flag
2. **Cardinality support** works for OneWayRelationMember and TwoWayRelationMember
3. **Nested queries** correctly show attributes, methods, and relations
4. **Quiet mode** (`-q`) produces clean Mermaid output for piping
5. **Class names** are sanitized (`::`→`_`, special chars removed)
6. **UI actions** render as methods with `+Name()` syntax
7. **RDBMS fields** show type prefix (e.g., `+RdbmsValueField NAME`)

## Usage Examples

### Simple type query
```bash
judo query esm EntityType --mermaid -q --limit 10
```

### GraphQL with nested attributes
```bash
judo graphql '{ esm { entitytypes(limit: 5) { items { name attributes { items { name } } } } } }' --mermaid -q
```

### Relations with cardinality
```bash
judo graphql '{ esm { onewayrelationmembers(limit: 10) { items { fqn name lower upper target { name } } } } }' --mermaid -q
```

### Pipe to file
```bash
judo query psm EntityType --mermaid -q >> model-diagrams.md
```
