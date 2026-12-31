# Architecture Overview

**Navigation**: [Documentation Hub](../index.md) > Architecture

This document describes the internal architecture of the JUDO Model CLI.

## System Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                           JUDO Model CLI                             │
├─────────────────────────────────────────────────────────────────────┤
│                                                                      │
│  ┌──────────────────┐          ┌──────────────────────────────────┐ │
│  │  JudoModelClient │◄────────►│       JudoModelServer            │ │
│  │  (Thin Client)   │   IPC    │       (Server Process)           │ │
│  └──────────────────┘          │                                  │ │
│                                │  ┌────────────────────────────┐  │ │
│                                │  │     Model Registry         │  │ │
│                                │  │  ┌─────┐ ┌─────┐ ┌─────┐   │  │ │
│                                │  │  │ ESM │ │ PSM │ │ ASM │   │  │ │
│                                │  │  └─────┘ └─────┘ └─────┘   │  │ │
│                                │  │  ┌─────┐ ┌────┐            │  │ │
│                                │  │  │RDBMS│ │ UI │            │  │ │
│                                │  │  └─────┘ └────┘            │  │ │
│                                │  └────────────────────────────┘  │ │
│                                │                                  │ │
│                                │  ┌────────────────────────────┐  │ │
│                                │  │    GraphQL Engine          │  │ │
│                                │  │  - Schema Generation       │  │ │
│                                │  │  - Query Execution         │  │ │
│                                │  │  - Mutations               │  │ │
│                                │  └────────────────────────────┘  │ │
│                                │                                  │ │
│                                │  ┌────────────────────────────┐  │ │
│                                │  │   Transformation Engine    │  │ │
│                                │  │  - EsmDefaultWorkflow      │  │ │
│                                │  │  - Parallel Execution      │  │ │
│                                │  └────────────────────────────┘  │ │
│                                └──────────────────────────────────┘ │
│                                                                      │
└─────────────────────────────────────────────────────────────────────┘
```

## Components

### JudoModelClient

The thin client that users interact with:

- Parses command-line arguments
- Manages server lifecycle (start/stop)
- Forwards commands to server via IPC
- Displays results to user

**Key Classes:**
- `JudoModelClient.java` - Main entry point
- `commands/*.java` - Command definitions

### JudoModelServer

The server process that holds models and executes commands:

- Loads and caches models in memory
- Executes GraphQL queries
- Handles model mutations
- Runs transformations
- Manages dirty state

**Key Classes:**
- `JudoModelServer.java` - Server main class
- `server/ServerManager.java` - Session management
- `server/FileWatcher.java` - File change detection
- `server/PersistenceThread.java` - Dirty state persistence

### Model Registry

Manages loaded models:

- On-demand loading when model is first queried
- Model discovery from project layout
- Multi-dialect RDBMS support

**Supported Models:**
| Model | Source |
|-------|--------|
| ESM | Source model file |
| PSM | `target/generated-resources/model/*-psm.model` |
| ASM | `target/generated-resources/model/*-asm.model` |
| RDBMS | `target/generated-resources/model/*-rdbms_<dialect>.model` |
| UI | `target/generated-resources/model/*-ui.model` |

### GraphQL Engine

Provides unified GraphQL API:

- Schema generation from EMF models
- Query execution across all models
- Mutation support for ESM
- Cross-model tracing

**Key Classes:**
- `GenericModelSchema.java` - EMF to GraphQL schema
- `graphql/CrossModelSchema.java` - Unified schema builder
- `graphql/EsmMutations.java` - ESM mutation handlers
- `graphql/ModelTransformationTracer.java` - Cross-model tracing

### Transformation Engine

Runs the JUDO transformation pipeline:

- Integrates with judo-tatami-workflow
- Parallel execution support
- Skip flag handling
- Custom output directory

**Key Classes:**
- `commands/TransformCommand.java` - Transform command
- Uses `EsmDefaultWorkflow` from judo-tatami

## Communication Flow

### Query Execution

```
1. User runs: judo-cli -m model.model graphql '{ esm { count } }'
2. Client checks if server is running
3. If not, Client spawns Server process
4. Client sends query via IPC
5. Server executes GraphQL query against models
6. Server returns JSON result
7. Client displays result to user
```

### Mutation Flow

```
1. User runs: judo-cli -m model.model create -t EntityType ...
2. Client forwards to Server
3. Server modifies in-memory ESM model
4. Server marks model as dirty
5. Server creates .model.dirty file
6. Server returns success/error
7. User runs: save (persists) or discard (reverts)
```

## Session Management

### Session Structure

```
~/.judo/sessions/
└── <hash>/
    ├── metadata          # Session info (port, pid)
    └── socket            # IPC socket
```

### Session Lifecycle

1. **Creation**: On first command for a model path
2. **Hashing**: Path is hashed to create unique session ID
3. **Persistence**: Session survives client disconnects
4. **Timeout**: Idle sessions stop after 15 minutes
5. **Cleanup**: Session directory removed on stop

## Model Discovery

### Path Resolution

From source model path, the CLI derives:

```java
// Source: ~/myproject/model/myproject.model
File sourceModel = new File("~/myproject/model/myproject.model");

// Project root: ~/myproject/
File projectRoot = sourceModel.getParentFile().getParentFile();

// Generated models: ~/myproject/application/model/target/generated-resources/model/
File generatedDir = new File(projectRoot,
    "application/model/target/generated-resources/model/");

// Derived models
File psmModel = new File(generatedDir, "myproject-psm.model");
File asmModel = new File(generatedDir, "myproject-asm.model");
File rdbmsModel = new File(generatedDir, "myproject-rdbms_postgresql.model");
File uiModel = new File(generatedDir, "myproject-ui.model");
```

### On-Demand Model Loading

Derived models (PSM, ASM, RDBMS, UI) load on-demand when first queried:

```
Server Startup:
  └─ Load ESM (synchronous, ~0.5s)
  └─ Build GraphQL schema (uses metamodel structure, not model data)
  └─ Server ready and listening

Query for specific model (e.g., RDBMS):
  └─ Data fetcher calls get("rdbms")
     └─ triggerLazyLoad("rdbms") → loads model synchronously
  └─ Returns result

Subsequent queries for same model:
  └─ get("rdbms") → returns immediately (already loaded)
```

**Key Classes:**
- `ModelSchemaRegistry.java` - Manages on-demand loading
- `CrossModelSchema.java` - Builds schema from metamodel EPackages

### Model Loading States

Models can be in one of these states:

| State | Description |
|-------|-------------|
| `loaded` | Model is fully loaded and available for queries |
| `loading` | Model is currently being loaded in a background thread |
| `pending` | Model has a loader registered but loading hasn't started |
| `missing` | There is no file for the model |
| `failed` | The file of the model could not be read; it is read again when it has changed |
| `registered` | Model schema is registered (no loader, e.g., ESM) |

Check loading status with `server status`:
```bash
judo-cli -m model.model -v server status
```

Output:
```
Models:
  ✓ ASM (loaded)
  ✓ ESM (loaded)
  ⟳ PSM (loading)
  ✓ RDBMS (loaded)
  ✓ UI (loaded)
```

## GraphQL Schema Generation

### EMF to GraphQL Mapping

| EMF Concept | GraphQL Concept |
|-------------|-----------------|
| EClass | Object Type |
| EAttribute | Field (scalar) |
| EReference | Field (object/list) |
| EEnum | Enum Type |

### Generated Schema Structure

```graphql
type Query {
  _models: [Model!]!          # Requires subselection: { name }
  esm: EsmQuery
  psm: PsmQuery
  asm: AsmQuery
  rdbms: RdbmsQuery
  ui: UiQuery
  trace: TraceQuery
}

type EsmQuery {
  count(type: String!): Int
  list(type: String!, limit: Int, offset: Int, filter: String): [EsmElement]
  entitytypes(limit: Int, offset: Int): EntityTypeConnection
  # ... more type-specific fields
}
```

## Dirty State Management

### State Tracking

```java
// On mutation
model.setDirty(true);
dirtyFile = new File(modelDir, "." + modelName + ".dirty");
dirtyFile.createNewFile();

// On save
model.save();
model.setDirty(false);
dirtyFile.delete();

// On discard
model.reload();
model.setDirty(false);
dirtyFile.delete();
```

### Persistence

The `.model.dirty` file ensures dirty state survives:
- Server restarts
- System reboots
- Client disconnections

## Technology Stack

| Component | Technology |
|-----------|------------|
| CLI Framework | Picocli 4.7 |
| GraphQL | GraphQL Java 22 |
| Model Framework | Eclipse EMF |
| JSON | Jackson |
| Logging | SLF4J + Logback |
| Build | Maven |
| Standalone JAR | Maven Shade Plugin |

## See Also

- [Core Concepts](../user-guide/core-concepts.md) - User-facing architecture
- [Troubleshooting](../reference/troubleshooting.md) - Common issues

---

**Previous**: [server Command](../commands/server.md) | **Next**: [Troubleshooting](../reference/troubleshooting.md)
