# judo-cli: field report from the rackinspect project

**Period:** 2026-09-08 → 2026-10-05 (25 active days) · **CLI:** judo-cli 1.0.0 (project build) ·
**Model:** `model/rackinspect.model` (JUDO ESM)

This report covers what the judo-cli did well, where it misled us, and what it could not do at all.
It draws on the project's audit trail (`.pi/docs/judo-cli-audit/`), where every CLI call is logged
and every confirmed defect gets its own finding, plus lessons we recorded while working.
The original findings are in `findings/`.

---

## 1. Usage at a glance

| Metric | Value |
|---|---:|
| Logged invocations | **5,806** |
| by kind: query / mutation / pipeline / server / other | 5,238 / 235 / 214 / 71 / 48 |
| Outcome `ok` | 5,737 (98.8 %) |
| Outcome `error` (exit 1: 25, exit 2: 37) | 62 |
| Hand-flagged `misleading` / `unsupported` | 4 / 3 |
| Findings filed | **17** (1 fixed, 16 open) |

The `kind` split is skewed. Every `graphql` call is logged as `query`, mutations included
(finding 0013), so the real mutation count is well above 235.

**What 98.8 % "ok" hides:** most of the serious problems below **exit 0 or report `success: true`**.
The exit code is the CLI's least reliable signal.

---

## 2. The main problems

### A. The CLI says one thing, and the model on disk says another (highest impact)

| # | Problem | Severity |
|---|---|---|
| 0002 | `transform` reads the **on-disk** model, while `graphql` reads the **in-memory dirty** state. The documented "validate before save" gate checks the *pre-mutation* model and exits 0. | high |
| 0009 / 0014 | `save` prints *"Failed to save model"* and exits 1, yet it has already written a correct, complete model to disk. | medium |
| 0011 | `update` with `null` on a single-valued reference returns `success: true` and changes nothing. | medium |
| 0012 | `update` returns `success: false` but has still applied the *other* fields in the same input. Updates are not atomic and are not rolled back. | medium |
| 0003 | A failed mutation is reported only in the `success` / `message` fields. If you select only `__typename`, the failure looks like a silent no-op. | medium |

Mutations go into a hidden overlay, `model/.rackinspect.model.dirty`. The Maven build never sees
that file until `save` runs. The overlay also **survives `git checkout`** of the model file.
If you re-run a mutation script without `discard --force`, you get duplicate elements.

### B. The UI validation hides its own errors

| # | Problem | Severity |
|---|---|---|
| 0004 | The frontend build fails with `UiValidationException: All constraints have been satisfied`. That is the *success* string, used as the error message. No constraint is named, even with `mvn -X`. The bytecode confirms the cause: when the violation lists are empty, the formatter returns that literal string. |  high |
| 0004 | `judo-cli transform` runs only ESM→PSM→ASM→RDBMS. **It never runs esm2ui.** A UI-breaking change can pass the CLI and then fail the build. CLI-green is not build-green. | high |
| 0005 | `validate --model esm` accepts a DERIVED→DERIVED reference, and `transform` then rejects it. | medium |

The only way we found the failing element was **bisecting the model file** and rebuilding the UI
module for each half.

Triggers we confirmed this way:
- An `OperationForm` whose input transfer object has an empty form.
- `OperationForm`s nested inside an `ActionGroup`.
- `TabularReferenceField` columns on unmapped input TOs.

### C. Things the CLI cannot do (`unsupported`)

| # | Cannot do | Workaround |
|---|---|---|
| 0008 | Rename a UI widget (`OperationForm`, `DataColumn`, `DataFilter`): their update inputs have no `name` | Delete with `force: true` and recreate (using `before:` / `after:`) |
| 0011 | Unset a single-valued reference (`hiddenBy`, `enabledBy`, …) | Point it at an always-true/false flag, or edit the XMI by hand (last resort) |
| 0013 | Empty a many-valued reference (`performableActions: []`) | Force-delete the referenced elements, then save |
| 0006 | Pass a positional query that contains `\"`: picocli splits it into *"Unmatched arguments from index N"* | Use `-f query.graphql --variables-file vars.json` |
| 0002 * | Correct `recordCount` from a range interceptor: the platform publishes it before `postCall` | None. Open upstream (*platform defect, not CLI*) |

### D. Wrong or missing documentation

| # | Problem |
|---|---|
| 0001 | Every documented example pointed at another project's model file (413 occurrences in 41 files). The CLI's generic load error let this go unnoticed. **Fixed** in our docs. |
| 0007 | The documented flat `update(input: {attr: value})` form does not exist. The real form uses a typed per-element slot (`input: { operation: {...} }`), and no documentation covers it. |
| 0005 | The UI-mutation recipe passes a full operation FQN to `operationForm.operation`, which corrupts the widget name. Use the simple name instead. |
| 0010 | The documented `trace { forward(...) }` query does not exist. |
| — | The mutation API takes **FQNs**, but the `.model` file stores **xmi:ids**. A value copied from the file does not resolve. |

### E. Ergonomics

- `judo_cli` is a shell alias, not a binary, so it is missing in CI, sandboxes and subagents. We wrote a wrapper (`.pi/bin/judo-cli`).
- The jar lives under `target/`, so `./judo.sh clean` deletes it, and you get a raw Java error. Our wrapper now exits 69 with "run ./judo.sh build".
- The wrapper logs `graphql` mutations as queries (0013).

---

## 3. What worked well

- Read-only GraphQL over the ESM (`where:` filters, FQNs). It was reliable and accounts for about 5,000 calls.
- Mutations cover **UI elements too** (DataField, Group, TabBar, OperationForm, DataColumn, MenuItem*, …). They are not limited to entities.
- `create` with `before:` / `after:` placement. `delete(force: true)` cleans up the references.
- A fast UI feedback loop: building only `application/frontend-react/model` (about 25 s) beats a full `./judo.sh build`.

---

## 4. Safe workflow we settled on

1. Copy `model/rackinspect.model` aside, then run `rm -f model/.rackinspect.model.dirty && judo-cli discard --force`.
2. Run mutations from `-f` files. **Always select `{ success message }`.**
3. After any failed `update`, **re-read the element**. It may be partly applied.
4. `save` → check that the dirty file is gone → line-diff against the copy. **Do not trust the `save` message.**
5. Only *after* `save`, run `transform --load`, then build the UI module. The CLI does not validate the UI.

---

## 5. Top requests for the judo-cli maintainers

1. Make `transform` / `validate` use the dirty in-memory state, or refuse to run while it exists (0002).
2. Never raise "All constraints have been satisfied" as an error. Surface the real Epsilon exception and its log (0004). Add an `esm2ui` step to `transform`.
3. Make `update` atomic, and treat `null` / `[]` as unset, or reject them explicitly (0011, 0012, 0013).
4. Have `save` report which phase failed, and keep the dirty-file state consistent with what is on disk (0009, 0014).
5. Add `name` to the UI widget update inputs (0008).
6. Treat the `graphql` query argument as one opaque string (0006).
7. Fail fast, with candidate paths, when `-m` names a missing file (0001).
8. Fix the docs: the typed `update` slot (0007), the operation simple name (0005), `trace` (0010).

---

*Contents: `README.md` (this file) · `findings/` (17 original write-ups) · `SUMMARY.md` (maintainer digest) · `stats.txt`.
The raw call log is not included because it contains machine-local paths. The aggregate figures above come from it.*
