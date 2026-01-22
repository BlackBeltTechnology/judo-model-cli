# Enhance Mermaid Output

## Status
- [x] Complete

## Why

The current `--mermaid` flag replaces JSON output entirely, which loses the original data. Users may want both the JSON data for processing and the Mermaid diagram for visualization. Additionally, relation elements (OneWayRelationMember, TwoWayRelationMember) contain more fields than just cardinality (e.g., `primary`, `partner`, `mandatory`, etc.) which are lost when reducing to a simple arrow. Finally, the element type information should be visible in the diagram using Mermaid's stereotype notation.

## What Changes

### 1. Append Mermaid After JSON (MODIFIED)
- Current: `--mermaid` replaces JSON output with Mermaid diagram
- New: `--mermaid` appends Mermaid diagram after JSON output, separated by `[INFO] Mermaid diagram:` marker
- The JSON is printed first, then the marker, then the Mermaid diagram
- In quiet mode (`-q`), only the Mermaid diagram is output (no JSON, no marker)

### 2. Show All Relation Fields as Class Properties (MODIFIED)
- Current: Relations are reduced to simple arrows like `Address "0..1" --> Country : country`
- New: Relations are shown as full classes with all queried fields displayed as properties
- The relation class name uses the relation's `name` field
- A relationship arrow still connects source → relation → target

### 3. Add Type Stereotypes (NEW)
- Current: Classes show only the name
- New: Classes show `<<type>>` annotation below the name when `_type` is present in the queried data
- Uses Mermaid annotation syntax: `class ClassName:::styleClass` or inline `<<stereotype>>`

## Examples

### Current Output (ESM OneWayRelation)
```mermaid
classDiagram
    class Address
    class Country
    Address "1" --> Country : country
```

### New Output (ESM OneWayRelation with all fields)
```mermaid
classDiagram
    class Address {
        <<EntityType>>
    }
    class country {
        <<OneWayRelationMember>>
        +String fqn
        +String name
        +Integer lower
        +Integer upper
    }
    class Country {
        <<EntityType>>
    }
    Address --> country
    country --> Country : target
```

### JSON + Mermaid Output
```
{"data":{"esm":{"onewayrelationmembers":{"items":[...]}}}}
[INFO] Mermaid diagram:
classDiagram
    ...
```
