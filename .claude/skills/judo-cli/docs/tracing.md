# Cross-Model Tracing

This guide covers how to trace elements across JUDO model transformations.

## Overview

Cross-model tracing allows you to:
- Find PSM/ASM/RDBMS elements derived from an ESM entity
- Trace backward from a derived element to its ESM source
- Navigate between source and target model elements
- Debug transformation issues

## Trace API

The trace API provides two operations:

| Operation | Description |
|-----------|-------------|
| `forward` | Find all elements in target model derived from source element |
| `backward` | Extract transformation chain showing how element was derived |

### Check Available Models

Before tracing, ensure target models are loaded:

```bash
judo-cli -m model.model graphql '{ _models { name loaded } }'
```

## Forward Tracing

The `forward` operation finds all elements in a target model that were derived from a source element.

### Basic Forward Query

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "psm") {
      sourceFqn
      derivedElements {
        fqn
        type
      }
    }
  }
}'
```

### ForwardTraceResult Fields

| Field | Description |
|-------|-------------|
| `sourceFqn` | FQN of the source element |
| `sourceXmiId` | XMI ID of the source element |
| `sourceModelType` | Model type of source (esm, psm, etc.) |
| `targetModelType` | Target model being searched |
| `derivedElements` | List of derived elements found |

Each derived element contains:
- `fqn` - FQN in the target model
- `type` - EClass type name (e.g., "EntityType", "BoundOperation")
- `xmiId` - Composite XMI ID showing transformation path

### Forward Trace Examples

#### ESM to PSM

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "psm") {
      sourceFqn
      derivedElements { fqn type }
    }
  }
}'
```

**Sample output:**
```json
{
  "data": {
    "trace": {
      "forward": {
        "sourceFqn": "rackinspect::entities::Country",
        "derivedElements": [
          {"fqn": "rackinspect::entities::Country", "type": "EntityType"},
          {"fqn": "rackinspect::entities::Country._refreshInstance...", "type": "BoundOperation"},
          {"fqn": "rackinspect::_default_transferobjecttypes::entities::Country", "type": "MappedTransferObjectType"}
        ]
      }
    }
  }
}
```

#### ESM to RDBMS

First ensure RDBMS model is loaded:

```bash
# Load RDBMS model (requires --db flag)
judo-cli -m model.model --db hsqldb graphql '{ rdbms { rdbmstables { totalCount } } }'

# Then trace
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "rdbms") {
      sourceFqn
      derivedElements { fqn type }
    }
  }
}'
```

## Backward Tracing

The `backward` operation traces an element back through the transformation pipeline using composite xmi:ids.

### Basic Backward Query

```bash
judo-cli -m model.model graphql '{
  trace {
    backward(fqn: "rackinspect::entities::Country", sourceModel: "psm", targetModel: "esm") {
      targetFqn
      targetModelType
      hops {
        modelType
        fqn
        xmiId
        rule
      }
    }
  }
}'
```

### BackwardTraceResult (ChainResult) Fields

| Field | Description |
|-------|-------------|
| `targetFqn` | FQN of the resolved element |
| `targetModelType` | Model type of the target element |
| `targetXmiId` | XMI ID of the target element |
| `hops` | List of transformation hops |

Each hop contains:
- `modelType` - The model type at this hop (esm, psm, asm, rdbms)
- `fqn` - FQN at this hop (if resolvable)
- `xmiId` - XMI ID at this hop
- `rule` - Transformation rule applied (e.g., "EntityType", "EntityClass")

### Backward Trace Example

```bash
judo-cli -m model.model graphql '{
  trace {
    backward(fqn: "rackinspect::entities::Country", sourceModel: "psm", targetModel: "esm") {
      targetFqn
      hops { modelType fqn rule }
    }
  }
}'
```

**Sample output:**
```json
{
  "data": {
    "trace": {
      "backward": {
        "targetFqn": "rackinspect::entities::Country",
        "hops": [
          {"modelType": "esm", "fqn": "rackinspect::entities::Country", "rule": null},
          {"modelType": "psm", "fqn": "rackinspect::entities::Country", "rule": "EntityType"}
        ]
      }
    }
  }
}
```

## Use Cases

### Find Database Tables for Entity

```bash
judo-cli -m model.model --db hsqldb graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "rdbms") {
      derivedElements { fqn type }
    }
  }
}'
```

### Find All PSM Elements for Entity

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::User", sourceModel: "esm", targetModel: "psm") {
      derivedElements { fqn type }
    }
  }
}'
```

### Trace Multiple Elements

Use aliases for batch tracing:

```bash
judo-cli -m model.model graphql '{
  country: trace {
    forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "psm") {
      derivedElements { fqn }
    }
  }
  address: trace {
    forward(fqn: "rackinspect::entities::Address", sourceModel: "esm", targetModel: "psm") {
      derivedElements { fqn }
    }
  }
}'
```

### Debugging Transformations

When a transformation produces unexpected results, trace the element:

```bash
judo-cli -m model.model -v graphql '{
  trace {
    backward(fqn: "demo::entities::ProblemEntity", sourceModel: "rdbms", targetModel: "esm") {
      targetFqn
      hops { modelType fqn xmiId rule }
    }
  }
}'
```

## Understanding XMI ID Composition

The composite xmi:id format reveals the transformation path:

```
(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/Table
```

This reads as:
- `esm/_M-aBQArKEe602_7YsQhzNw` - Original ESM element
- `psm/.../EntityType` - PSM transformation rule applied
- `asm/.../EntityClass` - ASM transformation rule applied
- `.../Table` - RDBMS transformation rule applied

## Transformation Chain

The typical transformation chain is:

```
ESM → PSM → ASM → RDBMS
            ↓
           UI
```

Each transformation:
- Takes elements from source model
- Creates derived elements in target model
- Records trace information in trace models

## Trace Models

During transformation, trace models are generated:
- `myproject-esm2psm.model` - ESM to PSM mappings
- `myproject-psm2asm.model` - PSM to ASM mappings
- `myproject-asm2rdbms_postgresql.model` - ASM to RDBMS mappings

Location:
```
~/myproject/application/model/target/generated-resources/model/
├── myproject-esm.model
├── myproject-psm.model
├── myproject-asm.model
├── myproject-rdbms_postgresql.model
├── myproject-esm2psm.model          # Trace model
├── myproject-psm2asm.model          # Trace model
└── myproject-asm2rdbms_postgresql.model  # Trace model
```

## Troubleshooting

### Trace Returns Null

**Problem**: `forward` or `backward` returns null

**Causes**:
1. Element not found in source model
2. Target model not loaded
3. Trace models not generated
4. Element excluded from transformation

**Solution**:
```bash
# Verify element exists
judo-cli -m model.model graphql '{
  esm { resolve(fqn: "demo::entities::Person") { fqn _type } }
}'

# Ensure target model is loaded first
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'

# Re-run transformation to regenerate traces
judo-cli -m model.model transform

# Restart server to load new trace models
judo-cli -m model.model server stop --force
```

### Invalid Model Type

**Problem**: Error about invalid model type

**Solution**: Use correct model names:
- `esm` - Entity Structure Model
- `psm` - Platform Specific Model
- `asm` - Abstract Syntax Model
- `rdbms` - Database Model
- `ui` - User Interface Model

### Empty derivedElements

**Problem**: `derivedElements` is empty but trace succeeds

**Causes**:
1. Element doesn't produce derivatives in target model
2. Target model needs rebuilding

**Solution**:
```bash
# Check if element exists in target model directly
judo-cli -m model.model graphql '{
  psm { entitytypes(where: {fqn: {eq: "demo::entities::Person"}}) { totalCount } }
}'
```

### FQN Format

Use correct FQN format for each model:
- ESM: `demo::entities::Person` (double colon separator)
- PSM: `demo::entities::Person` (double colon separator)
- ASM: `demo.entities.Person` (dot separator)
- RDBMS: varies by element type
