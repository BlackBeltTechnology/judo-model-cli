# Core Concepts

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Core Concepts

This guide covers the fundamental concepts of the JUDO Model CLI, including its architecture, model discovery, and session management.

## Server Architecture

The CLI uses a **client-server architecture** for optimal performance:

```
┌─────────────────┐       ┌─────────────────────────────────────┐
│  judo-cli       │       │  JudoModelServer (Server)           │
│  (Client)       │◄─────►│  - Holds models in memory           │
│                 │  IPC  │  - Executes commands                │
│  Thin wrapper   │       │  - Manages sessions                 │
│  Forwards cmds  │       │  - Watches for file changes         │
└─────────────────┘       └─────────────────────────────────────┘
```

### How It Works

1. **First Command**: When you run a CLI command, the client checks if a server is running
2. **Eager Socket Start**: If no server exists, one is spawned immediately with socket open
3. **Lazy Model Loading**: ESM loads quickly (~0.5s), other models load on-demand when queried
4. **Command Execution**: The client forwards your command to the server via IPC
5. **Model Waiting**: Commands wait for required models to be ready before executing
6. **Idle Timeout**: After 15 minutes of inactivity, the server shuts down

### Eager Socket Architecture

The server uses **eager socket, lazy models** for fast startup:

```
Client Request → Server Socket Ready → Models Load in Background
                       ↓                        ↓
                 PING responds            Commands wait for
                 immediately             models if needed
```

- Server opens socket BEFORE loading models
- Client can connect immediately
- Commands that need models wait on a CountDownLatch
- `server status` and `--help` work even during model loading

### Performance Benefits

| Operation | Cold Start | With Server |
|-----------|------------|-------------|
| Simple ESM query | ~2s | ~0.1s |
| PSM/ASM query (first) | varies | ~0.5s + model load |
| Complex query | ~2-3s | ~0.2s |
| Transformation | ~10-15s | ~8-12s |

### Session Isolation

Each model path gets its own server instance:

```
~/.judo/sessions/
├── abc123def/     # Session for ~/project-a/model/project-a.model
│   └── metadata
└── xyz789uvw/     # Session for ~/project-b/model/project-b.model
    └── metadata
```

## Model Discovery

The CLI uses **intelligent model discovery** based on the source ESM model path.

### Source Model Path

Always use the **source ESM model** (not the generated ESM):

```bash
# Correct - source model
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'

# Incorrect - generated ESM (gets overwritten during builds!)
judo-cli -m ~/myproject/application/model/target/.../myproject-esm.model ...
```

### Project Layout Discovery

From the source model path, the CLI derives the project root and locates derived models:

```
myproject/                                    ← Project Root
├── model/
│   └── myproject.model                       ← Source ESM (use with -m)
└── application/model/target/generated-resources/model/
    ├── myproject-esm.model                   ← Generated ESM
    ├── myproject-psm.model                   ← Auto-discovered
    ├── myproject-asm.model                   ← Auto-discovered
    ├── myproject-rdbms_postgresql.model      ← Auto-discovered
    └── myproject-ui.model                    ← Auto-discovered
```

### On-Demand Model Loading

Derived models load **on-demand** when first queried:

1. **ESM loads at server startup** (~0.5s)
2. **Other models load when first queried** (PSM, ASM, RDBMS, UI)
3. **Subsequent queries for same model are instant**

```bash
# ESM query returns immediately (ESM already loaded at startup)
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# RDBMS query triggers loading of RDBMS model on first access
judo-cli -m model.model graphql '{ rdbms { count(type: "RdbmsTable") } }'
```

### Model Loading States

Check which models are loaded using `server status`:

```bash
judo-cli -m model.model -v server status
```

Output:
```
Server Status
=============

Running:      true
Port:         36883
Model Path:   /home/user/project/model/project.model
Model State:  ready

Unsaved Changes: no
Dirty File:      /home/user/project/model/.project.model.dirty

Models:
  ✓ ESM (loaded)
  ○ ASM (pending)
  ○ PSM (pending)
  ○ RDBMS (pending)
  ○ UI (pending)
```

**Overall Server State** (Model State field):

| State | Description |
|-------|-------------|
| `initializing` | Server starting up |
| `loading` | Models are loading |
| `ready` | All requested models loaded |
| `error` | Model loading failed |

**Per-Model Status**:

| Icon | Status | Description |
|------|--------|-------------|
| ✓ | `loaded` | Model is fully loaded and available |
| ⟳ | `loading` | Model is loading in background |
| ○ | `pending` | Loading hasn't started yet |
| ✗ | `missing` | There is no file for the model |
| ✗ | `failed` | The file could not be read |
| ? | `registered` | Schema registered (no loader) |

### Database Dialect

The `--db` flag specifies which RDBMS dialect to load:

```bash
# Load PostgreSQL RDBMS model (default)
judo-cli -m model.model --db postgresql graphql '{ rdbms { count(type: "RdbmsTable") } }'

# Load HSQLDB RDBMS model
judo-cli -m model.model --db hsqldb graphql '{ rdbms { count(type: "RdbmsTable") } }'
```

## Available Models

The CLI can query five JUDO model types:

| Model | Description | Example Query |
|-------|-------------|---------------|
| **esm** | Editor Specific Model - source domain model | `{ esm { count(type: "EntityType") } }` |
| **psm** | Platform Specific Model - derived from ESM | `{ psm { count(type: "EntityType") } }` |
| **asm** | Architecture Specific Model - extends EMF Ecore | `{ asm { count(type: "EClass") } }` |
| **rdbms** | Database schema model | `{ rdbms { count(type: "RdbmsTable") } }` |
| **ui** | User interface model | `{ ui { count(type: "PageDefinition") } }` |

## Dirty State Management

When you modify the ESM model, changes are tracked as **dirty state**:

### How Dirty State Works

1. **Mutation**: Create/update/delete operations modify the in-memory model
2. **Dirty Flag**: A `.model.dirty` file is created next to the source model
3. **Persistence**: The dirty file survives server restarts
4. **Resolution**: Either `save` (persist) or `discard` (revert)

### Dirty State Commands

```bash
# Check if model is dirty
judo-cli -m model.model server status

# Save changes to file
judo-cli -m model.model save

# Discard changes (revert to file)
judo-cli -m model.model discard --force
```

### Dirty File Location

```
myproject/model/
├── myproject.model           # Original model
└── .myproject.model.dirty    # Dirty state indicator (if modified)
```

## File Watching

The server watches for external changes to the model file:

### How It Works

1. **External Modification**: Another process modifies the model file
2. **Detection**: The file watcher detects the change
3. **Reload Prompt**: Server prompts about reload (if dirty state exists)
4. **Auto-Reload**: If no dirty state, model is automatically reloaded

### Conflict Resolution

If you have unsaved changes and the file changes externally:

```bash
# Option 1: Keep your changes
judo-cli -m model.model save

# Option 2: Discard your changes, use file version
judo-cli -m model.model discard --force
```

## Session Management

### Session Lifecycle

1. **Creation**: First command for a model path creates a session
2. **Persistence**: Sessions survive client disconnections
3. **Timeout**: Idle sessions are cleaned up after 15 minutes
4. **Termination**: `server stop` explicitly ends the session

### Managing Sessions

```bash
# Check server status
judo-cli -m model.model -v server status
```

Output:
```
Server Status
=============

Running:      true
Port:         36883
Model Path:   /home/user/project/model/project.model

Unsaved Changes: no
Dirty File:      /home/user/project/model/.project.model.dirty

Models:
  ✓ ASM (loaded)
  ✓ ESM (loaded)
  ✓ PSM (loaded)
  ✓ RDBMS (loaded)
  ✓ UI (loaded)
```

```bash
# Stop server (fails if dirty)
judo-cli -m model.model server stop

# Force stop (ignores dirty state)
judo-cli -m model.model server stop --force
```

### Idle Timeout

Configure server idle timeout:

```bash
# Default: 15 minutes
judo-cli -m model.model graphql '{ _models { name } }'

# Custom timeout: 60 minutes
judo-cli -m model.model --idle-timeout 60 graphql '{ _models { name } }'

# Disable timeout (server runs indefinitely)
judo-cli -m model.model --idle-timeout 0 graphql '{ _models { name } }'
```

## GraphQL Schema

The CLI generates a unified GraphQL schema from loaded models.

### Schema Structure

```graphql
type Query {
  _models: [Model!]!        # List loaded models
  esm: EsmQuery             # ESM model queries
  psm: PsmQuery             # PSM model queries
  asm: AsmQuery             # ASM model queries
  rdbms: RdbmsQuery         # RDBMS model queries
  ui: UiQuery               # UI model queries
  trace: TraceQuery         # Cross-model tracing
}

type Model {
  name: String!             # Model name (esm, psm, asm, rdbms, ui)
  loaded: Boolean!          # Whether the model is currently loaded
}
```

### Export Schema

```bash
# Export full GraphQL schema
judo-cli -m model.model graphql --schema > schema.graphql
```

### Introspection

```bash
# Run introspection query
judo-cli -m model.model graphql --introspect
```

## Next Steps

- **[GraphQL Queries](graphql-queries.md)** - Learn query syntax and patterns
- **[Model Mutations](model-mutations.md)** - Create, update, delete elements
- **[Command Reference](../commands/graphql.md)** - Complete command documentation

---

**Previous**: [Getting Started](../getting-started.md) | **Next**: [GraphQL Queries](graphql-queries.md)
