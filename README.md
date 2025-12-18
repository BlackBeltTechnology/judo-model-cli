# JUDO Model CLI

Command-line interface for querying and modifying JUDO metamodels.

## Overview

- **CRUD operations on ESM** - create, read, update, delete entities
- **Read-only queries across all models** - ESM, PSM, ASM, RDBMS, UI
- **GraphQL interface** - unified query language
- **FQN-only addressing** - human-readable Fully Qualified Names
- **Daemon architecture** - fast repeated queries with in-memory model

## Quick Start

```bash
CLI_JAR=model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar
MODEL=~/myproject/model/app.model

# Check server status (auto-starts if needed)
java -jar $CLI_JAR -m $MODEL server status

# Query entities
java -jar $CLI_JAR -m $MODEL graphql '{ esm { entities { fqn name } } }'

# Create entity
java -jar $CLI_JAR -m $MODEL create -t EntityType -n Customer --ns demo::entities

# Save changes
java -jar $CLI_JAR -m $MODEL save
```

## Installation

```bash
# Build
cd models/judo-model-cli
mvn clean package

# Standalone JAR location
model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar
```

## Global Options

```
Usage: judo-model-cli [-hvV] [--db=<provider>] [--idle-timeout=<minutes>] [-m=<path>]

Options:
  -m, --model-path=<path>     Path to model file or directory (auto-discovers if not specified)
      --db=<provider>         Database provider for RDBMS model (e.g., postgresql, hsqldb)
      --idle-timeout=<mins>   Server idle timeout in minutes (0 = disabled, default: 15)
  -v, --verbose               Enable verbose (DEBUG) logging
  -h, --help                  Show this help message and exit
  -V, --version               Print version information and exit
```

## Commands

### Server Management

```bash
server status [--json]     # Show server and dirty state
server stop [--force]      # Stop server (--force ignores unsaved changes)
```

### GraphQL Queries

```bash
graphql '<query>'                    # Execute GraphQL query
graphql --file query.graphql         # Read query from file
graphql --schema                     # Export GraphQL schema (SDL format)
graphql --introspect                 # Run introspection query

# With variables
graphql '<query>' --vars '{"id": "123"}'
graphql '<query>' --variables-file vars.json

# Multi-operation documents
graphql '<query>' --operation MyOperation
```

**GraphQL Options:**
| Option | Description |
|--------|-------------|
| `--file, -f` | Read query from file |
| `--variables, --vars` | JSON string containing query variables |
| `--variables-file` | Read variables from JSON file |
| `--operation, -o` | Operation name (for multi-operation documents) |
| `--schema` | Export GraphQL schema in SDL format |
| `--introspect` | Run introspection query |

### ESM Mutations

**Create:**
```bash
create -t <type> -n <name> --ns <namespace> [options]

Options:
  -t, --type        Type of element (required: EntityType, DataMember, etc.)
  -n, --name        Name of the new element (required)
  --ns, --namespace Namespace FQN where element will be created (required)
  -s, --set         Additional attributes (format: key=value, repeatable)
  -d, --description Description for the new element
  --dry-run         Validate without creating
  -q, --quiet       Only output the FQN (or error)
```

**Update:**
```bash
update -f <fqn> [options]

Options:
  -f, --fqn         FQN of element to update (required)
  -n, --name        New name for the element
  -d, --description New description
  -s, --set         Attributes to update (format: key=value, repeatable)
  -u, --unset       Attributes to clear/unset (repeatable)
  --dry-run         Validate without updating
  -q, --quiet       Only output the FQN (or error)
```

**Delete:**
```bash
delete -f <fqn> [options]

Options:
  -f, --fqn         FQN of element to delete (required)
  --force           Force deletion even if element is referenced
  -y, --yes         Skip confirmation prompt
  --dry-run         Validate without deleting
  -q, --quiet       Only output success/failure
```

### State Management

```bash
save                       # Save to original file
discard [--force]          # Discard changes, reload from file
```

### Validation

```bash
validate                         # Validate ESM model (default)
validate --model psm             # Validate specific model (esm, psm, asm, rdbms, ui)
validate --all                   # Validate all loaded models
validate --all --strict          # Fail on warnings (not just errors)
validate --all -q                # Quiet mode: only show summary
```

**Validate Options:**
| Option | Description |
|--------|-------------|
| `--model` | Model to validate: esm (default), psm, asm, rdbms, ui |
| `--all, -a` | Validate all loaded models |
| `--strict` | Fail on warnings (not just errors) |
| `--quiet, -q` | Only show summary, not individual issues |

## GraphQL Features

### Output Formatting

GraphQL query results are output as clean JSON without log formatting, making them pipeable to tools like `jq`:

```bash
# Clean JSON output (no timestamps)
java -jar $CLI_JAR -m $MODEL graphql '{ _models }'
# Output: { "data": { "_models": ["asm", "esm", "psm", "rdbms", "ui"] } }

# Pipe to jq
java -jar $CLI_JAR -m $MODEL graphql '{ esm { entities { fqn } } }' | jq '.data.esm.entities[0].fqn'

# Redirect to file
java -jar $CLI_JAR -m $MODEL graphql '{ esm { entities { fqn name } } }' > entities.json
```

**Signal messages** (loading progress, errors) are logged with timestamps to stderr and won't interfere with piped output.

### Schema Introspection

Standard GraphQL introspection is fully supported:

```bash
# List all types in the schema
graphql '{ __schema { types { name } } }'

# Get query and mutation type info
graphql '{ __schema { queryType { name } mutationType { name } } }'

# Inspect a specific type
graphql '{ __type(name: "EsmQuery") { name fields { name type { name } } } }'

# Export full SDL schema
graphql --schema > schema.graphql
```

### Helper Fields

```bash
# List available model types (esm, psm, asm, rdbms, ui)
graphql '{ _models }'
```

### Model Queries

Each model has its own query namespace with common operations:

```bash
# ESM queries
graphql '{ esm { count(type: "EntityType") } }'
graphql '{ esm { elements(type: "EntityType") { fqn name } } }'
graphql '{ esm { resolve(fqn: "demo::entities::Customer") { name } } }'
graphql '{ esm { fqns(pattern: ".*Customer.*") } }'

# PSM queries (same structure)
graphql '{ psm { count(type: "EntityType") } }'
graphql '{ psm { elements(type: "EntityType") { fqn } } }'

# ASM queries
graphql '{ asm { count(type: "EClass") } }'
graphql '{ asm { elements(type: "EClass") { fqn name } } }'

# RDBMS queries
graphql '{ rdbms { count(type: "RdbmsTable") } }'

# UI queries
graphql '{ ui { count(type: "Application") } }'
```

### ESM-Specific Fields

The `esm` query has additional convenience fields:

```bash
# List all entity types
graphql '{ esm { entities { fqn name } } }'

# List all namespaces
graphql '{ esm { namespaces { fqn name } } }'
```

### Mutations (ESM Only)

ESM is the only mutable model. Other models are read-only derived artifacts.

The `create`, `update`, and `delete` mutations work with **any ESM type** using generic inputs:

```bash
# Create an EntityType
graphql 'mutation {
  create(type: "EntityType", input: {name: "Customer", namespace: "demo::entities"}) {
    success fqn message
  }
}'

# Create a DataMember with reference to a type
graphql 'mutation {
  create(type: "DataMember", input: {
    name: "email",
    namespace: "demo::entities::Customer",
    dataType: "demo::types::String"
  }) { success fqn }
}'

# Update an entity (rename)
graphql 'mutation {
  update(fqn: "demo::entities::Customer", input: {name: "User"}) {
    success fqn message
  }
}'

# Delete an entity
graphql 'mutation {
  delete(fqn: "demo::entities::Customer") {
    success message
  }
}'

# Force delete (ignores references)
graphql 'mutation {
  delete(fqn: "demo::entities::Customer", force: true) {
    success message
  }
}'
```

**Supported Types**: Any concrete ESM EClass works, including:
- `EntityType`, `TransferObjectType`, `Package`
- `DataMember`, `OneWayRelationMember`, `TwoWayRelationMember`
- `Operation`, `Parameter`
- `EnumerationType`, `EnumerationMember`
- `Generalization`, `Mapping`
- Primitive types: `NumericType`, `StringType`, `BooleanType`, etc.

**Input Fields**:
- `name`: Element name
- `namespace`: Parent container FQN where element will be created
- Reference fields (like `dataType`): Use FQN of target element

## Transformation Tracing

Track elements across model transformations (ESM -> PSM -> ASM -> RDBMS/UI) using composite XMI IDs.

### Chain Query

Extract the full transformation chain for any element:

```bash
# Trace an RDBMS table back to its ESM source
graphql '{
  trace {
    chain(fqn: "rackinspect.entities.Country", modelType: "rdbms") {
      targetFqn
      targetModelType
      targetXmiId
      hops {
        modelType
        xmiId
        fqn
        rule
      }
    }
  }
}'
```

**Example Output:**
```json
{
  "targetFqn": "rackinspect.entities.Country",
  "targetModelType": "rdbms",
  "targetXmiId": "(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table",
  "hops": [
    {
      "modelType": "esm",
      "xmiId": "_8PafIHHSEe-ioL1NC0oO1A",
      "fqn": "rackinspect::entities::Country",
      "rule": null
    },
    {
      "modelType": "psm",
      "xmiId": "(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType",
      "fqn": "rackinspect::entities::Country",
      "rule": "EntityType"
    },
    {
      "modelType": "asm",
      "xmiId": "(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass",
      "fqn": "rackinspect.entities.Country",
      "rule": "EntityClass"
    },
    {
      "modelType": "rdbms",
      "xmiId": "(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table",
      "fqn": "rackinspect.entities.Country",
      "rule": "Table"
    }
  ]
}
```

**Key Features:**
- **FQN resolution for all hops**: Each hop shows the FQN in that model's native format
- **Lightweight parsing**: No trace file loading, parses composite XMI IDs directly
- **Fast**: O(1) lookup per hop using EMF's internal ID index
- **Complete chain**: Shows all hops from ESM to target with transformation rules
- **Native FQN formats**: ESM/PSM use `::`, ASM/RDBMS use `.`

### Forward Trace Query (fromEsm)

Find ALL elements in a target model that were derived from a given ESM element. Useful for entities that generate multiple artifacts (tables, fields, join tables, UI components).

```bash
# Find all RDBMS elements derived from an ESM entity
graphql '{
  trace {
    fromEsm(fqn: "rackinspect::entities::Country", targetModel: "rdbms") {
      sourceFqn
      sourceXmiId
      targetModelType
      derivedElements {
        fqn
        type
        rule
      }
    }
  }
}'
```

**Example Output:**
```json
{
  "sourceFqn": "rackinspect::entities::Country",
  "sourceXmiId": "_8PafIHHSEe-ioL1NC0oO1A",
  "targetModelType": "rdbms",
  "derivedElements": [
    { "fqn": "rackinspect.entities.Country", "type": "RdbmsTable", "rule": "Table" },
    { "fqn": "rackinspect.entities.Country#...#_id", "type": "RdbmsIdentifierField", "rule": "TableIdField" },
    { "fqn": "rackinspect.entities.Country#...#_type", "type": "RdbmsValueField", "rule": "TableTypeField" },
    { "fqn": "rackinspect.entities.Country#...#_version", "type": "RdbmsValueField", "rule": "TableVersionField" },
    { "fqn": "rackinspect.entities.Country#...#_create_username", "type": "RdbmsValueField", "rule": "TableCreateUsernameField" },
    { "fqn": "rackinspect.entities.Country#...#_create_timestamp", "type": "RdbmsValueField", "rule": "TableCreateTimestampField" }
  ]
}
```

**Also works for individual members:**
```bash
# Trace a single attribute to its RDBMS field
graphql '{
  trace {
    fromEsm(fqn: "rackinspect::entities::Country.name", targetModel: "rdbms") {
      derivedElements { fqn type rule }
    }
  }
}'
# Returns: { "fqn": "...#name", "type": "RdbmsValueField", "rule": "TableValueField" }
```

### Use Cases

1. **Find ESM source for database tables** (backward): Use `chain` - start with RDBMS FQN, get ESM entity
2. **Find all generated artifacts** (forward): Use `fromEsm` - start with ESM element, find all derived elements
3. **Track validation errors**: Trace derived model errors back to ESM source for fixes
4. **Understand transformations**: See which rules created each derived element
5. **Debug generation issues**: Identify transformation rule that caused a problem
6. **Impact analysis**: Find all RDBMS/UI elements affected by an ESM change

## FQN Formats

| Model | Namespace Sep | Feature Sep | Example |
|-------|---------------|-------------|---------|
| ESM/PSM | `::` | `.` | `demo::entities::Customer.name` |
| ASM | `.` | `#` | `demo.entities.Customer#name` |
| RDBMS | `.` | `#` | `rackinspect.entities.Country` |

## Module Structure

```
judo-model-cli/
├── model-cli-api/           # Shared interfaces
│   ├── ModelSchema.java     # Core interface for model operations
│   ├── FqnResolver.java     # FQN resolution interface
│   └── ValidationResult     # Validation result type
│
├── model-cli-core/          # Implementation
│   ├── JudoModelClient.java # Thin client entry point
│   ├── JudoModelServer.java # Server daemon
│   ├── daemon/              # Session, persistence, file watcher
│   ├── graphql/             # Schema builder, mutations, tracing
│   └── commands/            # CLI commands (graphql, create, update, etc.)
│
└── model-cli-standalone/    # Packages the CLI into a standalone executable
```

## Documentation

- [ARCHITECTURE.md](./ARCHITECTURE.md) - Technical design and implementation
- [TRACING.md](./TRACING.md) - Cross-model transformation tracing

## License

See LICENSE.txt in the project root.
