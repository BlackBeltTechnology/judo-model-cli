# save Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > save

Save in-memory model changes to file.

## Synopsis

```bash
judo-cli -m <model-path> save [OPTIONS]
```

## Description

The `save` command persists in-memory ESM model changes to the original file. After saving, the dirty state is cleared.

## Options

| Option | Description |
|--------|-------------|
| `-q, --quiet` | Suppress log output (for piping) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Examples

### Basic Save

```bash
judo-cli -m model.model save
```

Output:
```
Saved model to /home/user/myproject/model/myproject.model
Dirty state cleared.
```

### Verbose Mode

```bash
judo-cli -m model.model -v save
```

Shows detailed logging of the save operation.

## What Save Does

1. Writes the in-memory model to the original file path
2. Clears the dirty state flag
3. Removes the `.model.dirty` marker file

## Dirty State

### Check Before Save

```bash
judo-cli -m model.model -v server status
```

Output:
```
Server Status
=============

Running:      true
...
Unsaved Changes: YES
```

### After Save

```bash
judo-cli -m model.model -v server status
```

Output:
```
Server Status
=============

Running:      true
...
Unsaved Changes: no
```

## Workflow

```bash
# 1. Make changes
judo-cli -m model.model create -t EntityType --ns demo -n Customer
judo-cli -m model.model update -f demo::Customer --set createable=true

# 2. Verify changes
judo-cli -m model.model server status

# 3. Save
judo-cli -m model.model save

# 4. Confirm saved
judo-cli -m model.model server status
```

## No Changes

If there are no pending changes:

```bash
judo-cli -m model.model save
```

Output:
```
No changes to save.
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success (or no changes) |
| 1 | Save failed (permission, disk full, etc.) |

## See Also

- [discard](discard.md) - Discard changes
- [create](create.md) - Create elements
- [update](update.md) - Update elements
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [delete](delete.md) | **Next**: [discard](discard.md)
