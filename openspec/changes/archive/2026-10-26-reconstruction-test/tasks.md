# Tasks

## 1. Canonical form and comparison

- [x] 1.1 Implement the canonical serializer (D3: containment paths with feature + same-name index, references as paths, ordered many-valued features, `xmi:id` excluded, `volatile.txt` honoured). Verify with a unit test that a model and its re-serialized copy with regenerated xmi:ids give identical canonical text, and that sibling path collisions fail loudly.
- [x] 1.2 Implement the canonical diff (missing / extra / changed by key). Verify with unit tests on small hand-built pairs, one per difference kind, including an order change in a many-valued feature.
- [x] 1.3 Implement coverage computation (D7). Verify with a unit test that a two-class model reports both EClasses and their set features, with "reproduced" true only when all their lines matched.

## 2. Ledger

- [x] 2.1 Implement the ledger parser and checker (D5): entries need a finding id; an unlisted difference or failed step fails; a stale entry fails with "remove entry". Verify with unit tests covering listed, unlisted, stale and a missing finding id.

## 3. Replay harness

- [x] 3.1 Implement script parsing (D1 format: one invocation per line, `#` comments, heredoc GraphQL blocks). Verify with a unit test over a sample script.
- [x] 3.2 Implement in-process replay (D2): temp copy of the seed, fresh server per target, each line through the CLI command entry point, step failures recorded and replay continued (D6), save, load the result. Verify with a 5-line sample script against a tiny seed: the rebuilt model contains the created elements, and a deliberately wrong step is recorded and doesn't stop replay.
- [x] 3.3 Run the same replay twice and assert the canonical forms are identical (spec: Replay is deterministic).

## 4. Northwind target

- [x] 4.1 Create `reconstruction/northwind/seed.model` from the reference root (D4). Verify the seed contains only the root `Model`.
- [x] 4.2 Write `reconstruction/northwind/script.cli` black-box: a subagent given only the reference model, `--help` and `--schema` output (no `src/main` access), Designer-style, with no explicit creation of automatic elements and no workarounds. Verify with an independent review of script vs. reference: every step has a Designer equivalent and no step creates an automatic element.
- [x] 4.3 First replay. Turn every difference and failed step into a finding (`findings/00NN`), and fill `reconstruction/northwind/known-diffs.md` and `volatile.txt` (each with a reason). Verify that the JUnit `ReconstructionTest` passes with the ledger and fails when any ledger line is removed.
- [x] 4.4 Document the test in `.pi/skills/cli-tester/tests/README.md` and the per-directory `AGENTS.md` rows (script rules, ledger rules, how to add a target). Verify the documented command for one target runs as written.

## 5. cli-tester jar variant

- [x] 5.1 Add a cli-tester spec file `tests/1400-reconstruction.md` that replays `reconstruction/<target>/script.cli` through the jar on a cloned copy and runs the same comparison and ledger. Verify that a cli-test-runner run reports the same result as the JUnit run for northwind.

## 6. Second target (demo with row-action `hiddenBy`)

- [x] 6.1 **Deferred to change `esm-authoring-api-migration`** (the 0017 regression target belongs with the API switch that fixes it; demo is ~3–4× northwind). Prepare an anonymized `demo` reference that contains row actions with `hiddenBy` (`prepare-demo-model.sh`). Verify no `.redact` name appears in the committed files.
- [x] 6.2 **Deferred to change `esm-authoring-api-migration`** (with 6.1). Create its seed, black-box script and ledger as in 4.1–4.3. Verify the row-action `hiddenBy` step is either reproduced or in the ledger as finding 0017, and the JUnit run passes with the ledger.

## 7. cli-tester restructure

- [x] 7.1 Restructure `.pi/skills/cli-tester/SKILL.md` into modes A/B/C (D9): Reconstruction, Functional specs (existing content moved, not changed), Usability benchmark. Verify that every existing section is still reachable and the category table includes `1400`.
- [x] 7.2 Update `.pi/skills/cli-tester/AGENTS.md`, `tests/README.md` and `.pi/agents/AGENTS.md` rows for the new files. Verify `kb_search "usability benchmark"` returns the skill section.

## 8. Usability benchmark

- [x] 8.1 Write `reconstruction/northwind/goals.md` (D12): ordered goals with natural-language text and scope prefixes, no CLI command names. Verify the union of the scopes covers the whole northwind canonical form, and that a scan for CLI verbs in the goal text finds none.
- [x] 8.2 Add `.pi/agents/cli-usability-runner.md` (D10): no `model:`, tools read and bash, CLI-only rules, forbidden paths, call and time budget from the task, `save` at the end, final summary format. Verify `Agent(subagent_type: "cli-usability-runner", model: "@free")` starts with the `@free` model, as seen in the dashboard timeline.
- [x] 8.3 Add `scripts/cli-logged.sh` (D13): JSONL per call with args, exit, duration and output heads. Verify that a failing and a succeeding call produce two well-formed lines.
- [x] 8.4 Add the scoring step: the canonical diff of the runner's saved model limited to goal scopes. Verify with a unit test on a partial model: the matched, missing, extra and wrong counts are correct.
- [x] 8.5 Add classification and recovery analysis over `calls.jsonl` (D13 rules). Verify with fixture logs that contain one recovered mistake, one CLI defect and one environment failure.
- [x] 8.6 Document the orchestration in `SKILL.md` mode C (D11): `list_roles` → `ask_user` multi-select with the resolved model per role → goals and repetitions → run-count confirmation → one clone per run → all `Agent` calls in one block → scoring → report → `publish-results.sh`. Verify by running the benchmark with `@fast` and `@free` on the first two goals.
- [x] 8.7 Add the report template and the publish target `results/usability-latest.md` (D14), anonymized. Verify the report from 8.6 contains the per-role table, top mistakes, CLI defects and suggestions, and that `publish-results.sh` accepts it.

## 9. Integration

- [x] 9.1 Run `mvn test` and the cli-tester reconstruction category. Verified 2026-10-26 on judo-meta-esm 1.2.0-SNAPSHOT for the one existing target (northwind): 186 tests green; JUnit and jar (1400) give identical 593 differences + 54 failed steps, ledger ok, coverage printed. Second target: see 6.x. Verify both targets pass with their ledgers and the coverage tables are printed.
- [x] 9.2 **Deferred to change `esm-authoring-api-migration`**: only two providers are usable now (`@free` resolves to a deprecated model); the 8.6 run (`@fast` + `@free`, G01–G02) exercised every path (report, partial score for a failed runner, forbidden-path check). Run one usability benchmark with at least three roles from different providers. Verify that every selected role appears in the report, failed runners are reported with partial scores, and no runner read a forbidden path.

## Workflow follow-up

- Remove ledger entries as the CLI / judo-meta-esm EsmUtils fixes land, until each ledger is empty.
- Archive the change after review.
