# query Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > query

Simple query syntax for quick model queries.

## Synopsis

```bash
judo-cli -m <model-path> query <MODEL> <TYPE> [OPTIONS]
```

## Description

The `query` command provides a simplified syntax for common model queries. It's more concise than full GraphQL for simple use cases.

## Arguments

| Argument | Description |
|----------|-------------|
| `<MODEL>` | Model to query: `esm`, `psm`, `asm`, `rdbms`, `ui` |
| `<TYPE>` | Type name to query (e.g., `EntityType`, `RdbmsTable`, `Page`) |

## Options

| Option | Description |
|--------|-------------|
| `-s, --select <FIELDS>` | Comma-separated list of fields to select |
| `-w, --where <FILTERS>` | Filter conditions as key=value pairs |
| `-l, --limit <N>` | Maximum number of results to return |
| `-o, --offset <N>` | Number of results to skip (for pagination) |
| `-v, --verbose` | Enable debug logging |
| `-q, --quiet` | Suppress log output (WARN only) |
| `-h, --help` | Show help message |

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
judo-cli -m model.model query esm EntityType
```

### Select Specific Fields

```bash
# Select fqn and name
judo-cli -m model.model query esm EntityType --select fqn,name

# Select multiple fields
judo-cli -m model.model query esm EntityType --select fqn,name,createable,updateable
```

### Filter Results

```bash
# Filter by name
judo-cli -m model.model query esm EntityType --where name=Person

# Filter by boolean
judo-cli -m model.model query esm EntityType --where createable=true

# Multiple filters
judo-cli -m model.model query esm EntityType --where name=Person,createable=true
```

### Limit Results

```bash
# Get first 10 results
judo-cli -m model.model query esm EntityType --limit 10
```

### Query Different Models

```bash
# Query RDBMS tables
judo-cli -m model.model query rdbms RdbmsTable --select fqn,sqlName

# Query PSM entities
judo-cli -m model.model query psm EntityType --select fqn,name

# Query UI pages
judo-cli -m model.model query ui Page --select fqn,name
```

## Output Format

The query command returns JSON output matching the GraphQL structure:

```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [
          {"fqn": "demo::entities::Person", "name": "Person"},
          {"fqn": "demo::entities::Address", "name": "Address"}
        ],
        "totalCount": 72
      }
    }
  }
}
```

## Filter Operators

The `--where` option supports advanced filter operators using dot notation:

| Operator | Example | Description |
|----------|---------|-------------|
| `field=value` | `name=Person` | Exact match (eq) |
| `field.eq=value` | `name.eq=Person` | Exact match |
| `field.contains=value` | `name.contains=User` | Substring match |
| `field.startsWith=value` | `fqn.startsWith=demo::` | Prefix match |
| `field.endsWith=value` | `name.endsWith=Type` | Suffix match |
| `field.regex=pattern` | `name.regex=^User.*` | Regular expression |
| `field.icontains=value` | `name.icontains=user` | Case-insensitive contains |
| `field.istartsWith=value` | `name.istartsWith=user` | Case-insensitive prefix |
| `field.iendsWith=value` | `name.iendsWith=type` | Case-insensitive suffix |
| `field.iregex=pattern` | `name.iregex=^user.*` | Case-insensitive regex |

## Comparison with GraphQL

| Task | query | graphql |
|------|-------|---------|
| List entities | `query esm EntityType` | `graphql '{ esm { entitytypes { items { fqn } } } }'` |
| Filter | `--where name=X` | `where: {name: {eq: "X"}}` |
| Select | `--select a,b` | `{ a b }` |
| Pagination | `--limit 10 --offset 5` | `(limit: 10, offset: 5)` |

Use `query` for quick lookups, `graphql` for complex queries.

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Invalid target or query error |

## See Also

- [graphql](graphql.md) - Full GraphQL query support
- [GraphQL Queries](../user-guide/graphql-queries.md) - User guide

---

**Previous**: [graphql](graphql.md) | **Next**: [create](create.md)
