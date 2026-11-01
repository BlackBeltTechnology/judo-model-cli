# relocate Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > relocate

Move an element to a **different parent** (cut + paste). To reorder within the same parent
use [move](move.md).

## Synopsis

```bash
judo-cli -m <model> relocate <fqn> --to <newParent> [--containment <feature>] [--index|--before|--after]
```

## Description

Runs `EsmUtils.relocate`: the element keeps its xmi:id and every inbound reference. The
target must accept the element type, and an element cannot be moved into itself or its own
descendants — both are rejected with nothing written. The result reports the new FQN.

## Options

| Option | Description |
|--------|-------------|
| `<fqn>` | Element to relocate |
| `--to <parent>` | New parent (FQN or `id:`) |
| `--containment <feature>` | Containment list of the parent, when it has several |
| `--index` / `--before` / `--after` | Position in the new list |
| `--dry-run` / `--json` | As for every edit command |

## Examples

```bash
judo-cli -m model.model relocate demo::services::UserView --to demo::admin
judo-cli -m model.model relocate demo::services::UserView::UserView_View_Edit::email --to demo::services::UserView::UserView_View_Edit::contact
```

---

**Previous**: [move](move.md) | **Next**: [fill](fill.md)
