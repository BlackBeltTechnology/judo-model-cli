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

`$JUDO_NG` = the judo-ng checkout root (the parent of `runtime/` and `models/`), e.g.
`JUDO_NG=$(cd "$(git rev-parse --show-toplevel)/../.." && pwd)` from inside this repo.

```bash
CLI_JAR="$JUDO_NG/runtime/judo-model-cli/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
```

## Model Path

**ALWAYS use the source ESM:**
```bash
MODEL_PATH=~/demo/model/demo.model
```

> **CRITICAL**: Never use `application/model/target/.../demo-esm.model` - it's generated and gets overwritten during builds!

Derived models (PSM, ASM, RDBMS, UI) are auto-discovered from `application/model/target/generated-resources/model/`.

## Architecture

The CLI uses a **daemon architecture**:
- **Thin client** (`JudoModelCli`) - Parses args, starts daemon, forwards commands
- **Server daemon** (`JudoModelServer`) - Holds models in memory, handles all commands

### Session Management
- Sessions stored in `~/.judo/sessions/{hash}/`
- Server auto-starts on first command
- Use `server stop` to stop, `server status` to check

### Edit Session
- Every edit command (and every GraphQL mutation document) is **one EMF transaction**: on any
  error nothing changes; `--dry-run` runs, reports and undoes.
- Creates and wiring go through **EsmUtils** (the Designer's functions), so cascades match the Designer.
- Unsaved edits: `$MODEL_DIR/.{model}.dirty` (+ `.base` hash, `.intent` commands). If the model
  file changes on disk, commands are refused until `discard --force`.
- `save` merges the unsaved edits into the model file and prints the EMF Compare summary.
- **Parallel work = copies + `merge`.** One model = one session = one writer: never edit one model
  from two processes at once. Copy the model per worker, edit + `save` each copy, then
  `-m <mine> merge <theirs> --base <common ancestor>`; resolve each conflict with its printed
  `fix` line (or `--take <key>`), re-run with `--dry-run` until `conflicts 0`, then `save`.
  **The CLI never runs git**: committing is the user's job.
- `status` shows unsaved edits, intent and the unsaved changes (vs. the saved file).
- The daemon restarts itself when the jar changes (refused while there are unsaved edits).

## Available Commands

| Command | Description |
|---------|-------------|
| `query` | `query <model> <Type> --select --where --limit`; bad type/field/operator → `error` + `valid` |
| `graphql` | GraphQL queries (cross-model, trace, Mermaid) and mutations (same engine as flat) |
| `create` | `create -t <Type> --ns <parent> [-n] [--set f=v]`; Designer creators via `EsmUtils` (pages on entity/TO, binding/query/dedicated creators); types made another way print their route + `fix`; `--schema` describes fields (valid lists = API candidates, from an element created in an aborted step) |
| `update` | `update <fqn> --set/--unset/--add/--remove/--clear` (fields in order, through `EsmUtils.setValue/addValue/removeValue` with the Designer's follow-on changes; virtual fields `cardinality`, `composition`, `aggregation`, `featuresAsOptional`); `--add feature --feature a,b [--as role]` (roles from `getPlacementRoles`) |
| `delete` | `delete <fqn> [--cascade] [--empty-pages]` (refuses when referenced) |
| `move` | `move <fqn> --index/--before/--after` (same parent) |
| `relocate` | `relocate <fqn> --to <parent>` (new parent, keeps xmi:id) |
| `fill` | `fill <toFqn> [--pages]` (create + populate pages, idempotent) |
| `split` | `split <container> --layout VERTICAL\|HORIZONTAL` |
| `status` | Unsaved edits, intent, unsaved changes |
| `icons [query]` | Icon names for `iconName`/`applicationIcon` (Material Design Icons, as the Designer's picker); query matches name, alias or tag. An unknown icon name in `--set` is written but warned, with similar names |
| `mermaid` | `mermaid model [--scope --depth --split aggregate\|package\|none --kinds --members --md]`: in-memory model as Mermaid; `mermaid from <file\|->`: saved JSON → Mermaid; `query/graphql --mermaid` |
| `validate` | ESM EVL + esm2ui/UI EVL + transform dry-run on the in-memory model; `--skip esm2ui,transform` |
| `transform` | Pipeline on the in-memory model (+ esm2ui) |
| `save` | Write the unsaved edits into the model file (no git) |
| `merge` | `merge <theirs> --base <base> [--take <key>,..] [--prefer mine\|theirs] [--dry-run] [--json]`: three-way merge of a model copy (worktree) into the loaded model; conflicts with `fix` commands, exit 4 on open conflicts |
| `discard` | Drop unsaved edits; `--derived [--from]`, `--all` |
| `server` | Server management (status, stop) |

`<fqn>` everywhere = FQN, `id:<xmi:id>` or unique short name (`Customer.email`).
Output lines: `created/changed/removed ...`, then `error` / `valid` / `fix` / `why` on rejection (exit 2). FQNs may omit the model name (`measures::Mass`).
`--set f=null` is rejected (use `--unset`); `--set f=""` is an empty string.

## Quick Commands

```bash
CLI_JAR="$JUDO_NG/runtime/judo-model-cli/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
MODEL_PATH=~/demo/model/demo.model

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

# Discover fields and valid values
java -jar $CLI_JAR -m $MODEL_PATH create -t DataMember --ns "<toFqn>" --schema   # valid lists from EsmUtils
java -jar $CLI_JAR -m $MODEL_PATH update "<tableFqn>" --schema feature           # placeable features + roles
java -jar $CLI_JAR -m $MODEL_PATH update "<fqn>" --schema

# Mutations
java -jar $CLI_JAR -m $MODEL_PATH create --dry-run -t EntityType -n Test --ns "demo::entities"
java -jar $CLI_JAR -m $MODEL_PATH update "<fqn>" --dry-run --set documentation="..."
java -jar $CLI_JAR -m $MODEL_PATH delete "<fqn>" --dry-run
java -jar $CLI_JAR -m $MODEL_PATH fill "<toFqn>"
java -jar $CLI_JAR -m $MODEL_PATH update "<viewFqn>" --add feature --feature code,name
java -jar $CLI_JAR -m $MODEL_PATH status
java -jar $CLI_JAR -m $MODEL_PATH save

# Merge a parallel copy (worktree) into this model
java -jar $CLI_JAR -m $MODEL_PATH merge ../wt-b/model/demo.model --base /tmp/demo-base.model --dry-run
java -jar $CLI_JAR -m $MODEL_PATH merge ../wt-b/model/demo.model --base /tmp/demo-base.model --take <key>

# Validation (full run takes minutes on a large model; edits only run quick ESM EVL)
java -jar $CLI_JAR -m $MODEL_PATH validate --skip esm2ui,transform
java -jar $CLI_JAR -m $MODEL_PATH validate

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
cd $JUDO_NG/models
mvn clean install -f judo-cli-api/pom.xml -DskipTests
```

**Step 2: Build metamodels (parallel)**
```bash
cd $JUDO_NG/models
mvn clean install -f judo-meta-psm/pom.xml -DskipTests &
mvn clean install -f judo-meta-esm/pom.xml -DskipTests &
mvn clean install -f judo-meta-asm/pom.xml -DskipTests &
mvn clean install -f judo-meta-ui/pom.xml -DskipTests &
mvn clean install -f judo-meta-rdbms/pom.xml -DskipTests &
wait
```

**Step 3: Build judo-model-cli** (pass the judo-meta-esm version with the editing-session /
EsmUtils extensions on the command line; the pom pin is not changed)
```bash
cd $JUDO_NG/runtime/judo-model-cli
mvn clean install -DskipTests -Djudo-meta-esm-version=1.2.0-SNAPSHOT
```

**Step 4: Restart Server** — automatic: the client restarts a daemon from another build (it
refuses while there are unsaved edits; `save` or `server stop --force` first).

### Quick Rebuild (CLI only)
```bash
cd $JUDO_NG/runtime/judo-model-cli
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
2. **Never auto-save** - mutations stay in memory until explicit save
3. **Check state** after mutations with `status`
4. **Never run the full `validate`/`transform` per edit** — they take minutes; use `--skip esm2ui,transform` while iterating
5. Migration from older syntax (`-f <fqn>`, `moveUp/moveDown`, `delete --force/--yes`): see `docs/commands/migration-authoring.md`

## Detailed Documentation

For comprehensive guides, see the `docs/` folder:

| Document | Description |
|----------|-------------|
| [commands/index.md](docs/commands/index.md) | Every command, element references, output contract |
| [commands/merge.md](docs/commands/merge.md) | Merging worktree copies, conflict kinds, fix commands |
| [commands/migration-authoring.md](docs/commands/migration-authoring.md) | What changed with the authoring commands |
| [user-guide/model-mutations.md](docs/user-guide/model-mutations.md) | Editing workflow end to end |
| [user-guide/core-concepts.md](docs/user-guide/core-concepts.md) | Server architecture, model discovery, session management |
| [user-guide/graphql-queries.md](docs/user-guide/graphql-queries.md) | Query syntax, filtering, pagination, introspection |
| [user-guide/transformations.md](docs/user-guide/transformations.md) | Running the transformation pipeline |
| [user-guide/tracing.md](docs/user-guide/tracing.md) | Cross-model tracing (ESM to RDBMS, etc.) |
| [reference/troubleshooting.md](docs/reference/troubleshooting.md) | Common issues and solutions |
