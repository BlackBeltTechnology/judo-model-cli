# Proposal

## Why

`merge` merges the `.model` file of a parallel copy, but the designer's `representations.aird`
next to it is still merged by git as text and conflicts on almost every branch (`changeId`
timestamps, regenerated tree items). judo-meta-esm change `add-esm-aird-merge` adds the headless
helper `EsmRepresentationMerge`, which merges `.aird` files file to file with the model merge's
semantics. The CLI is its consumer.

## What Changes

- `merge <theirs> --base <base>` gains `--aird`: it also merges the `.aird` files of the three
  copies through `EsmRepresentationMerge`, after the model merge, with the same `--prefer`,
  `--take` and `--dry-run`.
- The `.aird` of each copy is found next to its model (the `.aird` whose model links point to that
  model file), or given explicitly with `--mine-aird`, `--theirs-aird`, `--base-aird`.
- The paired model link: the helper gets base and theirs model files and a temporary copy of mine's
  model as it was before the merge step, so aird conflicts carry their model cause and links to
  deleted model elements are reported.
- Output: one `aird` section after the model conflicts:
  - `merged <n> aird changes (noise <n>, generated <n>, user <n>)`;
  - one `conflict` block per open USER conflict, key prefixed `aird:` (for example
    `aird:_uid.x`), with base/mine/theirs values, the model element and cause, and the fix
    lines `fix keep mine: nothing to do` and `fix take theirs: merge <theirs> --base <base> --aird --take aird:<key>`;
  - `refresh <representation>` lines for generated content kept from mine;
  - `dangling <representation> <element> -> <model xmi:id>` lines;
  - JSON gets an `aird` object with the same content.
- Exit code 4 when either the model or the aird has open conflicts.
- Unlike the model merge, the `.aird` result is written to mine's `.aird` file at merge time
  (atomically); `--dry-run` writes nothing. `discard` does not revert it.
- Dependencies:
  - `judo-meta-esm-version` pinned to the Nexus branch build that contains `add-esm-aird-merge`;
  - 5 `p2.osgi.bundle` dependencies (Sirius `model`, `diagram.model`, `tree.model`,
    `table.model` `7.4.10.202505160804`, GMF `notation` `1.10.0.202211151334`), declared like
    the existing `emf.compare` ones.
- cli-tester: the demo model gets its anonymised `.aird`; new deterministic aird merge tests.

## Capabilities

### New Capabilities
- `aird-merge`: merging the designer representation files of parallel model copies through the CLI,
  with conflict reports and CLI resolutions.

### Modified Capabilities
- `model-merge`: the exit code and JSON now also cover the aird part when `--aird` is given; the
  model merge itself is unchanged.

## Impact

- Code: `MergeCommand` (options, output, exit code), a new `AirdMerge` wrapper in
  `cli/mutation`, `JudoModelClient.absoluteDirArgs` (absolutize the aird paths).
- `pom.xml`: `judo-meta-esm-version` bump plus 5 `p2.osgi.bundle` dependencies (~2.2 MB in the
  standalone jar). They resolve from a Tycho-populated `~/.m2`, the same caveat as `emf.compare`.
- Docs: `docs/commands/merge.md` (and its copy in `.pi/skills/judo-cli/docs/commands/`).
- Tests: northwind model + `representations.aird` fixtures in `src/test/resources`; cli-tester
  `prepare-demo-model.sh` copies and anonymises the `.aird`; new `tests/1330-merge-aird.md`.
- No git integration (DECISIONS [52] unchanged).

## Discipline Skills

`doubt-driven-review` (new cross-repo dependency and a merge that writes a file outside the
session), `systematic-debugging` if replayed merges disagree with the helper's tests.
