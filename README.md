# JUDO Model CLI

[![Build Status](https://github.com/BlackBeltTechnology/judo-tatami/actions/workflows/build.yml/badge.svg)](https://github.com/BlackBeltTechnology/judo-tatami/actions/workflows/build.yml)

A powerful command-line interface for querying, modifying, and transforming JUDO models, providing:

- **GraphQL Queries** - Query any JUDO model (ESM, PSM, ASM, RDBMS, UI) using GraphQL
- **Model Mutations** - Create, update, and delete ESM elements with validation
- **Model Transformations** - Run the full transformation pipeline (ESM → PSM → ASM → RDBMS)
- **Cross-Model Tracing** - Trace elements across model transformations

## Features

### Query Engine
- **Unified GraphQL API** - Single schema for all JUDO models
- **Cross-Model Queries** - Query ESM, PSM, ASM, RDBMS, and UI in one session
- **Schema Introspection** - Export full GraphQL schema in SDL format
- **Variables Support** - Parameterized queries with JSON variables

### Model Mutations
- **CRUD Operations** - Create, update, delete ESM elements
- **GraphQL Translation** - Commands print their GraphQL mutations to help learn the API
- **Dry-Run Mode** - Validate changes without applying them
- **Dirty State Tracking** - Track unsaved changes with persistence
- **Save/Discard** - Persist or revert in-memory modifications

### Transformations
- **Full Pipeline** - ESM → PSM → ASM → RDBMS → Liquibase
- **Skip Flags** - Skip specific transformation steps
- **Parallel Execution** - Parallel transformations (default)
- **Custom Output** - Configurable output directory with `--model-dir`
- **Runtime Reload** - Load transformed models with `transform --load`, or from a custom directory with `discard --derived --from <dir>`; reset with `discard --derived`

### Architecture
- **Server Mode** - Fast startup with persistent server process
- **Auto-Discovery** - Automatically discovers models in standard layouts
- **File Watching** - Reloads models on external changes
- **Session Management** - Per-model sessions with state persistence

## Quick Start

### Query Models

```bash
# List all loaded models
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name loaded } }'

# Count entities in ESM
judo-cli -m ~/myproject/model/myproject.model graphql '{ esm { count(type: "EntityType") } }'

# List entity types with details
judo-cli -m ~/myproject/model/myproject.model graphql '{
  esm {
    entitytypes(limit: 10) {
      items { fqn name createable updateable }
      totalCount
    }
  }
}'
```

### Mutate Models

```bash
# Create a new entity type
judo-cli -m model.model create -t EntityType --ns demo::entities -n Customer

# Update an entity
judo-cli -m model.model update demo::entities::Customer --set createable=true

# Save changes to file
judo-cli -m model.model save

# Discard unsaved changes
judo-cli -m model.model discard --force
```

### Transform Models

```bash
# Full transformation pipeline
judo-cli -m model.model transform

# Skip specific transformations
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase

# Custom output directory
judo-cli -m model.model transform -o /tmp/generated-models

# Use specific database dialect
judo-cli -m model.model --db hsqldb transform
```

## Project Structure

```
judo-cli/
├── src/main/java/hu/blackbelt/judo/cli/
│   ├── JudoModelClient.java          # Thin CLI client (forwards to server)
│   ├── JudoModelServer.java          # Server process (holds models, executes commands)
│   ├── GenericModelSchema.java       # EMF-to-GraphQL schema generator
│   ├── commands/                     # Command implementations
│   │   ├── GraphqlCommand.java       # GraphQL query execution
│   │   ├── TransformCommand.java     # Model transformations
│   │   ├── CreateCommand.java        # Create ESM elements
│   │   ├── UpdateCommand.java        # Update ESM elements
│   │   ├── DeleteCommand.java        # Delete ESM elements
│   │   ├── SaveCommand.java          # Save to file
│   │   ├── DiscardCommand.java       # Discard changes
│   │   ├── ValidateCommand.java      # Model validation
│   │   ├── QueryCommand.java         # Simple query syntax
│   │   └── ServerCommand.java        # Server management
│   ├── server/                       # Server process management
│   │   ├── ServerManager.java        # Session/process management
│   │   ├── FileWatcher.java          # Model file watching
│   │   └── PersistenceThread.java    # Dirty state persistence
│   ├── graphql/                      # GraphQL implementation
│   │   ├── CrossModelSchema.java     # Unified schema builder
│   │   ├── EsmMutations.java         # ESM mutation handlers
│   │   ├── ModelSchemaRegistry.java  # Per-model schema registration
│   │   └── ModelTransformationTracer.java  # Cross-model tracing
│   └── util/                         # Utilities
│       ├── CommandUtils.java
│       ├── SessionMetadata.java
│       └── XmiIdTracer.java
├── docs/                             # Documentation
├── pom.xml
└── README.md
```

### Commands

| Command | Description |
|---------|-------------|
| `graphql` | Execute GraphQL queries against JUDO models |
| `query` | Simple query syntax (model:Type --select --where) |
| `create` | Create new ESM elements |
| `update` | Update existing ESM elements |
| `delete` | Delete ESM elements |
| `save` | Save in-memory changes to file |
| `discard` | Discard unsaved changes |
| `validate` | Validate models |
| `transform` | Run model transformations |
| `server` | Server management (status, stop) |

## Technology Stack

- **Java 21** - Target language
- **Maven 3.8+** - Build system
- **Picocli 4.7** - CLI framework with completion support
- **GraphQL Java 22** - GraphQL execution engine
- **Eclipse EMF** - Metamodel foundation
- **Jackson** - JSON processing
- **SLF4J/Logback** - Logging

## Documentation

Comprehensive documentation is available in the [docs/](docs/) directory:

### Documentation Hub

- **[Documentation Index](docs/index.md)** - Central navigation for all documentation

### User Guide

- **[Getting Started](docs/getting-started.md)** - Install and run your first command
- **[Core Concepts](docs/user-guide/core-concepts.md)** - Server architecture, model discovery
- **[GraphQL Queries](docs/user-guide/graphql-queries.md)** - Query syntax and patterns
- **[Model Mutations](docs/user-guide/model-mutations.md)** - Create, update, delete
- **[Transformations](docs/user-guide/transformations.md)** - Run the transformation pipeline

### Reference

- **[Command Reference](docs/commands/index.md)** - Complete command documentation
- **[Architecture](docs/architecture/overview.md)** - Technical design
- **[Installation](docs/installation.md)** - Setup and configuration
- **[Troubleshooting](docs/reference/troubleshooting.md)** - Common issues and solutions

## Installation

### Prerequisites

- Java 21 JDK (Zulu, Temurin, or Oracle)
- Maven 3.8+ (or use included wrapper)
- JUDO metamodel dependencies

### Building from Source

```bash
# Clone repository
git clone https://github.com/BlackBeltTechnology/judo-tatami.git
cd judo-tatami/judo-cli

# Build with Maven
mvn clean install

# The standalone JAR is created at:
# target/judo-cli-1.1.0-SNAPSHOT-standalone.jar
```

### Maven Dependency

For integration into Maven projects:

```xml
<dependency>
    <groupId>hu.blackbelt.judo.tatami</groupId>
    <artifactId>judo-cli</artifactId>
    <version>1.1.0-SNAPSHOT</version>
    <classifier>standalone</classifier>
</dependency>
```

### Setting Up an Alias

```bash
# Add to ~/.bashrc or ~/.zshrc
alias judo-cli='java -jar /path/to/judo-cli-1.1.0-SNAPSHOT-standalone.jar'

# Reload shell
source ~/.bashrc
```

## Usage Examples

### GraphQL Queries

```bash
# List available models
judo-cli -m model.model graphql '{ _models { name loaded } }'

# Query with introspection
judo-cli -m model.model graphql --schema > schema.graphql

# Read query from file
judo-cli -m model.model graphql -f query.graphql

# Query with variables
judo-cli -m model.model graphql --vars '{"limit": 5}' \
  '{ esm { entitytypes(limit: $limit) { items { fqn } } } }'
```

### Simple Query Syntax

```bash
# List all entity types
judo-cli -m model.model query esm EntityType

# Select specific fields
judo-cli -m model.model query esm EntityType --select fqn,name,createable

# Filter results
judo-cli -m model.model query esm EntityType --where name=Person

# Query RDBMS tables
judo-cli -m model.model query rdbms RdbmsTable --select fqn,sqlName

# Limit results
judo-cli -m model.model query esm EntityType --limit 10
```

### Model Mutations

```bash
# Create entity with attributes (prints GraphQL mutation)
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --set createable=true,updateable=true
# Output:
# GraphQL: mutation { create(input: { entityType: { container: "demo::entities", name: "Customer", createable: true, updateable: true } }) { success fqn type message } }

# Dry-run (validate only)
judo-cli -m model.model create -t EntityType --ns demo -n Test --dry-run

# Update multiple attributes (prints GraphQL mutation)
judo-cli -m model.model update demo::entities::Customer \
  --set createable=false \
  --set deleteable=true

# Delete with confirmation skip (prints GraphQL mutation)
judo-cli -m model.model delete demo::entities::Customer

# Suppress GraphQL output with --brief
judo-cli -m model.model create -t EntityType --ns demo -n Test --brief
```

### GraphQL Schema: FQN Format

Every EObject exposed by the GraphQL schema has a fully qualified name
(`fqn`). The CLI follows the same recursive `parent::name` convention
used elsewhere in judo-ng (the UI metamodel's
`NamedElement.getFQName()` and the ETL `fqName()` operation in
`judo-tatami-esm2ui`).

For a contained element, the FQN is recursively
`<parentFqn>::<effectiveName>`, bottoming out at a `NamespaceElement`
(Package, Model, EntityType, TransferObjectType) whose FQN is already
namespace-unique. The `effectiveName` is the result of the EClass's
no-arg `getName()` EOperation when one is declared
(genmodel-derived getter pattern — e.g. `DataColumn.getName()` returns
`dataFeature.member.name`), and the stored `name` EAttribute otherwise.

Worked example for ESM `ui::DataColumn`:

```
demo::entities::Currency::Currency_Table::code
   │           │         │         │             │
   │           │         │         │             └── derived from
   │           │         │         │                  dataFeature.member.name
   │           │         │         └── Tabular's stored name
   │           │         └── EntityType (NamespaceElement, FQN-unique)
   │           └── Package
   └── Model
```

The same shape applies to `RelationColumn`, `DataFilter`
(`...::codeFilter`), `DataField`, `ReferenceField`, `OperationForm`
(`...::<operationName>`), `TableOperation`, `Group`, `Container`,
`TransferObjectTable`, etc.

A few special cases keep their pre-existing slot-disambiguating form
because they share a containment slot with siblings of different kinds:

```
<operationFqn>/faults[<name>]               # Operation parameters
<measureFqn>.term[<unitName>]               # MeasureDefinitionTerm
<memberFqn>.inherited                       # InheritedDataFeatureReference et al.
```

`Tabular.columns` is a single-slot containment, so columns get the
recursive form rather than the bracketed one. The same applies to
`Tabular.filters`, `Tabular.rowOperations`, `Container.children`, etc.

Mutations accept and return this format consistently:

```bash
# Create a DataColumn (no `name` input — it's derived)
judo-cli -m model.model graphql '
  mutation { create(input: { dataColumn: {
    container: "demo::entities::Currency::Currency_Table",
    dataFeature: "demo::entities::Currency#someFeature",
    label: "Some Feature"
  } }) { fqn element { name label } } }
'
# response: { fqn: "demo::entities::Currency::Currency_Table::someFeature",
#             element: { name: "someFeature", label: "Some Feature" } }

# Rebind via update — fqn changes because the derived name changes
judo-cli -m model.model graphql '
  mutation { update(
    fqn: "demo::entities::Currency::Currency_Table::someFeature",
    input: { dataFeature: "demo::entities::Currency#anotherFeature" }
  ) { fqn element { name } } }
'
# response: { fqn: "...::Currency_Table::anotherFeature",
#             element: { name: "anotherFeature" } }
```

### Transformations

```bash
# Full pipeline with default output
judo-cli -m model.model transform

# Skip database-related transformations
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase

# Generate only PSM (skip everything after)
judo-cli -m model.model transform --skip psm2asm

# Validate after transformation
judo-cli -m model.model transform --validate

# Sequential execution (debugging)
judo-cli -m model.model transform --sequential

# Custom model directory for derived models
judo-cli -m model.model transform --model-dir /tmp/models

# Transform and reload from custom directory
judo-cli -m model.model transform -o /tmp/output
judo-cli -m model.model discard --force --all --from /tmp/output
```

### Server Management

```bash
# Check server status
judo-cli -m model.model server status

# Stop server
judo-cli -m model.model server stop

# Force stop (ignore unsaved changes)
judo-cli -m model.model server stop --force
```

## Model Path Convention

The CLI uses the **source ESM model** to discover the project layout:

```
myproject/
├── model/
│   └── myproject.model              ← Use this path (-m)
└── application/model/target/generated-resources/model/
    ├── myproject-psm.model          ← Auto-discovered
    ├── myproject-asm.model          ← Auto-discovered
    ├── myproject-rdbms_postgresql.model  ← Auto-discovered
    └── myproject-ui.model           ← Auto-discovered
```

**Important:** Always use the source model path, not the generated ESM path.

## Performance

### Server Architecture Benefits

| Operation | Cold Start | With Server |
|-----------|------------|-------------|
| Simple query | ~3-4s | ~0.1s |
| Complex query | ~4-5s | ~0.2s |
| Transformation | ~10-15s | ~8-12s |

### Memory Usage

- **Baseline:** ~100MB for CLI + models
- **Per Model:** ~10-50MB depending on size
- **Transformation:** ~200-500MB peak

## Troubleshooting

### Common Issues

#### Models Not Loading

**Problem:** Query returns empty or null

**Solution:** Check model path and build status:
```bash
# Verify model exists
ls -la ~/myproject/model/*.model

# Check derived models exist
ls -la ~/myproject/application/model/target/generated-resources/model/
```

#### Server Not Responding

**Problem:** Commands hang or timeout

**Solution:** Force restart server:
```bash
judo-cli -m model.model server stop --force
rm -rf ~/.judo/sessions/*
```

#### Unsaved Changes Warning

**Problem:** Cannot stop server due to dirty state

**Solution:** Save or discard changes:
```bash
judo-cli -m model.model save
# or
judo-cli -m model.model discard --force
```

### Debug Logging

Enable verbose output:
```bash
judo-cli -m model.model -v graphql '{ _models { name loaded } }'
```

## CI/CD Pipeline

The project uses GitHub Actions for continuous integration.

### Build Workflow

**Triggers:** Push to `develop`, PRs to `develop`/`master`

**Steps:**
1. Build with Maven and JDK 21
2. Run tests
3. Deploy to Nexus
4. Create release artifacts

### Deployment Targets

- **Maven:** https://nexus.judo.technology/repository/maven-judong-snapshots/

## Contributing

1. Fork the repository
2. Create a feature branch: `git checkout -b feature/my-feature`
3. Commit changes: `git commit -am 'Add new feature'`
4. Push to branch: `git push origin feature/my-feature`
5. Submit a pull request to `develop` branch

### Coding Standards

- Java 21 features encouraged
- Follow existing code style
- Add tests for new features
- Update documentation
- Use conventional commits: `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`

## License

Eclipse Public License 2.0 (EPL-2.0)

Copyright (c) 2018-2025 BlackBelt Technology

## Support

- **Issues:** https://github.com/BlackBeltTechnology/judo-tatami/issues
- **Email:** support@blackbelt.hu
- **Nexus:** https://nexus.judo.technology

## Related Projects

- [judo-meta-esm](https://github.com/BlackBeltTechnology/judo-meta-esm) - ESM metamodel
- [judo-meta-psm](https://github.com/BlackBeltTechnology/judo-meta-psm) - PSM metamodel
- [judo-tatami](https://github.com/BlackBeltTechnology/judo-tatami) - Model transformations
- [judo-cli-api](https://github.com/BlackBeltTechnology/judo-cli-api) - CLI API interfaces
- 
## Contributors

- BlackBelt Technology Team

## Releases

All releases are available at: https://github.com/BlackBeltTechnology/judo-tatami/releases

**Current Version:** 1.1.0-SNAPSHOT (in development)
