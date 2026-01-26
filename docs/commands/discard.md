# discard Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > discard

Discard unsaved changes and reload from file.

## Synopsis

```bash
judo-cli -m <model-path> discard [OPTIONS]
```

## Description

The `discard` command reverts all in-memory changes and reloads the model from the original file. This clears the dirty state.

## Options

| Option | Description |
|--------|-------------|
| `-f, --force` | Skip confirmation prompt |
| `-a, --all` | Reload all models (ESM + derived), not just ESM |
| `--from <PATH>` | Load derived models from this directory (use with `--all`) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Examples

### Discard with Confirmation

```bash
judo-cli -m model.model discard
```

Output:
```
You have 5 unsaved changes. Discard? [y/N]
```

### Force Discard

Skip confirmation:

```bash
judo-cli -m model.model discard --force
```

Output:
```
Discarded 5 changes. Model reloaded from file.
```

### Verbose Mode

```bash
judo-cli -m model.model -v discard --force
```

Shows detailed logging of the reload operation.

### Reload All Models

Reload ESM **and** all derived models (PSM, ASM, RDBMS, UI):

```bash
judo-cli -m model.model discard --force --all
```

Output:
```
All models reloaded from file system.
```

This is useful after running `transform` to reload the newly generated models.

**Using `--from` to load from custom directory** (recommended):

```bash
# Transform to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# Reload all models from that directory (no server restart needed!)
judo-cli -m model.model discard --force --all --from /tmp/cli-generated

# Query the newly transformed PSM
judo-cli -m model.model query psm EntityType --select fqn,name
```

**Using default output location** (simpler):

```bash
# Transform to default location (cli-generated/)
judo-cli -m model.model transform

# Reload all models
judo-cli -m model.model discard --force --all

# Query - loads from cli-generated/
judo-cli -m model.model query psm EntityType --select fqn,name
```

## What Discard Does

**Default behavior** (without `--all`):
1. Discards all in-memory modifications to ESM
2. Reloads ESM from the original file
3. Clears the dirty state flag
4. Removes the `.model.dirty` marker file

**With `--all` flag**:
1. Invalidates all derived models (PSM, ASM, RDBMS, UI)
2. Reloads ESM from file
3. Derived models will reload on next query
4. Clears the dirty state flag

## Workflow

### Undo Accidental Changes

```bash
# Made a mistake
judo-cli -m model.model delete -f demo::ImportantEntity --yes

# Undo
judo-cli -m model.model discard --force

# Verify entity is back
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=ImportantEntity") { fqn } }
}'
```

### Clean Slate

```bash
# Start fresh
judo-cli -m model.model discard --force

# Continue with new changes
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity
```

## No Changes

If there are no pending changes:

```bash
judo-cli -m model.model discard
```

Output:
```
No changes to discard.
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success (or no changes) |
| 1 | Reload failed |
| 2 | User cancelled |

## See Also

- [save](save.md) - Save changes
- [create](create.md) - Create elements
- [update](update.md) - Update elements
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [save](save.md) | **Next**: [validate](validate.md)
