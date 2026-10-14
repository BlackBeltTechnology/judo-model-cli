# 0009 — `save` printed a failure but had already written the model

- **Date:** 2026-09-23
- **Outcome:** `misleading`
- **Severity:** medium — a caller trusting the message would `git restore` a good write, or retry
- **Status:** open

## What was tried

`replace-discard-with-delete-and-retention` §3: ~30 mutations (rename/delete operations, delete
`OperationForm`s with `force: true`, delete enum members, create members), then
`.pi/bin/judo-cli save`.

## What happened

```
[ERROR] Failed to save model: The object 'hu.blackbelt.judo.meta.esm.ui.impl.OperationFormImpl@…'
is not contained in a resource.
```

Yet `model/rackinspect.model` had changed on disk (mtime updated, full expected diff present, no
dangling `xmi:id` reference — checked by listing every `hiddenBy`/`performableActions`/`dataFeature`/
`binding`/`partner`/`operation` id against the declared ids). `server status` then reported
*"Unsaved Changes: no"* while `.rackinspect.model.dirty` still existed. A follow-up mutation + `save`
succeeded cleanly and removed the dirty file.

Likely cause: the error is raised by a post-write step (e.g. re-serialising or indexing a
force-deleted `OperationForm` still held in memory), not by the write itself.

## Workaround

Never trust `save`'s message alone: after a `save` error, diff the file against the pre-save copy and
scan for dangling ids before deciding what was written. Copy the model aside before `save`.

## Suggestion

Report the failing phase ("model written; post-save step X failed"), and clear or keep the dirty
file consistently with what reached disk.
