# server Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > server

Server management commands.

## Synopsis

```bash
judo-cli -m <model-path> server <SUBCOMMAND>
```

## Description

The `server` command manages the CLI server process. The server holds models in memory for fast query execution.

## Subcommands

| Subcommand | Description |
|------------|-------------|
| `status` | Show server and model status |
| `stop` | Stop the running server |

## server status

Show information about the running server.

### Options

| Option | Description |
|--------|-------------|
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |

### Examples

```bash
# Basic status
judo-cli -m model.model server status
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

### Model Loading Status

The status command shows the loading state of each model:

| Icon | Status | Description |
|------|--------|-------------|
| ✓ | `loaded` | Model is fully loaded and available for queries |
| ⟳ | `loading` | Model is currently being loaded in background |
| ○ | `pending` | Model has a loader but loading hasn't started |
| ✗ | `missing` | There is no file for the model |
| ✗ | `failed` | The file of the model could not be read |
| ? | `registered` | Model schema is registered (no loader) |

For `missing` and `failed` the reason follows the status; `--json` has it in `modelProblems`:
```
  ✗ PSM (missing): no *-psm.model in /home/user/project/application/model/target/cli-generated; run `transform`, ...
```

No restart is needed: the server looks for a missing model on every access, and reads a broken file again when it has changed.

During startup, models load in parallel:
```
Models:
  ⟳ ASM (loading)
  ✓ ESM (loaded)
  ⟳ PSM (loading)
  ⟳ RDBMS (loading)
  ⟳ UI (loading)
```

### With Dirty State

```bash
judo-cli -m model.model server status
```

Output:
```
Server Status
=============

Running:      true
Port:         36883
Model Path:   /home/user/project/model/project.model

Unsaved Changes: YES
Dirty File:      /home/user/project/model/.project.model.dirty

Models:
  ✓ ASM (loaded)
  ✓ ESM (loaded)
  ✓ PSM (loaded)
  ✓ RDBMS (loaded)
  ✓ UI (loaded)
```

## server stop

Stop the running server.

### Options

| Option | Description |
|--------|-------------|
| `-f, --force` | Stop even with unsaved changes (discards changes) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |

### Examples

```bash
# Stop server (fails if dirty)
judo-cli -m model.model server stop
```

If dirty:
```
Cannot stop: 3 unsaved changes.
Use 'save' to persist or 'server stop --force' to discard.
```

```bash
# Force stop (ignores dirty state)
judo-cli -m model.model server stop --force
```

Output:
```
Server stopping...
```

Without `--force`, unsaved changes stop it:
```
error there are unsaved changes
fix judo-cli -m /home/user/project/model/project.model save   # or: server stop --force
```

## Server Lifecycle

### Auto-Start

The server starts automatically on first command:

```bash
# First command - server starts, loads ESM (~0.5s)
judo-cli -m model.model graphql '{ _models { name } }'

# Subsequent commands - instant (~0.1s)
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'
```

### On-Demand Model Loading

Derived models load on-demand when first queried:

1. **ESM loads at server startup** (~0.5s)
2. **Other models load when first queried** (PSM, ASM, RDBMS, UI)
3. **Subsequent queries for same model are instant**

```bash
# ESM query returns immediately (ESM already loaded)
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# RDBMS query triggers loading of RDBMS model on first access
judo-cli -m model.model graphql '{ rdbms { count(type: "RdbmsTable") } }'
```

Use `server status` to check which models are loaded:
```bash
judo-cli -m model.model server status
```

### Idle Timeout

By default, the server stops after 15 minutes of inactivity:

```bash
# Custom timeout (60 minutes)
judo-cli -m model.model --idle-timeout 60 graphql '{ _models { name } }'

# Disable timeout (runs indefinitely)
judo-cli -m model.model --idle-timeout 0 graphql '{ _models { name } }'
```

### Session Isolation

Each model path gets its own server:

```
~/.judo/sessions/
├── abc123def/     # ~/project-a/model/project-a.model
└── xyz789uvw/     # ~/project-b/model/project-b.model
```

## Troubleshooting

### Server Not Responding

```bash
# Force stop and clean sessions
judo-cli -m model.model server stop --force
rm -rf ~/.judo/sessions/*

# Next command will start fresh
judo-cli -m model.model graphql '{ _models { name } }'
```

### Port Already in Use

The server uses a dynamic port. If issues persist:

```bash
# Check for stale processes
ps aux | grep judo

# Kill if necessary
pkill -f judo-cli
```

### Check Server Process

```bash
# Find server process
ps aux | grep JudoModelServer
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Server not running (for status) |
| 2 | Cannot stop due to dirty state |

## See Also

- [Core Concepts](../user-guide/core-concepts.md) - Server architecture
- [save](save.md) - Save changes before stopping
- [discard](discard.md) - Discard changes

---

**Previous**: [transform](transform.md) | **Next**: [Architecture Overview](../architecture/overview.md)
