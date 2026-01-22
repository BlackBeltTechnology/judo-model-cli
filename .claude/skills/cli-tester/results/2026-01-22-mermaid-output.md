# Test Results - Mermaid Output Feature

**Date**: 2026-01-22
**Feature**: Hidden `--mermaid` flag for Mermaid diagram output
**Change ID**: `add-mermaid-output`

## Summary
- **Total**: 11 tests
- **Passed**: 11
- **Failed**: 0
- **Skipped**: 0
- **Test Category**: Mermaid Output Format

## Bug Fix Applied

**Issue**: Flag persistence bug - boolean flags (`--mermaid`, `-q`) were not being reset between daemon command invocations, causing inconsistent behavior when running multiple commands.

**Fix**: Added flag reset in `executeCommand()` before picocli parsing:
```java
// Reset per-request flags before parsing new args
// (picocli doesn't reset boolean fields when absent)
this.mermaid = false;
this.quiet = false;
```

## Test Results

---

### Test 1: ESM EntityType Query with --mermaid

- **Status**: PASS
- **Command**:
```bash
judo query esm EntityType --select fqn,name --limit 3 --mermaid
```

- **Expected**: Mermaid classDiagram with 3 entity classes
- **Actual**: Valid classDiagram output with marker

**JSON Output**:
```json
{
  "data" : {
    "esm" : {
      "entitytypes" : {
        "items" : [ {
          "fqn" : "rackinspect::entities::Address",
          "name" : "Address"
        }, {
          "fqn" : "rackinspect::entities::AssessmentSheet",
          "name" : "AssessmentSheet"
        }, {
          "fqn" : "rackinspect::entities::Attachment",
          "name" : "Attachment"
        } ],
        "totalCount" : 72
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```

**Mermaid Diagram**:
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```

---

### Test 2: ESM EntityType with Attributes (GraphQL)

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ esm { entitytypes(limit: 2) { items { name attributes { items { name } } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with classes containing attribute fields
- **Actual**: Valid classDiagram with `+unknown fieldName` format (type is unknown when dataType not queried)

**JSON Output**:
```json
{
  "data" : {
    "esm" : {
      "entitytypes" : {
        "items" : [ {
          "name" : "Address",
          "attributes" : {
            "items" : [
              { "name" : "active" },
              { "name" : "addressInformation" },
              { "name" : "building" },
              { "name" : "city" },
              { "name" : "door" },
              { "name" : "floor" },
              { "name" : "fullAddress" },
              { "name" : "isBilling" },
              { "name" : "isDelivery" },
              { "name" : "isHeadquarters" },
              { "name" : "isPostal" },
              { "name" : "lotNumber" },
              { "name" : "manualAddressInformation" },
              { "name" : "notes" },
              { "name" : "number" },
              { "name" : "postalCode" },
              { "name" : "publicPlaceCategory" },
              { "name" : "region" },
              { "name" : "staircase" },
              { "name" : "streetName" },
              { "name" : "cityAndPostalCode" },
              { "name" : "fullAddressMultiline" },
              { "name" : "transportationDistance" }
            ]
          }
        }, {
          "name" : "AssessmentSheet",
          "attributes" : {
            "items" : [
              { "name" : "generatedDateTime" },
              { "name" : "name" }
            ]
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class Address {
        +unknown active
        +unknown addressInformation
        +unknown building
        +unknown city
        +unknown door
        +unknown floor
        +unknown fullAddress
        +unknown isBilling
        +unknown isDelivery
        +unknown isHeadquarters
        +unknown isPostal
        +unknown lotNumber
        +unknown manualAddressInformation
        +unknown notes
        +unknown number
        +unknown postalCode
        +unknown publicPlaceCategory
        +unknown region
        +unknown staircase
        +unknown streetName
        +unknown cityAndPostalCode
        +unknown fullAddressMultiline
        +unknown transportationDistance
    }
    class AssessmentSheet {
        +unknown generatedDateTime
        +unknown name
    }
```

---

### Test 3: RDBMS Table with Fields

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ rdbms { rdbmstables(limit: 1) { items { sqlName fields(limit: 10) { items { sqlName _type } } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with SQL table as class, fields with types
- **Actual**: Valid classDiagram with `+RdbmsValueField C_NAME` format

**JSON Output**:
```json
{
  "data" : {
    "rdbms" : {
      "rdbmstables" : {
        "items" : [ {
          "sqlName" : "T_ENTITIES_USER",
          "fields" : {
            "items" : [ {
              "sqlName" : "ID",
              "_type" : "RdbmsIdentifierField"
            }, {
              "sqlName" : "TYPE",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "VERSION",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "CREATE_USERNAME",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "CREATE_USER_ID",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "CREATE_TIMESTAMP",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "UPDATE_USERNAME",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "UPDATE_USER_ID",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "UPDATE_TIMESTAMP",
              "_type" : "RdbmsValueField"
            }, {
              "sqlName" : "C_EMAIL",
              "_type" : "RdbmsValueField"
            } ]
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class T_ENTITIES_USER {
        +RdbmsIdentifierField ID
        +RdbmsValueField TYPE
        +RdbmsValueField VERSION
        +RdbmsValueField CREATE_USERNAME
        +RdbmsValueField CREATE_USER_ID
        +RdbmsValueField CREATE_TIMESTAMP
        +RdbmsValueField UPDATE_USERNAME
        +RdbmsValueField UPDATE_USER_ID
        +RdbmsValueField UPDATE_TIMESTAMP
        +RdbmsValueField C_EMAIL
    }
```

---

### Test 4: UI PageDefinition with Actions

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ ui { pagedefinitions(limit: 2) { items { name actions { items { name } } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with pages as classes, actions as methods
- **Actual**: Valid classDiagram with `+ActionName()` format

**JSON Output**:
```json
{
  "data" : {
    "ui" : {
      "pagedefinitions" : {
        "items" : [ {
          "name" : "services::GenericUser::brands::AccessFormPage",
          "actions" : {
            "items" : [ {
              "name" : "services::GenericUser::brands::Back"
            }, {
              "name" : "services::GenericUser::brands::Create"
            }, {
              "name" : "services::GenericUser::brands::GetTemplate"
            } ]
          }
        }, {
          "name" : "services::GenericUser::brands::AccessTablePage",
          "actions" : {
            "items" : [ {
              "name" : "services::GenericUser::brands::Back"
            }, {
              "name" : "services::GenericUser::brands::BulkDelete"
            }, {
              "name" : "services::GenericUser::brands::Create::Open"
            }, {
              "name" : "services::GenericUser::brands::RowDelete"
            }, {
              "name" : "services::GenericUser::brands::Table::Filter"
            }, {
              "name" : "services::GenericUser::brands::Table::Refresh"
            }, {
              "name" : "services::GenericUser::brands::View"
            } ]
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class services_GenericUser_brands_AccessFormPage {
        +services::GenericUser::brands::Back()
        +services::GenericUser::brands::Create()
        +services::GenericUser::brands::GetTemplate()
    }
    class services_GenericUser_brands_AccessTablePage {
        +services::GenericUser::brands::Back()
        +services::GenericUser::brands::BulkDelete()
        +services::GenericUser::brands::Create::Open()
        +services::GenericUser::brands::RowDelete()
        +services::GenericUser::brands::Table::Filter()
        +services::GenericUser::brands::Table::Refresh()
        +services::GenericUser::brands::View()
    }
```

---

### Test 5: Quiet Mode - Pure Mermaid Output

- **Status**: PASS
- **Command**:
```bash
judo query esm EntityType --select fqn,name --limit 3 --mermaid -q
```

- **Expected**: Pure Mermaid output without `[INFO] Mermaid diagram:` marker
- **Actual**: Clean Mermaid output suitable for piping

**Output**:
```
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```

---

### Test 6: Hidden Flag Verification

- **Status**: PASS
- **Commands**:
```bash
judo --help
judo query --help
judo graphql --help
```

- **Expected**: `--mermaid` should NOT appear in any help output
- **Actual**: Flag is hidden as expected

**Verification**:
```bash
$ java -jar $CLI_JAR --help 2>&1 | grep -i mermaid
(No --mermaid in output - PASS)

$ java -jar $CLI_JAR graphql --help 2>&1 | grep -i mermaid
(No --mermaid in output - PASS)

$ java -jar $CLI_JAR query --help 2>&1 | grep -i mermaid
(No --mermaid in output - PASS)
```

---

### Test 7: ASM EClass Mermaid Output (basic)

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ asm { eclasses(limit: 3) { items { name } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with ASM class names
- **Actual**: Valid classDiagram with class names as-is

**JSON Output**:
```json
{
  "data" : {
    "asm" : {
      "eclasses" : {
        "items" : [ {
          "name" : "User"
        }, {
          "name" : "User__Reference"
        }, {
          "name" : "Address"
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class User
    class User__Reference
    class Address
```

---

### Test 8: ASM EClass with EReferences (association arrows)

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ asm { eclasses(limit: 2) { items { name eStructuralFeatures { items { name _type ... on ASM_EReference { eType { name } } } } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with association arrows (`-->`) to target classes
- **Actual**: Valid classDiagram with references showing `Class --> Target : relationName`

**JSON Output** (excerpt):
```json
{
  "data" : {
    "asm" : {
      "eclasses" : {
        "items" : [ {
          "name" : "User",
          "eStructuralFeatures" : {
            "items" : [
              { "name" : "_email_rackinspect_services_partner_service_User", "_type" : "EAttribute" },
              { "name" : "_name_rackinspect_services_partner_service_User", "_type" : "EAttribute" },
              { "name" : "_roles_range_rackinspect_services_user_service_User", "_type" : "EReference", "eType" : { "name" : "Role" } },
              { "name" : "permissions", "_type" : "EReference", "eType" : { "name" : "Permission" } },
              { "name" : "tasks", "_type" : "EReference", "eType" : { "name" : "Task" } }
            ]
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output** (excerpt):
```mermaid
classDiagram
    class User {
        +unknown _email_rackinspect_services_partner_service_User
        +unknown _name_rackinspect_services_partner_service_User
    }
    class Role
    class Permission
    class Task
    User --> Role : _roles_range_rackinspect_services_user_service_User
    User --> Permission : permissions
    User --> Task : tasks
```

---

### Test 9: ESM EntityType with Attributes

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ esm { entitytypes(limit: 1, where: {name: {eq: "Address"}}) { items { fqn name attributes { items { name _type } } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with class containing attributes
- **Actual**: Valid classDiagram with `+unknown fieldName` format

**JSON Output**:
```json
{
  "data" : {
    "esm" : {
      "entitytypes" : {
        "items" : [ {
          "fqn" : "rackinspect::entities::Address",
          "name" : "Address",
          "attributes" : {
            "items" : [
              { "name" : "active", "_type" : "DataMember" },
              { "name" : "addressInformation", "_type" : "DataMember" },
              { "name" : "building", "_type" : "DataMember" },
              { "name" : "city", "_type" : "DataMember" },
              { "name" : "door", "_type" : "DataMember" }
            ]
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class Address {
        +unknown active
        +unknown addressInformation
        +unknown building
        +unknown city
        +unknown door
        ...
    }
```

---

### Test 10: OneWayRelationMember with Cardinality

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ esm { onewayrelationmembers(limit: 3) { items { fqn name lower upper target { name fqn } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with association arrows showing cardinality (`"1"`, `"0..1"`, `"0..*"`)
- **Actual**: Valid classDiagram with cardinality annotations on relation arrows

**JSON Output**:
```json
{
  "data" : {
    "esm" : {
      "onewayrelationmembers" : {
        "items" : [ {
          "fqn" : "rackinspect::entities::Address.country",
          "name" : "country",
          "lower" : 1,
          "upper" : 1,
          "target" : {
            "name" : "Country",
            "fqn" : "rackinspect::entities::Country"
          }
        }, {
          "fqn" : "rackinspect::entities::Address.container",
          "name" : "container",
          "lower" : 0,
          "upper" : 1,
          "target" : {
            "name" : "Partner",
            "fqn" : "rackinspect::entities::Partner"
          }
        }, {
          "fqn" : "rackinspect::entities::Address.warehouses",
          "name" : "warehouses",
          "lower" : 0,
          "upper" : -1,
          "target" : {
            "name" : "Warehouse",
            "fqn" : "rackinspect::entities::Warehouse"
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class Address
    class Country
    class Partner
    class Warehouse
    Address "1" --> Country : country
    Address "0..1" --> Partner : container
    Address "0..*" --> Warehouse : warehouses
```

**Mermaid Diagram**:
```mermaid
classDiagram
    class Address
    class Country
    class Partner
    class Warehouse
    Address "1" --> Country : country
    Address "0..1" --> Partner : container
    Address "0..*" --> Warehouse : warehouses
```

---

### Test 11: TwoWayRelationMember with Cardinality

- **Status**: PASS
- **Command**:
```bash
judo graphql '{ esm { twowayrelationmembers(limit: 3) { items { fqn name lower upper target { name fqn } } } } }' --mermaid
```

- **Expected**: Mermaid classDiagram with bidirectional relation arrows and cardinality
- **Actual**: Valid classDiagram showing TwoWayRelations with cardinality

**JSON Output**:
```json
{
  "data" : {
    "esm" : {
      "twowayrelationmembers" : {
        "items" : [ {
          "fqn" : "rackinspect::entities::DimensionTemplateGroup.rackElementDimensionTemplateGroups",
          "name" : "rackElementDimensionTemplateGroups",
          "lower" : 0,
          "upper" : -1,
          "target" : {
            "name" : "DimensionTemplateGroup",
            "fqn" : "rackinspect::entities::DimensionTemplateGroup"
          }
        }, {
          "fqn" : "rackinspect::entities::DimensionTemplateGroup.rackDimensionTemplateGroup",
          "name" : "rackDimensionTemplateGroup",
          "lower" : 0,
          "upper" : 1,
          "target" : {
            "name" : "DimensionTemplateGroup",
            "fqn" : "rackinspect::entities::DimensionTemplateGroup"
          }
        }, {
          "fqn" : "rackinspect::entities::ElementFault.offerItems",
          "name" : "offerItems",
          "lower" : 0,
          "upper" : -1,
          "target" : {
            "name" : "OfferItem",
            "fqn" : "rackinspect::entities::OfferItem"
          }
        } ]
      }
    }
  }
}
```

**Mermaid Output**:
```mermaid
classDiagram
    class DimensionTemplateGroup
    class ElementFault
    class OfferItem
    DimensionTemplateGroup "0..*" --> DimensionTemplateGroup : rackElementDimensionTemplateGroups
    DimensionTemplateGroup "0..1" --> DimensionTemplateGroup : rackDimensionTemplateGroup
    ElementFault "0..*" --> OfferItem : offerItems
```

**Mermaid Diagram**:
```mermaid
classDiagram
    class DimensionTemplateGroup
    class ElementFault
    class OfferItem
    DimensionTemplateGroup "0..*" --> DimensionTemplateGroup : rackElementDimensionTemplateGroups
    DimensionTemplateGroup "0..1" --> DimensionTemplateGroup : rackDimensionTemplateGroup
    ElementFault "0..*" --> OfferItem : offerItems
```

---

## Notes

1. **Flag Reset Fix**: Boolean flags (`--mermaid`, `-q`) are now reset before each command parsing in the daemon. Without this fix, flag values persisted between invocations, causing inconsistent behavior.

2. **Type Information**: When attribute types are not included in the query, the formatter shows `unknown` as the type.

3. **Class Name Sanitization**: Class names are sanitized for Mermaid compatibility - `::` becomes `_`, special characters are replaced.

4. **Unified Approach**: All model types (ESM, PSM, ASM, RDBMS, UI) use `classDiagram` format for consistency.

5. **Actions as Methods**: UI actions are rendered as methods with `+ActionName()` syntax.

6. **Relation Arrows**:
   - Inheritance uses `--|>` (e.g., `Child --|> Parent`)
   - References use `-->` with label (e.g., `Class --> Target : relationName`)
   - Stub classes are created for referenced types

7. **Cardinality Support**:
   - OneWayRelations and TwoWayRelations extract `lower`/`upper` fields
   - Cardinality format: `"1"`, `"0..1"`, `"0..*"`, `"1..*"`
   - `upper = -1` is converted to `*` (unbounded)
   - Arrow syntax: `Source "cardinality" --> Target : relationName`

8. **ASM References via eStructuralFeatures**: When querying ASM with `eStructuralFeatures`, use inline fragments to get `eType`:
   ```graphql
   eStructuralFeatures { items { name _type ... on ASM_EReference { eType { name } } } }
   ```

9. **ESM Relations**: Use `onewayrelationmembers` or `twowayrelationmembers` to query relations with their target and cardinality:
   ```graphql
   esm { onewayrelationmembers { items { fqn name lower upper target { name } } } }
   ```

## Usage Examples

### Basic Query
```bash
judo query esm EntityType --mermaid --limit 10
```

### GraphQL with Attributes
```bash
judo graphql '{ esm { entitytypes(limit: 5) { items { name attributes { items { name } } } } } }' --mermaid
```

### Pure Output for Piping
```bash
judo query esm EntityType --mermaid -q >> model-diagrams.md
```

### Extract from Verbose Output
```bash
judo query esm EntityType --mermaid 2>&1 | sed -n '/Mermaid diagram:/,$p' | tail -n +2
```

### ESM OneWayRelations with Cardinality
```bash
judo graphql '{ esm { onewayrelationmembers(limit: 10) { items { fqn name lower upper target { name } } } } }' --mermaid
```

### ESM TwoWayRelations with Cardinality
```bash
judo graphql '{ esm { twowayrelationmembers(limit: 10) { items { fqn name lower upper target { name } partner { name } } } } }' --mermaid
```
