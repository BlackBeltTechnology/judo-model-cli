# 0012 — `update` reports `success: false` but still applies the other fields of the same input

- **Date:** 2026-09-25
- **Outcome:** `misleading`
- **Severity:** medium — a caller that trusts `success: false` believes nothing changed, and may
  retry or roll back against a state it does not know
- **Status:** open

## What was tried

Re-pointing `hiddenBy` and clearing `enabledBy` of one OperationForm in a single call (change
`guard-fault-registry-modification-by-assignee`):

```graphql
mutation { update(fqn: "rackinspect::services::fault_registry_services::FaultRegistry::FaultRegistry_View_Edit::faultHeaderGroup::faultHeaders::createWarehouseTableOperation::createWarehouse",
                  input: { operationForm: {
                    hiddenBy: "rackinspect::services::fault_registry_services::FaultRegistry.modifyHidden",
                    enabledBy: "" } }) { success message } }
```

## What was expected

The call fails atomically: `enabledBy: ""` cannot be resolved, so neither field changes.

## What happened

`{"success": false, "message": "Could not resolve reference target '' for attribute 'enabledBy' …"}`,
yet a re-read showed `hiddenBy` already pointing at `FaultRegistry.modifyHidden`. The update is
applied field by field and not rolled back when a later field fails.

## Workaround

Re-read the element after any failed `update` before deciding what to do next. To "clear" a
single-valued reference, see finding 0011: point it at an always-true/false flag instead
(`FaultRegistry.trueFlag` was used here for `enabledBy`).
