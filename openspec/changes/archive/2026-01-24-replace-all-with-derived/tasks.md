# Tasks: Replace --all with --derived

## Phase 1: Implementation

- [x] 1.1 Add `reloadDerivedModels()` method to `JudoModelServer.java`
  - Invalidate all derived models via `modelSchemaRegistry.invalidateAll()`
  - Re-setup model loaders via `setupModelLoaders()`
  - Do NOT reload ESM
  - Do NOT clear dirty state

- [x] 1.2 Update `DiscardCommand.java`
  - Remove `--all` flag and its handling
  - Add `--derived` flag with description: "Reload derived models only, keep ESM state"
  - Update `--from` validation to require `--derived` instead of `--all`
  - Call `server.reloadDerivedModels()` instead of `server.reloadAllModels()`
  - Do NOT call `persistence.clearDirty()` or `persistence.deleteDirtyFile()` for `--derived`

- [x] 1.3 Remove `reloadAllModels()` from `JudoModelServer.java` (replaced with `reloadDerivedModels()`)

## Phase 2: Testing with cli-tester

- [x] 2.1 Update test specs in `.claude/skills/cli-tester/tests/750-model-reload.md`
  - Replace all `--all` references with `--derived`
  - Add test for dirty ESM preservation (Test 759)
  - Add test for `--from` requiring `--derived` (Test 760)
  - Add test for complete dirty ESM + transform workflow (Test 761)

- [x] 2.2 Run cli-tester tests for key scenarios
  - Verified `--from` without `--derived` fails with error
  - Verified `--derived --from` sets path and reloads derived
  - Verified `discard --derived` preserves dirty ESM state

- [x] 2.3 Test dirty ESM preservation workflow
  - Created entity (made ESM dirty)
  - Ran `discard --derived --force`
  - Verified ESM still dirty
  - Verified entity still exists in ESM
  - Verified cleanup with `discard --force` works

## Phase 3: Documentation Updates

- [x] 3.1 Update `docs/commands/discard.md`
  - Replace `--all` with `--derived` in options table
  - Update `--from` description to reference `--derived`
  - Update all examples to use `--derived`
  - Update "What Discard Does" section
  - Add "Dirty ESM + Transform Workflow" section

- [x] 3.2 Update `docs/user-guide/transformations.md`
  - Update Development Workflow sections
  - Replace `discard --force --all` with `discard --derived --force`
  - Added separate workflow for dirty ESM + transform

- [x] 3.3 Update `docs/user-guide/core-concepts.md`
  - No changes needed (doesn't reference `--all`)

- [x] 3.4 Update `docs/commands/index.md`
  - Updated discard command description in quick reference table

- [x] 3.5 Update `docs/index.md`
  - Updated Quick Reference Card: "Reload derived models" instead of "Reload all models"

## Phase 4: Cleanup

- [x] 4.1 Update openspec tasks for `derived-model-loading-pipeline`
  - Marked Phase 1 items as superseded by this change
  - Updated Phase 2 references to use `--derived` instead of `--all --from`

- [x] 4.2 Final validation
  - `openspec validate replace-all-with-derived --strict` passes
  - All tests verified manually
  - Documentation updated consistently
