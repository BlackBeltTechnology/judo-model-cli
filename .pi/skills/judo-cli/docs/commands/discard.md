# discard Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > discard

Discard unsaved changes and reload from file.

## Synopsis

```bash
judo-cli -m <model-path> discard [OPTIONS]
```

## Description

The `discard` command reverts all in-memory ESM changes and reloads from the original file. This clears the dirty state. It is also how to recover from a script that failed part way: see [Recover a failed script](../user-guide/model-mutations.md#recover-a-failed-script).

With the `--derived` flag, it reloads only derived models (PSM, ASM, RDBMS, UI) while **preserving the ESM state**. This is essential for the dirty ESM + transform workflow.

## Options

| Option | Description |
|--------|-------------|
| `-f, --force` | Skip confirmation prompt |
| `-d, --derived` | Reset derived models: `generated-resources/model/` (Maven build), then `cli-generated/` (`transform` output) |
| `--from <dir>` | With `--derived` or `--all`: look in this directory first (relative to your working directory) |
| `-a, --all` | Drop unsaved ESM edits **and** reset derived models (needs `--force`) |
| `-q, --quiet` | Only warnings and errors in the log (logs go to stderr) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |

## Examples

### Discard ESM Changes

Reload ESM from the original file:

```bash
judo-cli -m model.model discard --force
```

Output:
```
discarded unsaved edits; loaded /path/to/model.model
```

### Discard Everything

```bash
judo-cli -m model.model discard --all --force
```

### Unsaved edits made on another model file

If the model file changed on disk after the unsaved edits were made (for example a `git
pull`), every command is refused instead of applying the edits to a different base:

```
error demo.model changed on disk since the unsaved edits were made
fix judo-cli -m model/demo.model discard --force   # drop the unsaved edits
fix restore the model file the edits were made on, then save (save-and-rebase)
```

`discard --force` is allowed in this state and loads the current file.

### Reset Derived Models to Official Build

Reset derived models (first `generated-resources/model/`, then `cli-generated/`), while **preserving ESM state**:

```bash
judo-cli -m model.model discard --derived --force
```

Output:
```
derived reset
```

This is useful when you want to:
- Reset to the last Maven build after experimenting with `transform --load`
- Ensure derived models match the official build state

### Transform and Load Workflow (Recommended)

Use `transform --load` to transform and automatically load the new models:

```bash
# Transform and load in one step
judo-cli -m model.model transform --load

# Query the newly transformed PSM
judo-cli -m model.model query psm EntityType --select fqn,name
```

### Transform to Custom Directory and Load

```bash
# Transform to custom directory and load
judo-cli -m model.model transform -o /tmp/cli-generated --load

# Query uses models from /tmp/cli-generated
judo-cli -m model.model query psm EntityType --select fqn,name

# Reset to official build when done
judo-cli -m model.model discard --derived --force
```

## What Discard Does

**Default behavior** (ESM only):
1. Discards all in-memory modifications to ESM
2. Reloads ESM from the original file
3. Clears the dirty state flag
4. Removes the `.model.dirty` marker file

**With `--derived` flag**:
1. Clears any experimental model path (set by `transform --load`)
2. Invalidates all derived models (PSM, ASM, RDBMS, UI)
3. Re-configures model loaders to use official Maven build output (`generated-resources/model/`)
4. **Does NOT reload ESM** - preserves in-memory state
5. **Does NOT clear dirty state** - ESM remains dirty if it was dirty
6. Derived models will reload from official directory on next query

## Workflow

### Undo Accidental Changes

```bash
# Made a mistake
judo-cli -m model.model delete demo::ImportantEntity

# Undo
judo-cli -m model.model discard --force

# Verify entity is back
judo-cli -m model.model graphql '{
  esm { entitytypes(where: {name: {eq: "ImportantEntity"}}) { totalCount } }
}'
```

### Dirty ESM + Transform Workflow

The key workflow for editing ESM and querying consistent derived models:

```bash
# 1. Edit ESM (creates dirty state)
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity

# 2. Transform dirty ESM and load in one step
judo-cli -m model.model transform --load

# 3. Now you have consistent state:
#    - ESM: dirty (has NewEntity in memory)
#    - PSM/ASM/RDBMS: from transform (based on dirty ESM)

# 4. Query derived models - they match the ESM state
judo-cli -m model.model query psm EntityType --select fqn,name

# 5. Tracing works correctly
judo-cli -m model.model graphql '{
  trace { forward(fqn: "demo::NewEntity", sourceModel: "esm", targetModel: "psm") { ... } }
}'

# 6. When done, reset to official build
judo-cli -m model.model discard --derived --force
```

### Clean Slate

```bash
# Start fresh
judo-cli -m model.model discard --force

# Continue with new changes
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity
```

## No Changes

If there are no pending ESM changes:

```bash
judo-cli -m model.model discard
```

Output:
```
discarded nothing: no unsaved changes
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success (or no changes) |
| 1 | Reload failed or validation error |
| 2 | User cancelled |

## See Also

- [save](save.md) - Save changes
- [transform](transform.md) - Run transformations
- [Transformations](../user-guide/transformations.md) - Transformation workflow guide
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [save](save.md) | **Next**: [validate](validate.md)
