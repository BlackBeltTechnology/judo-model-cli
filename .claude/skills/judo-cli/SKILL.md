---
name: judo-cli
description: JUDO Model CLI runtime information. Provides paths, commands, architecture details, and build instructions for the JUDO Model CLI tool. Use this skill when you need to run CLI commands or understand how the CLI works.
hooks:
  PostToolUse:
    - matcher: Bash
      hooks:
        - type: command
          command: python3 "$CLAUDE_PROJECT_DIR/.claude/hooks/test-log.py"
---

# JUDO Model CLI Reference

This skill provides runtime information for the JUDO Model CLI tool.

## CLI JAR Location

```bash
CLI_JAR="/home/botond/judo-ng/runtime/judo-model-cli/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
```

## Model Path

**ALWAYS use the source ESM:**
```bash
MODEL_PATH=~/rackinspect/model/rackinspect.model
```

> **CRITICAL**: Never use `application/model/target/.../rackinspect-esm.model` - it's generated and gets overwritten during builds!

Derived models (PSM, ASM, RDBMS, UI) are auto-discovered from `application/model/target/generated-resources/model/`.

## Architecture

The CLI uses a **daemon architecture**:
- **Thin client** (`JudoModelCli`) - Parses args, starts daemon, forwards commands
- **Server daemon** (`JudoModelServer`) - Holds models in memory, handles all commands

### Session Management
- Sessions stored in `~/.judo/sessions/{hash}/`
- Server auto-starts on first command
- Use `server stop` to stop, `server status` to check

### Dirty State Management
- Mutations mark model as dirty
- Dirty file: `$MODEL_DIR/.{model-name}.dirty`
- `save` writes to file, clears dirty
- `discard` reverts, clears dirty

## Available Commands

| Command | Description |
|---------|-------------|
| `graphql` | Execute GraphQL queries against models |
| `query` | Simple query syntax: `query <model> <Type> --select fields` |
| `create` | Create ESM elements |
| `update` | Update ESM elements by FQN |
| `delete` | Delete ESM elements by FQN |
| `validate` | Validate models (epsilon, zeta, or both) |
| `transform` | Execute model transformations |
| `save` | Save in-memory model to file |
| `discard` | Discard unsaved changes |
| `server` | Server management (status, stop) |

## Quick Commands

```bash
CLI_JAR="/home/botond/judo-ng/runtime/judo-model-cli/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
MODEL_PATH=~/rackinspect/model/rackinspect.model

# Discover syntax
java -jar $CLI_JAR --help
java -jar $CLI_JAR <command> --help

# Server operations
java -jar $CLI_JAR -m $MODEL_PATH server status
java -jar $CLI_JAR -m $MODEL_PATH server stop --force

# Query operations
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ _models { name loaded } }'
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ esm { entitytypes { items { fqn name } totalCount } } }'
java -jar $CLI_JAR -m $MODEL_PATH query esm EntityType --select fqn,name --limit 10

# Filtering (GraphQL)
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ esm { entitytypes(where: {name: {eq: "Address"}}) { items { fqn } } } }'

# Mutations
java -jar $CLI_JAR -m $MODEL_PATH create --dry-run -t EntityType -n Test --ns "rackinspect::entities"
java -jar $CLI_JAR -m $MODEL_PATH update --dry-run -f "fqn" --set documentation="..."
java -jar $CLI_JAR -m $MODEL_PATH delete --dry-run -f "fqn"

# Validation
java -jar $CLI_JAR -m $MODEL_PATH validate
java -jar $CLI_JAR -m $MODEL_PATH validate --type zeta
java -jar $CLI_JAR -m $MODEL_PATH validate --all

# Transformation tracing
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ trace { forward(fqn: "...", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn } } } }'

# Cleanup
java -jar $CLI_JAR -m $MODEL_PATH discard --force
```

## Model Types

| Model | Elements | Description |
|-------|----------|-------------|
| **ESM** | ~5,300 | Editor Specific Model - domain entities, TO types |
| **PSM** | ~22,000 | Platform Specific Model - runtime operations |
| **ASM** | ~95,000 | Architecture Specific Model - Ecore representation |
| **RDBMS** | ~1,300 | Database schema - tables, fields, keys |
| **UI** | ~23,000 | User Interface - pages, components, actions |

## GraphQL Schema Notes

- Connection types use `items` (not `nodes`) and `totalCount`
- Filter syntax: `where: {fieldName: {eq: "value"}}`
- Pagination: `limit` and `offset` arguments
- Schema export: `graphql --schema`
- Introspection: `{ __schema { ... } }`, `{ __type(name: "...") { ... } }`

## Build Instructions

### Check Build Status
```bash
[ -f "$CLI_JAR" ] && echo "CLI JAR exists" || echo "CLI JAR missing - full build needed"
```

### Full Build (when JAR missing)

**Step 1: Build judo-cli-api**
```bash
cd /home/botond/judo-ng/models
mvn clean install -f judo-cli-api/pom.xml -DskipTests
```

**Step 2: Build metamodels (parallel)**
```bash
cd /home/botond/judo-ng/models
mvn clean install -f judo-meta-psm/pom.xml -DskipTests &
mvn clean install -f judo-meta-esm/pom.xml -DskipTests &
mvn clean install -f judo-meta-asm/pom.xml -DskipTests &
mvn clean install -f judo-meta-ui/pom.xml -DskipTests &
mvn clean install -f judo-meta-rdbms/pom.xml -DskipTests &
wait
```

**Step 3: Build judo-model-cli**
```bash
cd /home/botond/judo-ng/runtime/judo-model-cli
mvn clean install -DskipTests
```

**Step 4: Restart Server**
```bash
java -jar $CLI_JAR -m $MODEL_PATH server stop --force
```

### Quick Rebuild (CLI only)
```bash
cd /home/botond/judo-ng/runtime/judo-model-cli
mvn install -DskipTests
java -jar $CLI_JAR -m $MODEL_PATH server stop --force
```

## Troubleshooting

```bash
# Check build logs
tail -50 /tmp/build-cli.log

# Force clean server state
java -jar $CLI_JAR -m $MODEL_PATH server stop --force
rm -rf ~/.judo/sessions/*

# Clean dirty state
java -jar $CLI_JAR -m $MODEL_PATH discard --force

# Check if server running
java -jar $CLI_JAR -m $MODEL_PATH server status
```

## Important Notes

1. **Always use -v flag** for verbose output when debugging
2. **Always restart server** after rebuilding CLI JAR
3. **Never auto-save** - mutations stay in memory until explicit save
4. **Check dirty state** after mutations with `server status`

## Detailed Documentation

For comprehensive guides, see the `docs/` folder:

| Document | Description |
|----------|-------------|
| [core-concepts.md](docs/core-concepts.md) | Server architecture, model discovery, session management |
| [graphql-queries.md](docs/graphql-queries.md) | Query syntax, filtering, pagination, introspection |
| [model-mutations.md](docs/model-mutations.md) | Create, update, delete operations |
| [transformations.md](docs/transformations.md) | Running the transformation pipeline |
| [tracing.md](docs/tracing.md) | Cross-model tracing (ESM to RDBMS, etc.) |
| [troubleshooting.md](docs/troubleshooting.md) | Common issues and solutions |
