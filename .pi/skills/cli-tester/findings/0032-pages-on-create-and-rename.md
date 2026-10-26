# 0032 — Entity/TO pages are not created on create, nor renamed on rename

**Status: open, waits on judo-meta-esm.** ESM will make `create(ns, EntityType|TransferObjectType)` run `fixTransferUi`, and `setValue(to, "name")` rename the pages, as the Designer does. Then the CLI routes `create -t EntityType|TransferObjectType` and the rename through those calls.

Source: model-reconstruction (DebateTest, judo-tatami-tests), 2026-10-27.

## What happens

The Designer's `Services.createEntity` / `createTransferObject` call `EsmUtils.create*` followed by `updateRepresentations` → `EsmUtils.fixTransferUi`. That creates the View, Form and Table pages immediately. Since 2023-07 (c30f5620), `JudoDesignerResourceAdapter` re-runs `fixTransferUi` on a rename, so the pages follow the new name. The CLI's `create` makes no pages, and a rename leaves page names as they were. The agent rebuilt them with `fill` plus manual renames.

## Note on the DebateTest reference

`Entity_View` / `Entity_Form` / `TransferObject_View` on every entity and TO (except CreateArgumentInput) come from an older Designer that did not rename pages: reference history, not a CLI target. Today's Designer names views `<Name>_View_Edit` (c2ac280d, 2023-07).
