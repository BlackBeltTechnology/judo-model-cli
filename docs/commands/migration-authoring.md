# Migration note — model-authoring commands

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > Migration

What changed for scripts and agents with the model-authoring change
(`openspec/changes/add-model-authoring-wizards`).

## Removed

| Old | Use instead |
|-----|-------------|
| `moveUp -f <fqn>` / `moveDown -f <fqn>` | `move <fqn> --index <n>` or `--before/--after <sibling>` |
| GraphQL `moveUp` / `moveDown` mutations | GraphQL `move(fqn:, input: {index:})` |

## Changed

| Old | New |
|-----|-----|
| `update -f <fqn>` / `delete -f <fqn>` / `move -f <fqn>` | `update <fqn>` (positional). `-f/--fqn` still works, hidden and deprecated |
| `delete --force` | `delete --cascade` (`--force` is an alias) |
| `delete --yes` | Not needed (no prompt); use `--dry-run` to preview |
| `--set f=null` silently ignored | Rejected: use `--unset f` (null and empty are different) |
| `--set list=a,b` stored as a string | Replaces the whole list; `--add/--remove/--clear` edit it |
| `create -n` required | Optional; a unique Designer-style name is chosen |
| `create -t DataField/DataColumn/OperationForm ...` | `update <container> --add feature --feature <name> [--as <role>]` |
| Partial updates on error | One transaction: a failing field rolls back the whole command |
| `validate` (non-strict) exit 0 with errors | Non-zero on any error |
| `validate`/`transform` read the file on disk | Use the in-memory model with unsaved edits |
| UI validation "All constraints have been satisfied" on failure | Real constraint, element and message |
| `save` writes only the file | Writes, then commits to git with an Intent + Changes message |

## Moving elements: move vs relocate

| Goal | Command |
|------|---------|
| Change the position among siblings | [`move`](move.md) |
| Change the parent (keeps xmi:id and references) | [`relocate`](relocate.md) |

The two never share a name: `move` never changes the parent, `relocate` always does.

## New

[`fill`](fill.md), [`split`](split.md), [`relocate`](relocate.md), [`status`](status.md),
`--schema` on `create`/`update`, `delete --empty-pages`, `update --add feature`,
`merge-driver` (see [save](save.md#git-merge-driver)), `id:<xmi:id>` and short names wherever an
FQN is accepted.
