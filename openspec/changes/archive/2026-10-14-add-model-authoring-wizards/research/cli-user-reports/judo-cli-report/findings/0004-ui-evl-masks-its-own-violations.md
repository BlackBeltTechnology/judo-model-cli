# 0004 — UI validation reports "All constraints have been satisfied" *as the failure message*

**Date:** 2026-09-15
**Severity:** high — a build-stopping error whose message states the opposite of what happened
**Discovered during:** `rework-fault-registry-delegation-flow`, Phase B

## Symptom

`./judo.sh build` fails in `rackinspect - frontend react model`:

```
[ERROR] Work 'Verify UI model is presented' has failed
[ERROR] Failed to execute goal …:default-workflow (execute-ui-transformation)
        Transformation failed: All constraints have been satisfied
Caused by: hu.blackbelt.judo.meta.ui.runtime.UiValidationException: All constraints have been satisfied
    at UiEpsilonValidatorExecutor.execute (UiEpsilonValidatorExecutor.java:72)
```

The message is the *success* string. No violated constraint is ever named — **not even with
`mvn -X`** (a 20 006-line debug log contains zero violation lines). `esm2ui` itself reports
`status=COMPLETED`; only the validation step fails.

## Cause

`UiEpsilonValidatorExecutor` catches `EvlScriptExecutionException` and builds the message from
`UiValidator.format(evl.getUnexpectedErrors(), evl.getUnexpectedWarnings())`. When **both** lists
are empty, `format` returns the literal `"All constraints have been satisfied"` — confirmed in the
bytecode:

```
8:  invokestatic  isEmpty:(Ljava/util/Collection;)Z
11: ifeq          17
14: ldc           #22   // String All constraints have been satisfied
16: areturn
```

So the EVL aborts for a reason that populates neither list, and the formatter then cheerfully
reports success into an exception. **The real diagnostic is destroyed at the point of failure.**

## Two traps this sets

1. **`judo-cli transform --load` does not cover this.** The CLI runs ESM→PSM→ASM→RDBMS only — there
   is no `esm2ui` step (`judo transform --help`: `esm2psm`, `psm2asm`, `psm2measure`,
   `asm2expression`, `asm2script`). A model can pass `transform --load` with exit 0 and still break
   the frontend build. **CLI-green is not build-green for any UI-touching change.**
2. The message invites you to conclude nothing is wrong and look elsewhere.

## The actual trigger (this instance)

A `ui:OperationForm` bound to an operation whose **input `TransferObjectType` has an empty form** —
`FaultRegistryReturnInput_Form` with zero `<components>`, though its member `returnReason` is
`required="true"`. Removing that one form (`_d7HI8LDnEfGTZrEs3QU1Ow`) makes the build pass.

## How it was found — bisection, since no diagnostic exists

Each step = restore a model snapshot, `mvnw -o -f application/model/pom.xml install`, then
`mvnw -o -f application/frontend-react/model/pom.xml install`.

| # | model under test | UI build |
|---|---|---|
| A | Phase A + M14–M21 | **pass** |
| B | everything except the `returnReason` DERIVED conversion | fail |
| C | B minus the 5 new `OperationForm`s | **pass** |
| D | C plus the 3 group forms (validators still out) | fail |
| E | everything except the `returnToSubmitter` form | **pass** |

→ isolated to exactly one element. Note B: the failure is **not** caused by the most recent change,
which is why bisection beat inspection here.

## Suggested fix

1. Never format an exception message from an empty violation list — if both lists are empty, report
   the underlying `ScriptExecutionException` (message + cause) instead.
2. Surface the Epsilon execution log on failure; it is currently captured into a
   `StringBuilderLogger` and discarded.
3. Add an EVL constraint with a real message for the actual defect: an operation-input
   `TransferObjectType` whose form has no components, while the TO has at least one required member.

## Second trigger (2026-09-28, `guard-user-management-by-role` §8)

A `ui:TabularReferenceField` created through `judo-cli` **without `representationComponent`**
(the create input does not default it; modeller-made tables carry `representationComponent="table"`).
Passes `validate --model esm`, breaks the UI build with the same masked message. Found by
bisecting temp model copies: tab bar removed → green; `representationComponent="table"` added to the
three tables → green. Always pass `representationComponent: "table"` (and `countRows: true`) when
creating a table field.
