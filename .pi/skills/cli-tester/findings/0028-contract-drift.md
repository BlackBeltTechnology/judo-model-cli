# 0028 — CLI output drifts from the graphql-mutations spec

**Status: open, unchanged by the migration.** The drift is in reporting text (`did` echoes, `--json` error object, old→new in `changed`), not in the authoring rules.

Source: esm-authoring-api-migration task 1.4 (probing the contract to freeze), northwind `reference.model`
copy, in-process daemon session, 2026-10-26.

## What happens

1. **Spurious `created` entries.** Right after load, `status` lists `unsaved changes` with
   `created InheritedDataFeatureReference northwind::services::OrderInfo.deliveryFrom/inherited` and
   `…orderDate/inherited` while `state clean`, and every successful `update` repeats both lines in its
   result (text and `--json` `changes.created`). Violates "CLI results are honest and consistent".
2. **No `did` echoes.** The spec scenario "null is not empty" expects `did hiddenBy: unset` and
   `did label: ""`; the CLI prints `changed <fqn>.label` and nothing for `--unset`.
3. **`changed` has no old → new.** "Every mutation uses an EsmEditingSession transaction" requires
   `changed` entries with feature, old → new; text and `--json` carry only `<fqn>.<feature>`.
4. **`--json` errors are text.** "Errors are actionable" requires `{status:"error",error,fix,why,code}` in
   `--json` mode; the CLI prints the same `error`/`fix` lines as without `--json`.
5. **Rejected mutation prints a stack trace.** In-process, a rejected `update` makes EMF's command stack
   print `WrappedException … EsmTransaction$Rejected: mutation rejected` to stderr (exit code and `error`
   lines are correct). Check whether the daemon client shows it.
6. **Wrong valid lists from `ValidSets`.** Operation `input`/`output`/`faults` offer `Parameter` elements
   (`…changeShipment/input`) instead of transfer objects; `EntityType.queries` offers every member of the
   model; `DataField.dataFeature` offers members already placed. (Fixed by the API migration, task 3.1;
   tracked in `esm-api-parity/parity-known.txt`.)

## Repro

```
update northwind::services::CategoryInfo::CategoryInfoForm::Content::categoryName --set label=X --json
status
update northwind::services::CategoryInfo::CategoryInfoForm::Content::products::unitPrice --set dataFeature=nonexistent::oops --json
update northwind::entities::InternationalOrder.ship --schema
```

## Expected / fix direction

1–5 are outside the API migration (no ESM rule involved); decide whether to fix the CLI or amend the spec.
1 also inflates every result the migration's "every `EditResult` change appears in the result" test reads,
so that test must ignore these two pre-existing entries until 1 is fixed. 6 closes with task 3.1.
