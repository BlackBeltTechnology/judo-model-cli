# Command Reference

**Navigation**: [Documentation Hub](../index.md) > Command Reference

This section provides complete documentation for all JUDO Model CLI commands.

## Available Commands

### Query Commands

| Command | Description |
|---------|-------------|
| [graphql](graphql.md) | Execute GraphQL queries against JUDO models |
| [query](query.md) | Simple query syntax (model:Type --select --where) |

### Mutation Commands

| Command | Description |
|---------|-------------|
| [create](create.md) | Create new ESM elements |
| [update](update.md) | Update existing ESM elements |
| [delete](delete.md) | Delete ESM elements |
| [save](save.md) | Save in-memory changes to file |
| [discard](discard.md) | Discard ESM changes or reload derived models |

### Transformation Commands

| Command | Description |
|---------|-------------|
| [transform](transform.md) | Run model transformations |
| [validate](validate.md) | Validate models |

### Server Commands

| Command | Description |
|---------|-------------|
| [server](server.md) | Server management (status, stop) |

## Global Options

These options apply to all commands:

| Option | Description |
|--------|-------------|
| `-m, --model-path` | Path to source ESM model file (auto-discovers if not specified) |
| `--db` | Database provider (postgresql, hsqldb) |
| `-q, --quiet` | Suppress log output (WARN only) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |
| `-V, --version` | Show version |
| `--idle-timeout` | Server idle timeout in minutes (0 = disabled, default: 15) |

## Quick Examples

```bash
# Query models
judo-cli -m model.model graphql '{ _models { name } }'

# Simple query
judo-cli -m model.model query esm EntityType --select fqn,name

# Create element
judo-cli -m model.model create -t EntityType --ns demo -n Customer

# Update element
judo-cli -m model.model update -f demo::Customer --set createable=true

# Delete element
judo-cli -m model.model delete -f demo::Customer --yes

# Transform
judo-cli -m model.model transform

# Validate
judo-cli -m model.model validate

# Server management
judo-cli -m model.model server status
judo-cli -m model.model server stop --force
```

---

**Start Here**: [graphql](graphql.md)
