# Design

## Context

See proposal.md for scope; item numbers follow `judo-blueprint/reports/judo-ng-issues/CLI.md`.

- Each edit command runs as one `EsmEditingSession` step. A `MutationInputException` thrown in
  the handler fails the mutation, and the whole step rolls back.
- judo-meta-esm provides `EsmUtils.isUniqueName(NamedElement)`: case-insensitive uniqueness among
  the named siblings in the container.
- `GenericModelSchema.resolveAll` returned only the first element for an exact FQN.
- `move` printed the EMF Compare summary of the step.
- The CLI pinned judo-tatami-client `1.1.0.20260511`. In that version `Esm2UiWork` has no
  transformation mode and esm2ui is ETL only. In the current release
  (`1.1.0.20261109_211802`), `Esm2UiWork` takes its engine from `judo.transformation.mode`,
  defaulting to Zeta (`TransformationMode.DEFAULT`). The ETL engine is a separate optional
  artifact (`judo-tatami-esm2ui-etl`), and Epsilon is no longer a transitive dependency.
- `transform` runs esm2psm through tatami's `EsmDefaultWorkflow`, the same code as the build.

## Goals / Non-Goals

**Goals:** items 4, 5, 7, 13 and 16, and the failed-script recipe.

**Non-Goals:** changing judo-meta-esm, or working around its behaviour in the CLI (items 1, 2,
3, 6, 8, 9, 10). Filtering tatami log lines (item 15). Undo or script commands.

## Decisions

### D1 Uniqueness: `EsmUtils.isUniqueName` inside the step
After create, rename (only when `name` is in the input) and relocate have run inside the step,
the handler calls `EsmUtils.isUniqueName`. If the name is not unique, it throws
`MutationInputException` naming the name and the container, and the step rolls back. The rule
is judo-meta-esm's own; the CLI only calls it.

### D2 Ambiguous exact FQN: one resolver for every write
`GenericModelSchema.sameFqn` returns the resolved element and the siblings in its container that
the FQN resolver gives the same FQN. `resolveExact` returns one element or throws an
`ambiguous` error listing each candidate's `id:`. `EsmMutations.resolveElement` and
`FlatMutation.resolveType` use it, so update, delete, move, relocate, fill and split all refuse.
`resolveAll` (reads) returns every exact match. Delete catches `MutationInputException` so the
error is not wrapped in "Delete failed".

### D3 move: `fromIndex` result field
`EsmMutationResult` gains a nullable `fromIndex`, set only by move. `MoveCommand` requests it,
and `FlatMutation.report` prints `moved <fqn> index a -> b`, or `unchanged <fqn> (index n)`, when
the field is present. Move semantics are unchanged.

### D4 esm2ui: the build's `Esm2UiWork` on the current tatami-client
The judo-tatami-client pin moves to the current release, and `UiCheck.transform` runs
`Esm2UiWork` in a `TransformationContext` with the snapshot ESM and a fresh UI model. The work
parameter keeps tatami's defaults (application type `default`, 12 columns, parallel, cache) and
its default mode resolution. Only `createTrace` is off, because the CLI does not use the trace.
- *Why not select the engine in the CLI:* running the build's own work keeps the CLI in step
  with tatami's defaults by construction.
- *Epsilon:* `hu.blackbelt.epsilon:epsilon-runtime-execution` is added explicitly at the version
  develop already used (`2.8.0.20260312_044533_9e4fdaca_develop`), which is also the new
  tatami-client parent's pin. ESM EVL, UI EVL and the esm2psm ETL fallback need it. With Epsilon
  present, judo-meta-ui's `UiValidator.validateUi` also picks the EVL validator, so
  `UiCheck.validateUi` (UI EVL) is unchanged.
- *ETL mode:* like the build, ETL esm2ui needs `judo-tatami-esm2ui-etl` on the classpath. The
  CLI does not ship it; a test records this behaviour.

### D5 `--strict`
`ValidateCommand` prints `warn --strict is deprecated: validation errors always give a non-zero
exit` and continues as before.

## Risks / Trade-offs

- [Duplicate-name scripts now fail] → All 256 tests pass. EVL already flagged such models.
- [The Zeta esm2ui differs from ETL on some models] → This is the intended effect: the build
  already uses Zeta. The field-report model's Maven build was not rerun here; see tasks.
- [Zeta esm2ui logs "Parallel esm2ui execution is not thread-safe yet; running sequentially"]
  → tatami's own log line, the same in the build.

## Migration Plan

No data migration. The release note covers the refusals and the new tatami-client pin. To roll
back, revert the commit.
