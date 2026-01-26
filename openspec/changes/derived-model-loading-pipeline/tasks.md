# Tasks: Derived Model Loading Pipeline

## Implementation Tasks

### Phase 1: Extend discard command (COMPLETED)

- [x] Add `--all` flag to `DiscardCommand`
- [x] Add `--from <path>` flag to `DiscardCommand`
- [x] Add `reloadAllModels()` method to `JudoModelServer`
- [x] Update `ModelSchemaRegistry` with `invalidateAll()` method
- [x] Remove `--load-from` startup option (replaced by `--from` at runtime)
- [x] Update `discard` documentation in `docs/commands/discard.md`

### Phase 2: Transform integration (optional)

- [ ] Add `--load` flag to `TransformCommand`
- [ ] Automatically call `discard --all --from <output>` after transform
- [ ] Update documentation

## CLI-Tester Test Specification

### Test Category: 750-model-reload

#### Test 750.1: Discard with --all flag
**Purpose**: Verify `discard --force --all` reloads all models

**Steps**:
1. Start server and query PSM to load it
2. Run `discard --force --all`
3. Check server status - PSM should be "pending"
4. Query PSM again - should reload and work

**Expected**:
- All derived models invalidated
- PSM shows "pending" after discard
- Models reload on next query

#### Test 750.2: Transform and reload with --from
**Purpose**: Verify transform + discard --all --from workflow

**Steps**:
1. Run `transform -o /tmp/cli-test`
2. Run `discard --force --all --from /tmp/cli-test`
3. Query PSM

**Expected**:
- Transform succeeds
- Discard updates load path and invalidates all models
- PSM reloads from /tmp/cli-test

## Documentation Updates (COMPLETED)

### docs/commands/discard.md

Options table:

```markdown
| Option | Description |
|--------|-------------|
| `-f, --force` | Skip confirmation prompt |
| `-a, --all` | Reload all models (ESM + derived), not just ESM |
| `--from <PATH>` | Load derived models from this directory (use with `--all`) |
```

Example workflow:

```bash
# Transform to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# Reload all models from that directory (no server restart needed!)
judo-cli -m model.model discard --force --all --from /tmp/cli-generated

# Query the transformed models
judo-cli -m model.model query psm EntityType --select fqn,name
```
