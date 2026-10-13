# Analysis — rackinspect judo-cli field report vs. this change

Source: `cli-user-reports/judo-cli-report/` (25 days, 5,806 calls, 17 findings; 19 files
because 0002/0005/0013 are each used twice). Core lesson: **98.8 % "ok" hides the serious
problems — they exit 0 or return `success:true`. The exit code is the least reliable signal.**

## Finding → design response

| Finding | Problem | Covered by this change? | Response |
|---|---|---|---|
| 0002 transform-reads-disk | `transform`/`validate` read disk, `graphql` reads dirty state; the validate gate checks the pre-mutation model | NO | NEW: every read/validate/transform SHALL operate on the in-memory dirty state, or refuse while dirty |
| 0009, 0014 | `save` prints failure after a correct write | partly (errors spec) | NEW: `save` reports the failing phase; exit code and dirty state match disk |
| 0012 | failed `update` still applies other fields | YES (atomic operation-bag) | keep; add test from finding |
| 0011 | `null` on single-valued ref = silent no-op | NO | NEW: `update --unset <field>` (eUnset); `null` either unsets or errors, never `success:true` no-op |
| 0013 list | many-valued ref cannot be emptied | NO | NEW: `update --clear <field>` / `--remove <field>=<fqn>` |
| 0003 | failure only in `success`/`message` fields | YES (typed commands, non-zero exit, stderr) | agent never selects GraphQL fields |
| 0004 UI EVL | UI validation throws the success string; `transform` never runs esm2ui | NO | NEW: `validate`/`transform` include esm2ui; surface the real constraint + element FQN |
| 0005 EVL | ESM EVL passes DERIVED→DERIVED, transform rejects it | partly | validation = EVL + transform dry-run; report which stage failed |
| 0005 FQN | full FQN in `OperationForm.operation` corrupts the name | YES (short-name resolution, `--add feature`) | resolve both short name and FQN, or reject FQN |
| 0008 | widget update inputs lack `name` | YES (complete properties-panel field set via `--set`) | add test: rename OperationForm/DataColumn/DataFilter |
| 0007 | documented flat `update` form does not exist | YES (`--schema` generated from code) | docs generated, never hand-written |
| 0010 | documented `trace` query absent | partly | `nextActions`/suggest only list commands that exist (derived, tested) |
| 0006 | escaped `\"` splits the graphql argument | YES (no inline JSON/GraphQL; `--file`/stdin) | JQL values via `--set k=@file` or stdin |
| 0001 | `-m` to a missing file gives a generic load error | NO | NEW: fail fast naming the path + candidate `model/*.model` |
| — | model file stores xmi:ids, API takes FQNs | partly (canonical FQN + xmi:id) | accept `xmi:id` wherever an FQN is accepted |
| dirty overlay | `.model.dirty` survives `git checkout`; re-run duplicates elements | NO | NEW: detect a stale overlay (base hash mismatch) and refuse; `status` shows dirty state |
| ergonomics | `judo_cli` is a shell alias; jar under `target/` | NO (packaging) | ship a real launcher; missing jar → actionable message |
| 0013 log | wrapper logs mutations as queries | out of scope (project wrapper) | moot once agents use typed commands |
| 0002 range | `recordCount` published before `postCall` | out of scope (platform) | — |

## What worked (keep)
- Read-only GraphQL with `where:` and FQNs (~5,000 calls): reliable. Typed `show` must
  keep that power (filters, FQNs).
- Mutations cover UI elements, not only entities.
- `create` with `before:`/`after:`; `delete(force:true)` cleans references.

## Their safe workflow = our requirements
Copy model aside → discard → mutations from files → always check success → re-read after a
failed update → save → verify dirty file is gone → diff → transform → build UI module.
Every manual step here is a CLI defect: atomicity (0012), honest save (0009), dirty-aware
transform (0002), UI validation (0004).

## Priority for the spec (new requirements)
1. Dirty-state consistency: reads, validate and transform see the same state; stale overlay detected.
2. Honest results: exit code and message always match the on-disk effect (save, update, null).
3. `--unset` / `--clear` for references.
4. Validation includes esm2ui and names the failing constraint and element.
5. Fail fast on a wrong `-m`; accept xmi:id; ship a launcher.
