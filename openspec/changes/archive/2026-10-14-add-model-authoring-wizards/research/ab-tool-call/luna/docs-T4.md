# Model editing — tool `model_edit_batch`

The tool edits a JUDO-like model persisted as JSON. Each invocation is
atomic: on any validation error nothing is written and the exit code is 2.

## Errors

Errors go to stderr and always have this shape (exit 0 = accepted, 2 = rejected):

    error <message>
    valid <comma-separated accepted values>

## Tool input (JSON)

    {"ops": [<op>, <op>, ...]}

The ops run in order and atomically: if one is rejected, none is applied and the
result names the failing op. Each <op> is one of:

    {"op": "create", "type": "<Type>", "ns": "<parentFqn>", "name": "<name>", "set": {"k": "v"}}
    {"op": "update", "fqn": "<fqn>", "set": {"k": "v"}, "unset": ["k"], "add": {"k": "v"}, "remove": {"k": "v"}}
    {"op": "delete", "fqn": "<fqn>", "cascade": true}
    {"op": "move",   "fqn": "<fqn>", "index": N}
    {"op": "schema", "target": "<Type or fqn>"}

`add` appends to a list field; `remove` deletes a list entry.
`set: {"name": "<new>"}` renames the node and its whole subtree.
Without `cascade` a node with children or references is rejected.
`move` reorders the node inside its parent's child list.
`schema` with a Type gives its field schema; with an fqn, current values + valid field names.
Reference values take a full FQN or an unambiguous short name.
Enum fields accept only the literals listed by the schema of the type.
Look up the schema first if unsure. When the task is done, reply DONE without calling a tool.

## Examples

Several ops in one call:

    {"ops": [{"op": "create", "type": "EntityType", "ns": "app::entities", "name": "Tag"}, {"op": "create", "type": "DataMember", "ns": "app::entities::Tag", "name": "label", "set": {"type": "String"}}]}


Example 1 — add an attribute:

    {"ops": [{"op": "create", "type": "DataMember", "ns": "app::entities::Partner", "name": "email", "set": {"type": "String"}}]}

Example 2 — rename an attribute:

    {"ops": [{"op": "update", "fqn": "app::entities::Partner::vatId", "set": {"name": "taxId"}}]}

Example 3 — delete a column with cascade:

    {"ops": [{"op": "delete", "fqn": "app::svc::Partner::Partner_Table::vatId", "cascade": true}]}
