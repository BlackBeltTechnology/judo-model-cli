# 0002 — A scoping range interceptor cannot correct `recordCount`; the total is published before `postCall`

- **Date:** 2026-09-15
- **Outcome:** `unsupported`
- **Severity:** medium — a partner-scoped picker advertises another partner's row count
- **Status:** open (upstream)
- **Raised by:** change `add-preliminary-fault-service-impl`, task 7.3
- **Re-confirmed:** 2026-09-16 by `add-preliminary-faults-range-interceptor` task 0.2 — now a **five**-interceptor defect

> **Not a CLI invocation.** This audit trail is the project's channel for judo-platform defects, so
> the finding is filed here even though no `judo-cli` call produced it; there is no corresponding
> `calls.jsonl` line to mark `misleading`. The evidence is the dispatcher's own sources.

## What was tried

Scoping the four location pickers of `PreliminaryElementFaultInput` with
`OperationCallInterceptor`s on the generated `_getRangeReference<Rel>` behaviours: suppress the
unscoped query with `ignoreDecoratedCall() = true`, re-query through the DAO in `postCall`, and
report the narrowed total so a paged picker pages over what it actually serves.

## What was expected

That setting the total from the interceptor works. The payload offers
`GetReferenceRangeCallPayload.setRecordCount(long)`, and the handover document this capability was
designed from told the implementer to call it:

> *"None calls `setRecordCount(long)`, so the paging total reflects the unfiltered set while the
> rows are filtered. Invisible in a dropdown, visible in a paged picker. **Set it.**"*
> — `docs/Ticketing/HANDOVER_2026-09-11_service-layer-design.md` §5

## What happened

The setter exists, is callable, and has no effect. The behaviour publishes the count into the
response **before** the post-call interceptors run, so whatever an interceptor writes afterwards is
never read:

```
GetReferenceRangeCall:150-153   publishes RECORD_COUNT_KEY
GetReferenceRangeCall (after)   invokes postCallInterceptors
```

**Re-confirmed from the shipped bytecode (2026-09-16).** The original measurement was read from
`GetInputRangeCall`'s sources; `add-preliminary-faults-range-interceptor` needed the
`GetReferenceRangeCall` form specifically and no sources jar exists for the pinned platform version,
so it was read with `javap -c` against
`judo-runtime-core-dispatcher-1.0.6.20260601_150328_f935d5ff_…`. Both classes have the identical
ordering — the `Map.put("__recordCount", …)` precedes the `CallInterceptorUtil.postCallInterceptors`
call in each:

| Class | `__recordCount` put | `postCallInterceptors` |
|---|---|---|
| `GetReferenceRangeCall` | 384–401 | 407 |
| `GetInputRangeCall` | 426–443 | 449 |

Net effect for a scoped picker: the client is served the rows of *its own* partner while being told
how many rows the **unscoped** query would have returned. With two partners holding one site each,
the picker serves 1 row and advertises a total of 2.

## Root cause

Ordering, not a missing API. `recordCount` is a mutable field on the call payload, which reads as
"interceptors may adjust me"; the publish step runs first, so the mutability is inert for any
interceptor that filters. Suppressing the decorated call (`ignoreDecoratedCall()`) does not move the
publish either — the count is derived from the unscoped query that ran to produce it.

There is no pre-call escape: `preCall`'s return value is type-checked against `parameterType` and
throws on a `Collection`, so the filtering cannot be moved earlier.

## Workaround

None that corrects the number. The defect is **recorded rather than papered over**:

- `PreliminaryElementFaultRangeTest.aScopedPickersReportedTotalDisagreesWithTheRowsItServes` asserts
  the disagreement on purpose, so the behaviour is visible in the suite instead of being discovered
  in the UI stage. Its javadoc instructs the next implementer to **invert** the test rather than
  delete it if the platform is fixed.
- `application/interceptors/.../ticketing/AGENTS.md` records the constraint for anyone writing the
  next picker.
- `RegistryFromPreliminaryRangeTest.aPagedRequestReturnsACorrectPageAgainstAnUncorrectedTotal` does
  the same for the fifth interceptor, and carries the same invert-don't-delete instruction.
- The handover's "Set it." was struck through in place.

Practical impact is bounded but real: the four PEF pickers are autocompletes over a single partner's
locations, where the wrong total is mostly invisible. It becomes visible on a paged picker, and the
sibling change `add-defect-ticket-service-impl` inherits the same limitation.

**The visible case has now arrived.** The fifth interceptor,
`PreliminaryFaultRegistryPreliminaryFaultsRangeInterceptor`
(`add-preliminary-faults-range-interceptor`), narrows the conversion's selection picker — which the
UI model renders as a `ui:TabularReferenceField` paged at `selectorRowsPerPage="10"`, not an
autocomplete. A partner with more than ten convertible faults is served a correct page against a
total counted across every partner in the system. That change adds **no** `recordCount` obligation to
any requirement precisely because it cannot be met from `postCall`.

## judo improvement suggestion

Run the `recordCount` publish **after** `postCallInterceptors`, or read the field back from the
payload afterwards — the setter already implies that contract. Failing that, make the field
immutable (or log a warning when it is written from an interceptor) so the API stops offering a
correction it discards.
