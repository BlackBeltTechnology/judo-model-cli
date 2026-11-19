# move Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > move

Reorder an element **within its parent**. To change the parent use [relocate](relocate.md).

## Synopsis

```bash
judo-cli -m <model> move <fqn> (--index <n> | --before <sibling> | --after <sibling>)
```

## Description

A true in-place reorder through `EsmUtils.move`: the xmi:id and all inbound references are
kept. `moveUp` / `moveDown` were removed; use `--index`, `--before` or `--after`
(see the [migration note](migration-authoring.md)).

## Options

| Option | Description |
|--------|-------------|
| `<fqn>` | Element to move |
| `--index <n>` | 0-based target position |
| `--before <fqn>` / `--after <fqn>` | Place next to a sibling |
| `--dry-run` / `--json` | As for every edit command |

The result names the moved element with its index before and after the move:

```
moved demo::entities::Order.total index 3 -> 0
```

A move to the current position prints `unchanged <fqn> (index <n>)`. With `--json`, the
GraphQL result carries `index` and `fromIndex`.

## Examples

```bash
judo-cli -m model.model move demo::entities::Order.total --index 0
judo-cli -m model.model move demo::services::OrderView::OrderView_Table::status --after demo::services::OrderView::OrderView_Table::id
```

---

**Previous**: [delete](delete.md) | **Next**: [relocate](relocate.md)
