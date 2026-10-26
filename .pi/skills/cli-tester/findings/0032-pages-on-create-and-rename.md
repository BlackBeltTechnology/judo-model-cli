# 0032 — Entity/TO pages are not created on create, nor renamed on rename

**Status: closed (2026-10-27).** judo-meta-esm 58f4b250: `create()` runs `fixTransferUi`, `setValue(to, "name")` renames pages. The CLI creates entities/TOs via `EsmUtils.create` and writes TO names via `setValue`. `merge` folds the follow-on page name/label conflicts into the TO rename.

Source: model-reconstruction (DebateTest, judo-tatami-tests), 2026-10-27.

## What happens

The Designer's `Services.createEntity` / `createTransferObject` call `EsmUtils.create*` followed by `updateRepresentations` → `EsmUtils.fixTransferUi`. That creates the View, Form and Table pages immediately. Since 2023-07 (c30f5620), `JudoDesignerResourceAdapter` re-runs `fixTransferUi` on a rename, so the pages follow the new name. The CLI's `create` makes no pages, and a rename leaves page names as they were. The agent rebuilt them with `fill` plus manual renames.

## Note on the DebateTest reference

`Entity_View` / `Entity_Form` / `TransferObject_View` on every entity and TO (except CreateArgumentInput) come from an older Designer that did not rename pages: reference history, not a CLI target. Today's Designer names views `<Name>_View_Edit` (c2ac280d, 2023-07).
