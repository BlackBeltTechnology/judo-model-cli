# 0007 — the documented flat `update(input: {...})` form does not exist in the schema

- **Date:** 2026-09-22
- **Outcome:** `misleading`
- **Severity:** medium — every documented `update` example is wrong, and the correct form (a typed
  per-element slot) is documented nowhere in the skill
- **Status:** open

## What was tried

Implementing `revise-ai-upload-dispatch`. Rewriting the `DefectTicketState` enumeration's
`documentation` (model-tasks M2 of the archived sibling change records this same edit as a plain CLI
call), following the four `update` examples in
`.pi/skills/judo-model-cli-mutations/mutations.md` § *Updating Elements*:

```bash
.pi/bin/judo-cli -q graphql 'mutation {
  update(fqn: "rackinspect::entities::DefectTicketState", input: { documentation: "…" })
  { success fqn message }
}'
```

## What was expected

The documented shape — "Update by FQN", "Update Multiple Attributes", "Update Description", "Rename
Element" — all show `input: { <flat attribute>: <value> }`. The edit applies.

## What happened

```
Validation error (WrongType@[update]) : argument 'input' with value
'ObjectValue{objectFields=[ObjectField{name='documentation', …}]}'
contains a field not in 'EsmUpdateInput': 'documentation'
```

Introspection settles it — `EsmUpdateInput` has **only** typed per-element slots and **no** flat
scalar fields at all:

```bash
.pi/bin/judo-cli -q graphql '{ __type(name: "EsmUpdateInput") { inputFields { name } } }'
# actorType claim access parameter operation model package annotation mimeType customType
# stringType … enumerationType enumerationMember … entityType … twoWayRelationMember
# staticNavigation staticData dataMember oneWayRelationMember generalization mapping
# transferObjectType … dataField operationForm … dataColumn … tableOperation dataFilter
# menuItemOperation
```

No `name`, no `documentation`, no `createable`, no `binding`, no `memberType`. The flat form is
schema-invalid in every instance.

## Root cause

`mutations.md` was expanded locally beyond upstream's illustrative form (`docs/judo-skill-import.md`
§ Resolutions log), and the `update` section was carried over from upstream's *conceptual*
`updateEntityType`/`addField` API rather than verified against the live CLI. The create section of
the same file **was** corrected to the typed-slot form (with a `local-addition` note) after probing
the schema; the update section was not, so the file is internally inconsistent — create is correct,
update is not.

Consequences beyond the error itself:

- The **rename** case is actively deceptive, because an earlier session's audit entry shows
  `update(fqn: "…PhotoHelpResultInput", input: { name: "AiPhotoHelperResultInput" })` in the log
  followed by a second identical call and then an `EsmUpdateInput` introspection — i.e. it was
  retried because it silently did nothing — before the typed form
  (`input: { transferObjectType: { name: … } }`) finally landed.
- The **EVL troubleshooting** section ("MAPPED op `binding` must be simple name", "Input TO members
  must be TRANSIENT") shows flat `input: { binding: … }` / `input: { memberType: "TRANSIENT" }`
  fixes that cannot run.
- `graphql` exit codes do not surface this: the CLI exits `0` and prints the error into the JSON
  body, so a caller reading `$?` alone (as `calls.jsonl` records) cannot tell.

## Workaround used

Wrap the payload in the typed slot that matches the element kind:

```bash
.pi/bin/judo-cli -q graphql 'mutation {
  update(fqn: "rackinspect::entities::DefectTicketState",
         input: { enumerationType: { documentation: "…" } }) { success fqn message }
}'
# → {"success": true, "message": "Updated 1 attribute(s)"}
```

The per-kind update input shape:
`__type(name: "<Kind>UpdateInput") { inputFields { name } }` (e.g. `EnumerationTypeUpdateInput`,
`DataMemberUpdateInput`, `OneWayRelationMemberUpdateInput`, `OperationFormUpdateInput`).

## Suggested fix

Rewrite `mutations.md` § *Updating Elements* and the two EVL recipes that show a flat `update` to the
typed-slot form, verified against `EsmUpdateInput` by introspection, and add the introspection command
next to them (the file already does this for `create`). Ideally the CLI should reject with the
*element kind it inferred from the FQN* in the message — "`EsmUpdateInput` takes a typed slot;
`rackinspect::entities::DefectTicketState` is an `enumerationType`" — rather than the bare field list.
