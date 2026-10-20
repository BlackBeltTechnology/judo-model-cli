# 0011 — `update` with a `null` single-valued reference reports success but changes nothing

- **Date:** 2026-09-24
- **Outcome:** `misleading`
- **Severity:** medium — the call claims success, so a caller that does not re-read the XMI believes the reference is cleared
- **Status:** open

## What was tried

Clearing the `hiddenBy` reference of the `reassign` OperationForm (change `add-subcontractor-bids`):

```graphql
mutation { update(fqn: "rackinspect::services::job_task_services::JobSheet::JobSheet_View_Edit::operationsActionGroup::reassign",
                  input: { operationForm: { hiddenBy: null } }) { success message } }
```

`hiddenBy: ""` was tried first; it is rejected loudly ("Could not resolve reference target ''").

## What was expected

Either the reference is unset (the attribute disappears from the saved XMI), or the call fails
with "unsetting a reference is not supported".

## What happened

`{"success": true}`. After `save`, the XMI still carries the old `hiddenBy="_PtDMMLeUEfGvuuVxey4nQw"`.
The mutation schema has no unset/clear field (`create`, `update`, `delete`, `move`, `moveUp`,
`moveDown` only; `OperationFormUpdateInput` has no `unset*` input).

## Workaround

Point the reference at another element instead of clearing it — here the pre-change value
`JobSheet.completionCertificateIsDefined` (the same flag already hides the whole action group, so
the visible behaviour equals "no hiddenBy"). The alternative is delete + recreate the element,
which changes its `xmi:id` and moves it to the end of its container.
