# Tasks

## 1. Investigate

- [x] 1.1 Item 13: find why `validate` passes a model the build fails. Verify: root cause recorded in the report triage (stale judo-tatami-client pin, ETL-only esm2ui vs. the build's Zeta default).
- [x] 1.2 Item 6: reproduce `--unset postCallAccessNavigation`. Verify: cause recorded in the report (judo-meta-esm `EsmCandidates` lacks `.unsettable()`), no CLI change.
- [x] 1.3 Item 12: reproduce two MIME types on a BinaryType. Verify: stores both on the current CLI; candidate labels come from judo-meta-esm.
- [x] 1.4 Item 15: check where the Zeta warning comes from. Verify: `transform` runs esm2psm via tatami's `EsmDefaultWorkflow`, the same as the build.

## 2. Duplicate names (item 4)

- [x] 2.1 Write failing tests: second create, case-insensitive clash, rename, relocate, mapped member twice, and same-name/other updates still work (`CliFieldReportTest`). Verify: failed before the fix.
- [x] 2.2 Call `EsmUtils.isUniqueName` inside the step in create, rename and relocate (D1). Verify: tests pass.
- [x] 2.3 Document the refusal in `commands/create.md` (docs and skill). Verify: the documented error matches a CLI run.

## 3. Ambiguous FQN (item 5)

- [x] 3.1 Write failing tests: a model with two `code` members; update, delete, move and relocate refuse and list both `id:` values; `update id:<second>` changes only the second. Verify: failed before the fix.
- [x] 3.2 Add `sameFqn`/`resolveExact` and use them in `resolveElement` and `resolveType`; delete catches `MutationInputException` (D2). Verify: tests pass.
- [x] 3.3 Document `id:` selection for duplicates in `model-mutations.md`. Verify: doc updated in both copies.

## 4. move result (item 7)

- [x] 4.1 Write a failing test: `move c3 --index 0` prints `moved … index 2 -> 0` without naming siblings; a repeat prints `unchanged`. Verify: failed before the fix.
- [x] 4.2 Add `fromIndex` to the result, set it in `handleMove`, print it in `FlatMutation.report` (D3). Verify: test passes, `ContractFreezeTest` green.
- [x] 4.3 Document the output in `commands/move.md`. Verify: matches a CLI run.

## 5. validate matches the build (item 13)

- [x] 5.1 Move the judo-tatami-client pin to `1.1.0.20261109_211802_9d130d8d_develop` and add the explicit Epsilon runtime dependency (D4). Verify: `mvn clean package` green.
- [x] 5.2 Run esm2ui through `Esm2UiWork` in `UiCheck.transform` (D4). Verify: `UiCheckTest` (default Zeta runs; ETL asks for `judo-tatami-esm2ui-etl`) passes, and `validate` on DebateTest passes ui.
- [x] 5.3 Document the engine selection in `commands/validate.md`. Verify: doc updated in both copies.

## 6. Small fixes

- [x] 6.1 Item 16: test, then `--strict` prints the deprecation warning (D5). Verify: test passes with an unchanged exit code.
- [x] 6.2 Failed-script recipe in `model-mutations.md`, linked from `discard.md`. Verify: doc updated in both copies.

## 7. Integration

- [x] 7.1 `mvn clean package`. Verify: 256 tests, 0 failures.
- [x] 7.2 End-to-end with the standalone jar on a DebateTest copy: duplicate refused, move line, `validate --strict` warns and passes esm/ui. Verify: done.

## Workflow follow-up

- Rerun the field-report model's Maven build and `validate` on the new CLI to confirm item 13 end to end (the model and app build were not available here).
- Report the known issues (items 1, 2, 3, 6, 8, 9, 10, 14, 15) to the judo-meta-esm and judo-tatami owners.
