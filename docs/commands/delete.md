# delete Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > delete

Delete an ESM element, reference-aware.

## Synopsis

```bash
judo-cli -m <model> delete <fqn> [--cascade] [--dry-run]
judo-cli -m <model> delete <fqn> --empty-pages
```

## Description

Without `--cascade`, a referenced element is **not** deleted; the referrers are listed with a fix:

```
$ judo-cli -m model.model delete rackinspect::entities::City
error rackinspect::entities::City is referenced by: rackinspect::entities::PostalCode.cities.target, ...
fix delete --cascade rackinspect::entities::City (removes the inbound references), or --unset the listed fields first
```

`--cascade` runs the Designer's typed delete (`EsmUtils.deleteAndCleanUp`) and removes every
inbound reference, so the model stays savable. Required references left unset show up as
validation `warn` lines.

`--empty-pages` is the Designer's *Remove empty pages*: it drops the empty view/form/table of a
transfer object, or of every TO in a package or the model. The element itself is kept.

## Options

| Option | Description |
|--------|-------------|
| `<fqn>` | FQN, `id:<xmi:id>` or unique short name |
| `--cascade` | Delete even when referenced; remove inbound references (`--force` is a deprecated alias) |
| `--empty-pages` | Remove empty pages of a TO / package / model |
| `--dry-run` | Delete, report, undo |
| `--json` / `--brief` | Output format |

`--yes` is accepted but no longer needed (there is no prompt; use `--dry-run` to preview).

## Examples

```bash
judo-cli -m model.model delete demo::entities::Draft --dry-run
judo-cli -m model.model delete demo::entities::Draft
judo-cli -m model.model delete demo::entities::Customer --cascade
judo-cli -m model.model delete demo::services --empty-pages
```

```
dry-run removed EntityType rackinspect::entities::Lonely (+2 contained)
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Deleted |
| 2 | Refused (referenced, not found, wrong type for `--empty-pages`); nothing written |
| 1 | Other failure |

## See Also

- [update](update.md), [relocate](relocate.md), [status](status.md), [save](save.md)

---

**Previous**: [update](update.md) | **Next**: [move](move.md)
