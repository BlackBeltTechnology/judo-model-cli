# JUDO Model CLI - Project Documentation

## Project Overview

**Repository:** BlackBeltTechnology/judo-model-cli
**License:** Eclipse Public License 2.0 (EPL-2.0)
**Java Version:** 21
**Build System:** Maven 3.9.4+

This is a command-line interface for querying and modifying JUDO metamodels with:
1. **Unified CLI Architecture** - Single daemon-based CLI integrating all JUDO metamodels (ESM, PSM, ASM, RDBMS, UI)
2. **GraphQL Interface** - Type-safe queries across all models with clean, pipeable output
3. **Daemon Architecture** - Persistent in-memory server for fast repeated queries
4. **ModelSchema Integration** - Each metamodel provides FQN resolution, validation, and GraphQL operations via unified interfaces
5. **ESM Mutations** - Full CRUD operations on ESM models with automatic persistence

## Directory Structure

```
judo-model-cli/
├── model-cli-api/              # Shared interfaces
│   └── src/main/java/hu/blackbelt/judo/cli/api/
│       ├── ModelSchema.java    # Core interface for model operations
│       ├── FqnResolver.java    # FQN resolution interface
│       └── ModelValidator.java # Validation interface
│
├── model-cli-core/             # Implementation
│   └── src/main/java/hu/blackbelt/judo/cli/
│       ├── JudoModelClient.java      # Thin client entry point
│       ├── JudoModelServer.java      # Server daemon
│       ├── commands/                  # CLI commands
│       │   ├── GraphqlCommand.java   # GraphQL queries
│       │   ├── CreateCommand.java    # ESM creation
│       │   ├── UpdateCommand.java    # ESM updates
│       │   ├── DeleteCommand.java    # ESM deletion
│       │   ├── SaveCommand.java      # Persistence
│       │   ├── DiscardCommand.java   # Rollback
│       │   ├── ValidateCommand.java  # Validation
│       │   ├── ServerCommand.java    # Server management
│       │   └── QueryCommand.java     # Legacy queries
│       ├── graphql/                   # GraphQL layer
│       │   ├── CrossModelSchema.java          # Unified schema
│       │   ├── ModelSchemaRegistry.java       # Schema registry
│       │   ├── EsmMutations.java              # ESM mutations
│       │   └── ModelTransformationTracer.java # XMI ID tracing
│       ├── daemon/                    # Daemon infrastructure
│       │   ├── ServerManager.java           # Session management
│       │   ├── FileWatcher.java             # Model file watcher
│       │   ├── PersistenceThread.java       # Async saves
│       │   └── DerivedModelWatcher.java     # Derived model sync
│       └── util/
│           └── XmiIdTracer.java      # XMI ID parsing
│
└── pom.xml                     # Parent POM with dependency management
```

## Core Modules

### API Layer

| Module | Type | Purpose |
|--------|------|---------|
| `model-cli-api/` | jar | Shared interfaces for ModelSchema, FqnResolver, ModelValidator. Consumed by all metamodels for CLI integration. |

### Core Implementation

| Module | Type | Purpose |
|--------|------|---------|
| `model-cli-core/` | jar | Main CLI implementation with daemon, GraphQL, commands, and mutations. Produces standalone JAR. |

## Architecture

### Daemon Client-Server

**Client (JudoModelClient.java):**
- Thin entry point forwarding commands to server
- Auto-starts daemon if not running
- Dual-channel output handling:
  - `graphql.output` logger → `System.out` (clean JSON)
  - Other loggers → `LOG.info()` (timestamped signals)

**Server (JudoModelServer.java):**
- Persistent daemon holding models in memory
- Session management per model file (in `~/.judo/sessions/`)
- Socket communication with clients
- Pattern: `%logger|%msg%n` enables client-side routing
- Idle timeout (default: 30 min)

### ModelSchema Pattern

Each metamodel provides a `ModelSchema` implementation:

```java
public interface ModelSchema {
    Stream<OperationsEntry> getOperationsProviders();
    boolean isBound();
    void bind(ResourceSet resourceSet);
    void unbind();
    boolean isAvailable();
    boolean supportsMutations();
}
```

**Metamodel Implementations:**
- `EsmModelSchema` (judo-meta-esm)
- `PsmModelSchema` (judo-meta-psm)
- `AsmModelSchema` (judo-meta-asm)
- `RdbmsModelSchema` (judo-meta-rdbms)
- `UiModelSchema` (judo-meta-ui)

### Output Architecture

**Signal Messages** (progress, errors):
```
14:14:22.723 [main] INFO hu.blackbelt.judo.cli.JudoModelClient -- Loading asm model...
```
- Use: `LOG.info()`, `LOG.error()`, `LOG.debug()`
- Format: Logger name + timestamps
- Displayed on stderr

**Command Output** (GraphQL results):
```json
{
  "data": {
    "_models": ["asm", "esm", "psm", "rdbms", "ui"]
  }
}
```
- Use: `OUTPUT.info()` (dedicated logger `graphql.output`)
- Format: Clean JSON, no timestamps
- Pipeable to `jq` and other tools
- Displayed on stdout

## GraphQL Features

### Cross-Model Queries

```graphql
# Query multiple models in single request
{
  esm { count(type: "EntityType") }
  psm { count(type: "EntityType") }
  rdbms { count(type: "RdbmsTable") }
}
```

### Type-Specific Queries

Each model provides type-specific queries from `OperationsProvider`:

```graphql
# ESM entities
{ entities { fqn name } }

# PSM query with pagination
{ psm { entityTypes(limit: 10, offset: 0) { fqn } } }

# RDBMS tables
{ rdbms { tables { fqn } } }
```

### ESM Mutations

```graphql
mutation {
  create(type: "EntityType", input: {
    name: "Customer"
    namespace: "demo::entities"
  }) {
    success
    fqn
    message
  }
}
```

### Transformation Tracing

```graphql
{
  trace {
    chain(fqn: "demo.entities.Customer", modelType: "rdbms") {
      targetFqn
      hops {
        modelType
        xmiId
        fqn
        rule
      }
    }
  }
}
```

## Technology Stack

### Core Technologies
- **Eclipse Modeling Framework (EMF)** 2.38.0+ - Model foundation
- **GraphQL Java** 22.3 - GraphQL engine
- **Picocli** 4.7.6 - CLI framework
- **SLF4J/Logback** 1.7.36/1.2.13 - Logging with socket appenders

### Build & Runtime
- **Maven** 3.9.4+ with flatten plugin
- **Maven Shade** 3.6.0 - Standalone JAR
- **JUnit 5** - Testing

## Build Commands

```bash
# Build standalone JAR
mvn clean install

# Skip tests
mvn clean install -DskipTests

# Test specific command
java -jar model-cli-core/target/judo-model-cli-1.0.0-SNAPSHOT-standalone.jar --help
```

### Maven Profiles

| Profile | Purpose |
|---------|---------|
| `default` | Builds both api and core modules |
| `sign-artifacts` | GPG signing for releases |

## Session Management

**Session Files** (`~/.judo/sessions/{hash}/`):
```json
{
  "modelPath": "/path/to/model.model",
  "port": 12345,
  "pid": 67890,
  "startTime": 1734442123000
}
```

**Daemon Log**: `~/.judo/sessions/{hash}/daemon.log`

**Dirty Files**: Model mutations create `.{model}.dirty` alongside model file for crash recovery

## File Watching

**ESM Model Watcher:**
- Detects external changes to model file
- Prompts user to reload
- Discards in-memory changes if file changed

**Derived Model Watcher:**
- Monitors `application/model/target/generated-resources/model/`
- Auto-reloads PSM/ASM/RDBMS/UI when regenerated
- Lazy loading: models load on first GraphQL query

## Code Generation

Each metamodel generates its `ModelSchema` implementation via:
- **Template**: `emf-genmodel-generator/cli/ModelSchemaGenerator.xtend`
- **Workflow**: `model/src/workflow/generateModel.mwe2`
- **Output**: `model/src/main/java/.../cli/{Model}ModelSchema.java`

Generated files:
- `{Model}FqnResolverImpl.java` - FQN resolution
- `{Model}ValidatorImpl.java` - Validation
- `{Model}ModelSchema.java` - ModelSchema implementation (ESM, ASM, UI only - PSM/RDBMS share base implementation)

## FQN Formats

| Model | Example | Separator |
|-------|---------|-----------|
| ESM/PSM | `demo::entities::Customer.name` | `::` and `.` |
| ASM | `demo.entities.Customer#name` | `.` and `#` |
| RDBMS | `T_CUSTOMER#NAME` | `#` |
| UI | `demo::ui::CustomerForm` | `::` |

## Command Reference

### Server Management
```bash
server status [--json]     # Show server and dirty state
server stop [--force]      # Stop server gracefully
```

### GraphQL Queries
```bash
graphql '<query>'          # Execute GraphQL query
graphql --file query.graphql
graphql --schema           # Print schema
graphql --export-schema    # Export full SDL
graphql --introspect       # Run introspection query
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

## Development Patterns

### Adding New Commands

1. Extend `Callable<Integer>` and annotate with `@Command`
2. Access server: `JudoModelServer server = JudoModelServer.getInstance()`
3. Use `OUTPUT.info()` for results, `LOG.info()` for signals
4. Handle model lock: `server.getModelLock().lock()`

### Adding GraphQL Operations

1. Implement `OperationsProvider` in metamodel
2. Return via `ModelSchema.getOperationsProviders()`
3. Registry auto-discovers and builds GraphQL types

### Testing

```bash
# Unit tests
mvn test -f model-cli-core/pom.xml

# Integration test with rackinspect model
java -jar model-cli-core/target/judo-model-cli-*.jar \
  --model-path ~/rackinspect/model/rackinspect.model \
  graphql '{ _models }'
```

## Related Documentation

- [ARCHITECTURE.md](./ARCHITECTURE.md) - Detailed technical design and implementation decisions
- [TRACING.md](./TRACING.md) - Cross-model transformation tracing with XMI IDs
- [CHANGES.md](./CHANGES.md) - Change history and migration guides
- [README.md](./README.md) - Quick start and usage examples
