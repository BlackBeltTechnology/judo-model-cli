# judo-CLI Audit — rolling summary

Digest of `findings/`. This is the artifact to hand to judo-cli maintainers. Update it whenever a
finding is filed. Mechanics: `AGENTS.md` in this directory.

## Findings

| # | Date | Outcome | Severity | Title | Status |
|---|---|---|---|---|---|
| [0001](findings/0001-stale-cross-project-model-path.md) | 2026-09-08 | `misleading` | high | Every documented CLI example named another project's model file (413 occurrences / 41 files) | fixed |
| [0002](findings/0002-range-record-count-published-before-postcall.md) | 2026-09-15 | `unsupported` | medium | A scoping range interceptor cannot correct `recordCount` — the total is published before `postCall`, so a partner-scoped picker advertises the unscoped count | open (upstream) |
| [0005](findings/0005-operationform-operation-fqn-corrupts-widget-name.md) | 2026-09-17 | `misleading` | low | `operationForm.operation` given a full FQN (per ui-mutations.md) corrupts the widget name; same-TO operations resolve by simple name | open |
| [0006](findings/0006-escaped-quote-splits-graphql-query-argument.md) | 2026-09-20 | `unsupported` | medium | A `graphql` query containing an escaped double quote (`\"`) is split into several unmatched arguments; `" - "` inside a JQL `getterExpression` cannot be passed positionally | open |
| [0007](findings/0007-flat-update-input-is-rejected-by-schema.md) | 2026-09-22 | `misleading` | medium | `mutations.md` documents a flat `update(input: {<attr>: <value>})` form that does not exist in `EsmUpdateInput`; the real form is a typed per-element slot, documented nowhere | open |
| [0008](findings/0008-ui-widget-update-input-has-no-name.md) | 2026-09-23 | `unsupported` | medium | `OperationForm`/`DataColumn`/`DataFilter` update inputs have no `name`; a renamed operation's form must be recreated | open |
| [0009](findings/0009-save-reports-error-after-writing.md) | 2026-09-23 | `misleading` | medium | `save` printed "Failed to save model" after writing the full, consistent model to disk | open |
| [0010](findings/0010-trace-query-documented-but-absent.md) | 2026-09-23 | `misleading-docs` | low | The documented `trace { forward(...) }` root query does not exist | open |
| [0011](findings/0011-update-null-reference-silent-noop.md) | 2026-09-24 | `misleading` | medium | `update` with `hiddenBy: null` returns success but leaves the reference in place; no way to unset a single-valued reference | open |
| [0013](findings/0013-graphql-mutations-logged-as-queries.md) | 2026-09-26 | `misleading` | low | The wrapper audits every `graphql` call — mutations included — as `kind: query` | open |

## Improvement suggestions raised so far

| From | Suggestion |
|---|---|
| 0001 | Fail fast (or warn loudly) when `-m` names a nonexistent model file, naming the missing path and listing `model/*.model` candidates in the repo. A generic load error let one wrong path survive 413 documented occurrences. |
| 0005 | Fix `ui-mutations.md` "Add an OperationForm Action to a View" — for an operation on the view's own TO, `operation` must be the simple name, not a full FQN (which silently corrupts the widget name). Ideally the CLI should resolve a full FQN too, or reject it. |
| 0002 | Publish a range call's `recordCount` **after** `postCallInterceptors`, or read the field back from the payload afterwards — the mutable setter already implies that contract. Failing that, make it immutable (or warn on an interceptor write) so the API stops offering a correction it discards. |
| 0007 | Rewrite `mutations.md` § *Updating Elements* and the two EVL recipes showing a flat `update` to the typed-slot form, verified by introspection against `EsmUpdateInput` (the `create` section already does this). Best fix: name the inferred element kind in the rejection — *"`EsmUpdateInput` takes a typed slot; this FQN is an `enumerationType`"*. |
| 0006 | Stop quote/escape-processing the `graphql` `<query>` positional — it is one opaque string, not a command line. If that is not feasible, name the cause on rejection (*"the query contains an escaped double quote; use -f"*) instead of `Unmatched arguments from index N`, which reads as a syntax error in the query. |
| 0008 | Add `name` to every UI widget `*UpdateInput` (or have a form follow its operation's rename); until then document rename-by-recreate with `after:` + `force` delete. |
| 0009 | Make `save` report which phase failed, and keep the dirty-file state consistent with what reached disk. |
| 0011 | Honour `null` in `update` as "unset this single-valued feature" (EMF `eUnset`), or reject it with "unset is not supported" instead of returning `success: true`. |
| 0013 | In `.pi/bin/judo-cli`, classify a `graphql` call as `mutation` when its query text (inline or the `-f` file) starts with `mutation`. |

## Known ergonomics gaps

Not defects, but friction worth recording:

- **`judo_cli` is a shell alias, not a binary.** It resolves only in an interactive shell that
  sourced the developer's profile, so it is unavailable in CI, sandboxes, and subagents — the
  contexts agents actually run in. Worked around by `.pi/bin/judo-cli`. A real launcher shipped
  with the CLI would remove the need for a per-project wrapper.
- **The jar lives under `target/`.** `./judo.sh clean` removes it, and the resulting failure is a
  raw Java error rather than "run `./judo.sh build`". The wrapper now exits `69` with that
  message.

## Volume

Rebuild these counts from the log rather than trusting this section:

```bash
python3 - <<'EOF'
import json, collections
kinds, outcomes = collections.Counter(), collections.Counter()
for line in open('.pi/docs/judo-cli-audit/calls.jsonl'):
    if line.strip():
        r = json.loads(line); kinds[r['kind']] += 1; outcomes[r['outcome']] += 1
print('by kind   :', dict(kinds))
print('by outcome:', dict(outcomes))
EOF
```
