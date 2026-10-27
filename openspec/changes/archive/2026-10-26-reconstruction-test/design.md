# Design

## Context

See proposal.md (Why). Facts that shape the approach:
- Reference: `src/test/resources/aird/northwind/model/northwind-esm.model` (≈158 KB; 22 EntityTypes, 16 TOs, 99 DataMembers, 85 DataColumns, 51 DataFields, 23 TabularReferenceFields, 6 OperationForms, 5 ActorTypes, 28 Measures). The same model also exists as `judo-meta-esm/northwind-model`.
- Northwind has no `hiddenBy` and few row actions, so it can't reproduce finding 0017. A second target is needed.
- The CLI already runs mutations in-process in unit tests (the `MutationFixture` pattern) and over the jar (cli-tester). There is no `init` command, so the seed is a file.
- judo-meta-esm offers `EsmModelCompare.diff`, but EMF Compare matches by xmi:id, and rebuilt ids always differ.

## Goals / Non-Goals

**Goals:**
- An oracle-based, black-box check that the CLI reproduces Designer-made models.
- Deterministic and CI-friendly, with differences reported precisely enough to file a finding.

**Non-Goals:**
- Fixing the defects it finds. Those go to later CLI or judo-meta-esm changes.
- Testing `.aird` layout, transform output, or round-trip of the Designer's view state.
- Generating the scripts automatically.

## Decisions

### D1. Committed, hand-curated scripts, written black-box
An agent writes the script once per target. It sees only the reference model, `--help` and `--schema`, never `src/main`. The script is committed as `reconstruction/<target>/script.cli`: one CLI invocation per line, without the `-m` prefix, plus `#` comments; a multi-line GraphQL document is allowed as a heredoc block.
- *Alternative, a generator that walks the model and emits commands:* rejected. The generator would encode the same assumptions about how the CLI maps intent to elements as the code under test.
- When a script is written and a step fails, the author records the failure (ledger) and moves on. The author never reshapes the step to make it pass (spec: No workarounds).

### D2. Replay in-process through the picocli command layer
A JUnit harness copies the seed to a temp dir, then runs each script line through the same command entry point the daemon uses (the CLI's own argument parsing and command classes) against a fresh in-memory server for that file. It saves at the end and loads the result.
- This keeps it deterministic (fresh state, no daemon reuse) and fast enough for `mvn test`.
- The cli-tester variant replays the same file line by line through the jar (`judo-cli -m <copy> <line>`) on a `clone`-style copy.
- *Alternative, jar only:* rejected for CI, because it is slower and depends on an external build.

### D3. Canonical form instead of EMF Compare
Both models are serialized to a sorted, line-based canonical text:
`<containment path>|<feature>=<value>`
- **Paths** are built from names along the containment tree, with the containment feature and the index among same-named siblings: `northwind/entities/Customer#members[3]`. FQN alone is not enough, because UI widgets and derived-name elements may share names.
- **References** are written as the target's canonical path.
- **Many-valued features** keep their order.
- **Ignored:** `xmi:id`, plus a `volatile.txt` list per target. Each line has the form `<EClass>.<feature> — <reason>` (for example `Model.metaVersion` if the seed and reference differ). Start with the list empty and add only with a reason.

The comparison is a line diff: missing lines, extra lines, and changed values matched by the same key.
- *Alternative, EMF Compare with matching by content:* rejected. It is non-deterministic for similar siblings and its output is hard to read.

### D4. Seed
The seed is created once from the reference by keeping only the root `Model` attributes. It is committed as `reconstruction/<target>/seed.model`. Its root `xmi:id` is irrelevant because ids are ignored.

### D5. Ledger
`reconstruction/<target>/known-diffs.md` holds entries of the form `- <finding-id> <canonical line or step number> — <short reason>`.
- Matching is exact on the canonical key, or on the script step number for failed steps.
- An unlisted difference fails; a stale entry fails ("remove entry").
- New entries require a finding id. The initial entries for northwind come from the first replay and are classified into findings before merge.

### D6. Step failures do not stop replay
A rejected or failing step is recorded with its message, and replay continues. Later differences that depend on the failed step are therefore expected; the ledger lists the step, and the step's dependent lines carry the same finding id. This gives a full picture per run instead of only the first error.

### D7. Coverage
Coverage is computed from the canonical form of the reference: the set of `EClass` values and of `EClass.feature` keys. "Reproduced" means every line with that key matched. It is printed as a table in the test output and in the cli-tester report.

### D8. Second target
Use an anonymized `demo` reference built with `prepare-demo-model.sh` from a model with row actions using `hiddenBy`. It is committed only after anonymization is verified (no `.redact` names). It is added as a separate task group after northwind is green-with-ledger.

### D9. cli-tester has three modes
`SKILL.md` is restructured into:
- **A. Reconstruction**: deterministic. JUnit, plus jar replay `1400`.
- **B. Functional specs**: the existing 100–1350 suite with `cli-test-runner` on `@fast`. Unchanged apart from moving under this heading.
- **C. Usability benchmark**: non-deterministic agents, deterministic scoring.

The skill says which mode answers which question: A answers "is the CLI correct", B answers "does each command behave as specified", C answers "can model X use it".

### D10. Roles drive the model; one agent definition
A new `.pi/agents/cli-usability-runner.md` has **no fixed `model:`**. Tools are read and bash only: no write, and no file access outside its copy. Rules: CLI only, no hand edits of the model, no reading `src/`, `reconstruction/` or the reference, and `save` at the end.
- The orchestrator starts it with `Agent(subagent_type: "cli-usability-runner", model: "@<role>")`, which overrides the agent's model per spawn. So the role (and the active preset) decides the provider and model. Testing a new combination means assigning a role, not changing the skill.
- Parallelism: all runner `Agent` calls are issued in one tool-call block, because each call is synchronous on its own.
- *Alternative, one agent file per role:* rejected, because it duplicates the definition and goes stale when roles change.

### D11. Role selection flow
The orchestrator:
1. Calls `list_roles`, which gives the role → model ref plus presets.
2. Asks the user with a multi-select over the roles, showing the resolved model next to each name, and then asks for goals and repetitions (default: all goals of the northwind target, 1 repetition).
3. Estimates the number of runs (roles × repetitions) and confirms.
4. Clones one copy per run with `clone-demo.sh`-style cloning of the target seed.

Duplicate models (two roles resolving to the same ref) are flagged, and the user may drop them.

### D12. Goals come from reconstruction targets
`reconstruction/<target>/goals.md` splits a target into ordered goals, each with:
- **id**
- **natural-language text:** what the model must contain, written as a requirement, not as steps
- **scope:** the canonical-path prefixes the goal covers, used for scoring

A goal must not name CLI commands. Scoring uses the canonical diff limited to the goal scopes (D3) on the runner's saved model.
- *Alternative, freeform tasks without a reference:* rejected, because they can't be compared across models.

### D13. Capturing and classifying calls
Runners call the CLI through a thin wrapper, `scripts/cli-logged.sh`. It appends one JSON line per call (args, exit, duration, stdout/stderr head) to `runs/<date>/<role>-<rep>.calls.jsonl`.
- **Classification** is done by the orchestrator after the run, with a fixed rule set:
  - exit ≠ 0 with a `valid`/`fix` line, or a picocli usage error → agent mistake;
  - exceptions and stack traces → CLI defect;
  - a rejection of a value that occurs in the reference at the goal scope → CLI defect;
  - a missing jar or daemon → environment.
- **Recovery:** the next call on the same command or element succeeds; the aid is the `valid`/`fix` token reused, or a `--help`/`--schema`/query call between the two.
- **Timing and tokens** come from the `Agent` result timeline when provided. Otherwise only the wall time is reported.

### D14. Report
The report is written to `results/usability-latest.md` through `publish-results.sh`, anonymized. It contains:
- a per-role table;
- the top mistakes per role and overall;
- CLI defects with suggested finding titles;
- suggestions such as "did you mean" candidates, ranked by how many runs they would have saved.

Scratch output goes to `results/runs/<date>/usability/`.

## Risks / Trade-offs

- [Benchmark cost and quota exhaustion on paid roles] → Show the run count before starting. Report partial results (spec: runner failure does not abort the run). The `@free` role is available for cheap smoke runs.
- [Runners cheat by reading the reference or the scripts] → The agent has no write tool, and its instructions forbid reading `reconstruction/`, `src/` and test resources. The orchestrator flags any read of those paths found in the call log or timeline as invalidating that run.
- [A weak model loops forever] → Each runner has a call budget and a time budget, set in the task. Hitting the limit ends the run with reason `budget`.

- [A script may unintentionally encode a workaround] → Script review checks that each step has a Designer equivalent. The reviewer reads only the script and the reference.
- [Canonical paths collide for unnamed or same-named siblings] → Include the containment feature and the same-name index in the path. Fail loudly on a collision.
- [The ledger starts large while ESM rules are moved into EsmUtils] → This is expected. The ledger may only shrink, and each entry points to a finding.
- [Northwind built by an older Designer may contain values the current Designer would no longer produce] → Record these with reason `legacy-reference` and a finding id. Never edit the reference.
- [Replay time on large targets] → Run in-process, with one session per target. Run the jar variant only in cli-tester.
