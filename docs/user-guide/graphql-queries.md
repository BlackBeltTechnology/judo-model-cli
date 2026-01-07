# GraphQL Queries

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > GraphQL Queries

This guide covers how to query JUDO models using the GraphQL interface.

## Basic Queries

### List Loaded Models

```bash
judo-cli -m model.model graphql '{ _models }'
```

Output:
```json
{
  "data": {
    "_models": ["asm", "esm", "psm", "rdbms", "ui"]
  }
}
```

### Count Elements

```bash
# Count entity types in ESM
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# Count tables in RDBMS
judo-cli -m model.model graphql '{ rdbms { count(type: "RdbmsTable") } }'

# Count pages in UI
judo-cli -m model.model graphql '{ ui { count(type: "PageDefinition") } }'
```

### List Elements

```bash
# List first 10 entity types
judo-cli -m model.model graphql '{
  esm {
    entitytypes(limit: 10) {
      items {
        fqn
        name
      }
      totalCount
    }
  }
}'
```

## Query Parameters

### Pagination

```bash
# First 5 elements
judo-cli -m model.model graphql '{
  esm { entitytypes(limit: 5) { items { name } totalCount } }
}'

# Skip first 10, take 5
judo-cli -m model.model graphql '{
  esm { entitytypes(offset: 10, limit: 5) { items { name } totalCount } }
}'
```

### Filtering with Where Clause

```bash
# Filter by name (exact match)
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name_eq: "Person"}) {
      items { fqn name }
      totalCount
    }
  }
}'

# Filter by boolean attribute
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {createable_eq: true}) {
      items { fqn name createable }
      totalCount
    }
  }
}'

# Filter with contains (substring match)
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name_contains: "User"}) {
      items { fqn name }
    }
  }
}'
```

### Available Where Operators

| Operator | Types | Description | Example |
|----------|-------|-------------|---------|
| `_eq` | All | Exact match | `name_eq: "Person"` |
| `_contains` | String | Substring match | `name_contains: "User"` |
| `_startsWith` | String | Prefix match | `fqn_startsWith: "demo::"` |
| `_gt` | Number | Greater than | `lower_gt: 0` |
| `_lt` | Number | Less than | `upper_lt: 10` |
```

## Connection Pattern (ESM)

ESM uses a connection pattern with `items` and `totalCount`:

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(limit: 5) {
      items {
        fqn
        name
        createable
        updateable
        deleteable
      }
      totalCount
    }
  }
}'
```

Output:
```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [
          {"fqn": "demo::entities::Person", "name": "Person", ...},
          {"fqn": "demo::entities::Address", "name": "Address", ...}
        ],
        "totalCount": 72
      }
    }
  }
}
```

## Available Fields

### Common Fields

All model elements support:
- `fqn` - Fully Qualified Name
- `type` - Element type name
- `name` - Element name (if available)

### ESM-Specific Fields

```graphql
# EntityType
entitytypes {
  items {
    fqn
    name
    description
    abstract
    createable
    updateable
    deleteable
    # Relations
    attributes { fqn name }
    relations { fqn name }
    superType { fqn }
  }
}
```

### RDBMS-Specific Fields

```graphql
# RdbmsTable
{
  rdbms {
    rdbmstables {
      items {
        fqn
        sqlName
        # Columns
        fields { name sqlName }
      }
    }
  }
}
```

## Cross-Model Queries

Query multiple models in one request:

```bash
judo-cli -m model.model graphql '{
  esm { count(type: "EntityType") }
  psm { count(type: "EntityType") }
  asm { count(type: "EClass") }
  rdbms { count(type: "RdbmsTable") }
  ui { count(type: "PageDefinition") }
}'
```

## Query Variables

### Inline Variables

```bash
judo-cli -m model.model graphql \
  --vars '{"limit": 5}' \
  '{ esm { entitytypes(limit: $limit) { items { name } } } }'
```

### Variables from File

```bash
# Create variables file
echo '{"limit": 10}' > vars.json

# Use variables file
judo-cli -m model.model graphql \
  --variables-file vars.json \
  '{ esm { entitytypes(limit: $limit) { items { name } } } }'
```

## Reading Queries from Files

```bash
# Create query file
cat > query.graphql << 'EOF'
{
  esm {
    entitytypes(limit: 10) {
      items {
        fqn
        name
        attributes { name }
      }
      totalCount
    }
  }
}
EOF

# Execute query from file
judo-cli -m model.model graphql -f query.graphql
```

## Schema Introspection

### Export Full Schema

```bash
judo-cli -m model.model graphql --schema > schema.graphql
```

### Run Introspection Query

```bash
judo-cli -m model.model graphql --introspect
```

### Custom Introspection

```bash
judo-cli -m model.model graphql '{
  __schema {
    queryType {
      fields {
        name
        description
      }
    }
  }
}'
```

## Cross-Model Tracing

Trace elements across model transformations:

```bash
# Trace ESM entity to RDBMS table
judo-cli -m model.model graphql '{
  trace {
    toRdbms(fqn: "demo::entities::Person") {
      rdbmsFqn
      tableName
    }
  }
}'

# Trace ESM entity to PSM
judo-cli -m model.model graphql '{
  trace {
    toPsm(fqn: "demo::entities::Person") {
      psmFqn
    }
  }
}'
```

## Query Best Practices

### Use Specific Fields

```bash
# Good - request only needed fields
graphql '{ esm { entitytypes { items { name fqn } } } }'

# Avoid - requesting all fields with wildcards
```

### Use Pagination for Large Results

```bash
# Good - paginate large result sets
graphql '{ esm { entitytypes(limit: 50) { items { name } totalCount } } }'

# Avoid - requesting all at once without limits
graphql '{ esm { entitytypes { items { name } } } }'
```

### Use Variables for Dynamic Queries

```bash
# Good - use variables
graphql --vars '{"type": "EntityType"}' '{ esm { count(type: $type) } }'

# Avoid - string concatenation in shell
graphql "{ esm { count(type: \"${TYPE}\") } }"
```

## Troubleshooting

### Query Returns Null

**Problem**: Model not loaded or not built

**Solution**:
```bash
# Check which models are loaded
graphql '{ _models }'

# Build models if needed
cd ~/myproject && mvn clean install
```

### Unknown Field Error

**Problem**: Querying non-existent field

**Solution**:
```bash
# Export schema to see available fields
graphql --schema > schema.graphql
grep -A 20 "type EntityType" schema.graphql
```

### Syntax Error

**Problem**: Invalid GraphQL syntax

**Solution**:
- Ensure quotes are properly escaped in shell
- Use single quotes for query string
- Use `--file` for complex queries

---

**Previous**: [Core Concepts](core-concepts.md) | **Next**: [Model Mutations](model-mutations.md)
