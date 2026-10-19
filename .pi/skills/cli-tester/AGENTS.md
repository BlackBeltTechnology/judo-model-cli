# cli-tester — abstract CLI test specs, runners, result lifecycle

Pristine model `~/demo/model/demo.model` (anonymized). Runners never use it directly: one copy per runner/merge side via `clone-demo.sh` (one model = one writer). Reports name it `demo` only.
Latest report: `<repo>/TEST-RESULTS.md`. Earlier reports: `results/archive/`.

| File | Purpose |
|------|---------|
| `SKILL.md` | Skill entry. Test categories, demo-model rule, results lifecycle, subagent orchestration (groups, order), measured-count validation. See change: cli-tester-subagents. |
| `results/.gitkeep` | Keeps `results/` tracked. |
| `results/archive/` | Earlier reports, `<date>-test-results.md` + legacy reports. Anonymized (`demo`). Never edited after archive. See change: cli-tester-subagents. |
| `results/runs/` | Scratch per-run group reports `runs/<date>/<group>.md` + merged `TEST-RESULTS.md`. Gitignored. |
| `scripts/clone-demo.sh` | `clone-demo.sh <name>` → copies `~/demo` to `~/demo-runs/<name>/` (APFS clone), prints MODEL_PATH; `--clean` stops copies' daemons + deletes `~/demo-runs`. See change: add-merge-command. |
| `scripts/prepare-demo-model.sh` | `prepare-demo-model.sh <project> [~/demo]`: copies source ESM + derived models, rewrites project name (lower/Cap/UPPER) → `demo`, writes real name to `~/demo/.redact`. Refuses when `.demo.dirty*` exists. See change: cli-tester-subagents. |
| `scripts/publish-results.sh` | `publish-results.sh <report.md>`: rejects report containing a `~/demo/.redact` name; moves old `<repo>/TEST-RESULTS.md` → `results/archive/<date>-test-results[-n].md`; copies report to `<repo>/TEST-RESULTS.md`. See change: cli-tester-subagents. |
| `tests/README.md` | Suite overview, architecture, category table, spec format (Purpose/Precondition/Action/Expected/Cleanup). |
| `tests/1000-concurrency.md` | Parallel reads, start/stop, save/discard during query. 1003/1005/1006/1009 RETIRED (parallel edits on one model unsupported → merge). See change: add-merge-command. |
| `tests/1300-merge.md` | Deterministic merge specs 1301-1318: base/a/b copies, `merge --base`, conflict kinds, `fix` round-trip, prefer/dry-run/json, input errors, no git. Needs add-merge-command. |
| `tests/1350-merge-scenarios.md` | LLM merge scenarios 1351-1356: parallel goal runners on own copies, merge runner resolves conflicts via CLI only, orchestrator Checks. Needs add-merge-command. |
| `tests/<NNN>-<topic>.md` | Other abstract specs per range (100 server … 1200 tracing/resolution). Command-agnostic; runner discovers syntax via `--help`. |

Runner subagent: `.pi/agents/cli-test-runner.md` (`@fast`).
