# JUDO Model CLI - Architecture & Implementation Guide

## Table of Contents

1. [Overview](#overview)
2. [Model Path Guidance](#model-path-guidance)
3. [Architecture](#architecture)
4. [Session Management](#session-management)
5. [Dirty State & Persistence](#dirty-state--persistence)
6. [Model Loading](#model-loading)
7. [Concurrency Model](#concurrency-model)
8. [Sequence Diagrams](#sequence-diagrams)
9. [Edge Cases & Known Behaviors](#edge-cases--known-behaviors)
10. [API Reference](#api-reference)
11. [Troubleshooting](#troubleshooting)

---

## Overview

The JUDO Model CLI is a command-line tool for querying and mutating JUDO metamodels (ESM, PSM, ASM, RDBMS, UI). It uses a **client/server architecture** where:

- **Thin Client** (`JudoModelCli`): Discovers models, manages sessions, forwards commands
- **Server Process** (`JudoModelServer`): Holds models in memory, executes commands, manages state

### Key Features

- Cross-model GraphQL queries
- ESM CRUD mutations (create, update, delete)
- Crash recovery via dirty file persistence
- External file change detection
- On-demand loading of derived models
- Session isolation for parallel projects

---

## Model Path Guidance

### Source ESM vs Generated ESM

When using the CLI, it's critical to understand the difference between the **source ESM** and the **generated ESM**:

| Model Type | Location | Purpose |
|------------|----------|---------|
| **Source ESM** | `model/*.model` | Authoritative source edited by users |
| **Generated ESM** | `application/model/target/generated-resources/model/*-esm.model` | Derived during Maven build |

### Recommended Usage

**Always use the source ESM** (`model/*.model`) as the primary model path:

```bash
# Correct - use source ESM
java -jar $CLI_JAR -m ~/myproject/model/myapp.model server status

# Incorrect - avoid generated ESM
java -jar $CLI_JAR -m ~/myproject/application/model/target/.../myapp-esm.model server status
```

### Why Source ESM?

1. **Stable path**: Source ESM path doesn't change during builds
2. **Session persistence**: Session hash is based on model path; stable path = stable session
3. **Dirty file location**: Dirty files are stored next to the model; source directory is stable
4. **Build safety**: Maven rebuilds don't trigger file watcher reloads

### What Happens with Generated ESM

If you use the generated ESM path:
- **Session volatility**: Each Maven build creates new timestamps, potentially different content
- **File watcher issues**: Maven rebuilds trigger ENTRY_MODIFY events
- **Data loss risk**: Unsaved mutations are discarded when file watcher detects rebuild

### Derived Models

Regardless of which ESM you specify, derived models (PSM, ASM, RDBMS, UI) are **always** loaded from the generated resources directory:

```
Project Structure:
├── model/
│   └── myapp.model              ← Use this as --model-path
│
└── application/model/target/generated-resources/model/
    ├── myapp-esm.model          ← Generated (don't use directly)
    ├── myapp-psm.model          ← Loaded automatically
    ├── myapp-asm.model          ← Loaded automatically
    ├── myapp-rdbms_hsqldb.model ← Loaded automatically
    └── myapp-ui.model           ← Loaded automatically
```

### Path Derivation Logic

The CLI derives paths to other models using 2-level parent traversal from the ESM path:

```java
// Given: model/myapp.model
// Parent 1: ~/myproject/model/
// Parent 2: ~/myproject/
// Derived path: application/model/target/generated-resources/model/*-{type}.model
```

---

## Architecture

### Component Overview

```mermaid
flowchart TB
    subgraph Client["Thin Client"]
        JudoModelCli["JudoModelCli"]
    end

    subgraph Server["Server Process"]
        MainCommand["MainCommand"]
        ModelState["Model State<br/>• ESM (startup)<br/>• PSM (parallel)<br/>• ASM (parallel)<br/>• RDBMS (parallel)<br/>• UI (parallel)"]
        PersistThread["PersistenceThread"]
        FileWatcher["FileWatcher"]
        ModelLock["ModelLock"]
    end

    subgraph Storage["File System"]
        SessionFiles["~/.judo/sessions/{hash}/<br/>├─ session.json<br/>└─ server.log"]
        DirtyFile[".model.dirty<br/>(crash recovery)"]
        OriginalModel["original.model"]
    end

    JudoModelCli <-->|"TCP Socket<br/>localhost:*"| MainCommand
    JudoModelCli -->|manages| SessionFiles
    MainCommand --> ModelState
    MainCommand --> PersistThread
    MainCommand --> FileWatcher
    MainCommand --> ModelLock
    PersistThread -->|writes| DirtyFile
    FileWatcher -->|watches| OriginalModel
```

### Module Structure

```
model-cli/
├── model-cli-api/                    # Shared interfaces
│   └── src/main/java/.../api/
│       ├── ModelSchema.java          # Core interface for model operations
│       ├── FqnResolver.java          # FQN resolution interface
│       └── ModelValidator.java       # Validation interface
│
└── model-cli-core/                   # Implementation
    └── src/main/java/hu/blackbelt/judo/cli/
        ├── JudoModelCli.java         # Thin client entry point
        ├── JudoModelServer.java      # Server process
        │
        ├── server/
        │   ├── ServerManager.java    # Session lifecycle
        │   ├── PersistenceThread.java # Background dirty state persistence
        │   └── FileWatcher.java      # External file change detection
        │
        ├── graphql/
        │   ├── ModelSchemaRegistry.java  # Model registration & on-demand loading
        │   ├── CrossModelSchema.java     # Unified GraphQL schema
        │   └── EsmMutations.java         # Create/update/delete mutations
        │
        ├── commands/
        │   ├── QueryCommand.java     # Simple query syntax
        │   ├── GraphqlCommand.java   # Full GraphQL queries
        │   ├── CreateCommand.java    # Create ESM elements
        │   ├── UpdateCommand.java    # Update ESM elements
        │   ├── DeleteCommand.java    # Delete ESM elements
        │   ├── SaveCommand.java      # Persist to original file
        │   ├── DiscardCommand.java   # Reset to original file
        │   ├── ValidateCommand.java  # Model validation
        │   └── ServerCommand.java    # Server status/stop
        │
        └── util/
            └── SessionMetadata.java  # Session POJO
```

---

## Session Management

### Session Directory Structure

Sessions are stored in `~/.judo/sessions/{hash}/` where `hash = SHA256(modelPath).substring(0,8)`.

```
~/.judo/sessions/
└── a1b2c3d4/                    # Hash of model path
    ├── session.json             # Session metadata
    └── daemon.log               # Daemon output log
```

### Session Metadata (session.json)

```json
{
  "modelPath": "/path/to/project/model/app-esm.model",
  "port": 54321,
  "pid": 12345,
  "timestamp": 1702641234567
}
```

### Session Lifecycle

```mermaid
flowchart TD
    A[Client Request] --> B{Read session.json}
    B -->|File missing| C[Launch new daemon process]
    B -->|File exists| D{Check PID alive}
    D -->|PID dead| E[Cleanup stale session]
    E --> C
    D -->|PID alive| F[Send PING]
    F -->|No response| G[Cleanup + Launch new]
    F -->|PONG received| H[Use existing server]
    C --> I[Server Ready]
    G --> I
    H --> I
```

---

## Dirty State & Persistence

### Two-Level Dirty Tracking

1. **In-Memory Flag** (`AtomicBoolean isDirty`): Set immediately on mutation
2. **On-Disk File** (`.model.dirty`): Written by background thread every 500ms

### Dirty File Path Computation

```
Original:  /path/to/model/app-esm.model
Dirty:     /path/to/model/.app-esm.model.dirty
                          ^               ^
                          |               |
                    Hidden prefix    .dirty suffix
```

### Persistence Thread Behavior

```java
// Every 500ms:
if (isDirty.get()) {
    modelLock.lock();
    try {
        // Write current model state to .dirty file
        saveToFile(dirtyFilePath);
        isDirty.set(false);
    } finally {
        modelLock.unlock();
    }
}
```

### Crash Recovery

On server startup:
1. Check if `.model.dirty` exists
2. If yes: Load from dirty file instead of original
3. Log: "Found dirty file - recovering from: ..."
4. Set `recoveredFromDirty = true`

### External File Change Handling

When the original model file is modified externally (e.g., saved from Designer):
1. FileWatcher detects ENTRY_MODIFY event
2. Acquire model lock
3. Clear dirty flag
4. Delete .dirty file
5. Reload model from original file
6. Log warning: "Model reloaded. Unsaved changes were discarded."

---

## Model Loading

### ESM Loading (Always Loaded)

ESM is loaded immediately on server startup:
- Source: `model/*.model` or dirty file if recovering
- Validation: Disabled for speed (`validateModel(false)`)

### Derived Model On-Demand Loading

PSM, ASM, RDBMS, and UI models are loaded on demand (first query or trace that needs them), each
from the first directory with a matching file (`JudoModelServer.registerDerivedLoader`):

```
Order  Directory                                           Set by
────────────────────────────────────────────────────────────────────────────
1      customDerivedModelPath                              transform --load, discard --derived/--all --from
2      application/model/target/generated-resources/model  Maven build
3      application/model/target/cli-generated              transform
UI     application/frontend-react/model first, then 1-3
Suffix -psm.model  -asm.model  -rdbms_{db}.model  -ui.model
```

`derivedModelProblem(type)` explains a missing model (load error, or the directories searched);
trace errors use it. The `trace` field is always in the schema; the tracer calls
`ModelSchemaRegistry.ensureLoaded` for every model a trace touches.

### On-Demand Loading Flow

```
Server Startup:
  └─ Load ESM (synchronous, ~0.5s)
  └─ Build GraphQL schema (uses metamodel EPackages, not model data)
  └─ Server ready and listening

Query for specific model (e.g., RDBMS):
  └─ get("rdbms") triggers lazy load
     └─ triggerLazyLoad("rdbms") loads the model synchronously
  └─ Returns result

Subsequent queries for same model:
  └─ get("rdbms") returns immediately (model already loaded)
```

```java
// In ModelSchemaRegistry
public Optional<ModelSchema> get(String modelType) {
    String normalized = normalizeModelType(modelType);
    // Trigger lazy loading if needed
    triggerLazyLoad(normalized);
    // Wait for this specific model if loading is in progress
    awaitModel(normalized);
    return Optional.ofNullable(schemas.get(normalized));
}
```

---

## Concurrency Model

### Thread Safety Mechanisms

| Component | Thread Safety | Mechanism |
|-----------|---------------|-----------|
| `running` | AtomicBoolean | Server shutdown flag |
| `isDirty` | AtomicBoolean | Non-blocking dirty flag |
| `modelLock` | ReentrantLock | Shared across mutations & persistence |
| `schemaCache` | ConcurrentHashMap | Thread-safe schema caching |
| `loadingFutures` | ConcurrentHashMap | Track model loading CompletableFutures |
| Client handling | ExecutorService | Fixed thread pool (10 threads) |

### Lock Usage Patterns

#### Mutation Commands
```java
mainCommand.getModelLock().lock();
try {
    // Modify ESM model via GraphQL
    result = crossModelSchema.execute(mutation);
    mainCommand.markDirty();
} finally {
    mainCommand.getModelLock().unlock();
}
```

#### Persistence Thread
```java
// Only locks during actual file write
modelLock.lock();
try {
    saveToFile(dirtyFilePath);
    isDirty.set(false);
} finally {
    modelLock.unlock();
}
```

#### File Change Handler
```java
modelLock.lock();
try {
    persistenceThread.clearDirty();
    persistenceThread.deleteDirtyFile();
    loadEsmModel(modelPath);
} finally {
    modelLock.unlock();
}
```

### Read vs Write Operations

| Operation | Needs Lock | Reason |
|-----------|------------|--------|
| GraphQL Query | No | Read-only, EMF is thread-safe for reads |
| GraphQL Mutation | Yes | Modifies model state |
| Dirty File Write | Yes | Consistency during save |
| Model Reload | Yes | Complete state replacement |
| FQN Resolution | No | Read-only operation |

---

## Sequence Diagrams

### Dirty File Loading on Startup

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant MainCommand
    participant PersistThread as PersistenceThread
    participant FS as FileSystem

    Client->>MainCommand: launch server
    MainCommand->>FS: compute dirty path
    MainCommand->>FS: check exists(.model.dirty)

    alt Dirty file exists
        FS-->>MainCommand: YES
        Note over MainCommand: loadPath = dirtyPath<br/>recoveredFromDirty = true
    else No dirty file
        FS-->>MainCommand: NO
        Note over MainCommand: loadPath = originalPath
    end

    MainCommand->>FS: loadEsmModel(loadPath)
    FS-->>MainCommand: model content (XMI)
    MainCommand->>PersistThread: start()

    Note over PersistThread: Background loop<br/>every 500ms:<br/>if dirty: persist()

    MainCommand-->>Client: ready
```

### Parallel Access - Multiple Clients

```mermaid
sequenceDiagram
    autonumber
    participant A as Client A
    participant B as Client B
    participant MC as MainCommand
    participant Lock as modelLock
    participant PT as PersistThread

    Note over A,PT: === PARALLEL QUERIES (No Lock) ===

    par Query A
        A->>MC: query { entities }
    and Query B
        B->>MC: query { types }
    end

    Note over MC: Both queries execute in parallel<br/>No lock needed (read-only)

    MC-->>A: result A
    MC-->>B: result B

    Note over A,PT: === SERIALIZED MUTATIONS ===

    A->>MC: mutation create EntityType
    MC->>Lock: lock()
    Lock-->>MC: acquired

    B->>MC: mutation update
    MC->>Lock: tryLock()
    Lock-->>MC: BLOCKED (wait for A)

    Note over MC: Execute mutation A<br/>markDirty()

    MC->>Lock: unlock()
    MC-->>A: success A

    Lock-->>MC: acquired (B proceeds)

    Note over PT: 500ms tick
    PT->>Lock: tryLock()
    Lock-->>PT: BLOCKED (wait for B)

    Note over MC: Execute mutation B<br/>markDirty()

    MC->>Lock: unlock()
    MC-->>B: success B

    Lock-->>PT: acquired
    PT->>PT: persistDirty()
```

### External File Change During Mutation

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant MC as MainCommand
    participant Lock as modelLock
    participant FW as FileWatcher
    participant Designer

    Client->>MC: mutation create
    MC->>Lock: lock()
    Lock-->>MC: acquired

    Note over MC: executing mutation...

    Designer->>FW: save model (external)
    FW->>FW: ENTRY_MODIFY detected
    FW->>MC: onFileChanged()

    MC->>Lock: tryLock()
    Lock-->>MC: BLOCKED (wait for mutation)

    Note over MC: mutation done<br/>markDirty()

    MC->>Lock: unlock()
    MC-->>Client: success (mutation completed)

    Lock-->>MC: acquired (file change handler)

    rect rgb(255, 200, 200)
        Note over MC: clearDirty()<br/>deleteDirtyFile()<br/>reloadModel()
    end

    MC->>Lock: unlock()

    Note over Client,Designer: ⚠️ RESULT: Mutation was applied but then discarded<br/>when external change triggered reload.<br/>Client received "success" but change is LOST.
```

### Complete Model Lifecycle (Startup, Query, Mutation, Save, Discard)

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant MainCommand
    participant ModelLock
    participant PersistThread
    participant FileSystem

    Note over MainCommand,FileSystem: === SERVER STARTUP ===

    MainCommand->>FileSystem: Check .model.dirty exists?
    alt Dirty file exists (crash recovery)
        FileSystem-->>MainCommand: YES
        MainCommand->>FileSystem: Load from .model.dirty
        MainCommand->>MainCommand: recoveredFromDirty = true
    else No dirty file
        FileSystem-->>MainCommand: NO
        MainCommand->>FileSystem: Load from original.model
    end
    FileSystem-->>MainCommand: Model content (XMI)
    MainCommand->>MainCommand: Create ResourceSet
    MainCommand->>PersistThread: start()
    Note over PersistThread: Background loop<br/>every 500ms

    Note over Client,FileSystem: === QUERY FLOW (No Lock) ===

    Client->>MainCommand: graphql { esm { entities } }
    Note over MainCommand: No lock needed<br/>EMF is thread-safe for reads
    MainCommand->>MainCommand: Execute GraphQL query
    MainCommand-->>Client: JSON result

    Note over Client,FileSystem: === MUTATION FLOW ===

    Client->>MainCommand: mutation { create(...) }
    MainCommand->>ModelLock: lock()
    ModelLock-->>MainCommand: acquired
    MainCommand->>MainCommand: Execute mutation on ResourceSet
    MainCommand->>MainCommand: isDirty.set(true)
    MainCommand->>ModelLock: unlock()
    MainCommand-->>Client: { success: true }

    Note over PersistThread,FileSystem: === DIRTY FILE PERSISTENCE (Background) ===

    loop Every 500ms
        PersistThread->>PersistThread: Check isDirty?
        alt isDirty == true
            PersistThread->>ModelLock: lock()
            ModelLock-->>PersistThread: acquired
            PersistThread->>FileSystem: Write .model.dirty (XMI)
            FileSystem-->>PersistThread: OK
            PersistThread->>PersistThread: isDirty.set(false)
            PersistThread->>ModelLock: unlock()
        end
    end

    Note over Client,FileSystem: === SAVE FLOW ===

    Client->>MainCommand: save
    MainCommand->>ModelLock: lock()
    ModelLock-->>MainCommand: acquired
    MainCommand->>FileSystem: Write original.model (XMI)
    FileSystem-->>MainCommand: OK
    MainCommand->>FileSystem: Delete .model.dirty
    MainCommand->>MainCommand: isDirty.set(false)
    MainCommand->>ModelLock: unlock()
    MainCommand-->>Client: Saved successfully

    Note over Client,FileSystem: === DISCARD FLOW ===

    Client->>MainCommand: discard --force
    MainCommand->>ModelLock: lock()
    ModelLock-->>MainCommand: acquired
    MainCommand->>MainCommand: isDirty.set(false)
    MainCommand->>FileSystem: Delete .model.dirty
    MainCommand->>FileSystem: Load original.model
    FileSystem-->>MainCommand: Model content (XMI)
    MainCommand->>MainCommand: Replace ResourceSet contents
    MainCommand->>ModelLock: unlock()
    MainCommand-->>Client: Changes discarded
```

### Dirty State Transitions

```mermaid
stateDiagram-v2
    [*] --> Clean: Server Start (no dirty file)
    [*] --> Dirty: Server Start (dirty file exists)

    Clean --> Dirty: Mutation executed
    Dirty --> Dirty: More mutations
    Dirty --> Clean: save command
    Dirty --> Clean: discard command
    Dirty --> Clean: External file change detected

    Dirty --> DirtyPersisted: PersistThread writes .dirty file
    DirtyPersisted --> Dirty: More mutations
    DirtyPersisted --> Clean: save command
    DirtyPersisted --> Clean: discard command

    note right of Dirty: isDirty=true<br/>No .dirty file yet
    note right of DirtyPersisted: isDirty=false<br/>.dirty file on disk
    note right of Clean: isDirty=false<br/>No .dirty file
```

---

## Edge Cases & Known Behaviors

### Edge Case 1: Mutation Succeeds But Gets Discarded

**Scenario**: Client mutation completes successfully, but before the dirty file is written, an external file change triggers a model reload.

**Behavior**:
1. Client receives "success" response
2. External change detected
3. Model reloaded from original file
4. Client's mutation is lost

**Impact**: Data loss - client believes mutation succeeded but it's gone.

**Mitigation**:
- Users should avoid editing the same model in Designer and CLI simultaneously
- Future enhancement: Return warning if model was reloaded since last mutation

---

### Edge Case 2: Server Crash During Dirty Write

**Scenario**: Server crashes while `persistDirtyState()` is writing the .dirty file.

**Behavior**:
1. Partial or corrupted .dirty file on disk
2. On restart, server tries to load .dirty file
3. Load may fail with parse error

**Mitigation**:
- EMF's XMI writer is atomic (writes to temp file, then renames)
- If load fails, fall back to original file
- Future enhancement: Checksum validation

---

### Edge Case 3: Rapid Fire Mutations

**Scenario**: Multiple clients send mutations faster than the 500ms persistence interval.

**Behavior**:
1. All mutations execute sequentially (lock serialization)
2. `isDirty` flag set multiple times
3. Single persistence write captures all changes
4. Only one .dirty file write per 500ms cycle

**Impact**: Efficient - batches multiple mutations into single disk write.

---

### Edge Case 4: Client Disconnects Mid-Mutation

**Scenario**: TCP connection drops while mutation is executing.

**Behavior**:
1. Mutation continues to completion server-side
2. Client socket closed, output lost
3. Model state mutated and marked dirty
4. No response reaches client

**Impact**: Client doesn't know mutation succeeded. Model state is correct.

**Recommendation**: Use `server status` to check dirty state after disconnect.

---

### Edge Case 5: Stale Session File

**Scenario**: Session file exists but server process died without cleanup.

**Behavior**:
1. Client reads session.json
2. Checks if PID is alive - process dead
3. Cleans up stale session directory
4. Launches fresh server

**Impact**: Automatic recovery, 1-2 second delay.

---

### Edge Case 6: Multiple Projects Same Model Name

**Scenario**: Two projects with identically named models (e.g., both `app-esm.model`).

**Behavior**:
1. Session hash includes full absolute path
2. Different directories = different hashes
3. Completely isolated sessions

**Impact**: No conflict - works correctly.

---

### Edge Case 7: Model File Deleted

**Scenario**: Original model file deleted while server running.

**Behavior**:
1. FileWatcher may not detect deletion (only watches MODIFY/CREATE)
2. Server continues with in-memory model
3. Save command will create new file
4. Discard command will fail (file not found)

**Recommendation**: Stop server before deleting model files.

---

### Edge Case 8: Disk Full During Persist

**Scenario**: Disk runs out of space during .dirty file write.

**Behavior**:
1. EMF save throws IOException
2. Error logged: "Failed to persist dirty state"
3. `isDirty` remains true
4. Retry on next 500ms cycle
5. If disk stays full, data remains only in memory

**Impact**: Risk of data loss on crash if disk stays full.

---

### Edge Case 9: Concurrent File Change and Save

**Scenario**: User runs `save` command while Designer is also saving.

**Behavior**:
1. Both processes write to same file
2. Last writer wins
3. FileWatcher detects change after CLI save
4. Model reloaded from file (which may be Designer's version)

**Impact**: Unpredictable - race condition.

**Recommendation**: Coordinate saves, don't use both tools simultaneously.

---

### Edge Case 10: Long-Running Query During Mutation

**Scenario**: Complex GraphQL query is executing when mutation arrives.

**Behavior**:
1. Query runs without lock (read-only)
2. Mutation acquires lock, executes, releases
3. Query may see partially mutated state

**Impact**: Query results may be inconsistent if mutation happens mid-query.

**Note**: This is acceptable for CLI use case. Production systems would need snapshot isolation.

---

## API Reference

### Command-Line Interface

```bash
# Basic usage
judo-model-cli -m <model-path> <command> [options]

# Server management
judo-model-cli -m <model-path> server status
judo-model-cli -m <model-path> server stop [--force]

# Queries
judo-model-cli -m <model-path> query --select entities --limit 10
judo-model-cli -m <model-path> graphql '{ esm { entities { fqn name } } }'
judo-model-cli -m <model-path> graphql --file query.graphql

# Mutations (ESM only) — one EMF transaction each, through EsmUtils (DECISIONS [50], [51]).
# <fqn> = FQN | id:<xmi:id> | unique short name. See docs/commands/index.md.
judo-model-cli -m <model-path> create -t EntityType -n User --ns demo::types
judo-model-cli -m <model-path> create -t DataMember --ns demo::types::User --schema   # fields + valid values
judo-model-cli -m <model-path> update demo::types::User --set name=Person
judo-model-cli -m <model-path> update demo::types::Person --unset documentation --add superTypes=demo::types::Base
judo-model-cli -m <model-path> delete demo::types::Person [--cascade] [--dry-run]
judo-model-cli -m <model-path> fill demo::services::PersonView
judo-model-cli -m <model-path> update demo::services::PersonView::PersonView_Table --add feature --feature email --as filter
judo-model-cli -m <model-path> split demo::services::PersonView::PersonView_View_Edit --layout VERTICAL

# Positional create (insert at a specific position within the parent's containment list).
# Mutually-exclusive flags: --index <Int> | --before <FQN> | --after <FQN>. Default: append.
judo-model-cli -m <model-path> create -t Group -n contact --ns demo::Form --index 0

# Reorder within the parent (move) / change the parent (relocate)
judo-model-cli -m <model-path> move     demo::Form::email --index 2
judo-model-cli -m <model-path> relocate demo::Form::email --to demo::Form::contact

# State management
judo-model-cli -m <model-path> status
judo-model-cli -m <model-path> save                        # merges unsaved edits into the file (EMF Compare summary; no git)
judo-model-cli -m <model-path> discard [--force] [--all] [--derived [--from <dir>]]
judo-model-cli -m <model-path> validate [--skip esm2ui,transform]   # in-memory: ESM EVL + esm2ui/UI EVL + transform dry-run
```

### GraphQL Schema

```graphql
# Query structure
type Query {
  # Default ESM queries (shorthand)
  entities: [Entity]
  transferObjects: [TransferObject]

  # Model-specific queries
  esm: EsmQuery
  psm: PsmQuery
  asm: AsmQuery
  rdbms: RdbmsQuery
  ui: UiQuery

  # Cross-model
  _models: [String]
  resolve(fqn: String!, model: String): Element
}

# Mutations (ESM only)
type Mutation {
  create(input: EsmCreateInput!): EsmMutationResult
  update(fqn: String!, input: EsmUpdateInput!): EsmMutationResult
  delete(fqn: String!, cascade: Boolean = false, emptyPages: Boolean = false): EsmDeleteResult
  move(fqn: String!, input: MoveInput!): EsmMutationResult
  relocate(fqn: String!, input: RelocateInput!): EsmMutationResult
  fill(fqn: String!, pages: [String]): EsmMutationResult
  split(fqn: String!, layout: String!): EsmMutationResult
  place(fqn: String!, features: [String]!, as: String): EsmMutationResult
}
# A document with several mutations is ONE EsmEditingSession step: any failure rolls back all.
# Update inputs carry list ops: _unset: [..], _add: {f: [..]}, _remove: {..}, _clear: [..].

# Every <Type>CreateInput is a typed input object with the three optional
# positional fields: index, before, after (mutually exclusive at runtime).
input MoveInput {
  index:  Int     # 0-based target index in the parent's containment list
  before: String  # FQN of an existing sibling — move immediately before it
  after:  String  # FQN of an existing sibling — move immediately after it
}

type EsmMutationResult {
  success: Boolean!
  fqn:     String
  type:    String
  message: String
  element: EsmElement
  index:   Int     # 0-based position within the parent's containment list
}
```

#### Order semantics

Every multi-valued containment in the ESM metamodel defaults to
`ordered="true"`. Downstream consumers (`judo-tatami-esm2psm` ETL files
and `judo-ui-react-template` `.hbs` templates) iterate those lists in
declaration order **without re-sorting**, so the position of a child in
its parent directly controls form layout, DataGrid column order, drawer
navigation order, and even enum ordinal API contracts.

The `move` mutation and the positional inputs to `create` are the
user-visible authoring surface for this; `relocate` changes the parent.
Both run through EsmUtils (`move`, `relocate`) and keep the xmi:id and
inbound references. Position validation rules:

- Exactly one of `index`/`before`/`after` may be supplied. Otherwise:
  `"Container position is ambiguous: only one of index/before/after may be set"`.
- `before`/`after` must resolve to a sibling under the same parent
  containment reference, otherwise: `"Sibling not found in container: <fqn>"`.
- `index` must be in `[0, list.size()]`, otherwise: `"Index out of bounds: <index> (size=<size>)"`.
- Positional inputs on a single-valued containment ref: `"Position not applicable for single-valued containment: <refName>"`.
- `relocate` rejects a target that does not accept the element type, and a
  target inside the element itself.

`moveUp`/`moveDown` were removed (add-model-authoring-wizards, Slice 6):
they were ±1 sugar over `move(fqn, {index})`. See
`docs/commands/migration-authoring.md`.

**Migration note** — `update`'s `input` argument is now the typed
`EsmUpdateInput!` rather than `JSON!`. Clients that previously sent
unknown keys (e.g. an accidental `position: 0`) will now receive a
GraphQL validation error rather than the prior silent drop. Strip
unsupported keys from the input.
```

### ModelSchema Interface

```java
public interface ModelSchema {
    String getModelType();
    void bind(ResourceSet resourceSet);
    void unbind();
    boolean isBound();
    Optional<EObject> resolve(String fqn);
    Optional<String> getFqn(EObject eObject);
    Stream<String> getFqnCollection();
    Stream<String> findByPattern(String pattern);
    ValidationResult validate(Logger logger);
    Stream<OperationsEntry> getOperationsProviders();
}
```

---

## Troubleshooting

### Server Won't Start

```bash
# Check for stale session
ls -la ~/.judo/sessions/

# Force cleanup
rm -rf ~/.judo/sessions/*

# Check port availability
lsof -i :54321
```

### Lost Mutations

```bash
# Check dirty state
judo-model-cli -m <model-path> server status

# Look for dirty file
ls -la /path/to/model/.*.dirty

# Force persist
judo-model-cli -m <model-path> save
```

### Model Not Loading

```bash
# Enable verbose logging
judo-model-cli -m <model-path> -v server status

# Check model file exists
ls -la /path/to/model/*.model

# Validate model
judo-model-cli -m <model-path> validate --strict
```

### Performance Issues

```bash
# Check loaded models
judo-model-cli -m <model-path> graphql '{ _models { name loaded } }'

# Large models: increase JVM heap
JAVA_OPTS="-Xmx4g" judo-model-cli -m <model-path> ...
```

---

## Test Results & Validated Behaviors

This section documents test results for edge cases. Tests last run: 2024-12-15.

### Test: Server Auto-Start (PASS)

```
Command: server status (with no server running)
Result: Server auto-starts, binds to random port, status shows running
Observation: Server starts in ~2-3 seconds
```

### Test: Dirty State Tracking (PASS)

```
Step 1: Create entity via mutation
Step 2: Check server status
Result: "Unsaved Changes: YES"
        Dirty file created at: .demo-esm.model.dirty

Observation: Dirty flag set immediately, dirty file written within 500ms
```

### Test: Discard Functionality (PASS)

```
Step 1: Create entity via mutation
Step 2: Run discard --force
Step 3: Query for created entity
Result: Entity no longer exists, dirty state cleared, dirty file deleted
```

### Test: External File Change Detection (PASS - DATA LOSS CONFIRMED)

```
Step 1: Create entity via mutation → success
Step 2: Verify dirty state → YES
Step 3: Touch original model file
Step 4: Wait 2 seconds for file watcher
Step 5: Check dirty state → NO (reverted)
Step 6: Query for entity → NULL (entity lost)

CRITICAL FINDING: External file changes cause mutation data loss.
The client received "success" but the mutation was discarded.

Recommendation: Users should not edit models in Designer and CLI simultaneously.
```

### Test: Concurrent Mutations (PASS)

```
Step 1: Launch 3 parallel mutations creating different entities
Step 2: Wait for all to complete
Step 3: Verify all 3 entities exist
Result: All 3 entities created successfully

Observation: Mutations are serialized via ReentrantLock.
No data corruption or lost mutations from concurrency.
```

### Test: Crash Recovery (PASS)

```
Step 1: Create mutation → dirty file created
Step 2: Server detects dirty file on startup → loads from dirty file
Step 3: Model state includes unsaved changes

Observation: Crash recovery works correctly.
```

### Test: GraphQL Query Performance (PASS)

```
Query: { esm { entityTypes: count(type: "EntityType") } }
Result: 59 entities counted in <1s
Query: { _models { name loaded } }
Result: All 5 models available: esm, psm, asm, rdbms, ui
```

### Known Issue: Validation Warnings During Mutation

When creating new EntityTypes without full configuration, ESM validation shows warnings:
```
[ERROR] EntityTypeHasMapping: Entity type: {name} must have mapping
```

This is expected - the entity is created but needs additional configuration.
Mutations succeed despite validation warnings (warnings are informational).

---

## For AI Agents

### Key Implementation Details

1. **Lock Scope**: Model lock only protects mutations and persistence, not queries
2. **Dirty Flag**: AtomicBoolean for lock-free check, actual persist holds lock
3. **On-Demand Loading**: Derived models load on first query for that specific model
4. **Session Hash**: First 8 chars of SHA256 of absolute model path
5. **Persistence Interval**: 500ms polling, configurable via constructor

### Critical Paths

1. **Mutation Path**: Lock → Execute → MarkDirty → Unlock
2. **Persist Path**: (async) Check dirty → Lock → Save → ClearDirty → Unlock
3. **Reload Path**: Lock → ClearDirty → DeleteDirtyFile → LoadModel → Unlock

### Thread Safety Guarantees

- Queries are always safe (no lock needed)
- Mutations are serialized (exclusive lock)
- Persistence is serialized with mutations
- File watcher callbacks hold lock during reload

### Extension Points

1. `ModelSchema`: Implement for new model types
2. `FqnResolver`: Custom FQN computation
3. `ModelValidator`: Custom validation rules
4. `FileWatcher.FileChangeCallback`: Custom change handling
