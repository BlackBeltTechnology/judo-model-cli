# CLI Test Suite

Abstract test cases for the JUDO Model CLI. Tests describe **what** to verify, not exact commands.

## Architecture Overview

The JUDO Model CLI uses a **daemon client-server architecture**:

- **Thin Client** (`JudoModelClient`): Entry point that auto-starts server, forwards commands
- **Daemon Server** (`JudoModelServer`): Persistent process holding models in memory
- **Session Management**: Metadata stored in `~/.judo/sessions/{hash}/`
- **GraphQL Interface**: Unified query language for all JUDO models (ESM, PSM, ASM, RDBMS, UI)
- **Lazy Loading**: Models load on-demand when first queried
- **File Watching**: Detects external changes and auto-reloads derived models
- **Dirty State**: Tracks unsaved changes with crash recovery via `.dirty` files

## Key Features

- **Model Auto-Discovery**: Discovers model file from `./model/` directory
- **Cross-Model Queries**: Query multiple models in single GraphQL request
- **ESM Mutations**: Create, update, delete entities with validation
- **Validation**: `validate` command with `--strict` and `--quiet` modes
- **Schema Export**: GraphQL schema introspection and SDL export
- **Idle Timeout**: Configurable auto-shutdown after inactivity (default: 15 minutes)
- **Database Provider**: Select RDBMS model variant (postgresql, hsqldb, etc.)
- **Clean Output**: JSON on stdout, logs on stderr for pipeable queries

## Philosophy

Tests are command-agnostic. They specify:
- **Purpose**: What behavior to verify
- **Precondition**: Required state before test
- **Action**: What to do (described abstractly)
- **Expected**: What should happen
- **Cleanup**: How to restore state

Use `--help` on CLI commands to discover exact syntax.

## Test Categories

| Range | Category | Tests |
|-------|----------|-------|
| 100-199 | Server Lifecycle | Auto-start, stop, status, idle timeout, session management |
| 200-299 | Session Management | Session files, cleanup, recovery, daemon logs |
| 300-399 | Client-Server Communication | Connections, forwarding, timeouts, socket protocol |
| 400-499 | Model Queries (GraphQL) | List models, count, filter, resolve, introspection, schema export |
| 500-559 | Model Mutations | Create, update, delete (ESM) |
| 560-589 | Model Authoring | EsmUtils cascades, atomic edits, --schema, feature placement, move/relocate, save (no git) |
| 600-699 | Dirty State | Tracking, save, discard, dirty files |
| 700-749 | Persistence | Crash recovery, file persistence, auto-save |
| 750-799 | Model Reload | Transform + reload workflow, discard --all --from, model invalidation |
| 800-899 | Dry-Run Mode | Preview without changes |
| 900-999 | Error Handling | Invalid inputs, edge cases, error messages |
| 950-969 | Validation | ESM model validation, --strict, --quiet |
| 1000-1099 | Concurrency | Parallel operations, locking |
| 1100-1199 | Help & Discoverability | CLI documentation, --help for all commands |
| 1200-1299 | Cross-Model Resolution | FQN resolution in ESM/PSM/ASM/RDBMS/UI, XMI ID traceability |

## Reconstruction

Not a spec category. Rebuild any Designer-made ESM `.model` with an agent through the
`model-reconstruction` skill. Automated check of the tools (seed, plan, compare, `rebuild.py`; DebateTest rebuilt
from an empty seed must match exactly): `python3 .pi/skills/model-reconstruction/test_reconstruction.py` (~3 min,
needs the standalone jar). Large-model run and its findings: `results/rackinspect-reconstruction.md`.

## Running Tests

### Environment Setup

```bash
# Set these variables based on your build
CLI_JAR="path/to/judo-model-cli-standalone.jar"
MODEL_PATH="path/to/test-model.model"
MODEL_DIR="$(dirname $MODEL_PATH)"
```

### Discover Commands

**Note**: The CLI uses a daemon architecture. The thin client auto-starts the server if needed.

```bash
# Root help
java -jar $CLI_JAR --help

# Command-specific help
java -jar $CLI_JAR server --help
java -jar $CLI_JAR server status --help
java -jar $CLI_JAR server stop --help
java -jar $CLI_JAR graphql --help
java -jar $CLI_JAR create --help
java -jar $CLI_JAR update --help
java -jar $CLI_JAR delete --help
java -jar $CLI_JAR save --help
java -jar $CLI_JAR discard --help
java -jar $CLI_JAR validate --help
```

### Quick Start Examples

```bash
# Auto-discover model from ./model/ directory
java -jar $CLI_JAR graphql '{ _models }'

# Explicit model path
java -jar $CLI_JAR --model-path ~/project/model/mymodel.model graphql '{ entities { fqn name } }'

# Server status
java -jar $CLI_JAR server status
java -jar $CLI_JAR server status --json

# Validate model
java -jar $CLI_JAR validate
java -jar $CLI_JAR validate --skip esm2ui,transform

# Query with GraphQL
java -jar $CLI_JAR graphql '{ esm { count(type: "EntityType") } }'
java -jar $CLI_JAR graphql --file query.graphql
java -jar $CLI_JAR graphql --introspect

# Cross-model queries
java -jar $CLI_JAR graphql '{ resolve(fqn: "demo::Customer") { fqn type } }'
java -jar $CLI_JAR graphql '{ resolve(fqn: "demo.services.CustomerService", model: "psm") { fqn type } }'
java -jar $CLI_JAR graphql '{ resolve(fqn: "demo.entities.Customer", model: "rdbms") { fqn type attributes } }'

# Mutations
java -jar $CLI_JAR create -t EntityType -n Customer --ns demo::entities
java -jar $CLI_JAR update "demo::entities::Customer" --set documentation="Updated"
java -jar $CLI_JAR delete "demo::entities::Customer"

# State management
java -jar $CLI_JAR save
java -jar $CLI_JAR discard --force

# Stop server
java -jar $CLI_JAR server stop
java -jar $CLI_JAR server stop --force
```

### Test Execution

1. Read test purpose and preconditions
2. Use `--help` to find correct command syntax
3. Set up preconditions
4. Execute action
5. Verify expected results
6. Run cleanup if specified

### Best Practices

- **Always discard** after mutation tests
- **Backup model** before save tests
- **Clean sessions** between server lifecycle tests
- **Check dirty state** after mutations
- **Use dry-run** to verify without changes

## Test Coverage by Feature

### Core Functionality
- Server management: 101-119
- GraphQL queries: 401-427
- ESM mutations: 501-518
- Validation: 951-969

### Data Integrity
- Dirty state tracking: 601-618
- Persistence: 701-710
- Model reload: 750-758
- Concurrency: 1001-1013

### User Experience
- Error messages: 901-920
- Help system: 1101-1122
- Dry-run preview: 801-812

### Cross-Model Features
- Lazy model loading: 424, 1212
- Cross-model queries: 420, 1209
- FQN resolution: 1201-1206
- Model-specific resolution: 1202-1204, 1210
- XMI ID traceability: 1215, 1219
- Transformation tracing: 1200-1220

### CLI Options
- Model path auto-discovery: 116
- Database provider selection: 118
- Idle timeout configuration: 113-115
- Verbose logging: 119

## Interpreting Results

- **PASS**: Expected behavior observed
- **FAIL**: Unexpected behavior or error
- **SKIP**: Preconditions cannot be met
- **MANUAL**: Requires human verification

## Adding New Tests

1. Choose appropriate category/range
2. Use next available number in range
3. Follow test format:
   - Purpose (one sentence)
   - Precondition (setup state)
   - Action (abstract description)
   - Expected (observable result)
   - Cleanup (if needed)
4. Keep tests command-agnostic
