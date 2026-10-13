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
| 560-589 | Model Authoring | `tests/560-authoring-commands.md` | EsmUtils cascades, atomic edits, --schema, feature placement, move/relocate, git save/merge |
| 600-699 | Dirty State | `tests/600-dirty-state.md` | Dirty tracking, dirty file |
| 700-799 | Persistence | `tests/700-persistence.md` | Save, discard |
| 800-899 | Dry-Run Mode | `tests/800-dry-run.md` | --dry-run on mutations |
| 900-999 | Error Handling | `tests/900-error-handling.md` | Invalid inputs, errors |
| 950-969 | Validation | `tests/950-validation.md` | ESM EVL, esm2ui/UI EVL and transform dry-run on the in-memory model |
| 1000-1099 | Concurrency | `tests/1000-concurrency.md` | File watchers, parallel |
| 1100-1199 | Help & Discovery | `tests/1100-help.md` | --help, introspection |
| 1200-1299 | Transformation Tracing | `tests/1200-transformation-tracing.md` | Cross-model tracing |

## Test Execution

### Before Running Tests
1. Ensure CLI JAR exists (see `judo-cli` skill for build instructions)
2. Ensure server is running or will auto-start
3. Check current syntax with `--help`

### During Tests
1. Use `-v` flag for verbose output
2. For mutations: verify before/after state
3. For queries: verify counts match source files

### After Tests
1. **Always discard** unsaved changes: `discard --force`
2. Review auto-generated logs in `results/`

## Automatic Command Logging

CLI commands are **automatically logged** by the `test-log.py` hook.

**Log Location:** `results/YYYY-MM-DD-cli-commands.md`

The hook captures:
- Timestamp of each command
- Full command executed
- Complete output

No manual documentation needed - just run the tests!

## Model Accuracy Validation

When testing queries, verify counts against source files:

```bash
# Count in file
grep -c 'xsi:type="structure:EntityType"' ~/rackinspect/model/rackinspect.model

# Count via CLI
java -jar $CLI_JAR -m $MODEL_PATH graphql '{ esm { entitytypes { totalCount } } }'
```

**Expected matches:**
- EntityType: 72
- Package: 18
- EnumerationType: 17
- TransferObjectType: 209
- DataMember: 1086
- OneWayRelationMember: 400
- TwoWayRelationMember: 22
- Operation: 152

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

Tests in different categories can run in parallel:
- Query tests (400-499) - Read-only, safe to parallelize
- Validation tests (950-959) - Read-only, safe to parallelize
- Server tests (100-199) - Must run alone
- Mutation tests (500-599) - Must run alone, cleanup between

**Parallel-safe combinations:**
- 400 + 950 + 1100 + 1200 (all read-only)
- 100 alone
- 500 + 600 + 700 + 800 (mutations, sequential with cleanup)

## Important Notes

1. **Never save to production model** during tests
2. **Always check dirty state** after mutation tests
3. **Verify PSM/ASM/RDBMS/UI** are loaded (not null)
4. **Test both interfaces** (GraphQL and simple query) when applicable
5. **Document exact commands** used for reproducibility
