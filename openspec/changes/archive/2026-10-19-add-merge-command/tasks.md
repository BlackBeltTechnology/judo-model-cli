## 1. judo-meta-esm: structured merge result

- [x] 1.1 Add `MergeConflict(kind, element, feature, baseValue, mineValue, theirsValue, summary)` and `MergeResult.details()` (keep `conflicts()` strings); verify with `EsmModelCompareTest` cases for change-change, delete-change and change-delete
- [x] 1.2 Add `merge(base, mine, theirs, Prefer)` with `Prefer.THEIRS` applying conflicting RIGHT diffs; verify with a test where the conflicting rename ends as theirs and `details()` still lists it
- [x] 1.3 `mvn install` judo-meta-esm on `feature/JNG-6380_cli_guidance`; verify the CLI compiles with `-Djudo-meta-esm-version=1.2.0-SNAPSHOT`

## 2. CLI merge command

- [x] 2.1 Write failing `MergeCommandTest` from the spec scenarios (clean merge, unsaved mine, nothing to merge, conflicting renames, delete-change, add-add, validation, prefer theirs, dry-run, missing base, unrelated models); verify they fail
- [x] 2.2 `MergeCommand`: load base/theirs independently, check root `xmi:id`, run the merge as one `EsmTransaction` step `merge <theirs>`, print `created/changed/removed`, `merged <n> changes from <theirs>`; verify the clean-merge and unsaved-mine tests pass
- [x] 2.3 Input errors and refusals (`error` + `fix`, exit 2/1); verify the missing-base and unrelated-models tests pass
- [x] 2.4 `MergeFixes`: render conflict blocks and fix commands per design D4; verify the conflicting-renames, delete-change and change-delete tests pass
- [x] 2.5 add-add detection (post-merge name clash per container, `<name>_theirs`) and validation conflicts; verify those tests pass
- [x] 2.6 `--prefer`, `--dry-run`, `--json`, exit code 4; verify the remaining tests pass
- [x] 2.7 Round-trip test: run every printed `take theirs` fix through the CLI, re-merge with `--dry-run`, expect `conflicts 0`; same for `keep mine` (only keep-mine conflicts remain, mine unchanged)
- [x] 2.8 Register the command on the client, `--help` with an example; verify `merge --help` and the root help list it

## 3. Docs and decisions

- [x] 3.1 Write `docs/commands/merge.md` (workflow, conflict kinds, fix commands, exit codes; DECISIONS [53] = design D7) and the `docs/commands/index.md` row; verify `kb_search "merge conflicts"` finds them
- [x] 3.2 `.pi/skills/judo-cli/SKILL.md` command table + worktree merge workflow; `src/main/java/.../commands/AGENTS.md` row for `MergeCommand.java`

## 4. Verification with the cli-tester

- [x] 4.1 Run `tests/1300-merge.md` (deterministic) on per-runner demo copies; all PASS
- [x] 4.2 Run `tests/1350-merge-scenarios.md` (LLM scenarios, `@fast` runners); every scenario ends `conflicts 0` or with only documented keep-mine conflicts, resolved through CLI commands only
- [x] 4.3 Publish the merged report with `publish-results.sh`
