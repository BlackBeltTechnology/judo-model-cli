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
- **Dry-Run Mode** - Validate changes without applying them
- **Dirty State Tracking** - Track unsaved changes with persistence
- **Save/Discard** - Persist or revert in-memory modifications

### Transformations
- **Full Pipeline** - ESM → PSM → ASM → RDBMS → Liquibase
- **Skip Flags** - Skip specific transformation steps
- **Parallel Execution** - Parallel transformations (default)
- **Custom Output** - Configurable output directory

### Architecture
- **Daemon Mode** - Fast startup with persistent server process
- **Auto-Discovery** - Automatically discovers models in standard layouts
- **File Watching** - Reloads models on external changes
- **Session Management** - Per-model sessions with state persistence

## Quick Start

### Query Models

```bash
# List all loaded models
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models }'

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
judo-cli -m model.model update -f demo::entities::Customer --set createable=true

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
│   ├── JudoModelServer.java          # Server daemon (holds models, executes commands)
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
│   ├── daemon/                       # Server process management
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
- **[Core Concepts](docs/user-guide/core-concepts.md)** - Daemon architecture, model discovery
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
judo-cli -m model.model graphql '{ _models }'

# Query with introspection
judo-cli -m model.model graphql --schema > schema.graphql

# Read query from file
judo-cli -m model.model graphql -f query.graphql

# Query with variables
judo-cli -m model.model graphql --vars '{"limit": 5}' \
  '{ esm { entitytypes(limit: $limit) { items { fqn } } } }'
```

### Simple Query Syntax

<<<<<<< HEAD
Query models using the format: `model:package:Type --select fields --where filters`

```bash
# Query ESM entities
judo-model-cli query esm:structure:EntityType --select fqn,name,createable

# Query with filter
judo-model-cli query esm:structure:EntityType --select fqn,name --where name=Address

# Query PSM (if built)
judo-model-cli query psm:structure:EntityType --select fqn,name

# Query RDBMS tables (if built)
judo-model-cli query rdbms:rdbms:RdbmsTable --select fqn,sqlName

# Count results only
judo-model-cli query esm:structure:EntityType --count
```

### GraphQL Interface

Execute GraphQL queries against all loaded models:

```bash
# Query ESM entities (default model)
judo-model-cli graphql "{ entities { fqn name createable } }"

# Query specific model with nested selection
judo-model-cli graphql "{ psm { entities { fqn name } } }"
judo-model-cli graphql "{ rdbms { tables { fqn sqlName } } }"
judo-model-cli graphql "{ ui { pages { fqn name } } }"

# Resolve by FQN
judo-model-cli graphql "{ resolve(fqn: \"demo::types::Person\") { fqn type attributes } }"

# List available models
judo-model-cli graphql "{ _models }"

# Introspection
judo-model-cli graphql --introspect

# From file
judo-model-cli graphql --file query.graphql

# With variables
judo-model-cli graphql --file query.graphql --variables '{"name": "Person"}'
```

#### GraphQL Mutations (ESM only)

```bash
# Create
judo-model-cli graphql "mutation { create(type: \"EntityType\", input: {name: \"Person\", namespace: \"demo::types\"}) { fqn } }"

# Update
judo-model-cli graphql "mutation { update(fqn: \"demo::types::Person\", input: {name: \"User\"}) { fqn } }"

# Delete
judo-model-cli graphql "mutation { delete(fqn: \"demo::types::Person\") { success message } }"
```

### ESM CRUD Commands

Convenience commands for common ESM operations:

```bash
# Create entity
judo-model-cli create --type EntityType --name Person --namespace demo::types
judo-model-cli create --type EntityType --name Address --namespace demo::types --set createable=true

# Update by FQN
judo-model-cli update --fqn "demo::types::Person" --set name=User
judo-model-cli update --fqn "demo::types::Person" --set createable=true,updateable=true

# Delete by FQN
judo-model-cli delete --fqn "demo::types::Person"
judo-model-cli delete --fqn "demo::types::Person" --force  # Delete even if referenced
```

### Common Options

```bash
# Enable verbose logging
judo-model-cli -v query esm:structure:EntityType

# Specify model path
judo-model-cli --model-path ./custom/model/path query ...

# Dry run (don't actually modify)
judo-model-cli create --type EntityType --name Test --namespace demo --dry-run

# Quiet mode (minimal output)
judo-model-cli delete --fqn "demo::Test" --quiet
```

## Model Loading

### Default Paths

- **Generated models**: `./application/model/target/generated-resources/model`
- **ESM source**: Auto-discovered from `./model/*.model`

### Model Availability

| Model | When Available |
|-------|----------------|
| ESM | Always (source model) |
| PSM | After `./judo.sh build-model` |
| ASM | After `./judo.sh build-model` |
| RDBMS | After `./judo.sh build-model` |
| UI | After `./judo.sh build-model` |

When querying a non-ESM model that's not available:

```
Error: PSM model not found. Please save your ESM model and run './judo.sh build-model' to generate derived models.
```

## Architecture

### Module Structure

```
judo-model-cli/
├── pom.xml
└── src/main/java/hu/blackbelt/judo/cli/
    ├── JudoModelCommand.java        # Main Picocli entry point
    ├── commands/
    │   ├── QueryCommand.java        # Simple query syntax
    │   ├── GraphqlCommand.java      # GraphQL interface
    │   ├── CreateCommand.java       # ESM create
    │   ├── UpdateCommand.java       # ESM update
    │   └── DeleteCommand.java       # ESM delete
    ├── mixins/
    │   └── LoggingMixin.java        # Verbose logging support
    ├── util/
    │   └── SessionMetadata.java     # Session file POJO
    ├── resolver/
    │   ├── FqnResolver.java         # FQN resolution interface
    │   └── FqnResolverRegistry.java # Registry for model resolvers
    ├── validation/
    │   ├── Validator.java           # Validation interface
    │   ├── ValidatorRegistry.java   # Registry for validators
    │   └── ModelValidationException.java
    ├── query/
    │   ├── SimpleQueryParser.java   # Parse query syntax
    │   └── QueryExecutor.java       # Execute queries
    └── graphql/
        ├── CrossModelSchema.java    # GraphQL schema builder
        └── EsmMutations.java        # ESM CRUD mutations
```

### Key Design Decisions

1. **ESM-Centric**: Only ESM supports CRUD; other models are read-only
2. **FQN-Only Interface**: Users never see xmi:id or XML internals
3. **Dual Interface**: Simple queries for quick lookups, GraphQL for complex operations
4. **JSON Output**: All output is JSON for easy parsing by tools and AI agents

## Implementing FqnResolvers

Each model type needs a manually implemented `FqnResolver`:

```java
public class EsmFqnResolver implements FqnResolver {
    private ResourceSet resourceSet;
    
    @Override
    public void bind(ResourceSet resourceSet) {
        this.resourceSet = resourceSet;
    }
    
    @Override
    public Optional<EObject> resolve(String fqn) {
        // Use EsmUtils.getNamespaceElementFQName() and similar
        // to resolve FQNs to EObjects
    }
    
    @Override
    public Optional<String> getFqn(EObject eObject) {
        // Use generated runtime code to compute FQN
    }
    
    @Override
    public Stream<String> getFqnCollection() {
        // Return stream of all FQNs in the model
    }
    
    @Override
    public String getModelType() {
        return "esm";
    }
    
    @Override
    public boolean isBound() {
        return resourceSet != null;
    }
    
    @Override
    public void unbind() {
        resourceSet = null;
    }
}
```

## Implementing Validator Adapters

Wrap existing validators with the common `Validator` interface:

```java
public class EsmValidatorAdapter implements Validator {
    private final EsmValidator delegate = new EsmValidator();
    
    @Override
    public void validate(Logger logger, Object model) throws ModelValidationException {
        try {
            delegate.validateEsm(logger, (EsmModel) model);
        } catch (Exception e) {
            throw new ModelValidationException("esm", e.getMessage(), e);
        }
    }
    
    @Override
    public String getModelType() {
        return "esm";
    }
}
```

## Dependencies

- Picocli 4.7.5 - CLI framework
- Jackson 2.15.3 - JSON processing
- GraphQL Java 21.3 - GraphQL execution
- SLF4J 2.0.9 + Logback 1.4.11 - Logging
- EMF 2.35.0 - Eclipse Modeling Framework

## License

See LICENSE.txt in the project root.
=======
```bash
# List all entity types
judo-cli -m model.model query esm:EntityType

# Select specific fields
judo-cli -m model.model query esm:EntityType --select fqn,name,createable

# Filter results
judo-cli -m model.model query esm:EntityType --where name=Person

# Query RDBMS tables
judo-cli -m model.model query rdbms:RdbmsTable --select fqn,sqlName
```

### Model Mutations

```bash
# Create entity with attributes
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --set createable=true,updateable=true

# Dry-run (validate only)
judo-cli -m model.model create -t EntityType --ns demo -n Test --dry-run

# Update multiple attributes
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=false \
  --set deleteable=true

# Delete with confirmation skip
judo-cli -m model.model delete -f demo::entities::Customer --yes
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

### Daemon Architecture Benefits

| Operation | Cold Start | With Daemon |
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
judo-cli -m model.model -v graphql '{ _models }'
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
- [judo-model-cli-api](https://github.com/BlackBeltTechnology/judo-model-cli-api) - CLI API interfaces
- [judo-zeta](https://github.com/BlackBeltTechnology/judo-zeta) - Validation framework

## Contributors

- BlackBelt Technology Team

## Releases

All releases are available at: https://github.com/BlackBeltTechnology/judo-tatami/releases

**Current Version:** 1.1.0-SNAPSHOT (in development)
>>>>>>> a959827 (JNG-6354 Add judo-cli module with transform command)
