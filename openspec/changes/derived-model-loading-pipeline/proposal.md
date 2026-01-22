# Derived Model Loading Pipeline

## Problem Statement (RESOLVED)

The CLI had gaps in its derived model loading workflow that made it difficult to test transformed models:

1. ~~**`transform -o <dir>` doesn't update server state**~~ - **RESOLVED**: Use `discard --all --from <dir>` after transform.

2. ~~**`discard` only reloads ESM**~~ - **RESOLVED**: Added `--all` flag to reload all models.

3. ~~**No way to change load path at runtime**~~ - **RESOLVED**: Added `--from <path>` flag to `discard --all`.

4. **DerivedModelWatcher limited scope** - The watcher only monitors one directory. This remains but is less important now that manual reload is available.

## Solution Implemented

### New `discard` Options

```bash
# Reload all models from default locations
judo-cli -m model.model discard --force --all

# Reload all models from custom directory (no server restart needed!)
judo-cli -m model.model discard --force --all --from /tmp/cli-generated
```

### Complete Workflow

```bash
# 1. Transform to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# 2. Reload from that directory
judo-cli -m model.model discard --force --all --from /tmp/cli-generated

# 3. Query transformed models
judo-cli -m model.model query psm EntityType --select fqn,name
```

### Model Loading Priority

From `setupModelLoaders()`:
1. `customDerivedModelPath` (set via `discard --all --from`)
2. `cli-generated/` directory
3. `generated-resources/model/` directory (Maven build output)
4. `frontend-react/model/` for UI model

## Implementation Details

### Files Changed

1. **DiscardCommand.java** - Added `--all` and `--from` flags
2. **JudoModelServer.java** - Added `reloadAllModels()` method, removed `--load-from` startup option
3. **ModelSchemaRegistry.java** - Added `invalidateAll()` method

### How It Works

1. `discard --all --from /path` calls `server.setCustomDerivedModelPath(path)`
2. Then calls `server.reloadAllModels()` which:
   - Calls `modelSchemaRegistry.invalidateAll()` to clear all derived model caches
   - Calls `setupModelLoaders()` to reconfigure loaders with new path
   - Calls `loadEsmModel()` to reload ESM
3. Derived models reload on demand when next queried

## Future Enhancement (Optional)

Add `transform --load` to automatically reload after transform:

```bash
# Transform and automatically reload from output directory
judo-cli -m model.model transform -o /tmp/my-output --load
```

## Test Specification

See `tasks.md` for cli-tester specifications.
