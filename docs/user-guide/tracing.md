# Cross-Model Tracing

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Cross-Model Tracing

This guide covers how to trace elements across JUDO model transformations.

## Overview

Cross-model tracing allows you to:
- Find the RDBMS table for an ESM entity
- Find the PSM entity for an ESM entity
- Trace any element through the transformation chain
- Navigate between source and target model elements

## Trace API

The trace API provides three main operations:

| Operation | Description |
|-----------|-------------|
| `chain` | Extract transformation chain from element's composite xmi:id (backward trace) |
| `fromEsm` | Find all elements in a target model derived from an ESM element (forward trace) |
| `forward` | Find all elements derived from a source element in any model (forward trace) |

## Chain Tracing (Backward)

The `chain` operation traces an element backward through the transformation pipeline using composite xmi:ids.

### Basic Chain Query

```bash
judo-cli -m model.model graphql '{
  trace {
    chain(fqn: "demo::entities::Person", modelType: "esm") {
      targetFqn
      targetModelType
      hops {
        modelType
        fqn
        xmiId
      }
    }
  }
}'
```

Output:
```json
{
  "data": {
    "trace": {
      "chain": {
        "targetFqn": "demo::entities::Person",
        "targetModelType": "esm",
        "hops": [
          {
            "modelType": "esm",
            "fqn": "demo::entities::Person",
            "xmiId": "_M-aBQArKEe602_7YsQhzNw"
          }
        ]
      }
    }
  }
}
```

### ChainResult Fields

| Field | Description |
|-------|-------------|
| `targetFqn` | FQN of the resolved element |
| `targetModelType` | Model type of the element |
| `targetXmiId` | XMI ID of the element |
| `hops` | List of transformation hops |

Each hop contains:
- `modelType` - The model type at this hop
- `fqn` - FQN at this hop (if resolvable)
- `xmiId` - XMI ID at this hop

## Forward Tracing (fromEsm)

The `fromEsm` operation finds all elements in a target model that were derived from an ESM element.

### Trace ESM to RDBMS

```bash
judo-cli -m model.model graphql '{
  trace {
    fromEsm(fqn: "demo::entities::Person", targetModel: "rdbms") {
      sourceFqn
      sourceModelType
      targetModelType
      derivedElements {
        fqn
        xmiId
      }
    }
  }
}'
```

Output:
```json
{
  "data": {
    "trace": {
      "fromEsm": {
        "sourceFqn": "demo::entities::Person",
        "sourceModelType": "esm",
        "targetModelType": "rdbms",
        "derivedElements": [
          {
            "fqn": "demo.entities.Person",
            "xmiId": "(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/Table"
          },
          {
            "fqn": "demo.entities.Person#demo.entities.Person#_id",
            "xmiId": "(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/TableIdField"
          }
        ]
      }
    }
  }
}
```

### ForwardTraceResult Fields

| Field | Description |
|-------|-------------|
| `sourceFqn` | FQN of the source element |
| `sourceXmiId` | XMI ID of the source element |
| `sourceModelType` | Model type of source (always "esm" for fromEsm) |
| `targetModelType` | Target model being searched |
| `derivedElements` | List of derived elements found |

Each derived element contains:
- `fqn` - FQN in the target model
- `xmiId` - Composite XMI ID showing transformation path

## General Forward Tracing

The `forward` operation traces from any source model to any target model.

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "psm") {
      sourceFqn
      targetModelType
      derivedElements {
        fqn
        xmiId
      }
    }
  }
}'
```

## Use Cases

### Find Database Tables for Entity

```bash
judo-cli -m model.model graphql '{
  trace {
    fromEsm(fqn: "demo::entities::Person", targetModel: "rdbms") {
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
    chain(fqn: "demo::entities::ProblemEntity", modelType: "rdbms") {
      targetFqn
      hops { modelType fqn xmiId }
    }
  }
}'
```

### Understanding XMI ID Composition

The composite xmi:id format reveals the transformation path:

```
(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/Table
```

This reads as:
- `esm/_M-aBQArKEe602_7YsQhzNw` - Original ESM element
- `psm/.../EntityType` - PSM transformation produced EntityType
- `asm/.../EntityClass` - ASM transformation produced EntityClass
- `.../Table` - RDBMS transformation produced Table

## Trace Models

### How Tracing Works

During transformation, trace models are generated:
- `myproject-esm2psm.model` - ESM to PSM mappings
- `myproject-psm2asm.model` - PSM to ASM mappings
- `myproject-asm2rdbms_postgresql.model` - ASM to RDBMS mappings

These trace models enable bidirectional navigation.

### Trace Model Location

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

### Trace Returns Null or Empty

**Problem**: `fromEsm` or other trace returns null or empty `derivedElements`

**Causes**:
1. Element not found in source model
2. Trace models not generated
3. Element excluded from transformation

**Solution**:
```bash
# Verify element exists
judo-cli -m model.model graphql '{
  esm { resolve(fqn: "demo::entities::Person") { fqn type } }
}'

# Re-run transformation to regenerate traces
judo-cli -m model.model transform

# Restart server to load new trace models
judo-cli -m model.model server stop --force
```

### Invalid FQN Format

**Problem**: `Invalid FQN format`

**Solution**: Use correct FQN format for each model:
- ESM: `demo::entities::Person`
- ASM: `demo.entities.Person`
- RDBMS: `demo::entities::Person`

---

**Previous**: [Transformations](transformations.md) | **Next**: [Command Reference](../commands/graphql.md)
