# graphql Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > graphql

Execute GraphQL queries against JUDO models.

## Synopsis

```bash
judo-cli -m <model-path> graphql [OPTIONS] [QUERY]
```

## Description

The `graphql` command executes GraphQL queries against loaded JUDO models. It supports querying ESM, PSM, ASM, RDBMS, and UI models through a unified GraphQL schema.

## Arguments

| Argument | Description |
|----------|-------------|
| `[QUERY]` | GraphQL query string. Use `--file` to read from a file |

## Options

| Option | Description |
|--------|-------------|
| `-f, --file <FILE>` | Read GraphQL query from file |
| `--schema` | Export the GraphQL schema in SDL format and exit |
| `--vars, --variables <JSON>` | JSON string containing query variables |
| `--variables-file <FILE>` | Read variables from JSON file |
| `-o, --operation <NAME>` | Operation name (for multi-operation documents) |
| `-q, --quiet` | Only warnings and errors in the log (logs go to stderr) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |
| `-V, --version` | Print version information and exit |

## Examples

### Basic Queries

```bash
# List loaded models
judo-cli -m model.model graphql '{ _models { name } }'

# Count entity types
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# List entities with fields
judo-cli -m model.model graphql '{
  esm {
    entitytypes(limit: 10) {
      items {
        fqn
        name
        createable
      }
      totalCount
    }
  }
}'
```

### Filtering with Where Clause

Where clauses use nested filter objects:

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {eq: "Person"}}) {
      items {
        fqn
        name
      }
      totalCount
    }
  }
}'
```

### Available Where Operators

**StringFilter** (for `name`, `fqn`, etc.):
- `eq` - Exact match: `{name: {eq: "Person"}}`
- `contains` - Substring match: `{name: {contains: "Pers"}}`
- `startsWith` - Prefix match: `{fqn: {startsWith: "demo::entities"}}`

**BooleanFilter** (for `createable`, `updateable`, etc.):
- `eq` - Exact match: `{createable: {eq: true}}`

### Nested Collection Pagination and Filtering

Multi-valued references support `where`, `limit`, and `offset` arguments:

```bash
# Paginate nested attributes
judo-cli -m model.model graphql '{
  esm {
    entitytypes {
      items {
        name
        attributes(limit: 5, offset: 0) {
          items { name }
          totalCount
        }
      }
    }
  }
}'

# Filter nested collections
judo-cli -m model.model graphql '{
  esm {
    entitytypes {
      items {
        name
        attributes(where: {required: {eq: true}}) {
          items { name required }
          totalCount
        }
      }
    }
  }
}'

# Combined filter and pagination on nested collection
judo-cli -m model.model graphql '{
  psm {
    entitytypes {
      items {
        fqn
        operations(where: {name: {startsWith: "get"}}, limit: 5) {
          items { name }
          totalCount
        }
      }
    }
  }
}'
```

**Note**: `totalCount` reflects the count after filtering but before pagination.

### Cross-Model Queries

```bash
judo-cli -m model.model graphql '{
  esm { count(type: "EntityType") }
  psm { count(type: "EntityType") }
  rdbms { count(type: "RdbmsTable") }
}'
```

### Query Variables

```bash
# Inline variables
judo-cli -m model.model graphql \
  --vars '{"limit": 5}' \
  '{ esm { entitytypes(limit: $limit) { items { name } } } }'

# Variables from file
echo '{"limit": 10}' > vars.json
judo-cli -m model.model graphql \
  --variables-file vars.json \
  '{ esm { entitytypes(limit: $limit) { items { name } } } }'
```

### Query from File

```bash
# Create query file
cat > query.graphql << 'EOF'
{
  esm {
    entitytypes(limit: 10) {
      items { fqn name }
      totalCount
    }
  }
}
EOF

# Execute
judo-cli -m model.model graphql -f query.graphql
```

### Schema Export

```bash
# Export full schema to file
judo-cli -m model.model graphql --schema > schema.graphql

# View specific type
judo-cli -m model.model graphql --schema | grep -A 20 "type EsmQuery"
```

### Introspection

```bash
# Run introspection query
judo-cli -m model.model graphql '{
  __schema {
    queryType {
      fields { name description }
    }
  }
}'

# Query specific type
judo-cli -m model.model graphql '{
  __type(name: "ESM_EntityType") {
    name
    fields { name type { name } }
  }
}'
```

### Cross-Model Tracing

```bash
# Forward trace - find derived elements in target model
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "rdbms") {
      sourceFqn
      derivedElements { fqn type }
    }
  }
}'

# Backward trace - trace transformation history
judo-cli -m model.model graphql '{
  trace {
    backward(fqn: "demo.entities.Person", sourceModel: "rdbms", targetModel: "esm") {
      targetFqn
      hops { modelType fqn xmiId }
    }
  }
}'
```

Models load on demand; a wrong FQN, model name or direction, or a missing derived model is a
GraphQL error with exit 2. `forward` skips annotations/map entries unless `includeInternal: true`.
See [Cross-Model Tracing](../user-guide/tracing.md).

## Output Format

The command outputs JSON:

```json
{
  "data": {
    "esm": {
      "count": 72
    }
  }
}
```

On error:

```json
{
  "errors": [
    {
      "message": "Unknown type: InvalidType",
      "locations": [{"line": 1, "column": 10}]
    }
  ]
}
```


## Mermaid Diagrams

`--mermaid` prints the queried data as a classDiagram after the JSON (`-q`: only the diagram).
Ask for cardinality, kind and partner to get full arrows:

```bash
judo-cli -m model.model graphql '{ esm { entitytypes(where: {fqn: {startsWith: "app::entities::"}}) { items {
  name _type abstract
  attributes { items { name ... on ESM_DataMember { dataType { name } } } }
  relations { items { name lower upper relationKind
    ... on ESM_OneWayRelationMember { target { name } }
    ... on ESM_TwoWayRelationMember { target { name } partner { name lower upper } } } }
  generalizations { items { target { name } } } } } } }' -q --mermaid
```

A result with errors is not drawn: the errors are printed and the exit code is 2. For the whole
model without writing a query, use [mermaid model](mermaid.md).

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Query error or invalid syntax |
| 2 | Model not found |

## See Also

- [query](query.md) - Simple query syntax
- [GraphQL Queries](../user-guide/graphql-queries.md) - User guide

---

**Previous**: [Command Reference](index.md) | **Next**: [query](query.md)
