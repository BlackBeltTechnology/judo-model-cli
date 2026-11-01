# Tasks: Add Transform --load Flag & Fix Discard --derived

## Phase 1: Fix discard --derived

- [x] 1.1 Update `JudoModelServer.java`
  - Rename `reloadDerivedModels()` to `reloadOfficialDerivedModels()`
  - Clear `customDerivedModelPath` before reloading
  - Ensure it only loads from `generated-resources/model/`

- [x] 1.2 Add `loadExperimentalDerivedModels(Path)` to `JudoModelServer.java`
  - Set `customDerivedModelPath` to the provided path
  - Invalidate and reload derived models from that path

- [x] 1.3 Update `setupModelLoaders()` in `JudoModelServer.java`
  - If `customDerivedModelPath` is null: load from `generated-resources/model/` only
  - If `customDerivedModelPath` is set: load from custom path with fallback

- [x] 1.4 Update `DiscardCommand.java`
  - Remove `--from` flag
  - Call `server.reloadOfficialDerivedModels()` for `--derived`
  - Update log messages

## Phase 2: Add transform --load

- [x] 2.1 Add `--load` flag to `TransformCommand.java`
  - Add `@Option` for `-l, --load`
  - After successful transform, call `server.loadExperimentalDerivedModels(outputPath)`
  - Log: "Derived models loaded from: {path}"

- [x] 2.2 Update transform command help/footer
  - Add example: `transform --load`
  - Add example: `transform -o /tmp/output --load`

## Phase 3: Testing

- [x] 3.1 Update test specs in `.claude/skills/cli-tester/tests/750-model-reload.md`
  - Update Test 753: `discard --derived` loads from official dir only
  - Update Test 759: Remove `--from` flag tests
  - Add Test 762: `transform --load` auto-loads derived models
  - Add Test 763: `discard --derived` clears experimental path

- [x] 3.2 Manual testing
  - `transform --load` loads from cli-generated/ ✓
  - `transform -o /tmp/x --load` loads from /tmp/x ✓
  - `discard --derived` resets to generated-resources/model/ ✓
  - `discard --derived --from` shows error (flag removed) ✓

## Phase 4: Documentation

- [x] 4.1 Update `docs/commands/discard.md`
  - Remove `--from` from options table
  - Update description: resets to official Maven build output
  - Update examples

- [x] 4.2 Update `docs/commands/transform.md`
  - Add `--load` to options table
  - Add examples showing `--load` usage
  - Document as recommended for development workflow

- [x] 4.3 Update `docs/user-guide/transformations.md`
  - Simplify workflows to use `transform --load`
  - Add section explaining official vs experimental models
  - Document `discard --derived` as "reset to official"

- [x] 4.4 Update `docs/index.md` Quick Reference
  - Update transform example to show `--load`

## Phase 5: Cleanup

- [x] 5.1 Final validation
  - Run `openspec validate add-transform-load-flag --strict`
  - Verify all workflows documented correctly
  - Review git diff for completeness


> Note: Task 1.4's removal of `--from` was later overruled — `--from` was re-added
> (with `--derived` or `--all`) together with `discard --all`. Spec delta updated to
> match shipped behavior before archive.
