# query Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > query

Simple query syntax for quick model queries.

## Synopsis

```bash
judo-cli -m <model-path> query <TARGET> [OPTIONS]
```

## Description

The `query` command provides a simplified syntax for common model queries. It's more concise than full GraphQL for simple use cases.

## Arguments

| Argument | Description |
|----------|-------------|
| `<TARGET>` | Query target in format: `model:Type` or `model:package:Type` |

## Options

| Option | Description |
|--------|-------------|
| `-s, --select <FIELDS>` | Comma-separated list of fields to select |
| `-w, --where <FILTERS>` | Filter conditions as key=value pairs |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Target Format

The target specifies what to query:

| Format | Example | Description |
|--------|---------|-------------|
| `model:Type` | `esm:EntityType` | Query by type name |
| `model:package:Type` | `esm:structure:EntityType` | Query by package and type |

## Available Models

| Model | Description |
|-------|-------------|
| `esm` | Entity Structure Model (source) |
| `psm` | Platform Specific Model (derived) |
| `asm` | Architecture Specific Model (Ecore) |
| `rdbms` | Database schema model |
| `ui` | User interface model |

## Examples

### Basic Query

```bash
# List all entity types
judo-cli -m model.model query esm:EntityType
```

### Select Specific Fields

```bash
# Select fqn and name
judo-cli -m model.model query esm:EntityType --select fqn,name

# Select multiple fields
judo-cli -m model.model query esm:EntityType --select fqn,name,createable,updateable
```

### Filter Results

```bash
# Filter by name
judo-cli -m model.model query esm:EntityType --where name=Person

# Filter by boolean
judo-cli -m model.model query esm:EntityType --where createable=true

# Multiple filters
judo-cli -m model.model query esm:EntityType --where name=Person,createable=true
```

### Query Different Models

```bash
# Query RDBMS tables
judo-cli -m model.model query rdbms:RdbmsTable --select fqn,sqlName

# Query PSM entities
judo-cli -m model.model query psm:EntityType --select fqn,name

# Query UI pages
judo-cli -m model.model query ui:PageDefinition --select fqn
```

### Query with Package

```bash
# Query by package and type
judo-cli -m model.model query esm:structure:EntityType --select name
```

## Output Format

Tab-separated values with header:

```
fqn                     name        createable
demo::entities::Person  Person      true
demo::entities::Address Address     true
demo::entities::Order   Order       false
```

## Comparison with GraphQL

| Task | query | graphql |
|------|-------|---------|
| List entities | `query esm:EntityType` | `graphql '{ esm { list(type: "EntityType") { ... } } }'` |
| Filter | `--where name=X` | `filter: "name=X"` |
| Select | `--select a,b` | `{ a b }` |

Use `query` for quick lookups, `graphql` for complex queries.

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Invalid target or filter |
| 2 | Model not found |

## See Also

- [graphql](graphql.md) - Full GraphQL query support
- [GraphQL Queries](../user-guide/graphql-queries.md) - User guide

---

**Previous**: [graphql](graphql.md) | **Next**: [create](create.md)
