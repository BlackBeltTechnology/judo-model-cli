# 0003 — Mutation results report `success: false` in a field that is easy not to select

**Date:** 2026-09-15
**Severity:** medium — the CLI behaves correctly; the trap is that failure is invisible unless you
ask for it
**Status:** ⚠ **REVISED.** The original version of this finding claimed
`create(dataField:)` into a `TransferObjectForm` was a silent no-op. **That was wrong.** The
mutation works; it was failing on a bad argument, and the error was sitting in a field I had not
selected. Corrected below.

## The real behaviour

`create` / `update` return an `EsmMutationResult` with these fields:

```
success  Boolean      fqn  String     message  String
type     String       errors  MutationError
element  EsmElement   index   Int
```

Selecting only `{ __typename }` — which looks like a reasonable "did it work" probe — returns:

```json
{ "data": { "create": { "__typename": "EsmMutationResult" } } }
```

**A failed mutation and a successful one are indistinguishable in that response.** There is no
GraphQL-level `errors` array, so the call looks clean. A following `save` then reports
`[INFO] Model saved to: …` regardless, because saving a model with no changes is not an error.

Selecting `success` and `message` on the *same failing call* gives the full diagnosis immediately:

```json
{ "success": false,
  "fqn": "",
  "message": "Could not resolve reference target '_PZ94Bwq6Ee6tvPbknJiimg' for attribute 'dataType' on DataMember. Check the FQN format — expected forms: namespace separator '::', DataMember separator '.', … Use `{ esm { resolve(fqn: \"...\") { fqn _type } } }` to verify a reachable FQN before retrying." }
```

The message is genuinely good — it names the attribute, the unresolved value, and the way to check.

## The actual mistake: FQN-valued vs id-valued attributes are mixed

Reference attributes on mutation inputs are **not** uniform, which is what made this easy to get
wrong:

| attribute | expects | example |
|---|---|---|
| `dataType` | **FQN** | `rackinspect::types::Boolean` |
| `dataFeature` | **FQN** | `…::FaultRegistryReturnInput.returnReason` |
| `container` | **FQN** | `…::FaultRegistryReturnInput::FaultRegistryReturnInput_Form` |
| `hiddenBy` | **FQN** | `…::FaultRegistry.previewHidden` |

Passing an `xmi:id` (`_PZ94Bwq6Ee6tvPbknJiimg`) — which is what the `.model` file shows, and what
`hiddenBy` etc. *contain on disk* — fails. **The on-disk representation is ids; the mutation API is
FQNs.** Reading the model to find a value and pasting it into a mutation therefore does not work,
and fails invisibly under a `__typename`-only selection.

## Rule

**Always select `success` and `message` on every `create` / `update` / `delete`.** Never treat a
returned `EsmMutationResult` as proof of anything. Confirm with a file diff after `save`:

```bash
cp model/rackinspect.model /tmp/before
# … mutate … then judo-cli save
diff /tmp/before model/rackinspect.model    # empty output = nothing happened
```

`judo-cli server status` also reports `Unsaved Changes: no`, which is a fast way to see that a
mutation did not register before spending a `save`.

## Cost of getting this wrong

Four consecutive mutations were believed applied and were not, and the no-op was misdiagnosed as a
CLI defect in a form-container code path — including a "probe" against `OfferInput_Form` that
appeared to confirm the false theory, because *it failed for the same unchecked reason*. A
confirming experiment run through the same blind spot confirms nothing.

## Suggested improvement

`save` should report how many changes were written (`Model saved: 0 changes`), so a no-op is visible
without a diff.
