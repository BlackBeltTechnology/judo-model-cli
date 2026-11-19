# create Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > create

Create any ESM element through the Designer's own EsmUtils creators.

## Synopsis

```bash
judo-cli -m <model> create -t <Type> --ns <parent> [-n <name>] [--set f=v]... [--index|--before|--after]
judo-cli -m <model> create -t <Type> [--ns <parent>] --schema [<field>]
```

## Description

`create` builds the element the way the Designer does (EsmUtils), so the usual cascades
happen automatically:

| Type | What is created with it |
|------|-------------------------|
| `EntityType` | self-`Mapping`, CRUD flags off, view/form/table pages named `<Name>_View_Edit` / `_Form` / `_Table` |
| `TransferObjectType` | view/form/table pages (renaming the TO renames them) |
| `TwoWayRelationMember` (`--set target=...`) | the reverse member on the target, partners wired |
| `Operation` | `InheritedOperationReference`; `--set input=/output=` create the Parameters |
| `EnumerationMember` | next free ordinal (1, 2, 3, ...); `--set ordinal=N` is honored |
| `TransferObjectType --set mapping=<entity>` | `Mapping` + one `AttributeBinding` per entity attribute |
| `DataMember` / `OneWayRelationMember` / `Operation` on a TO `--set binding=<feature>` | mapped member via the Designer binding creator: name, type, `required` / cardinality copied; a short name resolves in the mapped entity |
| `DataMember` / `OneWayRelationMember` `--set isQuery=true` | DERIVED query member registered in the owner's `queries` |
| UI widgets (`Group`, `TabBar`, `Divider`, ...) | Designer defaults (label, icon, unique name) |

`-n` is optional: without it a unique name is chosen like the Designer does.

Auto-created types (`Mapping`, `Generalization`, `Parameter`, ...) cannot be created
directly. The error names the field that creates them:

```
$ judo-cli -m model.model create -t Mapping --ns Order
error Mapping is created automatically, not with create -t
fix update <transferObject> --set mapping=<entity>
```

Feature-bound widgets (`DataField`, `DataColumn`, `OperationForm`, ...) are placed with
[`update <container> --add feature`](update.md#place-features), which picks the EClass for you.
`create -t TabularReferenceField|DataField|DataColumn|DataFilter --set relationFeature=|dataFeature=<feature>`
places the same way.

`--set` values are passed verbatim: newlines, backslashes, quotes and empty values reach the
model unchanged (e.g. a multi-line operation `body`).

## Options

| Option | Description |
|--------|-------------|
| `-t, --type <Type>` | Element type (EClass name, e.g. `EntityType`, `DataMember`, `Group`) |
| `--ns <parent>` | Parent element: FQN, `id:<xmi:id>` or unique short name |
| `-n, --name <name>` | Name (default: unique Designer-style name) |
| `-s, --set <f=v>` | Field value; `a,b` sets a list; `""` is an empty string; `null` is rejected |
| `-d, --description <text>` | Description |
| `--index <n>` / `--before <fqn>` / `--after <fqn>` | Position in the parent's list (default: append) |
| `--schema [<field>]` | Describe the type's fields; with `--ns` also the valid values. Changes nothing |
| `--dry-run` | Create, report, undo |
| `--json` | Full JSON response |
| `--brief` | Only the FQN |

## Discover fields with --schema

```
$ judo-cli -m model.model create -t DataMember --schema
schema DataMember
  name string required
  dataType ref Primitive required
  required boolean
  getterExpression string when memberType=DERIVED
  memberType enum(STORED|DERIVED|MAPPED|TRANSIENT)
  ...
```

With a parent the reference fields list their valid values:

```
$ judo-cli -m model.model create -t DataColumn --ns demo::entities::Currency::Currency_Table --schema
  dataFeature ref DataFeatureReference required
      valid code · name · formattedString · scale · paymentMethodForSap
```

`--schema dataFeature` prints the full list of one field.

## Examples

```bash
judo-cli -m model.model create -t EntityType --ns demo::entities -n Customer
judo-cli -m model.model create -t DataMember --ns Customer -n email --set dataType=demo::types::String
judo-cli -m model.model create -t TwoWayRelationMember --ns Customer -n orders --set target=Order
judo-cli -m model.model create -t TransferObjectType --ns demo::services -n CustomerView --set mapping=Customer
judo-cli -m model.model create -t EnumerationType --ns demo::types -n Priority
judo-cli -m model.model create -t EnumerationMember --ns Priority -n LOW
judo-cli -m model.model create -t Group --ns demo::services::CustomerView::CustomerView_View_Edit -n details
```

Output:

```
created EntityType demo::entities::Customer (+2 contained)
```

## Errors

A name that is already used in the container (ignoring case) is refused, and nothing is
written. The same applies to a rename (`update --set name=`) and to `relocate`:

```
error name 'code' is already used in demo::entities::Customer
fix choose another name
```

A wrong value is rejected before anything is written, with the valid set:

```
error dataFeature: 'foo' is not an allowed value
valid code · name · formattedString · scale · paymentMethodForSap
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Created |
| 2 | Rejected (unknown type, bad parent, bad value); nothing written |
| 1 | Other failure |

## See Also

- [update](update.md), [delete](delete.md), [fill](fill.md), [status](status.md), [save](save.md)
- [Model Mutations](../user-guide/model-mutations.md)

---

**Previous**: [query](query.md) | **Next**: [update](update.md)
