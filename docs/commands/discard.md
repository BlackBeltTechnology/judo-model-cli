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

## What Discard Does

1. Discards all in-memory modifications
2. Reloads the model from the original file
3. Clears the dirty state flag
4. Removes the `.model.dirty` marker file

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
