# Model Mutations

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Model Mutations

How to change an ESM model with the CLI: one change per command, each one atomic, each one
built the way the JUDO Designer builds it.

## Overview

- **Flat commands are the primary edit path:** `create`, `update`, `delete`, `move`,
  `relocate`, `fill`, `split`. GraphQL mutations are an equal path through the same code and
  give identical results and errors.
- **The Designer's logic:** creates and wiring go through `EsmUtils`, the functions the JUDO
  Designer uses, so cascades (self-mapping, reverse relations, parameters, page widgets)
  match the Designer.
- **One transaction per command** (one per GraphQL document): if anything fails nothing is
  changed; `--dry-run` runs the change, reports it and undoes it.
- **In memory until saved:** edits live in the daemon and in a `.dirty` overlay that survives a
  restart. [`save`](../commands/save.md) writes them into the model file. The CLI never runs git.

Every edit prints what happened:

```
created EntityType demo::entities::Customer (+2 contained)
changed demo::entities::Customer.createable
removed DataMember demo::entities::Customer.legacyCode
```

and on failure, what is wrong, what is valid and how to fix it (exit 2, nothing written):

```
error dataFeature: 'foo' is not an allowed value
valid code · name · formattedString · scale · paymentMethodForSap
```

## 1. Discover before you edit

```bash
# All fields of a type, with enum literals and conditional fields
judo-cli -m model.model create -t DataMember --schema
# ... in a context: valid values for each reference field
judo-cli -m model.model create -t DataColumn --ns demo::services::CustomerView::CustomerView_Table --schema
# An existing element: current values, valid values, legal operations
judo-cli -m model.model update demo::entities::Customer.email --schema
# Features of a page's TO that are not yet placed
judo-cli -m model.model update demo::services::CustomerView::CustomerView_View_Edit --schema feature
```

## 2. Element references

| Form | Example |
|------|---------|
| FQN | `demo::entities::Customer`, `demo::entities::Customer.email` |
| xmi:id | `id:_0pY0oAq9Ee6tvPbknJiimg` |
| Unique short name | `Customer`, `Customer.email` |

An ambiguous short name is rejected and every match is listed. So is an FQN that matches
several elements (an older model with duplicate names): write commands refuse it and list
each element's `id:`, which selects exactly one.

## 3. Creating

```bash
judo-cli -m model.model create -t EntityType --ns demo::entities -n Customer
judo-cli -m model.model create -t DataMember --ns Customer -n email --set dataType=demo::types::String
judo-cli -m model.model create -t TwoWayRelationMember --ns Customer -n orders --set target=Order
judo-cli -m model.model create -t Operation --ns Order -n place
judo-cli -m model.model create -t EnumerationType --ns demo::types -n Priority
judo-cli -m model.model create -t EnumerationMember --ns Priority -n LOW      # ordinal 1, 2, 3 ...
judo-cli -m model.model create -t TransferObjectType --ns demo::services -n CustomerView --set mapping=Customer
```

Auto-created parts (Mapping, Generalization, Parameter, ...) are not created directly; the
error tells you the field that creates them. See [create](../commands/create.md).

## 4. Updating

```bash
judo-cli -m model.model update Customer --set createable=true --set updateable=true
judo-cli -m model.model update Customer.email --set required=true
judo-cli -m model.model update Customer.email --unset defaultExpression     # back to "not set"
judo-cli -m model.model update Customer.email --set documentation=""        # empty string
judo-cli -m model.model update Premium --add superTypes=Customer             # cycles rejected
judo-cli -m model.model update Order.place --set input=OrderInput --add faults=OrderProblem
judo-cli -m model.model update Customer -n Client
```

**Null is not empty.** `--set f=null` is rejected; use `--unset f`. `--set f=""` is an empty
string and only allowed on string fields. Lists: `--set f=a,b` replaces the list,
`--add` / `--remove` / `--clear` edit it.

All fields of one `update` apply together or not at all.

## 5. Building pages

```bash
# Create the view, form and table of a TO and fill them from its members (idempotent)
judo-cli -m model.model fill demo::services::CustomerView

# Place single features; the CLI picks DataField / DataColumn / OperationForm ...
judo-cli -m model.model update demo::services::CustomerView::CustomerView_View_Edit --add feature --feature email,phone
judo-cli -m model.model update demo::services::CustomerView::CustomerView_Table --add feature --feature email --as filter
judo-cli -m model.model update demo::services::CustomerView::CustomerView_Table --add feature --feature archive --as bulkAction

# Layout widgets
judo-cli -m model.model create -t Group --ns demo::services::CustomerView::CustomerView_View_Edit -n contact
judo-cli -m model.model split demo::services::CustomerView::CustomerView_View_Edit --layout HORIZONTAL

# Drop pages that stayed empty
judo-cli -m model.model delete demo::services --empty-pages
```

## 6. Ordering and moving

```bash
judo-cli -m model.model move Customer.email --index 0                     # same parent
judo-cli -m model.model relocate CustomerView --to demo::admin            # new parent, same xmi:id
```

## 7. Deleting

```bash
judo-cli -m model.model delete Draft --dry-run
judo-cli -m model.model delete Draft                    # refused if referenced; lists referrers
judo-cli -m model.model delete Customer --cascade       # removes inbound references too
```

## 8. Session: status, save, discard

```bash
judo-cli -m model.model status            # unsaved edits, intent, unsaved changes
judo-cli -m model.model save
judo-cli -m model.model discard --force   # drop unsaved edits
```

`save` prints the EMF Compare summary of what it writes. Committing is up to you. If the
write fails the session stays dirty; rerun `save`. If the model file
changed on disk under your unsaved edits, commands are refused until you `discard --force`.

### Recover a failed script

Each command is its own step, so when a command in a script fails, the commands before it
stay applied. Save before running a script; if it fails, return to the saved file, fix the
script and run it again:

```bash
judo-cli -m model.model save
./my-script.sh || judo-cli -m model.model discard --force
```

Rerunning a script without `discard` stops at its first `create`, because duplicate names
are refused.

## 9. Validation

Every edit runs the quick ESM EVL and prints findings as `warn` lines. The full check —
esm2ui + UI EVL and a transform dry-run, all on the unsaved in-memory model — takes minutes
on large models, so it only runs when you ask:

```bash
judo-cli -m model.model validate --skip esm2ui,transform    # quick
judo-cli -m model.model validate                            # full, before building
```

## 10. The same with GraphQL

GraphQL mutations use the same code. Pass values as **variables** (no quoting problems).
A document with several mutations is one transaction: if one fails, none is applied.

```bash
judo-cli -m model.model graphql \
  'mutation($in: EntityTypeCreateInput!) { create(input: { entityType: $in }) { success fqn type message } }' \
  --variables '{"in": {"container": "demo::entities", "name": "Customer"}}'

judo-cli -m model.model graphql 'mutation {
  c: create(input: { entityType: { container: "demo::entities", name: "Order" } }) { success }
  m: move(fqn: "demo::entities::Order", input: { index: 0 }) { success }
  u: update(fqn: "demo::entities::Order", input: { entityType: { createable: true } }) { success message }
}'
```

Update inputs take the same list operations as flat `update`: `_unset: [..]`,
`_add: {field: [..]}`, `_remove: {..}`, `_clear: [..]`. Delete takes `cascade: true` and
`emptyPages: true`; `place(fqn, features, as)`, `fill`, `split`, `move` and `relocate` exist as
mutations too.

## Troubleshooting

| Message | Meaning / fix |
|---------|---------------|
| `error <Type> is created automatically` | Set the field named in the `fix` line instead |
| `error '<name>' is ambiguous` + `valid` | Use one of the listed FQNs |
| `error ... is referenced by: ...` | `delete --cascade`, or `--unset` the listed fields first |
| `error name: computed on DataColumn ...` | Rename the bound member |
| `error <file> changed on disk since the unsaved edits were made` | `discard --force` or restore the file |
| `error save failed in phase write` | File unchanged, session still dirty; fix the file permissions and rerun `save` |

---

**Previous**: [GraphQL Queries](graphql-queries.md) | **Next**: [Transformations](transformations.md)
