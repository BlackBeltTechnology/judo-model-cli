# GraphQL Queries

This guide covers how to query JUDO models using the GraphQL interface.

## Basic Queries

### List Loaded Models

The `_models` query returns information about available models:

```bash
judo-cli -m model.model graphql '{ _models { name loaded } }'
```

**Response:**
```json
{
  "data": {
    "_models": [
      {"name": "asm", "loaded": false},
      {"name": "esm", "loaded": true},
      {"name": "psm", "loaded": false},
      {"name": "rdbms", "loaded": false},
      {"name": "ui", "loaded": false}
    ]
  }
}
```

Models load on-demand when first queried.

### Count Elements

Use `totalCount` in connection queries to count elements:

```bash
# Count entity types in ESM
judo-cli -m model.model graphql '{ esm { entitytypes { totalCount } } }'

# Count multiple types
judo-cli -m model.model graphql '{
  esm {
    entitytypes { totalCount }
    packages { totalCount }
    enumerationtypes { totalCount }
    transferobjecttypes { totalCount }
    datamembers { totalCount }
  }
}'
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

The where clause uses nested filter objects with typed filter inputs:

```bash
# Filter by name (exact match)
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {eq: "Person"}}) {
      items { fqn name }
      totalCount
    }
  }
}'

# Filter by boolean attribute
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {abstract: {eq: false}}) {
      items { fqn name abstract }
      totalCount
    }
  }
}'

# Filter with contains (substring match)
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {contains: "User"}}) {
      items { fqn name }
    }
  }
}'

# Filter by FQN prefix
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {fqn: {startsWith: "demo::entities"}}) {
      items { fqn name }
    }
  }
}'
```

## Available Where Operators

### StringFilter

For string fields like `name`, `fqn`, `documentation`:

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{name: {eq: "Person"}}` |
| `contains` | Substring match | `{name: {contains: "User"}}` |
| `startsWith` | Prefix match | `{fqn: {startsWith: "demo::"}}` |
| `endsWith` | Suffix match | `{name: {endsWith: "Type"}}` |
| `regex` | Regular expression | `{name: {regex: "^User.*"}}` |

**Case-insensitive variants:**

| Operator | Description | Example |
|----------|-------------|---------|
| `icontains` | Case-insensitive substring | `{name: {icontains: "address"}}` |
| `istartsWith` | Case-insensitive prefix | `{name: {istartsWith: "user"}}` |
| `iendsWith` | Case-insensitive suffix | `{name: {iendsWith: "type"}}` |
| `iregex` | Case-insensitive regex | `{name: {iregex: "^user.*"}}` |

### BooleanFilter

For boolean fields like `createable`, `updateable`, `abstract`:

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{createable: {eq: true}}` |

### IntFilter

For integer fields like `lower`, `upper`:

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{upper: {eq: 1}}` |

### Combining Filters

Multiple field filters are ANDed together:

```bash
# Find data members named "name" in entities package
judo-cli -m model.model graphql '{
  esm {
    datamembers(where: {
      name: {eq: "name"},
      fqn: {contains: "entities"}
    }) {
      items { fqn name }
      totalCount
    }
  }
}'
```

## Connection Pattern

All collections use a connection pattern with `items` and `totalCount`:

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

## Nested Queries

### Entity with Attributes

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {eq: "Address"}}) {
      items {
        fqn
        name
        attributes {
          items { fqn name }
          totalCount
        }
      }
    }
  }
}'
```

### Entity with Relations

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {eq: "Address"}}) {
      items {
        fqn
        name
        relations {
          items {
            fqn
            name
            relationKind
            memberType
            lower
            upper
          }
          totalCount
        }
      }
    }
  }
}'
```

### Entity with Multiple Nested Collections

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {startsWith: "User"}}) {
      items {
        fqn
        name
        attributes { items { fqn name } totalCount }
        relations { items { fqn name } totalCount }
        operations { items { fqn name } totalCount }
      }
      totalCount
    }
  }
}'
```

### Package with Elements

```bash
judo-cli -m model.model graphql '{
  esm {
    packages(where: {name: {eq: "types"}}) {
      items {
        fqn
        name
        elements {
          items { fqn name _type }
          totalCount
        }
      }
    }
  }
}'
```

### DataMember with DataType

```bash
judo-cli -m model.model graphql '{
  esm {
    datamembers(where: {name: {eq: "name"}}, limit: 5) {
      items {
        fqn
        name
        dataType { fqn name _type }
      }
      totalCount
    }
  }
}'
```

### EnumerationType with Literals

```bash
judo-cli -m model.model graphql '{
  esm {
    enumerationtypes(limit: 3) {
      items {
        fqn
        name
        literals {
          items { fqn name ordinal }
          totalCount
        }
      }
    }
  }
}'
```

## Query Variables

### Inline Variables

```bash
judo-cli -m model.model graphql \
  --vars '{"name": "Address"}' \
  'query($name: String!) { esm { entitytypes(where: {name: {eq: $name}}) { items { fqn } } } }'
```

### Variables from File

```bash
# Create variables file
echo '{"name": "User"}' > vars.json

# Use variables file
judo-cli -m model.model graphql \
  --variables-file vars.json \
  'query($name: String!) { esm { entitytypes(where: {name: {eq: $name}}) { items { fqn } } } }'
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

### Query Schema Structure

```bash
# List query fields
judo-cli -m model.model graphql '{
  __schema {
    queryType {
      fields { name }
    }
  }
}'

# Get type details
judo-cli -m model.model graphql '{
  __type(name: "ESM_EntityType") {
    name
    kind
    fields { name type { name kind } }
  }
}'

# Get filter input fields
judo-cli -m model.model graphql '{
  __type(name: "StringFilter") {
    inputFields { name }
  }
}'
```

## Cross-Model Queries

Query multiple models in one request:

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes { totalCount }
    packages { totalCount }
  }
  psm {
    entitytypes { totalCount }
  }
}'
```

## Aliased Queries

Use aliases for multiple queries of the same type:

```bash
judo-cli -m model.model graphql '{
  esm {
    users: entitytypes(where: {name: {startsWith: "User"}}) { totalCount }
    addresses: entitytypes(where: {name: {endsWith: "Address"}}) { totalCount }
    company: entitytypes(where: {name: {startsWith: "Company"}}) { totalCount }
  }
}'
```

## Complex Filter Examples

### Regex Patterns

```bash
# Names starting with A, B, or C
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {regex: "^[A-C].*"}}) {
      items { fqn name }
      totalCount
    }
  }
}'

# Alternation pattern
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {regex: "^(User|Company).*$"}}) {
      items { fqn name }
      totalCount
    }
  }
}'
```

### Case-Insensitive Search

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {icontains: "user"}}) {
      items { fqn name }
      totalCount
    }
  }
}'
```

### Filter with Pagination

```bash
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {startsWith: "C"}}, limit: 5, offset: 2) {
      items { fqn name }
      totalCount
    }
  }
}'
```

## Available Element Types

### ESM Model

| Type | Description |
|------|-------------|
| `entitytypes` | Entity type definitions |
| `transferobjecttypes` | Transfer object types |
| `enumerationtypes` | Enumeration types |
| `packages` | Namespace packages |
| `datamembers` | Data attributes |
| `onewaymembers` | One-way relations |
| `twowaymembers` | Two-way relations |

### PSM Model

| Type | Description |
|------|-------------|
| `entitytypes` | PSM entity types |

### RDBMS Model

| Type | Description |
|------|-------------|
| `rdbmstables` | Database tables |
| `rdbmsforeignkeys` | Foreign key constraints |
| `rdbmsuniqueconstraints` | Unique constraints |

## Query Best Practices

### Use Specific Fields

```bash
# Good - request only needed fields
graphql '{ esm { entitytypes { items { name fqn } } } }'
```

### Use Pagination for Large Results

```bash
# Good - paginate large result sets
graphql '{ esm { entitytypes(limit: 50) { items { name } totalCount } } }'
```

### Use Quiet Mode for Piping

```bash
# Good - suppress logs when piping to jq
graphql -q '{ esm { entitytypes { items { name } } } }' | jq '.data.esm.entitytypes.items[].name'
```

## Troubleshooting

### Query Returns Null

**Problem**: Model not loaded or not built

**Solution**:
```bash
# Check which models are loaded
graphql '{ _models { name loaded } }'

# Query to trigger model loading
graphql '{ psm { entitytypes { totalCount } } }'
```

### Unknown Field Error

**Problem**: Querying non-existent field

**Solution**:
```bash
# Check available fields via introspection
graphql '{ __type(name: "ESM_EntityType") { fields { name } } }'
```

### Filter Not Working

**Problem**: Wrong filter syntax

**Solution**: Filters use nested object syntax:
```bash
# Correct
{name: {eq: "Person"}}

# Wrong
{name: "Person"}
```
