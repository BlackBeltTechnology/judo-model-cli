## Context

`judo-model-cli` exposes a GraphQL mutation surface over the ESM model:

- `create(input: EsmCreateInput!) → MutationResult`
- `update(fqn: String!, input: JSON!) → MutationResult`
- `delete(fqn: String!, force: Boolean = false) → EsmDeleteResult`

The ESM metamodel (`models/judo-meta-esm/model/model/esm.ecore`) declares every
multi-valued containment with the EMF default `ordered="true"`. Downstream
generators (`runtime/judo-tatami` ETL/EOL files and
`template/judo-ui-react-template` `.hbs` templates) iterate those lists in
declaration order without re-sorting, so the position of a child in its parent
is a *load-bearing* part of the model state — it controls form layout, DataGrid
column order, drawer menu order, and even ordinal values for enum members
(`esmToPsm.etl:192-198`).

The current mutation code at
`runtime/judo-model-cli/src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`
treats this contract one-sidedly:

- `addToContainer(container, ref, element)` at `:1205-1216` always calls
  `EList.add(element)` (no index) → new children **append**.
- `setAttributes(element, input)` at `:1052-1114` skips containment refs at
  `:1090`, so `update` cannot reorder.
- `removeFromContainer(container, ref, element)` at `:1221-1232` calls
  `EList.remove(element)` which preserves the relative order of survivors
  (EMF's `ArrayList`-backed `EList` shifts subsequent elements down). This
  works today but is undocumented and untested.

**Crucial pre-existing asset discovered during exploration**: the ESM
metamodel already declares `moveUp()` / `moveDown()` EOperations on **seven
EClass families** in `esm.ecore`. The genmodel bodies for these (in
`esm.genmodel`) are simple `EList.move(currentIndex ± 1, this)` invocations,
with one richer case — `MenuItem.moveUp/moveDown` jumps across
`MenuItemGroup` boundaries when at the edge of a group's `menuItems` list
(`esm.genmodel:1080-1081`). These EOperations are used by the Sirius
Designer's context menu actions (`EsmContextMenuActionProvider:3238-3283`)
and are well-exercised. The CLI has thus far ignored them entirely.

Coverage of the existing native ops vs. the 13 user-visible order-sensitive
EClass.feature pairs identified earlier:

```
COVERED (use existing moveUp/moveDown):
  Container.components             ← Component.moveUp/moveDown
  Tabular.columns                  ← Column.moveUp/moveDown
  Tabular.filters                  ← Filter.moveUp/moveDown
  SwitchView.tabs                  ← Component.moveUp/moveDown   (Group ISA Component)
  ActionGroup.actions              ← Component.moveUp/moveDown
  ActorType.menuItems              ← MenuItem.moveUp/moveDown    (cross-group jumps)
  MenuItemGroup.menuItems          ← MenuItem.moveUp/moveDown    (cross-group jumps)
  Class.attributes                 ← DataFeature.moveUp/moveDown
  Class.relations                  ← RelationFeature.moveUp/moveDown
  TransferObjectType.operations    ← Operation.moveUp/moveDown

NOT COVERED, but verdicts from per-class exploration:
  Operation.faults                 ← Parameter           — LOAD_BEARING (tatami iterates)
  EnumerationType.members          ← EnumerationMember   — LOAD_BEARING (React iterates)
  Tabular.{row,table}Operations    ← TableOperation      — NOT load-bearing
  Class.generalizations            ← Generalization      — NOT load-bearing (set semantics)
  Measure.units                    ← Unit                — NOT load-bearing
  Measure.terms                    ← MeasureDefinitionTerm — NOT load-bearing
  Namespace.elements/packages      ← Package/NSE         — NOT load-bearing
```

So 10 of 13 user-visible pairs are already covered natively; only **Parameter**
and **EnumerationMember** are genuinely under-served. Those should ideally
grow their own `moveUp`/`moveDown` operations in `judo-meta-esm` (called out
as a follow-up); this change uses a generic `EList.move()` fallback for them
in the meantime.

A parallel issue surfaces in `update`: its input is typed as `JSON!`, so the
GraphQL layer performs no field-level validation. Sending `update(input: {
position: 0, label: "x" })` silently drops `position` and applies only `label`.

## Goals / Non-Goals

**Goals:**

- Let a client place a newly-created element at a specific index, or relative to
  a specific sibling, within its parent's containment list — without forcing
  the client to issue any follow-up `move` calls.
- Let a client reorder an existing element inside its current parent.
- For elements whose EClass declares native `moveUp` / `moveDown` EOperations,
  the CLI's `move` / `moveUp` / `moveDown` mutations SHALL invoke them rather
  than touching the underlying `EList` directly. This guarantees parity with
  Sirius Designer drag-drop behavior, including the MenuItem cross-group jump.
- Expose `moveUp` and `moveDown` as first-class GraphQL mutations (thin
  pass-through to the EOperations). Most authoring workflows are "nudge one
  step at a time" — exposing the relative ops directly is simpler than
  forcing clients to compute an absolute index.
- Provide a generic `EList.move()` fallback for the 2 EClasses without native
  ops (Parameter, EnumerationMember) so the CLI is not artificially limited
  by the metamodel's current op coverage.
- Make positional error cases — ambiguous inputs, out-of-bounds index, sibling
  outside the container, position applied to a single-valued ref, moveUp at
  index 0 — return structured, actionable error or no-op responses (never
  uncaught exceptions).
- Replace the `update` `JSON!` input with a typed per-EClass `*UpdateInput` so
  unknown keys fail at schema validation instead of being silently dropped.
- Contract `delete`'s sibling-order-preservation behavior in the spec.
- Include the resulting `index` in the mutation response payload.
- Maintain full backward compatibility with mutations that omit positional inputs.

**Non-Goals:**

- **Adding native `moveUp`/`moveDown` to Parameter and EnumerationMember.**
  That's a `judo-meta-esm` change requiring `esm.ecore` and `esm.genmodel`
  edits. It's listed as a recommended follow-up but is not in scope here.
- **Cross-parent move.** Out of scope (see proposal).
- **Bulk reorder.** Out of scope.
- **Order control for non-containment refs.** Already round-trips via
  `setAttributes`.
- **Mutations on PSM / ASM / RDBMS / UI.** Mutations remain ESM-only.

## Decisions

### D1. Three optional positional inputs on every `*CreateInput`, not a discriminated union

Considered: (a) a single discriminated input `position: { kind: ..., value: ... }`;
(b) three flat fields `index`, `before`, `after` with mutual-exclusion validation.

**Chosen: (b).** Flat fields are idiomatic GraphQL, trivially expressible from
picocli flags (`--index 3` / `--before <FQN>` / `--after <FQN>`), and mirror the
prevailing pattern for relay-style sibling positioning. Mutual exclusion is a
single guard check in `resolvePosition`.

### D2. Use metamodel-native `moveUp()`/`moveDown()` when available

Considered: (a) always use `EList.move(targetIndex, element)` directly; (b)
prefer the EClass's native `moveUp`/`moveDown` EOperations when declared, fall
back to `EList.move` otherwise.

**Chosen: (b).** Decisive reason: the MenuItem cross-group-jump logic
(`esm.genmodel:1080-1081`) is non-obvious metamodel behavior — `moveUp` at the
top of a `MenuItemGroup` recursively jumps *over* the group to the previous
sibling, "escaping" the group's containment. Bypassing the EOperation would
silently break that semantic. Same reasoning generalizes: every covered
EClass's `moveUp`/`moveDown` is its own canonical reorder operation, and the
CLI should respect it. The fallback path is reserved for the two genuinely
uncovered LOAD_BEARING EClasses (Parameter, EnumerationMember) and any future
gap classes.

### D3. `move(index/before/after)` decomposes into a chain of moveUp/moveDown when reuse-eligible

The native EOperations are *relative* — single-step. Absolute positioning
becomes:

```java
int currentIndex = list.indexOf(element);
int targetIndex  = resolvePosition(list, index, before, after, element);
int delta        = targetIndex - currentIndex;
if (delta == 0) return success(targetIndex);     // no-op
EOperation op = delta > 0 ? moveDownOp : moveUpOp;
for (int i = 0; i < Math.abs(delta); i++) {
    element.eInvoke(op, ECollections.emptyEList());
}
```

The intermediate steps fire intermediate EMF notifications, which is consistent
with how a Designer user would click "down" three times. The mlszksz model
analysis shows no containment list exceeds ~200 elements; chained calls are
negligible cost. If a future hot path needs it, we can add a single-shot
`absoluteMove` path that bypasses the chain for fallback-only EClasses.

### D4. Limit `move` to same-parent reordering (no cross-parent move)

Cross-parent move would require resolving the destination EReference,
validating type compatibility, handling mapping/binding edges, and re-running
`validateRequiredAttributes`. Orthogonal to ordering. Keeping `move`
same-parent makes the implementation a single EOperation chain or a single
`EList.move()` call. Cross-parent moves are a future change.

### D5. Replace `update(input: JSON!)` with typed `*UpdateInput`

Considered: (a) keep `JSON!`, log warnings for unknown keys; (b) introduce a
typed `*UpdateInput` mirroring `*CreateInput` minus `container`/`containment`/positional fields.

**Chosen: (b).** Schema-level validation is the only way typos surface as
errors. The same pattern is already used for `*CreateInput`; reusing the
EClass-driven builder in `buildTypeSpecificInput` keeps the code symmetric.
This is the only **BREAKING** part of the proposal; the migration note in
tasks.md documents it.

### D6. Position-rejection messages are normative contract

The four positional-input error messages are part of the spec because the CLI
is the contract boundary for tooling (Designer, scripts, agents). Concrete
strings:

- `"Container position is ambiguous: only one of index/before/after may be set"`
- `"Sibling not found in container: <fqn>"`
- `"Index out of bounds: <index> (size=<size>)"`
- `"Position not applicable for single-valued containment: <refName>"`

### D7. `MutationResult` gains `index`, not `position`

Naming consistency with the inputs (`index`). The `MutationResult` GraphQL
object in `runtime/judo-model-cli/src/main/java/hu/blackbelt/judo/cli/graphql/CrossModelSchema.java`
gains:

```graphql
type MutationResult {
  success: Boolean!
  fqn: String
  type: String
  message: String
  element: ESMElement
  index: Int           # NEW: 0-based position within parent containment list
}
```

For elements in single-valued containments, `index` is `0`. For elements not
in a containment context (root model), `index` is `null`. After a `delete`,
`index` is `null`.

### D8. `moveUp` at index 0 and `moveDown` at size-1 are no-ops returning success

The native EOperations *do not* guard against edge positions — their genmodel
bodies invoke `list.move(idx - 1, this)` at idx 0, which becomes
`list.move(-1, this)` and throws `ArrayIndexOutOfBoundsException` in
`BasicEList` (confirmed experimentally during exploration). The CLI wrapper
SHALL guard explicitly and return a success no-op response so client code can
safely call `moveUp` in a loop until it stops being useful.

### D9. Single position-resolution helper shared by all paths

A single private method `resolvePosition(EList<?> list, Integer index, String
before, String after, EObject self) → int` is invoked by `handleCreate`,
`handleMove`, and (indirectly) `handleMoveUp`/`handleMoveDown` for the
no-op edge check. Centralizing the validation means the error messages
cannot drift between flows.

For `handleMove`, `self` is the element being moved and is excluded from
`before`/`after` lookup. For `handleCreate`, `self` is null. For
`handleMoveUp`/`handleMoveDown`, the helper isn't invoked — those operations
have no positional input, just a bounds check.

### D10. Defer the resulting FQN computation strategy

The new full-FQN resolver (`computeContainedFqn` in `EsmFqnResolverImpl`,
post-JNG-6396) computes the FQN from the *current* in-memory parent chain at
read time. Inserting or moving a sibling never changes any existing
element's FQN. We rely on this invariant; no FQN cache invalidation is needed
on `move` (confirmed empirically on `mlszksz-platform` with the May-11
judo-meta-esm).

### D11. `moveUp` and `moveDown` mutations are thin pass-throughs

```graphql
moveUp(fqn: String!): MutationResult
moveDown(fqn: String!): MutationResult
```

Implementation: resolve `fqn` → look up `moveUp`/`moveDown` EOperation on
`element.eClass()` via `lookupMoveOperation()` → if absent, fall back to
`EList.move(currentIndex ± 1, element)` with bounds clamp → return success +
new index. For elements whose parent containment list has size 1, both
operations are no-ops.

## Risks / Trade-offs

| Risk | Mitigation |
|---|---|
| **Schema breaking change on `update`** | Single deployment is fine since the only known clients are the CLI itself + tooling. Migration note documents the change. Listed in proposal as the only BREAKING item. |
| **`EList.move()` / chained EOperation performance** is O(n) on large lists or O(delta) for chains | Acceptable — typical container sizes are <50 children; mlszksz model has none >200. |
| **`before`/`after` on detached elements** | Always validated against `parent.eGet(ref)` membership, never against the global FQN index. Detached elements simply fail with `"Sibling not found in container"`. |
| **Negative `index` semantics** ("from end") | We reject negatives explicitly. EMF's `add(index, e)` throws for negatives. If end-relative addressing becomes a need, add `-1` semantics in a future change. |
| **Race with the file watcher** | Existing dirty-state mechanism handles this — mutation acquires `modelLock`, file watcher waits, on reload mutation may be discarded. No new risk. |
| **MenuItem cross-group jump unexpected for clients** | Document explicitly in the spec scenario `MenuItem moveUp at top of group jumps to previous outer sibling`. Clients can detect the case via the response `index`. |
| **moveUp/moveDown chain fires N notifications** instead of one | Acceptable — matches Designer click-by-click semantics. If a listener can't tolerate intermediates, it should already be batching. |
| **Picocli surface inflation** — three new flags + three new subcommands | Flags are optional; defaults unchanged. New subcommands are additive. No existing commands change shape. |
| **Documentation drift** between EsmMutations error messages and the spec scenarios | Messages extracted to private string constants in `EsmMutations`, referenced by name in the spec. Unit test asserts constants match spec strings verbatim. |
| **Future judo-meta-esm change adds `Parameter.moveUp`** — the CLI fallback path silently flips to reuse path | This is the intended behavior — `lookupMoveOperation` will start finding the new ops. Add a regression scenario asserting `moveUp` works on Parameter once the metamodel ships those ops, to lock in the transition. |

## Migration Plan

1. **Pre-deploy**
   - Audit `runtime/judo-model-cli/.claude/skills/cli-tester/tests` and
     `.pi/skills` for any test/recipe sending extra JSON keys via `update`.
     Adjust to use only typed-input keys.
2. **Deploy**
   - Single commit; positional inputs are optional, the `move`/`moveUp`/`moveDown`
     mutations are additive, the `update` input shape change is coordinated
     with the picocli `UpdateCommand`.
3. **Rollback**
   - Changes are confined to `runtime/judo-model-cli`. A revert removes the
     new flags/subcommands and restores untyped `update`. No persisted data
     dependency.
4. **Compatibility window**
   - None needed — the `update` typing change is the only breaking surface
     and is local to the CLI client-server protocol.

## Open Questions

- **Q1.** Should `move` (absolute) accept a no-op (target index equals current)?
  Proposed answer: yes, return `success: true` with the unchanged `index`.
- **Q2.** Should `create` with `before`/`after` pointing to a *just-created* sibling
  within the same mutation document work? GraphQL mutations execute sequentially
  per spec, so yes — current implementation processes mutations one at a time
  with FQN re-resolution between operations. Document this; do not optimize
  prematurely.
- **Q3.** Should the response `index` reflect the index *in the EReference list*
  (e.g., `Tabular.columns`) or the union `eContents()` of the parent? Proposed
  answer: the EReference list — it's what the user is mentally working with.
  Make that explicit in the spec.
- **Q4.** Once `judo-meta-esm` adds native `moveUp`/`moveDown` on Parameter and
  EnumerationMember, should the CLI add explicit acceptance scenarios? Proposed
  answer: add forward-looking scenarios now, marked as "covered by metamodel
  follow-up", so the regression test for the transition is already in place.
