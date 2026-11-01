# Merge Scenarios — LLM (1350-1399)

Goal-level scenarios for LLM runners (`cli-test-runner`, `@fast`). Unlike 1300, the runner
gets a **modelling goal**, not commands: it must plan the edits, do them in its own copy, merge,
read the conflict report and resolve it **with CLI commands only** (the printed `fix` lines or
`merge … --take <key>`, or other flat commands it discovers with `--help` / `--schema`).
Contract: `docs/commands/merge.md`.

## How a scenario runs

1. Orchestrator: `clone-demo.sh 13xx-base`, `13xx-a`, `13xx-b` (+ `13xx-c` when named).
2. Two (or three) runner subagents work **in parallel**, each on its own copy with its own
   goal, then `save` their copy. They never touch another runner's copy.
3. One merge runner: `-m <A> merge <B> --base <BASE>` (then C), resolves every conflict as the
   scenario's resolution rule says, `save`s A.
4. Deterministic check (orchestrator, no LLM judgment): the listed **Check** queries/commands.

## Report requirements (every scenario)

- Per runner: the goal, every CLI command it ran, exit codes.
- The full merge report(s): `merged` line, every `conflict` block, `conflicts N`, exit code.
- Per conflict: the chosen resolution (keep mine / take theirs / other), the command run, and
  the re-merge `--dry-run` result after resolution.
- PASS only when: (a) every Check holds, (b) the final re-merge shows `conflicts 0` or only
  conflicts the rule says to keep as mine, and (c) no file was edited outside the CLI.

---

## Scenario 1351: Two Features, No Overlap
- **Runner A goal**: "Add an entity `Warranty` (fields: `startDate` date, `months` integer,
  required) in the entities package of the demo model, with a two-way relation from an
  existing equipment-like entity."
- **Runner B goal**: "Add an enumeration `Priority` (LOW, MEDIUM, HIGH) and use it as a new
  attribute `priority` on an existing ticket-like entity."
- **Resolution rule**: none expected.
- **Check**: merge exit 0, `conflicts 0`; A has `Warranty` (+ its relation) and `Priority`
  (+ `priority`); `validate --skip esm2ui,transform` passes.

## Scenario 1352: Same Entity, Different Renames
- **Runner A goal**: "Rename the address entity to `PostalAddress` and document why."
- **Runner B goal**: "Rename the address entity to `Location` and add a `country` string field."
- **Resolution rule**: take theirs for the name, keep both documentation edits if possible
  (if conflicting: keep mine).
- **Check**: merge exit 4 with a `change-change … name` conflict; after resolution the entity is
  `Location`, has `country`, re-merge `--dry-run` shows no name conflict.

## Scenario 1353: Delete vs Extend
- **Runner A goal**: "Remove an unused attribute of entity E (pick one that `delete --dry-run`
  allows)."
- **Runner B goal**: "Document that same attribute and make it required."
- **Resolution rule**: keep mine (the deletion wins).
- **Check**: `delete-change` conflict reported (also when B's change was to the default value);
  the attribute is absent in the end; the runner's report states it chose keep mine.

## Scenario 1354: Both Add the Same Concept
- **Runner A goal**: "Add an entity `Supplier` with `name` (string, required) and `taxId` (string)."
- **Runner B goal**: "Add an entity `Supplier` with `name` (string, required) and `email` (string)."
- **Resolution rule**: keep one `Supplier` with all three fields: keep mine, then add B's
  missing field with CLI commands.
- **Check**: `add-add` conflict reported; final model has exactly one `Supplier` with `name`,
  `taxId` and `email`; no `Supplier_theirs`; validation passes.

## Scenario 1355: Three Runners, Mixed Conflicts
- **Runners A, B, C**: each gets one goal from 1351/1352/1354 (A: 1352-A, B: 1352-B, C: 1354-B).
- **Resolution rule**: as in the source scenarios.
- **Check**: A merges B then C; all checks of the source scenarios hold in A.

## Scenario 1356: Agent Resolves From the JSON Report
- Setup of 1352, but the merge runner must use `merge --json` and run the `fixTakeTheirs` /
  `fixKeepMine` strings from the JSON.
- **Check**: as 1352; the report lists the JSON fields it used.

## Cleanup
`.pi/skills/cli-tester/scripts/clone-demo.sh --clean`
