# Cross-Model Tracing

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Cross-Model Tracing

This guide covers how to trace elements across JUDO model transformations.

## Overview

Cross-model tracing allows you to:
- Find the RDBMS table for an ESM entity
- Find the PSM entity for an ESM entity
- Trace any element through the transformation chain
- Navigate between source and target model elements

## Basic Tracing

### Trace ESM to RDBMS

```bash
judo-cli -m model.model graphql '{
  trace {
    toRdbms(fqn: "demo::entities::Person") {
      rdbmsFqn
      tableName
    }
  }
}'
```

Output:
```json
{
  "data": {
    "trace": {
      "toRdbms": {
        "rdbmsFqn": "demo::entities::Person",
        "tableName": "T_PERSON"
      }
    }
  }
}
```

### Trace ESM to PSM

```bash
judo-cli -m model.model graphql '{
  trace {
    toPsm(fqn: "demo::entities::Person") {
      psmFqn
    }
  }
}'
```

### Trace ESM to ASM

```bash
judo-cli -m model.model graphql '{
  trace {
    toAsm(fqn: "demo::entities::Person") {
      asmFqn
      eClassName
    }
  }
}'
```

## Trace Chain

### Full Transformation Chain

Trace an element through all transformations:

```bash
judo-cli -m model.model graphql '{
  trace {
    chain(fqn: "demo::entities::Person", modelType: "esm") {
      esm { fqn }
      psm { fqn }
      asm { fqn }
      rdbms { fqn tableName }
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
        "esm": {"fqn": "demo::entities::Person"},
        "psm": {"fqn": "demo::entities::Person"},
        "asm": {"fqn": "demo.entities.Person"},
        "rdbms": {"fqn": "demo::entities::Person", "tableName": "T_PERSON"}
      }
    }
  }
}
```

## Reverse Tracing

### RDBMS to ESM

Find the source entity for a database table:

```bash
judo-cli -m model.model graphql '{
  trace {
    toEsm(fqn: "demo::entities::Person", modelType: "rdbms") {
      esmFqn
    }
  }
}'
```

### ASM to ESM

```bash
judo-cli -m model.model graphql '{
  trace {
    toEsm(fqn: "demo.entities.Person", modelType: "asm") {
      esmFqn
    }
  }
}'
```

## Trace Fields

### Available Trace Fields

| Field | Description |
|-------|-------------|
| `fqn` | Fully Qualified Name in target model |
| `tableName` | RDBMS table name (for RDBMS traces) |
| `eClassName` | EClass name (for ASM traces) |
| `sourceId` | XMI ID in source model |
| `targetId` | XMI ID in target model |

### RDBMS Trace Details

```bash
judo-cli -m model.model graphql '{
  trace {
    toRdbms(fqn: "demo::entities::Person") {
      rdbmsFqn
      tableName
      columns {
        name
        sqlName
        sourceAttribute
      }
    }
  }
}'
```

## Multiple Elements

### Trace Multiple Entities

```bash
judo-cli -m model.model graphql '{
  person: trace {
    toRdbms(fqn: "demo::entities::Person") { tableName }
  }
  address: trace {
    toRdbms(fqn: "demo::entities::Address") { tableName }
  }
  order: trace {
    toRdbms(fqn: "demo::entities::Order") { tableName }
  }
}'
```

## Tracing Attributes

### Attribute to Column Mapping

```bash
judo-cli -m model.model graphql '{
  trace {
    attributeToColumn(
      entityFqn: "demo::entities::Person",
      attributeName: "firstName"
    ) {
      tableName
      columnName
      sqlType
    }
  }
}'
```

## Use Cases

### Database Schema Documentation

Generate documentation mapping entities to tables:

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(limit: 100) {
      items {
        fqn
        name
      }
    }
  }
}' | jq -r '.data.esm.entitytypes.items[].fqn' | while read fqn; do
  echo "=== $fqn ==="
  judo-cli -m model.model graphql "{
    trace { toRdbms(fqn: \"$fqn\") { tableName } }
  }" | jq -r '.data.trace.toRdbms.tableName'
done
```

### Debugging Transformations

When a transformation produces unexpected results:

```bash
# Trace the element through each step
judo-cli -m model.model -v graphql '{
  trace {
    chain(fqn: "demo::entities::ProblemEntity", modelType: "esm") {
      esm { fqn }
      psm { fqn }
      asm { fqn }
      rdbms { fqn tableName }
    }
  }
}'
```

### Finding Related Elements

Find all UI pages for an entity:

```bash
judo-cli -m model.model graphql '{
  trace {
    toUi(fqn: "demo::entities::Person") {
      pages {
        fqn
        pageType
      }
    }
  }
}'
```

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

### Trace Returns Null

**Problem**: `toRdbms` or other trace returns null

**Causes**:
1. Element not found in source model
2. Trace models not generated
3. Element excluded from transformation

**Solution**:
```bash
# Verify element exists
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "fqn=demo::entities::Person") { fqn } }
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
