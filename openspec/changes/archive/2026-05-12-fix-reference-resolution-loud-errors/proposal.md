# Fail loudly when reference inputs cannot be applied

## Why

`EsmMutations.setAttributes` silently ignored two reference-input failure
modes:

1. The provided FQN did not resolve to any EObject
   (`esmSchema.resolve(fqn).isEmpty()`).
2. The FQN resolved but the target was not assignable to the declared
   reference type
   (`!ref.getEReferenceType().isInstance(target)`).

In both cases the previous behaviour was:

- `LOG.warn(...)` to server logs (invisible to the agent),
- continue without calling `element.eSet(ref, target)`,
- the surrounding `handleCreate` / `handleUpdate` mutation returns
  `success: true`.

Net effect on a typical `DataColumn` create:

| Stage | Observed |
|---|---|
| `create` GraphQL response | `success: true`, `fqn: "...::Currency_Table::"`, `message: "Created successfully"` |
| In-memory EObject | `dataFeature = null` |
| `save` | XML has no `dataFeature="..."` attribute and (consequently) `name=""` because `DataColumnImpl.getName()` returns `""` when `dataFeature` is null |
| Downstream Maven validate | `"The required feature 'dataFeature' of 'DataColumnImpl@…' must be set"` |

The agent has no chance to correct the FQN at the source of the mistake;
the failure surfaces hours later in a separate process, often
misattributed to a "save corruption" bug.

## What Changes

- `EsmMutations.setAttributes` throws `MutationInputException` (a new
  private inner class) when either failure mode triggers, with a verbatim
  diagnostic that names the offending FQN, the attribute, the host
  EClass, the resolved type (case 2 only), and the declared reference
  type.
- `handleCreate` and `handleUpdate` catch `MutationInputException`
  explicitly **before** the generic `Exception` catch, so the message
  surfaces verbatim in the GraphQL response as
  `success: false` + `message: <verbatim diagnostic>`, without the
  generic `"Create failed: "` / `"Update failed: "` prefix.
- New `EsmMutationsReferenceErrorTest` covers all three paths
  (unresolved FQN, type mismatch, valid reference).
- Spec delta on `graphql-mutations` capability documents the new
  requirement.

## Impact

- **Affected capability:** `graphql-mutations`.
- **Affected code:** `EsmMutations.setAttributes`, `handleCreate`,
  `handleUpdate`, plus the new private `MutationInputException` class.
- **No schema change.** GraphQL introspection output is unchanged.
- **Behaviour change for malformed input only.** A `create` /
  `update` that previously returned `success: true` with a partially
  populated EObject now returns `success: false` and applies no writes.
  Well-formed inputs are unaffected.
- **Detection path:** the EVL / Maven validate failure
  `"The required feature 'dataFeature' must be set"` should no longer
  appear from agent-driven creates, because the create is rejected at
  the GraphQL boundary before the EObject is added to the model.
