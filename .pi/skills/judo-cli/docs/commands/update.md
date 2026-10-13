# update Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > update

Change fields of an existing ESM element, or place features into a UI container.

## Synopsis

```bash
judo-cli -m <model> update <fqn> [--set f=v]... [--unset f]... [--add f=v]... [--remove f=v]... [--clear f]...
judo-cli -m <model> update <container> --add feature --feature <name>[,<name>] [--as <role>]
judo-cli -m <model> update <fqn> --schema [<field>|feature]
```

`<fqn>` is an FQN, `id:<xmi:id>` or a unique short name (`Customer`, `Customer.email`).
The old `-f/--fqn` flag still works but is deprecated.

## Description

All changes of one `update` run as **one transaction**: if any field fails, none is applied
and every rejected field is named.

| Operation | Meaning |
|-----------|---------|
| `--set f=v` | Set a value. `--set f=a,b` replaces a whole list |
| `--set f=""` | Empty string (string fields only) |
| `--set f=null` | **Rejected** — null and empty are different in JUDO; use `--unset` |
| `--unset f` | EMF unset (back to "not set") |
| `--add f=v` / `--remove f=v` | Add to / remove from a list field |
| `--clear f` | Empty a list field |

Connector fields are wired through EsmUtils, exactly like the Designer:

| Field | On | Effect |
|-------|----|--------|
| `mapping` | TransferObjectType | creates the Mapping; `--unset mapping` removes it |
| `superTypes` | EntityType / Class | creates Generalizations; cycles are rejected |
| `principal` | ActorType | sets both ends (`ActorType.principal` and `TO.actorType`) |
| `input` / `output` | Operation | creates the Parameter |
| `faults` | Operation | list of fault Parameters |
| `operation` | OperationForm | accepts a short name or FQN, stores the simple name, checks it resolves |

Names: `DataField`, `ReferenceField` and `OperationForm` can be renamed with `--set name=`.
`DataColumn`, `RelationColumn` and `DataFilter` names are computed from the bound feature:

```
error name: computed on DataColumn from its bound feature; rename the bound member instead
fix update <boundMember> --set name=<newName>
```

## Place features

`--add feature` places attributes, relations or operations of the container's transfer
object. The CLI picks the widget, like the Designer's *Feature from transfer object*:

| Container | Attribute | Relation | Operation |
|-----------|-----------|----------|-----------|
| view / form / Group | `DataField` | `TabularReferenceField` | `OperationForm` |
| table / tabular reference | `DataColumn` (`--as filter` → `DataFilter`) | `RelationColumn` | `TableOperation` (`--as rowAction\|tableAction\|bulkAction`) |
| ActionGroup | — | — | `OperationForm` |

```
$ judo-cli -m model.model update rackinspect::entities::Currency::Currency_View_Edit --schema feature
feature of Currency not yet in rackinspect::entities::Currency::Currency_View_Edit
  code attribute
  name attribute
  ...
$ judo-cli -m model.model update rackinspect::entities::Currency::Currency_View_Edit::extra --add feature --feature code,scale
created DataField rackinspect::entities::Currency::Currency_View_Edit::extra::code
created DataField rackinspect::entities::Currency::Currency_View_Edit::extra::scale
$ judo-cli -m model.model update rackinspect::entities::Currency::Currency_Table --add feature --feature code --as filter
created DataFilter rackinspect::entities::Currency::Currency_Table::codeFilter
```

## Options

| Option | Description |
|--------|-------------|
| `<fqn>` | Element to change |
| `-s, --set <f=v>` | Set a field (repeatable) |
| `-u, --unset <f>` | Unset a field (repeatable, comma list) |
| `--add <f=v>` / `--remove <f=v>` / `--clear <f>` | List operations |
| `--add feature --feature <names> [--as <role>]` | Place features (see above) |
| `-n, --name <name>` | Shorthand for `--set name=` |
| `-d, --description <text>` | Description |
| `--schema [<field>\|feature]` | Current values, valid values and legal ops; changes nothing |
| `--dry-run` | Apply, report, undo |
| `--json` / `--brief` | Output format |

## --schema on an element

```
$ judo-cli -m model.model update rackinspect::entities::Currency::Currency_Table::code --schema
schema DataColumn rackinspect::entities::Currency::Currency_Table::code
  name string (computed from the bound feature, read-only) = code
  label string = Code
  sort enum(NONE|ASC|DESC) = ASC
  dataFeature ref DataFeatureReference required = code
      valid code · name · formattedString · scale · paymentMethodForSap
ops --set --unset --add --remove --clear move relocate delete
```

## Examples

```bash
judo-cli -m model.model update Customer --set createable=true --set updateable=true
judo-cli -m model.model update Customer.email --set required=true --unset defaultExpression
judo-cli -m model.model update demo::services::CustomerView --set mapping=Customer
judo-cli -m model.model update Premium --add superTypes=Customer
judo-cli -m model.model update Order.place --set input=OrderInput --add faults=OrderProblem
judo-cli -m model.model update Staff --set principal=StaffPrincipal
judo-cli -m model.model update Customer -n Client --dry-run
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Updated (or `unchanged`) |
| 2 | Rejected; nothing written |
| 1 | Other failure |

## See Also

- [create](create.md), [delete](delete.md), [move](move.md), [relocate](relocate.md), [fill](fill.md)

---

**Previous**: [create](create.md) | **Next**: [delete](delete.md)
