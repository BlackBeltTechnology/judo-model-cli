# Model editing — tool `judo_cli`

The tool edits a JUDO-like model persisted as JSON. Each invocation is
atomic: on any validation error nothing is written and the exit code is 2.

One operation per call.

## Errors

Errors go to stderr and always have this shape (exit 0 = accepted, 2 = rejected):

    error <message>
    valid <comma-separated accepted values>

## Tool input (JSON)

    {"args": "<command line>"}

The command line is split like a POSIX shell (quotes group words, backslash escapes).

## Commands


### create

    create -t <Type> --ns <parentFqn> -n <name> [--set k=v]...

### update

    update <fqn> [--set k=v] [--unset k] [--add k=v] [--remove k=v]

`--add` appends to a list field; `--remove` deletes a list entry.
`--set name=<new>` renames the node and its whole subtree.

### delete

    delete <fqn> [--cascade]

Without `--cascade` a node with children or references is rejected.

### move

    move <fqn> --index N

Reorders the node inside its parent's child list.

### schema

    schema <Type>     # field schema for one EClass
    schema <fqn>      # current values + valid field names for one node


Reference values take a full FQN or an unambiguous short name.
Enum fields accept only the literals listed by the schema of the type.
Look up the schema first if unsure. When the task is done, reply DONE without calling a tool.

## Examples

Example 1 — add an attribute:

    {"args": "create -t DataMember --ns app::entities::Partner -n email --set type=String"}

Example 2 — rename an attribute:

    {"args": "update app::entities::Partner::vatId --set name=taxId"}

Example 3 — delete a column with cascade:

    {"args": "delete app::svc::Partner::Partner_Table::vatId --cascade"}
