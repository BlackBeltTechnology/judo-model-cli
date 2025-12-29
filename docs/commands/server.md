# server Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > server

Server management commands.

## Synopsis

```bash
judo-cli -m <model-path> server <SUBCOMMAND>
```

## Description

The `server` command manages the CLI daemon server. The server holds models in memory for fast query execution.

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
| `--json` | Output as JSON |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

### Examples

```bash
# Basic status
judo-cli -m model.model server status
```

Output:
```
Server: running
Port: 54321
Uptime: 5m 32s
Models: esm, psm, asm, rdbms, ui
Dirty: false
```

```bash
# JSON output
judo-cli -m model.model server status --json
```

Output:
```json
{
  "server": "running",
  "port": 54321,
  "uptime": "5m 32s",
  "models": ["asm", "esm", "psm", "rdbms", "ui"],
  "dirty": false,
  "pendingChanges": 0
}
```

### With Dirty State

```bash
judo-cli -m model.model server status
```

Output:
```
Server: running
Port: 54321
Uptime: 10m 15s
Models: esm, psm, asm, rdbms, ui
Dirty: true
Pending changes: 3
```

## server stop

Stop the running server.

### Options

| Option | Description |
|--------|-------------|
| `-f, --force` | Stop even with unsaved changes |
| `-v, --verbose` | Enable debug logging |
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
Server stopped. 3 changes discarded.
```

## Server Lifecycle

### Auto-Start

The server starts automatically on first command:

```bash
# First command - server starts (~2-3s)
judo-cli -m model.model graphql '{ _models }'

# Subsequent commands - instant (~0.1s)
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'
```

### Idle Timeout

By default, the server stops after 15 minutes of inactivity:

```bash
# Custom timeout (60 minutes)
judo-cli -m model.model --idle-timeout 60 graphql '{ _models }'

# Disable timeout (runs indefinitely)
judo-cli -m model.model --idle-timeout 0 graphql '{ _models }'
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
judo-cli -m model.model graphql '{ _models }'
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

- [Core Concepts](../user-guide/core-concepts.md) - Daemon architecture
- [save](save.md) - Save changes before stopping
- [discard](discard.md) - Discard changes

---

**Previous**: [transform](transform.md) | **Next**: [Architecture Overview](../architecture/overview.md)
