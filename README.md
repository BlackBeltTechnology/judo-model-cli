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
java -jar $CLI_JAR -m $MODEL graphql '{ entities { fqn name } }'

# Create entity
java -jar $CLI_JAR -m $MODEL create -t EntityType -n Customer --ns demo::entities

# Save changes
java -jar $CLI_JAR -m $MODEL save
```

## Installation

```bash
# Build
cd models/model-cli
mvn clean package

# Standalone JAR location
model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar
```

## Commands

### Server Management

```bash
server status [--json]     # Show server and dirty state
server stop [--force]      # Stop server
```

### Queries

```bash
graphql '<query>'          # Execute GraphQL query
graphql --file query.graphql
graphql --schema           # Print schema
```

### ESM Mutations

```bash
create -t <type> -n <name> --ns <namespace> [--set key=value]
update -f <fqn> [--name <new>] [--set key=value]
delete -f <fqn> [--force] [--yes]
```

### State Management

```bash
save                       # Save to original file
discard [--force]          # Discard changes, reload from file
validate [--strict]        # Validate ESM model
```

## GraphQL Features

### Schema Introspection

Standard GraphQL introspection is fully supported:

```bash
# List all types in the schema
graphql '{ __schema { types { name } } }'

# Get query and mutation type info
graphql '{ __schema { queryType { name } mutationType { name } } }'

# Inspect a specific type
graphql '{ __type(name: "EsmQuery") { name fields { name type { name } } } }'

# Get mutation fields
graphql '{ __schema { mutationType { fields { name args { name type { name } } } } } }'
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
graphql '{ esm { fqns(pattern: "*Customer*") } }'

# PSM queries (same structure)
graphql '{ psm { count(type: "EntityType") } }'
graphql '{ psm { elements(type: "EntityType") { fqn } } }'

# ASM queries
graphql '{ asm { count(type: "EClass") } }'
graphql '{ asm { elements(type: "EClass") { fqn name } } }'

# RDBMS queries
graphql '{ rdbms { count(type: "RdbmsTable") } }'
graphql '{ rdbms { elements(type: "RdbmsTable") { fqn } } }'

# UI queries
graphql '{ ui { count(type: "Application") } }'
```

### ESM-Specific Fields

The `esm` query has additional convenience fields:

```bash
# List all entity types
graphql '{ entities { fqn name } }'

# List all namespaces
graphql '{ namespaces { fqn name } }'

# Alias for esm query
graphql '{ esm { entities { fqn } } }'
```

### Mutations (ESM Only)

ESM is the only mutable model. Other models are read-only derived artifacts.

```bash
# Create a new entity
graphql 'mutation {
  create(type: "EntityType", input: {name: "Customer", namespace: "demo::entities"}) {
    success fqn message
  }
}'

# Update an entity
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

### Query Examples

```bash
# List entities
graphql '{ entities { fqn name } }'

# Query specific model
graphql '{ rdbms { elements(type: "RdbmsTable") { fqn } } }'

# Resolve by FQN
graphql '{ esm { resolve(fqn: "demo::entities::Customer") { name attributes } } }'

# Pattern matching (glob)
graphql '{ esm { fqns(pattern: "*Customer*") } }'

# Cross-model query
graphql '{ esm { count(type: "EntityType") } psm { count(type: "EntityType") } }'
```

## FQN Formats

| Model | Example |
|-------|---------|
| ESM/PSM | `demo::entities::Customer.name` |
| ASM | `demo.entities.Customer#name` |
| RDBMS | `T_CUSTOMER#NAME` |

## Module Structure

```
model-cli/
├── model-cli-api/           # Shared interfaces
│   └── ModelSchema.java     # Core interface for model operations
│   └── FqnResolver.java     # FQN resolution interface
│
└── model-cli-core/          # Implementation
    ├── JudoModelCli.java    # Thin client entry point
    ├── MainCommand.java     # Server daemon
    ├── daemon/              # Session, persistence, file watcher
    ├── graphql/             # Schema builder, mutations
    └── commands/            # CLI commands
```

## Documentation

- [ARCHITECTURE.md](./ARCHITECTURE.md) - Technical design and implementation
- [TRACING.md](./TRACING.md) - Cross-model transformation tracing

## License

See LICENSE.txt in the project root.
