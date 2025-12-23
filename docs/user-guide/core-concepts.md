# Core Concepts

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Core Concepts

This guide covers the fundamental concepts of the JUDO Model CLI, including its architecture, model discovery, and session management.

## Daemon Architecture

The CLI uses a **client-server architecture** for optimal performance:

```
┌─────────────────┐       ┌─────────────────────────────────────┐
│  judo-cli       │       │  JudoModelServer (Daemon)           │
│  (Client)       │◄─────►│  - Holds models in memory           │
│                 │  IPC  │  - Executes commands                │
│  Thin wrapper   │       │  - Manages sessions                 │
│  Forwards cmds  │       │  - Watches for file changes         │
└─────────────────┘       └─────────────────────────────────────┘
```

### How It Works

1. **First Command**: When you run a CLI command, the client checks if a server is running
2. **Server Start**: If no server exists, one is spawned with your model loaded
3. **Command Execution**: The client forwards your command to the server via IPC
4. **Response**: The server executes the command and returns results
5. **Idle Timeout**: After 15 minutes of inactivity, the server shuts down

### Performance Benefits

| Operation | Cold Start | With Daemon |
|-----------|------------|-------------|
| Simple query | ~3-4s | ~0.1s |
| Complex query | ~4-5s | ~0.2s |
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
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models }'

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

### Lazy Loading

Models are loaded **on-demand**:

```bash
# Only ESM is loaded initially
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# PSM loaded when first queried
judo-cli -m model.model graphql '{ psm { count(type: "EntityType") } }'

# RDBMS loaded when first queried
judo-cli -m model.model graphql '{ rdbms { count(type: "RdbmsTable") } }'
```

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
| **esm** | Entity Structure Model - source domain model | `{ esm { count(type: "EntityType") } }` |
| **psm** | Platform Specific Model - derived from ESM | `{ psm { count(type: "EntityType") } }` |
| **asm** | Abstract Syntax Model - extends EMF Ecore | `{ asm { count(type: "EClass") } }` |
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
judo-cli -m model.model server status

# Output:
{
  "server": "running",
  "port": 54321,
  "models": ["esm", "psm", "asm", "rdbms", "ui"],
  "dirty": false,
  "uptime": "5m 32s"
}

# Stop server (fails if dirty)
judo-cli -m model.model server stop

# Force stop (ignores dirty state)
judo-cli -m model.model server stop --force
```

### Idle Timeout

Configure server idle timeout:

```bash
# Default: 15 minutes
judo-cli -m model.model graphql '{ _models }'

# Custom timeout: 60 minutes
judo-cli -m model.model --idle-timeout 60 graphql '{ _models }'

# Disable timeout (server runs indefinitely)
judo-cli -m model.model --idle-timeout 0 graphql '{ _models }'
```

## GraphQL Schema

The CLI generates a unified GraphQL schema from loaded models.

### Schema Structure

```graphql
type Query {
  _models: [String!]!       # List loaded model names
  esm: EsmQuery             # ESM model queries
  psm: PsmQuery             # PSM model queries
  asm: AsmQuery             # ASM model queries
  rdbms: RdbmsQuery         # RDBMS model queries
  ui: UiQuery               # UI model queries
  trace: TraceQuery         # Cross-model tracing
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
