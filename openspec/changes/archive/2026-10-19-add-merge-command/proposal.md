## Why

Parallel edits on one model never work: the daemon holds one `EsmEditingSession`, so concurrent
mutations collide (test run 2026-10-19: 1003/1005/1006/1009 failed with lost and corrupted
elements). Parallel work must happen on **copies** (worktrees) that are merged afterwards.
`EsmModelCompare.merge(base, mine, theirs)` already exists in judo-meta-esm. It is a pure in-memory
EMF Compare three-way merge matched by `xmi:id`, with no git. But the CLI never calls it:
DECISIONS [52] removed the git merge driver and took the only caller with it. Without a merge,
`save` can only overwrite. The second worktree's edits are lost, or left to a textual git merge
of XMI.

## What Changes

- New flat command `merge <theirs> --base <base>` that runs on the `-m` model (`mine`). It loads
  `base` and `theirs` as independent model files, applies every non-conflicting change of
  `theirs` to the in-memory `mine` as **one** editing-session step, and reports the conflicts.
- Conflicts are reported in the CLI output contract (`conflict` / `mine` / `theirs` / `base` /
  `fix` lines, `--json` alternative). Every conflict carries ready-to-run CLI commands that resolve it
  either way, so an agent can resolve conflicts with the CLI alone.
- `--prefer mine|theirs` (default `mine`) resolves all conflicts in one go; `--dry-run` reports
  the merge result and conflicts and undoes the step.
- The merged state is unsaved, like any edit: `status` lists it (intent `merge <theirs>`), `save`
  writes it and `discard --force` drops it.
- No git anywhere: inputs are plain files. Decision [52] still holds, and only the merge driver stays
  removed. Adds DECISIONS [53].
- judo-meta-esm: `EsmModelCompare.MergeResult` gains structured conflict details (element FQN,
  feature, kind, base/mine/theirs values) next to the existing summary strings, plus a
  `prefer`-theirs variant.
- cli-tester: parallel runners always work on their own copy of the demo model. New merge test
  specs: deterministic (1300) and LLM scenarios (1350). Every scenario ends in a clean merge
  with all conflicts resolved through CLI commands.

## Capabilities

### New Capabilities
- `model-merge`: three-way merge of model copies into the loaded model, conflict reporting
  with CLI resolution commands, prefer/dry-run modes, interplay with unsaved state and save.

### Modified Capabilities
<!-- none: save/status/discard behave as specified; merge is just another unsaved step -->

## Impact

- New `MergeCommand` (daemon side) + client registration; `--help` and `docs/commands/merge.md`;
  `docs/commands/index.md` row.
- judo-meta-esm (`feature/JNG-6380_cli_guidance`): `EsmModelCompare` structured conflicts +
  prefer-theirs; new tests in `EsmModelCompareTest`. The CLI build keeps passing
  `-Djudo-meta-esm-version=1.2.0-SNAPSHOT`.
- `.pi/skills/judo-cli` (command table) and `.pi/skills/cli-tester` (copy-per-runner rule,
  tests 1300/1350, concurrency tests 1003/1005/1006/1009 retired).

## Discipline Skills

`doubt-driven-review` (new public CLI command and cross-repo API change in judo-meta-esm),
`systematic-debugging` (if merge results diverge from EMF Compare expectations).
