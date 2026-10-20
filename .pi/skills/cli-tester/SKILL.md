---
name: cli-tester
description: JUDO Model CLI test specifications and documentation. Contains test categories, expected behaviors, and result documentation format. Use with the judo-cli skill for CLI runtime info.
hooks:
  PostToolUse:
    - matcher: Bash
      hooks:
        - type: command
          command: python3 "$CLAUDE_PROJECT_DIR/.claude/hooks/test-log.py"
---

# CLI Test Specifications

This skill defines what to test and how to document results. For CLI runtime info (paths, commands, build), see the `judo-cli` skill.

## Test Philosophy

Tests are **abstract** - they describe WHAT to verify, not exact commands. This makes tests resilient to CLI refactoring.

**Process:**
1. Read test specification (expected behavior)
2. Use `--help` to discover current command syntax
3. Translate specification to actual command
4. Execute and verify
5. Document results

## Test Categories

| Range | Category | File | Description |
|-------|----------|------|-------------|
| 100-199 | Server Lifecycle | `tests/100-server-lifecycle.md` | Start, stop, status, auto-start |
| 200-299 | Session Management | `tests/200-session-management.md` | Session files, persistence |
| 300-399 | Client Communication | `tests/300-client-communication.md` | Client-server protocol |
| 400-499 | Model Queries | `tests/400-model-queries.md` | GraphQL, simple query, filtering |
| 500-559 | Model Mutations | `tests/500-model-mutations.md` | Create, update, delete |
| 560-589 | Model Authoring | `tests/560-authoring-commands.md` | EsmUtils cascades, atomic edits, --schema, feature placement, move/relocate, save (no git) |
| 600-699 | Dirty State | `tests/600-dirty-state.md` | Dirty tracking, dirty file |
| 700-799 | Persistence | `tests/700-persistence.md` | Save, discard |
| 800-899 | Dry-Run Mode | `tests/800-dry-run.md` | --dry-run on mutations |
| 900-999 | Error Handling | `tests/900-error-handling.md` | Invalid inputs, errors |
| 950-969 | Validation | `tests/950-validation.md` | ESM EVL, esm2ui/UI EVL and transform dry-run on the in-memory model |
| 1000-1099 | Concurrency | `tests/1000-concurrency.md` | Parallel reads, save/discard during query, start/stop |
| 1100-1199 | Help & Discovery | `tests/1100-help.md` | --help, introspection |
| 1200-1299 | Transformation Tracing | `tests/1200-transformation-tracing.md` | Cross-model tracing |
| 1300-1349 | Merge (deterministic) | `tests/1300-merge.md` | Copies edited in parallel, `merge`, conflict reports, resolution via printed `fix` commands |
| 1330-1339 | Merge designer .aird | `tests/1330-merge-aird.md` | `merge --aird` on copies: layout conflicts, `aird:` keys, noise, dry run, model cause, missing .aird |
| 1350-1399 | Merge (LLM scenarios) | `tests/1350-merge-scenarios.md` | Goal-level parallel runners on own copies; merge runner resolves conflicts with CLI only |

## The Test Model is Always `demo`

Tests run against an **anonymized copy** of a real project, never the real project itself.
Results must only ever say `demo` — no real project name, path or FQN prefix.

```bash
# Once per run (or when the source project changed): build ~/demo from a real JUDO project
.pi/skills/cli-tester/scripts/prepare-demo-model.sh <real-project-dir>
# -> ~/demo/model/demo.model + ~/demo/application/model/target/generated-resources/model/demo-*.model
# every occurrence of the project name (any case) is rewritten to demo/Demo/DEMO
```

The real name is stored in `~/demo/.redact`; `publish-results.sh` refuses a report that contains it.
Mutation tests can never touch the real project: they edit the copy (still: always `discard --force`).

## Never Share a Model Between Runners

One model = one daemon session = one writer. Parallel edits on one model never work (that is by
design, not a bug to test). **Every runner, and every side of a merge test, gets its own copy:**

```bash
MODEL_PATH=$(.pi/skills/cli-tester/scripts/clone-demo.sh <group-or-side>)   # ~/demo-runs/<name>/model/demo.model
.pi/skills/cli-tester/scripts/clone-demo.sh --clean                          # after the run: stop copies' daemons, delete
```

`~/demo` itself is the pristine source of the copies; no runner uses it as `-m`.
Parallel editing is tested the supported way: copies edited in parallel, then `merge`d
(`tests/1300-merge.md`, `tests/1350-merge-scenarios.md`). Every merge test ends with all
conflicts resolved through CLI commands; the report must show the `conflict` blocks, the `fix`
chosen per conflict and the re-merge `--dry-run` result.

## Results Lifecycle

| Where | What |
|-------|------|
| `results/latest.md` | The **latest** run only, overwritten by every run (git history keeps earlier runs). Never write results to the repo root. |
| `results/runs/<date>/` | Scratch: per-group subagent reports of the run in progress (gitignored) |

Publish a finished report (overwrites `results/latest.md`):

```bash
.pi/skills/cli-tester/scripts/publish-results.sh results/runs/<date>/TEST-RESULTS.md
```

## Running as Subagents

Each parallel-safe group runs in its own subagent: `subagent_type: "cli-test-runner"`
(`.pi/agents/cli-test-runner.md`, model `@fast`). The orchestrator:

1. Builds the jar if missing, runs `prepare-demo-model.sh`.
2. Clones one demo copy per group (`clone-demo.sh <group>`) and passes its `MODEL_PATH` in the task.
   Because no two groups share a model (or a daemon), **all groups may run concurrently**.
3. Merge groups: 1300 runs as one runner with its own `-base/-a/-b` copies. For 1350 the
   orchestrator clones base/a/b(/c), spawns the side runners in parallel (each gets one copy and
   one goal), then one merge runner, then runs the scenario's Check itself.
4. Each runner writes `results/runs/<date>/<group>.md`; the orchestrator merges them into
   `results/runs/<date>/TEST-RESULTS.md` (summary table first) and calls `publish-results.sh`.

## Test Execution

### Before Running Tests
1. Ensure CLI JAR exists (see `judo-cli` skill for build instructions)
2. Ensure `~/demo/model/demo.model` exists (`prepare-demo-model.sh`) and clone one copy per runner
3. Server auto-starts per copy
4. Check current syntax with `--help`

### During Tests
1. Use `-v` flag for verbose output
2. For mutations: verify before/after state
3. For queries: verify counts match source files

### After Tests
1. **Always discard** unsaved changes: `discard --force`; then `clone-demo.sh --clean`
2. Publish the merged report with `publish-results.sh` (see Results Lifecycle)

## Automatic Command Logging

CLI commands are **automatically logged** by the `test-log.py` hook.

**Log Location:** `results/YYYY-MM-DD-cli-commands.md` (Claude Code only; pi runners record commands in their group report)

The hook captures:
- Timestamp of each command
- Full command executed
- Complete output

No manual documentation needed - just run the tests!

## Model Accuracy Validation

When testing queries, verify counts against source files:

```bash
# Count in file
grep -o 'xsi:type="structure:EntityType"' ~/demo/model/demo.model | wc -l

# Count via CLI
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ esm { entitytypes { totalCount } } }'
```

**Expected values are measured, not fixed:** the demo copy changes whenever it is rebuilt from
the source project, so derive each expected count with `grep -c` on `~/demo/model/demo.model`
at test time and compare it to the CLI count (EntityType, Package, EnumerationType,
TransferObjectType, DataMember, OneWayRelationMember, TwoWayRelationMember, Operation).

## Critical Test Validations

### Model Loading
- All 5 models should load: ESM, PSM, ASM, RDBMS, UI
- If any returns null/not bound, test FAILED

### Mutation Cycle
- Create -> Verify exists -> Update -> Verify changed -> Delete -> Verify gone
- Always discard after, never save to production model

### Query Consistency
- GraphQL and simple query should return same data
- Counts should match source file counts

## Parallel Testing Support

Every group runs on its own demo copy (own daemon), so all groups can run in parallel.
Within one group the order still matters: mutation specs (500-800) run sequentially with
`discard --force` between files; server specs (100) may stop/start only their own copy's daemon.
Never point two runners at the same `MODEL_PATH`.

## Important Notes

1. **Never save to production model** during tests
2. **Always check dirty state** after mutation tests
3. **Verify PSM/ASM/RDBMS/UI** are loaded (not null)
4. **Test both interfaces** (GraphQL and simple query) when applicable
5. **Document exact commands** used for reproducibility
