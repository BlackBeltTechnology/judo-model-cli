## Context

The `discard` command currently has `--all` which reloads ESM + derived models together. This creates model inconsistency when:

1. User edits ESM in CLI (dirty in memory, not saved)
2. User runs `transform` (generates derived from dirty ESM)
3. User runs `discard --all --from <transform-output>` to load new derived models
4. **Problem**: ESM reloads from clean source file, but derived models are from dirty ESM

The `-esm.model` file in transform output MUST NEVER be loaded for queries/mutations - it's only an artifact of the transform pipeline.

## Goals

- Enable workflow: dirty ESM + transform + query consistent derived models
- Keep dirty ESM in memory while loading new derived models
- Simple, clear flag semantics

## Non-Goals

- Loading ESM from transform output (explicitly forbidden)
- Backward compatibility with `--all` (breaking change is acceptable)

## Decisions

### Decision 1: Replace `--all` with `--derived`

**What**: Remove `--all`, add `--derived` flag

**Why**:
- `--all` implies "reload everything" but actually creates inconsistency
- `--derived` clearly states intent: "only reload derived models"
- No ambiguity about ESM behavior

### Decision 2: `--from` works with `--derived`

**What**: `--from <path>` requires `--derived` flag

**Why**:
- `--from` only makes sense for derived models (ESM path is fixed)
- Prevents misuse where user thinks ESM comes from custom path

### Decision 3: Add `reloadDerivedModels()` to JudoModelServer

**What**: New method that:
1. Invalidates all derived models via `modelSchemaRegistry.invalidateAll()`
2. Re-setups model loaders (picks up `customDerivedModelPath` if set)
3. Does NOT reload ESM
4. Does NOT clear dirty state

**Why**: Separates derived model reload from ESM reload

## Alternatives Considered

1. **Keep `--all` and add `--derived`**: Rejected - `--all` has no valid use case
2. **`--all --keep-esm`**: Rejected - adds complexity for a broken base flag
3. **Load ESM from transform output with `--all --from`**: Rejected - `-esm.model` must never be used

## Command Behavior Matrix

| Command | ESM | Derived | Dirty State |
|---------|-----|---------|-------------|
| `discard` | Reload from source | No change | Cleared |
| `discard --derived` | No change | Invalidate + reload on query | Preserved |
| `discard --derived --from <path>` | No change | Set path + invalidate | Preserved |

## Migration

Users currently using `discard --all`:
- Replace with `discard --derived` to reload derived models
- Use plain `discard` to reload ESM
- If both needed: run `discard` then `discard --derived`
