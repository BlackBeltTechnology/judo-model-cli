# cli-tester — abstract CLI test specs, runners, result lifecycle

Pristine model `~/demo/model/demo.model` (anonymized). Runners never use it directly: one copy per runner/merge side via `clone-demo.sh` (one model = one writer). Reports name it `demo` only.
Latest report: `results/latest.md` (only report kept, overwritten each run; never in repo root).

| File | Purpose |
|------|---------|
| `SKILL.md` | Skill entry. Three modes: A Reconstruction (→ `model-reconstruction` skill), B Functional specs (categories, demo-model rule, results lifecycle, `cli-test-runner` orchestration, measured-count validation), C Usability benchmark (`list_roles` → ask roles/goals/reps → one copy per run → all `cli-usability-runner` spawns in one block with `model: "@<role>"` → score + analyze → report → `publish-results.sh … usability-latest`). See change: cli-tester-subagents, reconstruction-test, reconstruction-as-skill. |
| `results/.gitkeep` | Keeps `results/` tracked. Its text states the naming of stored test results, `YYYY-MM-DD-results.md`, and points to `../SKILL.md` for the result format. |
| `results/latest.md` | Latest full test report (summary table + group reports). Overwritten by `publish-results.sh` each run. Anonymized (`demo`). |
| `results/runs/` | Scratch per-run group reports `runs/<date>/<group>.md` + merged `TEST-RESULTS.md`. Gitignored. |
| `findings/<id>-<slug>.md` | CLI findings from reconstruction runs (0019+, continuing the user-report numbering): status, what happens, repro, fix direction. 0021/0025/0026/0031 ignored (reference history); 0019/0027/0029/0030 closed; 0024/0032/0034 closed; 0033 open (flaky transaction). See change: reconstruction-test, reconstruction-as-skill. |
| `results/usability-latest.md` | Latest usability-benchmark report (mode C), from `templates/usability-report.md`, published with `publish-results.sh <report> usability-latest`. Anonymized. See change: reconstruction-test. |
| `scripts/cli-logged.sh` | `cli-logged.sh <calls.jsonl> <judo-cli args>`: runs the standalone jar, passes output + exit through, appends `{ts,args,exit,ms,out,err}` JSONL; `CLI_CALL_BUDGET=n` refuses call n+1 (exit 3). Usability runners call the CLI only through it. See change: reconstruction-test. |
| `scripts/clone-demo.sh` | `clone-demo.sh <name>` → copies `~/demo` to `~/demo-runs/<name>/` (APFS clone), prints MODEL_PATH; `--clean` stops copies' daemons + deletes `~/demo-runs`. See change: add-merge-command. |
| `scripts/prepare-demo-model.sh` | `prepare-demo-model.sh <project> [~/demo]`: copies source ESM + derived models, rewrites project name (lower/Cap/UPPER) → `demo`, writes real name to `~/demo/.redact`. Refuses when `.demo.dirty*` exists. See change: cli-tester-subagents. Also copies project-root `*.aird` anonymised (links → `model/demo.model`) for `merge --aird` tests. See change: add-aird-merge |
| `scripts/publish-results.sh` | `publish-results.sh <report.md> [<name>]`: rejects report containing a `~/demo/.redact` name; overwrites `results/<name>.md` (default `latest`; mode C `usability-latest`). No archive, nothing in repo root. See change: cli-tester-subagents. |
| `scripts/test_usability_analyze.py` | Fixture tests for `usability-analyze.py` (recovered mistake via valid hint, CLI defect by stack trace + reference value, environment, help aid). `python3 -m unittest`. See change: reconstruction-test. |
| `scripts/usability-analyze.py` | `usability-analyze.py <calls.jsonl> [--reference <canonical>] [--json]`: classifies failed calls agent-mistake / cli-defect / environment (fixed rules, reference values), recovery + aid (valid-fix/help/schema/query/retry), top mistakes, defects. See change: reconstruction-test. |
| `tests/README.md` | Suite overview, architecture, category table, spec format (Purpose/Precondition/Action/Expected/Cleanup). Reconstruction section points to the `model-reconstruction` skill. See change: reconstruction-as-skill. |
| `tests/1000-concurrency.md` | Parallel reads, start/stop, save/discard during query. Parallel edits on one model unsupported by design (1003/1005/1006/1009 removed) → merge tests 1300/1350. See change: add-merge-command. |
| `tests/1300-merge.md` | Deterministic merge specs 1301-1318: base/a/b copies, `merge --base`, conflict kinds, `fix` round-trip, prefer/dry-run/json, input errors, no git. Needs add-merge-command. |
| `tests/1330-merge-aird.md` | Deterministic `merge --aird` specs 1330-1339: base/a/b copies, designer simulated by perl edits of `.aird` layout, `aird:` keys, fix round-trip, prefer/dry-run/json, changeId noise, model cause, missing .aird. See change: add-aird-merge. |
| `tests/1350-merge-scenarios.md` | LLM merge scenarios 1351-1356: parallel goal runners on own copies, merge runner resolves conflicts via CLI only, orchestrator Checks. Needs add-merge-command. |
| `tests/<NNN>-<topic>.md` | Other abstract specs per range (100 server … 1200 tracing/resolution). Command-agnostic; runner discovers syntax via `--help`. |

Runner subagent: `.pi/agents/cli-test-runner.md` (`@fast`).
