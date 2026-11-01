# Tasks: Derived Model Loading Pipeline

> **SUPERSEDED**: Phase 1 has been replaced by the `replace-all-with-derived` change.
> The `--all` flag was replaced with `--derived` to fix the dirty ESM + transform workflow issue.
> See `openspec/changes/replace-all-with-derived/` for details.

## Implementation Tasks

### Phase 1: Extend discard command (SUPERSEDED by replace-all-with-derived)

- [x] ~~Add `--all` flag to `DiscardCommand`~~ → Replaced with `--derived` flag
- [x] Add `--from <path>` flag to `DiscardCommand` (now works with `--derived`)
- [x] ~~Add `reloadAllModels()` method to `JudoModelServer`~~ → Replaced with `reloadDerivedModels()`
- [x] Update `ModelSchemaRegistry` with `invalidateAll()` method
- [x] ~~Remove `--load-from` startup option (replaced by `--from` at runtime)~~
- [x] Update `discard` documentation in `docs/commands/discard.md`

### Phase 2: Transform integration (DONE via add-transform-load-flag)

- [x] Add `--load` flag to `TransformCommand`
- [x] Automatically call `discard --derived --from <output>` after transform
- [x] Update documentation

## CLI-Tester Test Specification

### Test Category: 750-model-reload

See `.claude/skills/cli-tester/tests/750-model-reload.md` for updated tests using `--derived` flag.

#### Test 753: Load from custom directory with --derived
**Purpose**: Verify `discard --derived --from` loads from custom directory

**Steps**:
1. Run `transform -o /tmp/cli-test`
2. Run `discard --derived --from /tmp/cli-test --force`
3. Query PSM

**Expected**:
- Transform succeeds
- Discard updates load path and invalidates derived models
- ESM state preserved (dirty flag not cleared)
- PSM reloads from /tmp/cli-test

## Documentation Updates (COMPLETED)

### docs/commands/discard.md

Options table:

```markdown
| Option | Description |
|--------|-------------|
| `-f, --force` | Skip confirmation prompt |
| `-d, --derived` | Reload derived models only (PSM, ASM, RDBMS, UI), keep ESM state |
| `--from <PATH>` | Load derived models from this directory (use with `--derived`) |
```

Example workflow:

```bash
# Transform to custom directory
judo-cli -m model.model transform -o /tmp/cli-generated

# Reload derived models from that directory (no server restart needed!)
# ESM state is preserved (including dirty state)
judo-cli -m model.model discard --derived --from /tmp/cli-generated --force

# Query the transformed models
judo-cli -m model.model query psm EntityType --select fqn,name
```
