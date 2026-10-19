# Test Results - Enhanced Mermaid Output

**Date**: 2026-01-22
**Feature**: `enhance-mermaid-output` - JSON + Mermaid output, type stereotypes, relation classes
**Change ID**: `enhance-mermaid-output`
**Server**: Restarted before tests

## Summary
- **Total**: 8 tests
- **Passed**: 8
- **Failed**: 0
- **Skipped**: 0
- **Test Category**: Mermaid Output Format

## Test Results

---

### Test 1: Query Command - JSON + Mermaid Output

- **Command**: `judo query esm EntityType --select name,_type --limit 3 --mermaid`
- **Expected**: JSON output first, then `[INFO] Mermaid diagram:` marker, then Mermaid diagram

**Output**:
```
{
  "data" : {
    "esm" : {
      "entitytypes" : {
        "items" : [ {
          "name" : "Address",
          "_type" : "EntityType"
        }, {
          "name" : "AssessmentSheet",
          "_type" : "EntityType"
        }, {
          "name" : "Attachment",
          "_type" : "EntityType"
        } ],
        "totalCount" : 72
      }
    }
  }
}
[INFO] Mermaid diagram:
classDiagram
    class Address {
        <<EntityType>>
    }
    class AssessmentSheet {
        <<EntityType>>
    }
    class Attachment {
        <<EntityType>>
    }
```
- **Status**: PASS

---

### Test 2: Quiet Mode - Only Mermaid Output

- **Command**: `judo query esm EntityType --select name,_type --limit 3 --mermaid -q`
- **Expected**: Only Mermaid diagram, no JSON, no marker

**Output**:
```mermaid
classDiagram
    class Address {
        <<EntityType>>
    }
    class AssessmentSheet {
        <<EntityType>>
    }
    class Attachment {
        <<EntityType>>
    }
```
- **Status**: PASS

---

### Test 3: Type Stereotypes Display

- **Command**: `judo graphql '{ esm { entitytypes(limit: 3) { items { name _type } } } }' --mermaid -q`
- **Expected**: Classes show `<<EntityType>>` stereotype when `_type` field is queried

**Output**:
```mermaid
classDiagram
    class Address {
        <<EntityType>>
    }
    class AssessmentSheet {
        <<EntityType>>
    }
    class Attachment {
        <<EntityType>>
    }
```
- **Status**: PASS

---

### Test 4: No Stereotype Without _type Field

- **Command**: `judo graphql '{ esm { entitytypes(limit: 3) { items { name } } } }' --mermaid -q`
- **Expected**: Classes do NOT show stereotype when `_type` field is NOT queried

**Output**:
```mermaid
classDiagram
    class Address
    class AssessmentSheet
    class Attachment
```
- **Status**: PASS

---

### Test 5: OneWayRelation as Full Class with All Fields

- **Command**: `judo graphql '{ esm { onewayrelationmembers(limit: 2) { items { fqn name _type lower upper target { name _type } } } } }' --mermaid -q`
- **Expected**: Relations shown as full classes with all queried fields as attributes, arrows: source → relation → target

**Output**:
```mermaid
classDiagram
    class Address
    class Country {
        <<EntityType>>
    }
    class country {
        <<OneWayRelationMember>>
        +String fqn
        +String name
        +String _type
        +Integer lower
        +Integer upper
    }
    class Partner {
        <<EntityType>>
    }
    class container {
        <<OneWayRelationMember>>
        +String fqn
        +String name
        +String _type
        +Integer lower
        +Integer upper
    }
    Address --> country
    country --> Country : target
    Address --> container
    container --> Partner : target
```
- **Status**: PASS

---

### Test 6: TwoWayRelation with Partner Field

- **Command**: `judo graphql '{ esm { twowayrelationmembers(limit: 2) { items { fqn name _type lower upper primary target { name _type } partner { name lower upper } } } } }' --mermaid -q`
- **Expected**: Relation class shows partner info as nested attributes (partner.name, partner.lower, partner.upper)

**Output**:
```mermaid
classDiagram
    class DimensionTemplateGroup {
        <<EntityType>>
    }
    class rackElementDimensionTemplateGroups {
        <<TwoWayRelationMember>>
        +String fqn
        +String name
        +String _type
        +Integer lower
        +Integer upper
        +Boolean primary
        +Integer partner.lower
        +Integer partner.upper
        +String partner.name
    }
    class rackDimensionTemplateGroup {
        <<TwoWayRelationMember>>
        +String fqn
        +String name
        +String _type
        +Integer lower
        +Integer upper
        +Boolean primary
        +Integer partner.lower
        +Integer partner.upper
        +String partner.name
    }
    DimensionTemplateGroup --> rackElementDimensionTemplateGroups
    rackElementDimensionTemplateGroups --> DimensionTemplateGroup : target
    DimensionTemplateGroup --> rackDimensionTemplateGroup
    rackDimensionTemplateGroup --> DimensionTemplateGroup : target
```
- **Status**: PASS

---

### Test 7: GraphQL Command - JSON + Mermaid Output

- **Command**: `judo graphql '{ esm { entitytypes(limit: 2) { items { name _type } } } }' --mermaid`
- **Expected**: JSON output first, then marker, then Mermaid (same as query command)

**Output**:
```
{
  "data" : {
    "esm" : {
      "entitytypes" : {
        "items" : [ {
          "name" : "Address",
          "_type" : "EntityType"
        }, {
          "name" : "AssessmentSheet",
          "_type" : "EntityType"
        } ]
      }
    }
  }
}
[INFO] Mermaid diagram:
classDiagram
    class Address {
        <<EntityType>>
    }
    class AssessmentSheet {
        <<EntityType>>
    }
```
- **Status**: PASS

---

### Test 8: Relation Arrows - Source → Relation → Target

- **Command**: `judo graphql '{ esm { onewayrelationmembers(limit: 1) { items { fqn name _type lower upper target { name } } } } }' --mermaid -q`
- **Expected**: Two arrows per relation: `Source --> relationName` and `relationName --> Target : target`

**Output**:
```mermaid
classDiagram
    class Address
    class Country
    class country {
        <<OneWayRelationMember>>
        +String fqn
        +String name
        +String _type
        +Integer lower
        +Integer upper
    }
    Address --> country
    country --> Country : target
```
- **Status**: PASS

---

## Notes

1. **JSON + Mermaid Output**: The `--mermaid` flag now outputs JSON first, then the `[INFO] Mermaid diagram:` marker, then the Mermaid diagram. This allows users to have both the raw data and the visualization.

2. **Quiet Mode Behavior**: Using `-q` or `--quiet` with `--mermaid` outputs only the Mermaid diagram (no JSON, no marker). This is useful for piping directly to a file.

3. **Type Stereotypes**: Classes now show `<<Type>>` stereotypes (e.g., `<<EntityType>>`, `<<OneWayRelationMember>>`) when the `_type` field is included in the query.

4. **Relation Classes**: Relations (OneWayRelationMember, TwoWayRelationMember) are now rendered as full classes with all queried scalar fields, instead of being reduced to simple arrows. This preserves information like `fqn`, `lower`, `upper`, `primary`, etc.

5. **Partner Field Handling**: For TwoWayRelationMember, the `partner` field is shown as nested attributes (`partner.name`, `partner.lower`, `partner.upper`).

6. **Arrow Structure**: Relations now use two arrows:
   - `Source --> relationName` (source entity to relation class)
   - `relationName --> Target : target` (relation class to target entity)

## Usage Examples

### Get JSON + Mermaid
```bash
judo query esm EntityType --select name,_type --limit 5 --mermaid
```

### Get Pure Mermaid for Piping
```bash
judo query esm EntityType --select name,_type --limit 5 --mermaid -q >> diagrams.md
```

### Relations with Full Fields
```bash
judo graphql '{ esm { onewayrelationmembers(limit: 5) { items { fqn name _type lower upper target { name _type } } } } }' --mermaid -q
```
