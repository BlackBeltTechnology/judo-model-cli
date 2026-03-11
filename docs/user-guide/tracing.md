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

The trace API provides two main operations:

| Operation | Description |
|-----------|-------------|
| `forward` | Find all elements derived from a source element in a target model |
| `backward` | Extract transformation chain from element's composite xmi:id |

## Forward Tracing

The `forward` operation finds all elements in a target model that were derived from a source element.

### Basic Forward Query

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "psm") {
      sourceFqn
      sourceModelType
      targetModelType
      derivedElements {
        fqn
        element {
          fqn
          _type
          modelType
        }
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
      "forward": {
        "sourceFqn": "demo::entities::Person",
        "sourceModelType": "esm",
        "targetModelType": "psm",
        "derivedElements": [
          {
            "fqn": "demo::entities::Person",
            "element": {
              "fqn": "demo::entities::Person",
              "_type": "EntityType",
              "modelType": "psm"
            }
          },
          {
            "fqn": "demo::entities::Person._refreshInstance...",
            "element": {
              "fqn": "demo::entities::Person._refreshInstance...",
              "_type": "BoundOperation",
              "modelType": "psm"
            }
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
| `sourceModelType` | Model type of source |
| `targetModelType` | Target model being searched |
| `derivedElements` | List of derived elements found |

Each derived element contains:
- `fqn` - FQN in the target model
- `xmiId` - Composite XMI ID showing transformation path
- `element` - Resolved element with full details (see below)

### Element Field

The `element` field provides detailed information about each derived element:

| Field | Description |
|-------|-------------|
| `fqn` | Fully qualified name of the element |
| `_type` | EClass type name (e.g., "EntityType", "BoundOperation") |
| `modelType` | Model this element belongs to (esm, psm, asm, rdbms, ui) |

```bash
# Get derived elements with full type information
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::User", sourceModel: "esm", targetModel: "psm") {
      derivedElements {
        fqn
        element {
          fqn
          _type
          modelType
        }
      }
    }
  }
}'
```

## Backward Tracing

The `backward` operation traces an element backward through the transformation pipeline using composite xmi:ids.

### Basic Backward Query

```bash
judo-cli -m model.model graphql '{
  trace {
    backward(fqn: "demo::entities::Person", sourceModel: "rdbms", targetModel: "esm") {
      targetFqn
      targetModelType
      hops {
        modelType
        fqn
        xmiId
        element {
          fqn
          _type
          modelType
        }
      }
    }
  }
}'
```

### BackwardTraceResult Fields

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
- `element` - Resolved element with fqn, _type, modelType

## Use Cases

### Find Database Tables for Entity

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "rdbms") {
      derivedElements {
        fqn
        element { _type }
      }
    }
  }
}'
```

### Find PSM Operations for ESM Entity

```bash
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::User", sourceModel: "esm", targetModel: "psm") {
      derivedElements {
        element {
          fqn
          _type
          modelType
        }
      }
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
      hops {
        modelType
        fqn
        xmiId
      }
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

**Problem**: `forward` or `backward` returns null or empty `derivedElements`

**Causes**:
1. Element not found in source model
2. Trace models not generated
3. Element excluded from transformation
4. Target model not loaded (loads on first query)

**Solution**:
```bash
# Verify element exists
judo-cli -m model.model graphql '{
  esm { resolve(fqn: "demo::entities::Person") { fqn type } }
}'

# Ensure target model is loaded first
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'

# Re-run transformation to regenerate traces
judo-cli -m model.model transform

# Reload all models to pick up new trace models (no server restart needed)
judo-cli -m model.model discard --force --all
```

### Invalid FQN Format

**Problem**: `Invalid FQN format`

**Solution**: Use correct FQN format for each model:
- ESM: `demo::entities::Person`
- ASM: `demo.entities.Person`
- RDBMS: `demo::entities::Person`

---

**Previous**: [Transformations](transformations.md) | **Next**: [Command Reference](../commands/graphql.md)
