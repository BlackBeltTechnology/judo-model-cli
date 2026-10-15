# 0014 — `save` after a force-deleted `OperationForm` reports an error but writes the model

**Kind:** misleading · **Date:** rename-defect-ticket-update-to-edit-ticket task 2.4

## What I tried

Recreated a view button because an `OperationForm` cannot be renamed (finding 0008):
`create(operationForm: { …, before: "<view>::update", operation: "editTicket", actionContainer: "<view>" })`,
then `delete(fqn: "<view>::update", force: true)`, two documentation updates, `validate --model esm`, `save`.

## What happened

- `validate` and `save` both logged
  `Failed to persist dirty state / Failed to save model: The object '…OperationFormImpl@…' is not contained in a resource.`
- `save` exited `1` (`calls.jsonl` outcome `error`).
- Yet `model/rackinspect.model` was rewritten in the same second, `.rackinspect.model.dirty` was removed,
  and the line diff against a pre-mutation copy was exactly the intended changes: no reference to the
  deleted form's `xmi:id` remained, and `performableActions` carried the new button's id instead of the old one.
  `discard --force` + `validate` on the reloaded file passed.

## Why it matters

The exit code and error both say the save failed, while the disk says it succeeded. Trusting the
error invites a re-run of the mutations on top of an already-saved model; trusting exit 0 elsewhere
(finding 0002) is equally unsafe.

## Workaround

Before any mutation, copy the model aside. After `save`, whatever it prints, check
`ls model/` (dirty file gone?), line-diff against the copy, then `discard --force` and re-validate.

## Related

- The old form stored `operation="update"` as a **name**: after renaming the operation it would have
  dangled. Recreating the form (0008) is required, not optional.
