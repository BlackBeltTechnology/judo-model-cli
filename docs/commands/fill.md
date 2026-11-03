# fill Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > fill

Create a transfer object's pages and populate them from its members.

## Synopsis

```bash
judo-cli -m <model> fill <toFqn> [--pages view,form,table]
```

## Description

The Designer's page pipeline: `addAllPages` + `addFeaturesToRepresentations` (pages are
always created first). Every non-query attribute becomes a `DataField` (view/form) and a
`DataColumn` + `DataFilter` (table), relations become `TabularReferenceField`s and operations
`OperationForm`s. `fill` is **idempotent**: running it again adds nothing.

`--pages` limits the work to some pages. To place single features use
[`update <container> --add feature`](update.md#place-features); to drop pages that stayed empty
use [`delete --empty-pages`](delete.md).

## Examples

```bash
judo-cli -m model.model fill demo::services::CustomerView
judo-cli -m model.model fill CustomerView --pages table
```

---

**Previous**: [relocate](relocate.md) | **Next**: [split](split.md)
