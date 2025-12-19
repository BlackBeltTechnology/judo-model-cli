# JUDO Model CLI

Command-line interface for querying and modifying JUDO metamodels.

## Overview

- **CRUD operations on ESM** - create, read, update, delete entities
- **Read-only queries across all models** - ESM, PSM, ASM, RDBMS, UI
- **GraphQL interface** - unified query language with standard introspection
- **FQN-only addressing** - human-readable Fully Qualified Names
- **Daemon architecture** - fast repeated queries with in-memory model
- **Transformation tracing** - track elements across model transformations

## Quick Start

```bash
# Set up
CLI_JAR=model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar
MODEL=~/myproject/model/app.model

# Query entities
java -jar $CLI_JAR -m $MODEL graphql '{ esm { count(type: "EntityType") } }'

# Create entity
java -jar $CLI_JAR -m $MODEL create -t EntityType -n Customer --ns demo::entities

# Save changes
java -jar $CLI_JAR -m $MODEL save
```

## Installation

```bash
# Build
cd models/judo-model-cli
mvn clean package -DskipTests

# Standalone JAR location
model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar
```

---

## Global Options

```
Usage: judo-model-cli [OPTIONS] [COMMAND]

Options:
  -m, --model-path <path>     Path to model file (required for most commands)
      --db <provider>         Database provider for RDBMS model (postgresql, hsqldb)
      --idle-timeout <mins>   Server idle timeout in minutes (0=disabled, default: 15)
  -v, --verbose               Enable verbose (DEBUG) logging
  -h, --help                  Show help message
  -V, --version               Print version
```

**Examples:**
```bash
# Explicit model path (recommended)
java -jar $CLI_JAR -m ~/project/model/app.model graphql '{ _models }'

# With database provider for RDBMS queries
java -jar $CLI_JAR -m ~/project/model/app.model --db postgresql graphql '{ rdbms { count(type: "RdbmsTable") } }'

# Verbose output for debugging
java -jar $CLI_JAR -m $MODEL -v graphql '{ esm { entities { fqn } } }'

# Extended idle timeout (1 hour)
java -jar $CLI_JAR -m $MODEL --idle-timeout 60 server status
```

---

## Commands

### graphql - Execute GraphQL Queries

Execute GraphQL queries against loaded JUDO models.

```
Usage: judo-model-cli graphql [OPTIONS] [QUERY]

Arguments:
  [QUERY]                     GraphQL query string

Options:
  -f, --file <file>           Read query from file
      --variables, --vars <json>  JSON string containing query variables
      --variables-file <file>     Read variables from JSON file
  -o, --operation <name>      Operation name (for multi-operation documents)
      --schema                Export GraphQL schema in SDL format
      --introspect            Run introspection query
  -h, --help                  Show help
```

**Use Cases:**

1. **Simple query**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql '{ esm { count(type: "EntityType") } }'
   ```

2. **Query from file**
   ```bash
   echo '{ esm { entities { fqn name } } }' > query.graphql
   java -jar $CLI_JAR -m $MODEL graphql -f query.graphql
   ```

3. **Query with variables**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql \
     '{ esm { get(fqn: $fqn) { name } } }' \
     --vars '{"fqn": "demo::entities::Customer"}'
   ```

4. **Export schema (SDL)**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql --schema > schema.graphql
   ```

5. **Standard introspection**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql '{ __schema { types { name } } }'
   java -jar $CLI_JAR -m $MODEL graphql --introspect
   ```

6. **Cross-model queries**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql '{
     esm { count(type: "EntityType") }
     psm { count(type: "EntityType") }
     rdbms { count(type: "RdbmsTable") }
   }'
   ```

7. **Pipe to jq**
   ```bash
   java -jar $CLI_JAR -m $MODEL graphql '{ esm { entities { fqn } } }' \
     | jq '.data.esm.entities[].fqn'
   ```

---

### query - Simple Query Syntax

Query models using simplified syntax (alternative to GraphQL).

```
Usage: judo-model-cli query [OPTIONS] <TARGET>

Arguments:
  <TARGET>                    Query target: model:package:Type or model:Type

Options:
  -s, --select <fields>       Comma-separated fields to select
  -w, --where <conditions>    Filter as key=value pairs
  -h, --help                  Show help
```

**Use Cases:**

1. **List all entities**
   ```bash
   java -jar $CLI_JAR -m $MODEL query esm:EntityType
   ```

2. **Select specific fields**
   ```bash
   java -jar $CLI_JAR -m $MODEL query esm:EntityType -s fqn,name,abstract
   ```

3. **Filter results**
   ```bash
   java -jar $CLI_JAR -m $MODEL query esm:EntityType -w abstract=true
   ```

4. **Query RDBMS tables**
   ```bash
   java -jar $CLI_JAR -m $MODEL query rdbms:RdbmsTable -s fqn,sqlName
   ```

---

### create - Create ESM Elements

Create new elements in the ESM model.

```
Usage: judo-model-cli create [OPTIONS]

Required Options:
  -t, --type <type>           Element type (EntityType, DataMember, EnumType, etc.)
  -n, --name <name>           Name of the new element
      --ns, --namespace <fqn> Namespace FQN where element will be created

Options:
  -s, --set <key=value>       Additional attributes (repeatable)
  -d, --description <text>    Description for the element
      --dry-run               Validate without creating
  -q, --quiet                 Only output the FQN (or error)
  -h, --help                  Show help
```

**Use Cases:**

1. **Create entity type**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t EntityType \
     -n Customer \
     --ns demo::entities
   ```

2. **Create abstract entity**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t EntityType \
     -n BaseEntity \
     --ns demo::entities \
     -s abstract=true
   ```

3. **Create data member**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t DataMember \
     -n email \
     --ns demo::entities::Customer \
     -s dataType=demo::types::String \
     -d "Customer email address"
   ```

4. **Create enum type**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t EnumerationType \
     -n Status \
     --ns demo::types
   ```

5. **Create enum member**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t EnumerationMember \
     -n ACTIVE \
     --ns demo::types::Status \
     -s ordinal=0
   ```

6. **Dry run validation**
   ```bash
   java -jar $CLI_JAR -m $MODEL create \
     -t EntityType \
     -n Test \
     --ns demo::entities \
     --dry-run
   ```

7. **Quiet mode for scripting**
   ```bash
   FQN=$(java -jar $CLI_JAR -m $MODEL create -t EntityType -n Foo --ns demo::entities -q)
   echo "Created: $FQN"
   ```

**Supported Types:**
- `EntityType`, `TransferObjectType`, `Package`
- `DataMember`, `OneWayRelationMember`, `TwoWayRelationMember`
- `Operation`, `Parameter`
- `EnumerationType`, `EnumerationMember`
- `NumericType`, `StringType`, `BooleanType`, `DateType`, `TimestampType`

---

### update - Update ESM Elements

Update existing elements in the ESM model.

```
Usage: judo-model-cli update [OPTIONS]

Required Options:
  -f, --fqn <fqn>             FQN of element to update

Options:
  -n, --name <name>           New name for the element
  -d, --description <text>    New description
  -s, --set <key=value>       Attributes to update (repeatable)
  -u, --unset <attr>          Attributes to clear/unset (repeatable)
      --dry-run               Validate without updating
  -q, --quiet                 Only output the FQN (or error)
  -h, --help                  Show help
```

**Use Cases:**

1. **Rename element**
   ```bash
   java -jar $CLI_JAR -m $MODEL update \
     -f "demo::entities::Customer" \
     -n "Client"
   ```

2. **Change description**
   ```bash
   java -jar $CLI_JAR -m $MODEL update \
     -f "demo::entities::Customer" \
     -d "Represents a client in the system"
   ```

3. **Set multiple attributes**
   ```bash
   java -jar $CLI_JAR -m $MODEL update \
     -f "demo::entities::Customer" \
     -s abstract=true \
     -s createable=false
   ```

4. **Clear/unset attribute**
   ```bash
   java -jar $CLI_JAR -m $MODEL update \
     -f "demo::entities::Customer" \
     -u description
   ```

5. **Dry run**
   ```bash
   java -jar $CLI_JAR -m $MODEL update \
     -f "demo::entities::Customer" \
     -n "NewName" \
     --dry-run
   ```

---

### delete - Delete ESM Elements

Delete elements from the ESM model.

```
Usage: judo-model-cli delete [OPTIONS]

Required Options:
  -f, --fqn <fqn>             FQN of element to delete

Options:
      --force                 Force deletion even if element is referenced
  -y, --yes                   Skip confirmation prompt
      --dry-run               Validate without deleting
  -q, --quiet                 Only output success/failure
  -h, --help                  Show help
```

**Use Cases:**

1. **Delete with confirmation**
   ```bash
   java -jar $CLI_JAR -m $MODEL delete \
     -f "demo::entities::Customer" \
     --yes
   ```

2. **Force delete (ignore references)**
   ```bash
   java -jar $CLI_JAR -m $MODEL delete \
     -f "demo::entities::Customer" \
     --force --yes
   ```

3. **Dry run (check what would be deleted)**
   ```bash
   java -jar $CLI_JAR -m $MODEL delete \
     -f "demo::entities::Customer" \
     --dry-run
   ```

4. **Quiet mode**
   ```bash
   java -jar $CLI_JAR -m $MODEL delete -f "demo::entities::Test" --yes -q && echo "Deleted"
   ```

---

### validate - Validate Models

Validate JUDO models for consistency and correctness.

```
Usage: judo-model-cli validate [OPTIONS]

Options:
      --model <type>          Model to validate (esm, psm, asm, rdbms, ui). Default: esm
  -a, --all                   Validate all loaded models
      --strict                Fail on warnings (not just errors)
  -q, --quiet                 Only show summary, not individual issues
      --designer-constraints  Validate designer constraints for ESM (default: true)
      --no-designer-constraints  Skip designer constraint validation
  -h, --help                  Show help
```

**Designer Constraints:**

Designer constraints are additional validation rules enforced by the JUDO Designer UI:
- EntityType relations cannot use AGGREGATION (only ASSOCIATION or COMPOSITION)
- EntityType members must use STORED or DERIVED (not TRANSIENT or MAPPED)
- EntityType operations cannot use MAPPED
- TransferObjectType relations cannot use COMPOSITION (only ASSOCIATION or AGGREGATION)
- TransferObjectType members cannot use STORED (only MAPPED, DERIVED, or TRANSIENT)
- TransferObjectType operations cannot use ABSTRACT
- TwoWayRelationMember can only exist in EntityType
- Unmapped TransferObjectType can only have STATIC operations

**Use Cases:**

1. **Validate ESM (default)**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate
   ```

2. **Validate specific model**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --model psm
   java -jar $CLI_JAR -m $MODEL validate --model rdbms
   ```

3. **Validate all models**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --all
   ```

4. **Strict mode (fail on warnings)**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --all --strict
   ```

5. **Quiet summary only**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --all -q
   ```

6. **Skip designer constraints (for programmatically created models)**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --no-designer-constraints
   ```

7. **Validate all with strict mode but skip designer constraints**
   ```bash
   java -jar $CLI_JAR -m $MODEL validate --all --strict --no-designer-constraints
   ```

---

### save - Save Model Changes

Save in-memory model changes to the original file.

```
Usage: judo-model-cli save [OPTIONS]

Options:
  -h, --help                  Show help
```

**Use Cases:**

1. **Save after mutations**
   ```bash
   java -jar $CLI_JAR -m $MODEL create -t EntityType -n Test --ns demo::entities
   java -jar $CLI_JAR -m $MODEL save
   ```

2. **Save in script**
   ```bash
   # Make multiple changes
   java -jar $CLI_JAR -m $MODEL create -t EntityType -n Order --ns demo::entities
   java -jar $CLI_JAR -m $MODEL create -t EntityType -n OrderLine --ns demo::entities

   # Validate
   java -jar $CLI_JAR -m $MODEL validate

   # Save all changes
   java -jar $CLI_JAR -m $MODEL save
   ```

---

### discard - Discard Changes

Discard unsaved changes and reload from the original file.

```
Usage: judo-model-cli discard [OPTIONS]

Options:
  -f, --force                 Skip confirmation prompt
  -h, --help                  Show help
```

**Use Cases:**

1. **Discard with confirmation**
   ```bash
   java -jar $CLI_JAR -m $MODEL discard --force
   ```

2. **Check then discard**
   ```bash
   # Check if dirty
   java -jar $CLI_JAR -m $MODEL server status --json | jq '.isDirty'

   # Discard if needed
   java -jar $CLI_JAR -m $MODEL discard --force
   ```

---

### server - Server Management

Manage the background server process.

```
Usage: judo-model-cli server [COMMAND]

Commands:
  status                      Show server and model status
  stop                        Stop the running server
  help                        Show help
```

#### server status

```
Usage: judo-model-cli server status [OPTIONS]

Options:
      --json                  Output as JSON
  -h, --help                  Show help
```

**Use Cases:**

1. **Human-readable status**
   ```bash
   java -jar $CLI_JAR -m $MODEL server status
   ```
   Output:
   ```
   Server Status
   =============

   Running:      true
   Port:         54321
   Model Path:   /home/user/project/model/app.model

   Unsaved Changes: YES
   Dirty File:      /home/user/project/model/.app.model.dirty
   ```

2. **JSON status (for scripting)**
   ```bash
   java -jar $CLI_JAR -m $MODEL server status --json
   ```
   Output:
   ```json
   {
     "running": true,
     "port": 54321,
     "modelPath": "/home/user/project/model/app.model",
     "isDirty": true,
     "dirtyFilePath": "/home/user/project/model/.app.model.dirty"
   }
   ```

3. **Check dirty state**
   ```bash
   java -jar $CLI_JAR -m $MODEL server status --json | jq '.isDirty'
   ```

#### server stop

```
Usage: judo-model-cli server stop [OPTIONS]

Options:
  -f, --force                 Stop even if there are unsaved changes
  -h, --help                  Show help
```

**Use Cases:**

1. **Stop server (checks for unsaved changes)**
   ```bash
   java -jar $CLI_JAR -m $MODEL server stop
   ```

2. **Force stop (ignores unsaved changes)**
   ```bash
   java -jar $CLI_JAR -m $MODEL server stop --force
   ```

---

## GraphQL Schema

### Available Models

```bash
# List loaded models
graphql '{ _models }'
# Output: ["esm", "psm", "asm", "rdbms", "ui"]
```

### Model Query Operations

Each model namespace supports:

| Operation | Description | Example |
|-----------|-------------|---------|
| `count(type)` | Count elements of type | `esm { count(type: "EntityType") }` |
| `list(type, limit, offset)` | List elements with pagination | `esm { list(type: "EntityType", limit: 10) { __fqn } }` |
| `get(fqn)` | Get single element by FQN | `esm { get(fqn: "demo::entities::Customer") { name } }` |

### ESM Mutations

```graphql
# Create
mutation {
  create(type: "EntityType", input: {
    name: "Customer"
    namespace: "demo::entities"
  }) {
    success fqn type message
  }
}

# Update
mutation {
  update(fqn: "demo::entities::Customer", input: {
    name: "Client"
  }) {
    success fqn type message
  }
}

# Delete
mutation {
  delete(fqn: "demo::entities::Customer", force: false) {
    success deletedFqn message
  }
}
```

### Transformation Tracing

```graphql
# Trace backward (find ESM source)
{
  trace {
    chain(fqn: "app.entities.Customer", modelType: "rdbms") {
      targetFqn
      targetModelType
      hops {
        modelType
        fqn
        rule
      }
    }
  }
}

# Trace forward (find derived elements)
{
  trace {
    fromEsm(fqn: "app::entities::Customer", targetModel: "rdbms") {
      sourceFqn
      derivedElements {
        fqn
        type
        rule
      }
    }
  }
}
```

---

## FQN Formats

| Model | Namespace Separator | Feature Separator | Example |
|-------|---------------------|-------------------|---------|
| ESM | `::` | `.` | `demo::entities::Customer.name` |
| PSM | `::` | `.` | `demo::entities::Customer.name` |
| ASM | `.` | `#` | `demo.entities.Customer#name` |
| RDBMS | `.` | `#` | `demo.entities.Customer` |
| UI | `.` | `#` | `demo.Customer.CustomerListPage` |

---

## Module Structure

```
judo-model-cli/
├── model-cli-api/           # Shared interfaces
│   ├── ModelSchema.java     # Core interface for model operations
│   ├── FqnResolver.java     # FQN resolution interface
│   └── ModelValidator.java  # Validation interface
│
├── model-cli-core/          # Implementation
│   ├── JudoModelClient.java # Thin client entry point
│   ├── JudoModelServer.java # Server daemon
│   ├── daemon/              # Session, persistence, file watcher
│   ├── graphql/             # Schema builder, mutations, tracing
│   └── commands/            # CLI commands
│
└── model-cli-standalone/    # Packages into standalone executable
```

---

## Documentation

- [WORKFLOW.md](./WORKFLOW.md) - Agent workflow guide and best practices
- [ARCHITECTURE.md](./ARCHITECTURE.md) - Technical design and implementation
- [AGENTS.md](./AGENTS.md) - Comprehensive project documentation

## License

See LICENSE.txt in the project root.
