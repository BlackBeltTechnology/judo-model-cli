# discard Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > discard

Discard unsaved changes and reload from file.

## Synopsis

```bash
judo-cli -m <model-path> discard [OPTIONS]
```

## Description

The `discard` command reverts all in-memory ESM changes and reloads from the original file. This clears the dirty state.

With the `--derived` flag, it reloads only derived models (PSM, ASM, RDBMS, UI) while **preserving the ESM state**. This is essential for the dirty ESM + transform workflow.

## Options

| Option | Description |
|--------|-------------|
| `-f, --force` | Skip confirmation prompt |
| `-d, --derived` | Reload derived models only (PSM, ASM, RDBMS, UI), keep ESM state |
| `--from <PATH>` | Load derived models from this directory (use with `--derived`). Default: auto-discovers from `cli-generated/` |
| `-q, --quiet` | Suppress log output (for piping) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Examples

### Discard ESM Changes

Reload ESM from the original file:

```bash
judo-cli -m model.model discard --force
```

Output:
```
Changes discarded, model reloaded from: /path/to/model.model
```

### Reload Derived Models Only

Reload derived models while **preserving ESM state** (including dirty changes):

```bash
judo-cli -m model.model discard --derived --force
```

Output:
```
Derived models reloaded. ESM state preserved.
```

### Reload Derived from Custom Directory

After transforming to a custom directory:

```bash
# Transform to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# Reload derived models from that directory (no server restart needed!)
judo-cli -m model.model discard --derived --from /tmp/cli-generated --force

# Query the newly transformed PSM
judo-cli -m model.model query psm EntityType --select fqn,name
```

### Reload Derived from Default Directory

Using the default transform output location:

```bash
# Transform to default location (cli-generated/)
judo-cli -m model.model transform

# Reload derived models
judo-cli -m model.model discard --derived --force

# Query - loads from cli-generated/
judo-cli -m model.model query psm EntityType --select fqn,name
```

## What Discard Does

**Default behavior** (ESM only):
1. Discards all in-memory modifications to ESM
2. Reloads ESM from the original file
3. Clears the dirty state flag
4. Removes the `.model.dirty` marker file

**With `--derived` flag**:
1. Invalidates all derived models (PSM, ASM, RDBMS, UI)
2. Re-configures model loaders (picks up `--from` path if specified)
3. **Does NOT reload ESM** - preserves in-memory state
4. **Does NOT clear dirty state** - ESM remains dirty if it was dirty
5. Derived models will reload on next query

## Workflow

### Undo Accidental Changes

```bash
# Made a mistake
judo-cli -m model.model delete -f demo::ImportantEntity --yes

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

# 2. Transform dirty ESM to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# 3. Reload ONLY derived models (keep dirty ESM)
judo-cli -m model.model discard --derived --from /tmp/cli-generated --force

# 4. Now you have consistent state:
#    - ESM: dirty (has NewEntity in memory)
#    - PSM/ASM/RDBMS: from transform (based on dirty ESM)

# 5. Query derived models - they match the ESM state
judo-cli -m model.model query psm EntityType --select fqn,name

# 6. Tracing works correctly
judo-cli -m model.model graphql '{
  trace { forward(fqn: "demo::NewEntity", sourceModel: "esm", targetModel: "psm") { ... } }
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

If there are no pending ESM changes:

```bash
judo-cli -m model.model discard
```

Output:
```
No unsaved changes to discard.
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
