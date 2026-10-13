# 0008 — UI widget update inputs carry no `name`; a widget cannot be renamed, only recreated

- **Date:** 2026-09-23
- **Outcome:** `unsupported`
- **Severity:** medium — renaming an operation leaves its `OperationForm` (and a renamed gate leaves
  its `DataColumn`) under the old name, and the only CLI path is delete + recreate
- **Status:** open

## What was tried

Implementing `replace-discard-with-delete-and-retention` task 3.1: rename the `discard` operation to
`delete` **including its `OperationForm`** (design D1: rename rather than recreate, to keep `xmi:id`s).

```graphql
update(fqn: "…::DefectTicket.discard", input: { operation: { name: "delete" } })          # ok
update(fqn: "…::DefectTicket_View_Edit::actionGroup::discard",
       input: { operationForm: { operation: "delete" } })                                 # ok
```

## What was expected

A `name` field on `OperationFormUpdateInput` (as `OperationUpdateInput`, `DataMemberUpdateInput`,
`TransferObjectViewUpdateInput` and `ActionGroupUpdateInput` all have), or the form name following
its operation.

## What happened

`OperationFormUpdateInput`, `DataColumnUpdateInput` and `DataFilterUpdateInput` have **no `name`**.
After the two updates the form read back `name: "discard"`, `operation: "delete"`.

Side observation, same session: renaming a `DataMember` (`isNotDiscardable` → `isNotDeletable`)
**did** rename the bound `DataColumn` and `DataFilter`s (`…::isNotDeletable`,
`…::isNotDeletableFilter`) but left their **labels** (`IsNotDiscardable`, `IsNotDiscardableFilter`),
which `dataColumn { label }` / `dataFilter { label }` can fix.

## Workaround

Create a new `OperationForm` with `after: <old form fqn>` (keeps list position), same
`hiddenBy`/`confirmationType`/`actionContainer`, then delete the old form. A form listed in a view's
`performableActions` needs `delete(..., force: true)`; the reference was removed cleanly (no dangling
id on save). The new form gets a new `xmi:id`; nothing else referenced the old one.

## Suggestion

Add `name` to every UI widget `*UpdateInput`, or document that UI widgets are renamed by recreate.
