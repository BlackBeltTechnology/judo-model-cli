# GraphQL Queries

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > GraphQL Queries

This guide covers how to query JUDO models using the GraphQL interface.

## Basic Queries

### List Loaded Models

The `_models` query returns information about available models:

```bash
# List model names and load status
judo-cli -m model.model graphql '{ _models { name loaded } }'
```

Output:
```json
{
  "data": {
    "_models": [
      {"name": "asm", "loaded": true},
      {"name": "esm", "loaded": true},
      {"name": "psm", "loaded": true},
      {"name": "rdbms", "loaded": true},
      {"name": "ui", "loaded": false}
    ]
  }
}
```

**Model fields:**
- `name` - Model identifier (esm, psm, asm, rdbms, ui)
- `loaded` - Whether the model is currently loaded in memory

Models load on-demand when first queried. The `loaded` field helps you understand which models have been loaded without triggering additional loading.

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
    entitytypes(where: {createable: {eq: true}}) {
      items { fqn name createable }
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

### Available Where Operators

Where clauses use nested filter objects. Each field has a typed filter input based on its data type:

**StringFilter** (for string fields like `name`, `fqn`, `documentation`):

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{name: {eq: "Person"}}` |
| `ne` | Not equal | `{name: {ne: "Deprecated"}}` |
| `contains` | Substring match | `{name: {contains: "User"}}` |
| `startsWith` | Prefix match | `{fqn: {startsWith: "demo::"}}` |
| `endsWith` | Suffix match | `{name: {endsWith: "Type"}}` |
| `regex` | Regular expression | `{name: {regex: "^User.*"}}` |
| `in` | Match any in list | `{name: {in: ["Person", "User"]}}` |
| `isNull` | Check for null | `{documentation: {isNull: true}}` |

**Case-insensitive variants:**

| Operator | Description | Example |
|----------|-------------|---------|
| `icontains` | Case-insensitive substring | `{name: {icontains: "address"}}` |
| `istartsWith` | Case-insensitive prefix | `{name: {istartsWith: "user"}}` |
| `iendsWith` | Case-insensitive suffix | `{name: {iendsWith: "type"}}` |
| `iregex` | Case-insensitive regex | `{name: {iregex: "^user.*"}}` |

**BooleanFilter** (for boolean fields like `createable`, `updateable`, `abstract`):

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{createable: {eq: true}}` |
| `ne` | Not equal | `{abstract: {ne: true}}` |
| `isNull` | Check for null | `{queryable: {isNull: false}}` |

**IntFilter** (for integer fields like `lowerBound`, `upperBound`, `precision`):

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{lowerBound: {eq: 1}}` |
| `ne` | Not equal | `{upperBound: {ne: -1}}` |
| `lt` | Less than | `{precision: {lt: 10}}` |
| `lte` | Less than or equal | `{scale: {lte: 2}}` |
| `gt` | Greater than | `{lowerBound: {gt: 0}}` |
| `gte` | Greater than or equal | `{upperBound: {gte: 1}}` |
| `in` | Match any in list | `{precision: {in: [8, 10, 12]}}` |
| `isNull` | Check for null | `{maxLength: {isNull: false}}` |

**EnumFilter** (for enum fields like `memberType`, `relationKind`, `operationType`):

| Operator | Description | Example |
|----------|-------------|---------|
| `eq` | Exact match | `{memberType: {eq: "STORED"}}` |
| `ne` | Not equal | `{relationKind: {ne: "ASSOCIATION"}}` |
| `in` | Match any in list | `{memberType: {in: ["STORED", "DERIVED"]}}` |

### Combining Filters

Multiple field filters are ANDed together:

```bash
# Find non-abstract, createable entity types in demo namespace
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {
      abstract: {eq: false},
      createable: {eq: true},
      fqn: {startsWith: "demo::"}
    }) {
      items { fqn name }
    }
  }
}'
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

## Containment Navigation

Navigate into contained elements using connection fields:

```bash
# Get entity types with their attributes
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {eq: "User"}}) {
      items {
        name
        attributes {
          items { name }
          totalCount
        }
      }
    }
  }
}'
```

## Nested Collection Pagination and Filtering

Multi-valued references (nested collections) support the same `where`, `limit`, and `offset` arguments as top-level queries. This enables server-side filtering and pagination of nested elements.

### Nested Pagination

```bash
# Limit nested attributes to first 5
judo-cli -m model.model graphql '{
  esm {
    entitytypes {
      items {
        name
        attributes(limit: 5) {
          items { name }
          totalCount
        }
      }
    }
  }
}'

# Paginate nested operations (skip 10, take 5)
judo-cli -m model.model graphql '{
  psm {
    entitytypes {
      items {
        fqn
        operations(limit: 5, offset: 10) {
          items { name }
          totalCount
        }
      }
    }
  }
}'
```

**Note**: `totalCount` always reflects the total number of items after filtering but before pagination. This enables building pagination controls on the client side.

### Nested Filtering

```bash
# Filter nested attributes by name pattern
judo-cli -m model.model graphql '{
  esm {
    entitytypes {
      items {
        name
        attributes(where: {name: {contains: "id"}}) {
          items { name }
          totalCount
        }
      }
    }
  }
}'

# Filter nested attributes by boolean field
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

# Filter nested operations with regex
judo-cli -m model.model graphql '{
  psm {
    entitytypes {
      items {
        fqn
        operations(where: {name: {regex: "^get.*"}}) {
          items { name }
          totalCount
        }
      }
    }
  }
}'
```

### Combined Filtering and Pagination

Filter and paginate can be combined on nested collections:

```bash
# Find required attributes, paginated
judo-cli -m model.model graphql '{
  esm {
    entitytypes {
      items {
        name
        attributes(where: {required: {eq: true}}, limit: 3, offset: 0) {
          items { name }
          totalCount
        }
      }
    }
  }
}'
```

### Deeply Nested Pagination

Pagination and filtering apply independently at each nesting level:

```bash
# Paginate at multiple levels
judo-cli -m model.model graphql '{
  psm {
    entitytypes(limit: 5) {
      items {
        fqn
        operations(limit: 3) {
          items {
            name
            parameters(limit: 2) {
              items { name }
              totalCount
            }
          }
        }
      }
    }
  }
}'
```

### Filter at Parent and Nested Levels

```bash
# Filter entities containing "User", then filter their required attributes
judo-cli -m model.model graphql '{
  esm {
    entitytypes(where: {name: {contains: "User"}}, limit: 5) {
      items {
        fqn
        attributes(where: {required: {eq: true}}, limit: 10) {
          items { name }
          totalCount
        }
      }
      totalCount
    }
  }
}'
```

## Reference Chaining

Navigate non-containment references to related elements:

```bash
# Get data members with their data types
judo-cli -m model.model graphql '{
  esm {
    datamembers(limit: 5) {
      items {
        name
        dataType {
          name
          _type
        }
      }
    }
  }
}'
```

## Nested Reference Filtering

Filter elements based on fields of referenced objects:

```bash
# Find data members where dataType name is "Boolean"
judo-cli -m model.model graphql '{
  esm {
    datamembers(where: {dataType: {name: {eq: "Boolean"}}}, limit: 5) {
      items { name }
      totalCount
    }
  }
}'

# Find data members where dataType name contains "String"
judo-cli -m model.model graphql '{
  esm {
    datamembers(where: {dataType: {name: {icontains: "string"}}}) {
      items { name dataType { name } }
      totalCount
    }
  }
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

### Introspection Queries

```bash
# Get all query fields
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

# Get type details
judo-cli -m model.model graphql '{
  __type(name: "ESM_EntityType") {
    name
    fields { name type { name } }
  }
}'
```

## Cross-Model Tracing

Trace elements across model transformations using `forward` and `backward` queries:

```bash
# Forward trace - find all derived elements in target model
judo-cli -m model.model graphql '{
  trace {
    forward(fqn: "demo::entities::Person", sourceModel: "esm", targetModel: "rdbms") {
      sourceFqn
      derivedElements {
        fqn
        type
      }
    }
  }
}'

# Backward trace - trace transformation history back to source
judo-cli -m model.model graphql '{
  trace {
    backward(fqn: "T_ENTITIES_PERSON", sourceModel: "rdbms", targetModel: "esm") {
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

**Trace query parameters:**
- `fqn` - Fully qualified name of the element to trace
- `sourceModel` - Model where the element exists (esm, psm, asm, rdbms, ui)
- `targetModel` - Model to trace to/from

**Forward trace** finds all elements derived from a source element.
**Backward trace** finds the transformation path back to source elements.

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
graphql '{ _models { name } }'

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

## Important: Duplicate FQNs

> **Warning**: Some element types (e.g., `TableOperation`, `RowOperation`) may have **duplicate FQNs** because their names are not unique across different containers.

**Example**: Multiple `TableOperation::toggleActive` elements exist, each bound to a different service operation:
- `Partner.toggleActive`
- `User.toggleActive`
- `Address.toggleActive`

**How to differentiate**:
1. Use the `xmiId` field - always unique
2. Filter by nested reference fields (e.g., `operation.fqn`)

```bash
# Query with xmiId to uniquely identify elements
judo-cli -m model.model graphql '{
  esm {
    tableoperations(where: {name: {eq: "toggleActive"}}) {
      items { fqn xmiId operation { fqn } }
    }
  }
}'

# Filter by operation reference to target specific element
judo-cli -m model.model graphql '{
  esm {
    tableoperations(where: {
      name: {eq: "toggleActive"},
      operation: {fqn: {contains: "Partner.toggleActive"}}
    }) {
      items { fqn xmiId }
    }
  }
}'
```

## Using jq with Query Output

The CLI outputs JSON which can be processed with `jq` for filtering, transformation, and extraction.

> **Important**: Use `-q` (quiet) flag and redirect stderr (`2>/dev/null`) when piping to jq to suppress log messages.

### Basic jq Examples

```bash
# Extract just the items array
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name } } } }' 2>/dev/null \
  | jq '.data.esm.entitytypes.items'

# Get only FQNs as a flat list
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn } } } }' 2>/dev/null \
  | jq -r '.data.esm.entitytypes.items[].fqn'

# Count results
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn } } } }' 2>/dev/null \
  | jq '.data.esm.entitytypes.items | length'
```

### Filtering with jq

```bash
# Find elements with specific attribute value
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name createable } } } }' 2>/dev/null \
  | jq '.data.esm.entitytypes.items[] | select(.createable == true)'

# Find elements where name contains substring
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name } } } }' 2>/dev/null \
  | jq '.data.esm.entitytypes.items[] | select(.name | contains("User"))'

# Find elements with null or missing field
judo-cli -m model.model -q graphql '{ esm { operationforms { items { fqn iconName } } } }' 2>/dev/null \
  | jq '.data.esm.operationforms.items[] | select(.iconName == null or .iconName == "chevron_right")'
```

### Transforming Output

```bash
# Create custom output format
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name } } } }' 2>/dev/null \
  | jq -r '.data.esm.entitytypes.items[] | "\(.name): \(.fqn)"'

# Export to CSV
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name createable } } } }' 2>/dev/null \
  | jq -r '.data.esm.entitytypes.items[] | [.fqn, .name, .createable] | @csv'

# Group by field value
judo-cli -m model.model -q graphql '{ esm { datamembers { items { name _type } } } }' 2>/dev/null \
  | jq '.data.esm.datamembers.items | group_by(._type) | map({type: .[0]._type, count: length})'
```

### Combining GraphQL Filtering with jq

GraphQL filtering is more efficient (server-side), but jq provides additional flexibility:

```bash
# Server-side filter + client-side transform
judo-cli -m model.model -q graphql '{
  esm {
    entitytypes(where: {createable: {eq: true}}) {
      items { fqn name }
    }
  }
}' 2>/dev/null | jq -r '.data.esm.entitytypes.items[].fqn'

# Use jq for complex conditions GraphQL doesn't support
judo-cli -m model.model -q graphql '{ esm { entitytypes { items { fqn name createable updateable } } } }' 2>/dev/null \
  | jq '.data.esm.entitytypes.items[] | select(.createable == true and .updateable == false)'
```

---

**Previous**: [Core Concepts](core-concepts.md) | **Next**: [Model Mutations](model-mutations.md)
