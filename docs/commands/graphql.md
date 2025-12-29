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
| `[QUERY]` | GraphQL query string. If not provided, reads from stdin or --file |

## Options

| Option | Description |
|--------|-------------|
| `-f, --file <FILE>` | Read GraphQL query from file |
| `--schema` | Export the GraphQL schema in SDL format and exit |
| `--introspect` | Run introspection query and print result |
| `--vars, --variables <JSON>` | JSON string containing query variables |
| `--variables-file <FILE>` | Read variables from JSON file |
| `-o, --operation <NAME>` | Operation name (for multi-operation documents) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Examples

### Basic Queries

```bash
# List loaded models
judo-cli -m model.model graphql '{ _models }'

# Count entity types
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# List entities with fields
judo-cli -m model.model graphql '{
  esm {
    list(type: "EntityType", limit: 10) {
      __fqn
      name
      createable
    }
  }
}'
```

### Connection Pattern (ESM)

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(limit: 5) {
      items {
        fqn
        name
        attributes { name }
      }
      totalCount
    }
  }
}'
```

### Filtering

```bash
judo-cli -m model.model graphql '{
  esm {
    list(type: "EntityType", filter: "name=Person") {
      __fqn
      name
    }
  }
}'
```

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
judo-cli -m model.model graphql --introspect

# Custom introspection
judo-cli -m model.model graphql '{
  __schema {
    queryType {
      fields { name description }
    }
  }
}'
```

### Cross-Model Tracing

```bash
# Trace ESM entity to RDBMS
judo-cli -m model.model graphql '{
  trace {
    toRdbms(fqn: "demo::entities::Person") {
      rdbmsFqn
      tableName
    }
  }
}'
```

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
