# 0013 — a many-valued reference cannot be emptied through `update`

- **Date:** 2026-09-28
- **Outcome:** `unsupported`
- **Severity:** low — `delete(..., force: true)` of the referenced elements removes the entries on save
- **Status:** open

## What was tried

Emptying `User_View_Edit.performableActions` after force-deleting its three `OperationForm`s
(change `guard-user-management-by-role` §11):

```graphql
update(fqn: "…::User::User_View_Edit", input: { transferObjectView: { performableActions: [] } })
```

## What happened

`[]` → `success:false`, "Could not resolve reference target '[]'"; `null` → `success:true`,
"No attributes were updated". A query still counted 3 entries (unresolvable `#//`) after the deletes,
and `validate` / `save` logged "OperationFormImpl … is not contained in a resource" (as in 0009).

## Outcome on disk

The saved XMI had **no** `performableActions` attribute on the view and no dangling id (scanned
every id-valued reference against the declared ids). Same post-write error as 0009.

## Workaround

Force-delete the referenced elements, `save`, then verify the file (dangling-id scan) rather than the
in-memory count or `save`'s message; `discard --force` afterwards clears the stale dirty file.
