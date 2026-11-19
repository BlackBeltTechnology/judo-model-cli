# Proposal

## Why

The judo-ng issue report for CLI 1.1.0.20261109_213146_746dc745_develop
(`judo-blueprint/reports/judo-ng-issues/CLI.md`, item numbers below) lists 16 items. Triage (the
report's "Triage by the CLI maintainers" section) found five that the CLI's own code gets wrong.
The rest are caused by judo-meta-esm or judo-tatami. judo-meta-esm is legacy code and stays
untouched, so those are recorded as known issues with workarounds, and the CLI does not work
around them.

## What Changes

- **Duplicate names (item 4):** `create`, a rename (`update --set name=`) and `relocate` refuse a
  name already used in the target container, as judo-meta-esm's `EsmUtils.isUniqueName` decides.
  Nothing is written.
- **Ambiguous FQN (item 5):** when an exact FQN matches several elements, write commands refuse
  and list each element's `id:`. Previously the first match was silently used.
- **move result (item 7):** `move` reports the moved element with its index before and after,
  from a new `fromIndex` result field.
- **validate matches the build (item 13):** the CLI pinned judo-tatami-client
  `1.1.0.20260511`, whose esm2ui is ETL only, while the build uses the current release, where
  Zeta is the default. The pin moves to `1.1.0.20261109_211802_9d130d8d_develop`, and esm2ui
  runs the build's own `Esm2UiWork`, so `judo.transformation.mode` picks the engine as in the
  build. The Epsilon runtime becomes an explicit dependency, because the new tatami-client no
  longer brings it in and ESM EVL, UI EVL and the esm2psm ETL fallback need it.
- **`--strict` (item 16):** `validate --strict` prints a deprecation warning.
- **Failed script:** documentation only: save before a script, `discard --force` after a failure.

Investigated, no CLI change: item 12 (two MIME types store correctly; the `MimeTypeImpl@…`
candidate labels come from judo-meta-esm) and item 15 (`transform` already runs esm2psm through
the build's own workflow, so the Zeta fallback warning is the build's own log line).

**Behavior change:** scripts that relied on creating duplicate names, or on an ambiguous FQN
resolving to its first match, now fail with exit 2.

## Capabilities

### New Capabilities
- `transformation-mode`: the CLI runs esm2ui with the same engine as the build.

### Modified Capabilities
- `graphql-mutations`: name uniqueness at create, rename and relocate; refusal of an ambiguous
  exact FQN; `move` reports the moved element; the `--strict` deprecation warning.

## Impact

- Code: `graphql/EsmMutations.java`, `GenericModelSchema.java`, `commands/FlatMutation.java`,
  `commands/MoveCommand.java`, `commands/ValidateCommand.java`, `mutation/UiCheck.java`.
- Dependencies: judo-tatami-client `1.1.0.20260511_084509_f2af5314_develop` →
  `1.1.0.20261109_211802_9d130d8d_develop`; new explicit
  `hu.blackbelt.epsilon:epsilon-runtime-execution:2.8.0.20260312_044533_9e4fdaca_develop` (the
  version develop already used, and the pin the new tatami-client parent declares).
- GraphQL: `EsmMutationResult` gains a nullable `fromIndex`.
- Docs: create, move, validate and discard command pages; model-mutations (FQN `id:` selection,
  "Recover a failed script"), in both `docs/` and the judo-cli skill.

## Discipline Skills

`doubt-driven-review` (the refusals change accepted CLI input; the dependency pin),
`systematic-debugging` (item 13 root cause, items 6, 12 and 15).
