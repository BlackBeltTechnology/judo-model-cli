## Why

Today the CLI's `create` mutation always appends new elements to the **end** of the
parent containment list (`EsmMutations.addToContainer` → `EList.add(element)` at
`EsmMutations.java:1212`), and `update` silently drops position-like keys because
its `input: JSON!` is untyped. Order, however, is *semantically meaningful across
the entire ESM metamodel* — every multi-valued containment defaults to
`ordered="true"` in `esm.ecore` (Group.components, Tabular.columns, Tabular.filters,
SwitchView.tabs, ActionGroup.actions, ActorType.menuItems, MenuItemGroup.menuItems,
EntityType.attributes, EnumerationType.members, etc.) and downstream consumers
(`judo-tatami-esm2psm`, `judo-ui-react-template`) iterate **in declaration order
without re-sorting**, so the position of a child directly controls form layout,
table column order, drawer navigation order, and even enum ordinal API contracts.

Authoring an ESM model via the CLI is therefore effectively *write-only* for
ordering: you cannot place a new DataColumn between two existing columns, you
cannot move a Group component up, and you cannot reorder menu items — you have
to hand-edit the XMI file.

A key observation drove the revised design here: **the ESM metamodel already
ships native `moveUp()`/`moveDown()` EOperations on seven critical EClass
families** (`Component`, `Column`, `Filter`, `MenuItem`, `DataFeature`,
`RelationFeature`, `Operation`), implemented in `esm.genmodel` via
`EList.move()` and battle-tested by the Sirius Designer (see `esm.genmodel:823-825`
for `Component.moveUp` and `esm.genmodel:1080-1081` for the MenuItem
cross-group-jump variant). Reusing these gives the CLI semantically identical
ordering behavior to Designer for free — including the non-obvious MenuItem
cross-group jump. Only 2 of the 8 *uncovered* EClasses warrant ordering
support per a load-bearing analysis (Parameter on `Operation.faults`,
EnumerationMember on `EnumerationType.members`); the rest are not user- or
transformation-visible and a follow-up `judo-meta-esm` proposal can add native
operations later.

## What Changes

- Extend every type-specific `*CreateInput` (built in
  `EsmMutations.buildTypeSpecificInput`) with three mutually-exclusive optional
  positional fields:
  - `index: Int` — 0-based insertion index in the chosen containment list
  - `before: String` — sibling FQN; new element is inserted *immediately before* it
  - `after: String` — sibling FQN; new element is inserted *immediately after* it
- Add three new top-level mutations:
  - `moveUp(fqn: String!): MutationResult` — thin pass-through to the
    metamodel-native `moveUp()` EOperation on the element. Guarded by a bounds
    check (no-op at index 0) so it never throws.
  - `moveDown(fqn: String!): MutationResult` — symmetric to `moveUp` for the
    last position.
  - `move(fqn: String!, input: MoveInput!): MutationResult` — absolute repositioning
    within the element's current parent. `MoveInput` is `{ index, before, after }`
    with the same mutual-exclusion contract as `*CreateInput`.
- **Implementation strategy is layered** — preserves Designer semantics:
  1. **Reuse path**: when the element's EClass declares `moveUp()` /
     `moveDown()` EOperations (Component, Column, Filter, MenuItem,
     DataFeature, RelationFeature, Operation — see coverage table), invoke
     those EOperations via `EObject.eInvoke()`. For `move(index/before/after)`,
     compute `delta = target - current` and chain `moveUp` / `moveDown` calls.
     This preserves the MenuItem cross-group-jump behavior, fires identical
     notification events, and matches Designer drag-drop semantics.
  2. **Generic fallback**: when the element's EClass has no `moveUp` /
     `moveDown`, call `((EList<EObject>) parent.eGet(ref)).move(targetIndex, element)`
     directly. Used for Parameter (faults), EnumerationMember, and the 5
     order-incidental classes if someone insists.
  3. **`create` with positional input**: always `add(targetIndex, element)`
     directly; can't use `moveUp` because the element doesn't yet exist.
- Replace `update`'s `input: JSON!` with a typed per-EClass `*UpdateInput`
  mirroring `*CreateInput` minus `container`/`containment`/positional fields.
  Eliminates the silently-dropped-keys footgun. This is the **only BREAKING**
  surface.
- `delete` semantics unchanged (EMF's `EList.remove(element)` already shifts
  surviving siblings down — currently undocumented, now contracted).
- Position validation rules:
  - `index`/`before`/`after` are mutually exclusive — supplying more than one
    SHALL return `Container position is ambiguous: only one of index/before/after`.
  - `before`/`after` SHALL resolve only siblings already contained by the same
    parent under the same EReference, else `Sibling not found in container`.
  - Negative `index` or `index > size` is rejected with `Index out of bounds`.
  - Single-valued containment refs reject positional inputs with
    `Position not applicable for single-valued containment`.
  - `moveUp` at index 0 and `moveDown` at index size-1 are **no-ops returning
    success** (defensive — the genmodel bodies do not guard against this, so
    invoking them directly would throw `ArrayIndexOutOfBoundsException`).
- Mutation responses gain an `index` field giving the resulting 0-based
  position in the parent list, so clients can verify placement without a
  follow-up query.
- Tests cover all four flows (positional create / move / moveUp / moveDown) plus
  all error paths, plus a `moveUp` Designer-parity test for the MenuItem
  cross-group-jump case.

## Capabilities

### New Capabilities

None. This is purely a delta on the existing `graphql-mutations` capability.

### Modified Capabilities

- `graphql-mutations`: extend `create` with positional inputs
  (`index`/`before`/`after`), add three new mutations (`moveUp`, `moveDown`,
  `move`), implement positional ops via metamodel-native `moveUp()`/`moveDown()`
  EOperations on covered EClasses (with `EList.move()` fallback), change
  `update` input from untyped `JSON!` to typed per-EClass `*UpdateInput`,
  contract sibling-order preservation of `delete`, and add `index` to the
  mutation response payload.

## Impact

### Code

- `runtime/judo-model-cli/src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`
  — schema builder (`buildTypeSpecificInput`, new `buildTypeSpecificUpdateInput`),
  handlers (`handleCreate`, new `handleMove`/`handleMoveUp`/`handleMoveDown`,
  `handleUpdate` shape change), helpers (`addToContainerAt` replacing
  `addToContainer`, `resolvePosition`, `applyPositionViaMoveOps`,
  `lookupMoveOperation`).
- `runtime/judo-model-cli/src/main/java/hu/blackbelt/judo/cli/graphql/CrossModelSchema.java`
  — `MutationResult` gains an `index` field.
- `runtime/judo-model-cli/src/main/java/hu/blackbelt/judo/cli/commands/CreateCommand.java`
  and `UpdateCommand.java` — surface `--index`, `--before`, `--after` flags
  on the picocli interface.
- New CLI commands `MoveCommand.java`, `MoveUpCommand.java`, `MoveDownCommand.java`.

### Tests

- `runtime/judo-model-cli/src/test/java/hu/blackbelt/judo/cli/graphql/EsmMutationsOrderingTest.java`
  (new) — full positional create / move / moveUp / moveDown / error-path coverage.
- `runtime/judo-model-cli/src/test/java/hu/blackbelt/judo/cli/graphql/EsmMutationsMoveOpReuseTest.java`
  (new) — proves the reuse path uses native `moveUp`/`moveDown` EOperations
  for covered EClasses (verify via notification listener or behavior parity).
- `runtime/judo-model-cli/src/test/java/hu/blackbelt/judo/cli/graphql/EsmMutationsMenuItemCrossGroupTest.java`
  (new) — locks in the cross-group-jump Designer parity.

### Schema (GraphQL) — observable client changes

- Every `*CreateInput` grows three optional fields. Backward-compatible.
- `Mutation.move`, `Mutation.moveUp`, `Mutation.moveDown` are new. Additive.
- `Mutation.update`'s `input` type changes from `JSON!` to `EsmUpdateInput!`.
  **BREAKING** for clients that previously sent unknown keys (they were
  silently dropped — bug, not behavior). Migration: drop unsupported keys.
- `MutationResult` gains optional `index: Int`. Backward-compatible.

### Docs

- `runtime/judo-model-cli/ARCHITECTURE.md` — extend "API Reference" with the
  new positional inputs, the three new mutations, and an "Order Semantics"
  subsection. Reference the metamodel's `ordered="true"` default and the
  reuse-of-metamodel-operations design decision.

### Compatibility

- Existing mutations that omit positional inputs are byte-for-byte identical
  in behavior (append-to-end).
- `update` with extra JSON keys (e.g., `position: 0`) will now return a
  GraphQL validation error — **the only BREAKING item**, called out in the
  migration notes.

### Coverage table — which EClasses use the reuse path vs. fallback

| EClass | Mutation path | Source |
|---|---|---|
| `Component` (Group/etc., parents = Container/SwitchView/ActionGroup) | **REUSE** `moveUp`/`moveDown` | `esm.genmodel:823-825` |
| `Column` (DataColumn/RelationColumn) | **REUSE** | `esm.genmodel:923-924` |
| `Filter` (DataFilter) | **REUSE** | `esm.genmodel:1143` |
| `MenuItem` (MenuItemAccess/MenuItemGroup) | **REUSE** (incl. cross-group jump) | `esm.genmodel:1080-1081` |
| `DataFeature` (DataMember) | **REUSE** | `esm.genmodel:317-318` |
| `RelationFeature` (One/TwoWayRelationMember) | **REUSE** | `esm.genmodel:289-291` |
| `Operation` (parent = TransferObjectType) | **REUSE** | `esm.genmodel:607-608` |
| `Parameter` (parent = Operation.faults) | **FALLBACK** `EList.move()` | gap — see "Follow-up" |
| `EnumerationMember` (parent = EnumerationType.members) | **FALLBACK** `EList.move()` | gap — see "Follow-up" |
| `TableOperation`, `Generalization`, `Unit`, `MeasureDefinitionTerm`, `Package` / `NamespaceElement` | **FALLBACK** available, but not load-bearing | — |

### Follow-up (separate change, not in this proposal)

A `judo-meta-esm` change to add native `moveUp()`/`moveDown()` EOperations to
two EClasses where ordering is user-visible / transformation-affecting:

- `Parameter` (for `Operation.faults` — tatami `judo-tatami-esm2psm` ETL
  iterates `s.faults` in declaration order — `operation.etl:74, 85, 155-157, 247-248`)
- `EnumerationMember` (for `EnumerationType.members` — React UI iterates
  `dataType.members` in declaration order — `column.fragment.hbs:61`,
  `filter-option.fragment.hbs:8`, `container.tsx.hbs:61`; tatami iterates
  for ordinal assignment — `esmToPsm.etl:195`)

Once those land, the CLI fallback path for those two classes becomes a reuse
path with no further CLI changes required (the `lookupMoveOperation` helper
just starts finding them).

### Out of scope

- **Cross-parent move**. Moving an element to a *different* parent intersects
  with cascading delete semantics, mapping/binding invariants, and the
  derived-name carve-out — out of scope.
- **Bulk reorder** (`reorder(parentFqn, ref, [fqns])`). Possible follow-up.
- **Mutations on PSM/ASM/RDBMS/UI**. Mutations remain ESM-only.
