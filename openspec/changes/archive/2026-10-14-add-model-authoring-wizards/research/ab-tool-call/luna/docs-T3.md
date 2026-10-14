# Model editing — tool `judo_graphql`

The tool edits a JUDO-like model persisted as JSON. Each invocation is
atomic: on any validation error nothing is written and the exit code is 2.

## Errors

Errors go to stderr and always have this shape (exit 0 = accepted, 2 = rejected):

    error <message>
    valid <comma-separated accepted values>

## Tool input (JSON)

    {"document": "<GraphQL document>"}

Mutations: `mutation { ... }`. A document may contain several fields; they run in order
and atomically (all or nothing). Repeat a field with aliases: `mutation { a: create(...) b: create(...) }`. Schema lookups: `{ schema(type: "...") }`.

## Commands


### create

    create(input: {type: "...", container: "...", name: "...", fields: {...}})

### update

    update(fqn: "...", set: {...}, unset: [...], add: {...}, remove: {...})

`add` appends to a list field; `remove` deletes a list entry.
`set: {name: "..."}` renames the node and its whole subtree.

### delete

    delete(fqn: "...", cascade: true)

Without `cascade` a node with children or references is rejected.

### move

    move(fqn: "...", index: N)

Reorders the node inside its parent's child list.

### schema

    schema(type: "EntityType")   # field schema for one EClass
    schema(fqn: "...")           # current values + valid field names for one node


Reference values take a full FQN or an unambiguous short name.
Enum fields accept only the literals listed by the schema of the type.
Look up the schema first if unsure. When the task is done, reply DONE without calling a tool.

## Examples

Several mutations in one call:

    {"document": "mutation { a: create(input: {type: \"EntityType\", container: \"app::entities\", name: \"Tag\"}) b: create(input: {type: \"DataMember\", container: \"app::entities::Tag\", name: \"label\", fields: {type: \"String\"}}) }"}


Example 1 — add an attribute:

    {"document": "mutation { create(input: {type: \"DataMember\", container: \"app::entities::Partner\", name: \"email\", fields: {type: \"String\"}}) }"}

Example 2 — rename an attribute:

    {"document": "mutation { update(fqn: \"app::entities::Partner::vatId\", set: {name: \"taxId\"}) }"}

Example 3 — delete a column with cascade:

    {"document": "mutation { delete(fqn: \"app::svc::Partner::Partner_Table::vatId\", cascade: true) }"}
