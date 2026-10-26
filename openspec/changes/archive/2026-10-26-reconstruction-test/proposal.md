# Proposal

## Why

The unit tests and the cli-tester suite missed the row-operation `hiddenBy` rejection (finding 0017) and the `create { dataField }` NPE (finding 0018). Both were written from the same paraphrased rules as the spec and the code, and they checked the CLI against itself rather than against an independent oracle. A finished, Designer-built model is such an oracle: if the CLI is a faithful authoring tool, rebuilding that model through the CLI alone gives the same model. This test needs no knowledge of the CLI's code, so it can't share its blind spots. It is needed now because judo-meta-esm is moving the remaining ESM rules into EsmUtils, and this test is the CLI-side check that the move worked.

## What Changes

- New **reconstruction test**: a committed, black-box command script rebuilds a reference ESM model (northwind first) from a seed that contains only the root `Model`, using CLI commands alone. The rebuilt model is compared with the reference in a canonical, xmi:id-independent form. Any difference fails the test.
- Scripts are written as a Designer user would work. Elements that the Designer creates automatically (mappings, self-bindings, reverse members, parameters, inherited references, pages, widget EClasses) are never created explicitly, so differences in the automatic results show up in the diff.
- A wrongly rejected or failing command is a test failure. Scripts never work around it, and the reference is never edited by hand.
- A **known-differences ledger** names every accepted difference by finding id. The ledger may only shrink. Any difference not in the ledger fails the test, and so does a ledger entry that no longer occurs (it must be removed).
- A **coverage report** per target lists the ESM element types and features the target exercises.
- Runs deterministically in `mvn test`. A cli-tester test also replays the same script against the released jar.
- A second target (anonymized `demo`, which has row actions with `hiddenBy`) is added after northwind, so finding 0017 is covered.
- New **agent usability benchmark**. It measures how well different provider + model combinations discover and use the CLI. The cli-tester orchestrator (the main session) lists the configured roles, asks the user which roles to test, and starts one runner subagent per selected role in parallel. Each runner gets its own model copy and the same natural-language goals and no script. The orchestrator scores every run with the same canonical diff against the reference: how close it got, how many calls and mistakes it needed, how it recovered, which discovery aids it used, and how long it took. It then writes a comparison report per role.
- **cli-tester restructured** into three modes: deterministic reconstruction, the functional spec suite (existing), and the usability benchmark. A new runner agent definition, `.pi/agents/cli-usability-runner.md`, is added. It has no fixed model; the model is chosen at spawn time by role.

## Capabilities

### New Capabilities
- `model-reconstruction-test`: rebuilding reference ESM models through the CLI alone and proving the result equals the reference. This covers the script rules, the seed, canonical comparison, the known-differences ledger, the coverage report and the run entry points.

- `cli-agent-usability-test`: benchmarking how well LLM agents on different roles / provider + model combinations discover and use the CLI. Covers role selection, parallel runners, goal tasks, scoring against the reference, the mistake and recovery taxonomy, and the comparison report.

### Modified Capabilities
<!-- none: CLI command behavior is unchanged by this change -->

## Impact

- New test sources and resources: reference models, command scripts, ledger, canonical comparison and replay harness. No change to CLI runtime code.
- cli-tester: new test category for the reconstruction replay against the jar; `SKILL.md` gains the mode split and the usability-benchmark orchestration; new `.pi/agents/cli-usability-runner.md`; `results/` gains a usability report.
- Token/cost use of the benchmark scales with roles × goals × repetitions. The user picks these per run.
- Depends on the existing `EsmModelCompare` / FQN resolution in judo-meta-esm (read-only use). Defects the test finds are reported as findings and fixed in later changes (CLI or judo-meta-esm), not here.
- CI: the build fails on any unlisted difference. Expect ledger entries for 0017/0018 and the related Designer-parity gaps until the judo-meta-esm EsmUtils work lands.
