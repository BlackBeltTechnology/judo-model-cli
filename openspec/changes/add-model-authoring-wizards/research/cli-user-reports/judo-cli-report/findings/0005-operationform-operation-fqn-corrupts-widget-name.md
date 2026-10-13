# 0005 — `operationForm.operation` given a full FQN corrupts the widget name

**Kind:** misleading · **Date:** add-ticket-supplement-loop stage 0.5

## What I tried

Created an action-button `OperationForm` under a view's `actionGroup`, following the
`judo-model-cli-mutations/ui-mutations.md` "Add an OperationForm Action to a View" recipe, which
passes a **full operation FQN**:

```graphql
create(input: { operationForm: {
  container: "...DefectTicket::DefectTicket_View_Edit::actionGroup",
  operation: "rackinspect::services::ticket_services::DefectTicket.submitSupplement",
  ...
}})
```

## What I expected

The widget to be named `submitSupplement` (its `fqn` ending `::actionGroup::submitSupplement`),
matching the sibling generated buttons `restore` / `discard` / `createPreliminaryElementFault`,
whose `operation` field reads back as the simple name.

## What happened

`success=true`, but the CLI stored the **raw FQN** as both the widget name and the operation ref:

```
fqn:  ...::actionGroup::rackinspect::services::ticket_services::DefectTicket.submitSupplement
name: rackinspect::services::ticket_services::DefectTicket.submitSupplement
operation: rackinspect::services::ticket_services::DefectTicket.submitSupplement
```

`validate --model esm` did **not** flag it — the corrupted name is structurally legal.

## Root cause

For an `OperationForm` bound to an operation on the view's own mapped TO, `operation` resolves by
**simple name** (the operation lives in the view's TO context). A full FQN is stored literally,
skipping resolution, and the derived widget name inherits the raw string.

## Workaround

Pass the **simple operation name**:

```graphql
operation: "submitSupplement"
```

→ `fqn ...::actionGroup::submitSupplement`, `operation: "submitSupplement"`, resolves like the
generated siblings.

## Doc fix wanted

`ui-mutations.md` "Add an OperationForm Action to a View" shows a full FQN for `operation`. For an
operation on the view's own TO, that is wrong — the example should note that same-TO operations
resolve by simple name, and a full FQN silently corrupts the widget name.
