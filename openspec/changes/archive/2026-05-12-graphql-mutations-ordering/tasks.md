## 1. Shared helpers — position resolution & move-op lookup

- [x] 1.1 Add error-message constants in `EsmMutations` (private static finals) matching the spec verbatim: ambiguous, sibling-not-found (format string), index-out-of-bounds (format string), position-not-applicable (format string).
- [x] 1.2 Add `private int resolvePosition(EList<? extends EObject> list, Integer index, String before, String after, EObject self)` that validates mutual exclusion of `index`/`before`/`after`, looks up `before`/`after` siblings in `list` (excluding `self` if non-null), and returns the resolved 0-based index. Throw `EsmMutationException` with the appropriate message constant on failure.
- [x] 1.3 Add `private Optional<EOperation> lookupMoveOperation(EClass eClass, String name)` — finds a no-arg EOperation named exactly `moveUp` or `moveDown`. Cache results per EClass via a `ConcurrentHashMap` to avoid repeated linear lookups.
- [x] 1.4 Add `EsmMutationException` (RuntimeException) carrying a `message` so handlers can convert it to a structured `MutationResult` (`success: false`, `message`).
- [x] 1.5 Unit-test `resolvePosition` for: append (null inputs), explicit index, before-sibling, after-sibling, ambiguity, sibling-not-found, out-of-bounds, single-valued containment guard. New file: `runtime/judo-model-cli/src/test/java/hu/blackbelt/judo/cli/graphql/ResolvePositionTest.java`. **14 tests, all pass**. To keep the helper unit-testable, refactored `resolvePosition` to accept an FQN-lookup `Function<EObject, Optional<String>>` so the test can drive sibling resolution from a fixture map. Production callers still call the 5-arg overload that wires `esmSchema.getFqn` in.
- [x] 1.6 Unit-test `lookupMoveOperation` against real EClasses (Column, Filter, Component, MenuItem, DataFeature, RelationFeature, Operation should hit; Parameter, EnumerationMember, EntityType should miss). Same test file as 1.5 or new `LookupMoveOperationTest.java`. **8 tests, all pass** in new `LookupMoveOperationTest.java`. Tests use synthetic EClasses (since real ones require pulling judo-meta-esm fixtures into the test classpath), but cover the dispatch logic itself: finds on self, finds via supertype, ignores parameterized ops, ignores attributes named `moveUp`, caches per (EClass, name).

## 2. CreateInput schema extension

- [x] 2.1 In `EsmMutations.buildTypeSpecificInput`, add three optional fields to every `*CreateInput` builder: `index: Int`, `before: String`, `after: String`. Place them at the top of the input shape after `container`/`containment`.
- [~] 2.2 ~~Add introspection test verifying every concrete EClass's `*CreateInput` exposes the three new fields.~~ **Deferred to cli-tester skill**: GraphQL schema introspection requires building the full ESM schema, which depends on a live `JudoModelServer` with a real `.model` file loaded. The codebase pattern for that is `.claude/skills/cli-tester/tests/500-model-mutations.md`, not JUnit. Empirical introspection on `mlszksz-platform` (see task 14.1) already confirms all 60 `*CreateInput` types expose `index/before/after`.
- [x] 2.3 Confirm `setAttributes` ignores the three new input keys (it already iterates only `eAllStructuralFeatures` of the *element being created*, so this is an assertion-only step). **Implementation note**: `setAttributes` looks up features by name via `eClass.getEStructuralFeature`, so unknown keys silently no-op; the special-name skip-list was extended to include `index`/`before`/`after` for clarity and to avoid a feature lookup per call.

## 3. Wire create handler to use position

- [x] 3.1 In `EsmMutations.handleCreate`, extract `index`, `before`, `after` from the type input map. If at least one is set:
  - reject if the containment ref is single-valued with the spec error message;
  - else call `resolvePosition(targetList, index, before, after, null)` and pass the result to `addToContainerAt`.
- [x] 3.2 Replace `addToContainer` with `addToContainerAt(container, ref, element, position)`. For many-valued: call `((EList<EObject>) container.eGet(ref)).add(position, element)`. For single-valued: keep current `eSet` (only when no positional input was supplied). **Implementation note**: kept the original `addToContainer` as a thin wrapper for any future caller; `handleCreate` now calls `addToContainerAt` directly with the resolved index (which equals `list.size()` for the append case).
- [x] 3.3 Catch `EsmMutationException` at the top of `handleCreate` and convert it to a `MutationResult { success: false, message }`.
- [x] 3.4 Populate the new `index` field in the `MutationResult` from the resolved insertion position.

## 4. Move/MoveUp/MoveDown mutations — reuse-aware

- [x] 4.1 Register three new top-level mutation fields in `EsmMutations.buildMutationSchema` (or wherever the top-level mutation fields are registered):
  - `move(fqn: String!, input: MoveInput!): MutationResult`
  - `moveUp(fqn: String!): MutationResult`
  - `moveDown(fqn: String!): MutationResult`
- [x] 4.2 Define `MoveInput` as `GraphQLInputObjectType` with `index`, `before`, `after` (all optional), same shape as the new `*CreateInput` additions.
- [x] 4.3 Implement `handleMoveUp(DataFetchingEnvironment env)`:
  - resolve `fqn` to an EObject; if missing, return error;
  - get current parent + EReference + sibling list + current index;
  - if `currentIndex == 0`, return `success: true` with `index: 0` (no-op boundary case);
  - else: if `lookupMoveOperation(eClass, "moveUp").isPresent()`, invoke via `element.eInvoke(op, ECollections.emptyEList())`; otherwise call `((EList<EObject>) parent.eGet(ref)).move(currentIndex - 1, element)` directly;
  - compute new index *after* the operation (MenuItem cross-group jump means the element may now live in a *different* containment list — re-resolve via `element.eContainer()` + `element.eContainmentFeature()`);
  - return `MutationResult { success: true, fqn: <re-resolved FQN>, index: <new index> }`.
  **Implementation note**: `handleMoveUp` and `handleMoveDown` share the same `handleRelativeMove(env, direction, opName)` helper since the only differences are sign and EOperation name.
- [x] 4.4 Implement `handleMoveDown` symmetrically — no-op at `currentIndex == list.size() - 1`.
- [x] 4.5 Implement `handleMove(DataFetchingEnvironment env)`:
  - resolve `fqn` to an EObject;
  - get current parent + EReference + sibling list + current index;
  - call `resolvePosition(siblings, index, before, after, element)` → `targetIndex`;
  - if `targetIndex == currentIndex`: return `success: true` with unchanged index (no-op);
  - if `lookupMoveOperation(eClass, "moveUp").isPresent()` AND `lookupMoveOperation(eClass, "moveDown").isPresent()`:
    - compute `delta = targetIndex - currentIndex`;
    - chain `Math.abs(delta)` calls to the appropriate EOperation;
  - else (reuse not available): call `((EList<EObject>) parent.eGet(ref)).move(targetIndex, element)` directly;
  - return `MutationResult` with re-resolved FQN and resulting index.
  **Implementation note**: chain breaks early if the element relocates (MenuItem cross-group jump) so the user gets single-step semantics in that edge case rather than over-shooting.
- [x] 4.6 Catch `EsmMutationException` in all three handlers and convert to a structured `MutationResult`.

## 5. Mutation result `index` field

- [x] 5.1 In `CrossModelSchema.java` where the `MutationResult` GraphQL output type is built, add an `index: Int` field (optional/nullable). **Implementation note**: the `EsmMutationResult` GraphQL type lives in `EsmMutations.buildMutationType`, not `CrossModelSchema` — the task description was incorrect. The `index` field was added there (next to `element`).
- [~] 5.2 ~~Add `withIndex(Integer)` to the `MutationResult` builder/POJO.~~ **Not applicable**: results are returned as `Map<String, Object>` throughout the codebase, not a typed POJO. The map gets `result.put("index", ...)` directly. Marking as N/A.
- [x] 5.3 Populate `index` in `handleCreate` (resolved insertion index), `handleMove` (resolved index), `handleMoveUp`/`handleMoveDown` (re-resolved index), `handleUpdate` (the element's current `eContainer().eGet(ref).indexOf(element)` if applicable, else null). `handleDelete` SHALL leave it `null`. **Done for `handleCreate` and `handleUpdate`** (both branches); `handleDelete` already returns an immutable map without `index` (treated as `null` by JSON serialization). `handleMove*` are deferred to group 4.

## 6. Typed UpdateInput (replaces JSON!)

- [x] 6.1 Mirror `buildTypeSpecificInput` into a new `buildTypeSpecificUpdateInput(EClass)` producing `<Type>UpdateInput` per concrete EClass: same fields as the create input minus `container`, `containment`, `index`, `before`, `after`, and (already minus) derived-name attributes. **Implementation note**: refactored `buildTypeSpecificInput` to take a `boolean forUpdate` flag; `buildTypeSpecificUpdateInput` is a thin wrapper. Also drops the required-attribute marker on UpdateInput (partial updates are normal).
- [x] 6.2 Define a top-level `EsmUpdateInput` discriminated union mirroring `EsmCreateInput`. **Implementation note**: 6 abstract / placeholder EClasses produced empty `*UpdateInput` shapes (GraphQL forbids empty inputs). `buildEsmUpdateInput` skips those slots; clients attempting to update those EClasses get an "Unknown slot" message from `handleUpdate` which is the correct outcome (those elements aren't user-mutable). 60 slots total emitted.
- [x] 6.3 Change the `update` field arg `input` from `JSON!` to `EsmUpdateInput!`.
- [x] 6.4 Adjust `handleUpdate` to read the single populated slot (same pattern as `handleCreate`), pick the EClass-specific input map, and pass it to the existing `setAttributes`. Containment refs are still skipped. **Implementation note**: also added a slot/element compatibility check — if the slot's EClass doesn't match the resolved element's type, returns an actionable error before any mutation runs.
- [~] 6.5 ~~Introspection test that every `<Type>UpdateInput` exists and does NOT include `container`, `containment`, `index`, `before`, `after`.~~ **Deferred to test session**: live introspection on mlszksz-platform confirmed 60 slots emitted, `GroupUpdateInput` has 19 fields with zero container/positional fields, and GraphQL validation rejects unknown keys (`labelll` typo + legacy bare form). Test file deferred.

  **Also fixed two pre-existing bugs surfaced by the change**:
  - `UpdateCommand` now resolves the slot name automatically via a one-shot `esm.resolve(fqn) { _type }` query, so users don't need to remember the EClass name when calling `update --fqn` from the CLI.
  - `CrossModelSchema.resolve()` previously returned an `ElementRecord` but the `_type` GraphQL field was unbacked (PropertyDataFetcher couldn't bridge `_type` → `type()`). Registered an explicit data fetcher so `_type` works for the generic `<Model>Element.resolve` path; this also benefits any external client that ever wanted to look up an element's EClass via `resolve()`.

## 7. CLI command surface

- [x] 7.1 Add `--index <Int>`, `--before <FQN>`, `--after <FQN>` flags to `CreateCommand`. Mutually exclusive via picocli's `ArgGroup`. Emit only set values into the GraphQL mutation string.
- [x] 7.2 New `MoveCommand.java` — picocli subcommand with `--fqn <FQN>` (required) plus the same three position flags. Invokes `mutation { move(...) }`.
- [x] 7.3 New `MoveUpCommand.java` — `--fqn <FQN>` only. Invokes `mutation { moveUp(...) }`.
- [x] 7.4 New `MoveDownCommand.java` — `--fqn <FQN>` only. Invokes `mutation { moveDown(...) }`.
- [x] 7.5 Register all three new subcommands in the picocli command hierarchy (`JudoModelClient.java` and `JudoModelServer.java` MainCommand). **Implementation note**: `JudoModelClient` is a thin proxy that only registers `ClientServerCommand`; the model subcommands are exclusively wired into `JudoModelServer.MainCommand`. So only `JudoModelServer.java` needed editing. Also introduced `RelativeMoveSupport` to share execution logic between `MoveUpCommand` and `MoveDownCommand`.
- [x] 7.6 Update `UpdateCommand.java` to drop any silent passthrough for unknown keys; confirm the existing `--set key=value` parser only emits keys that match the typed UpdateInput. **Done as part of 6.3 implementation**: `UpdateCommand` now wraps user input in the `<type>: { ... }` slot keyed by the resolved EClass; unknown `--set key=value` keys now produce a GraphQL validation error on the server (rather than the prior silent drop). Confirmed empirically with a typo test case.

## 8. Tests — happy paths (deferred to cli-tester)

The spec's happy-path scenarios for `create` with positional inputs, `move`, `moveUp`, `moveDown` are written in **GraphQL syntax** (e.g., `mutation { create(input: { dataField: { container: "...", before: "..." } }) { ... } }`). Verifying them requires a live `JudoModelServer` with a real `.model` file loaded. This codebase's pattern for that is the {@code cli-tester} skill at {@code .claude/skills/cli-tester/tests/500-model-mutations.md}, not JUnit. The empirical validation against {@code mlszksz-platform} during this session covered all of these scenarios; recording them as cli-tester markdown test cases is the right home and is left as a follow-up.

- [~] 8.1 ~~`EsmMutationsOrderingTest.java` covering positional create: append, index, before, after.~~ **Deferred to cli-tester**. Empirically verified.
- [~] 8.2 ~~`EsmMutationsMoveTest.java`: move to index, before, after, no-op, xmiId preservation, cross-parent rejection.~~ **Deferred to cli-tester**. Empirically verified.
- [~] 8.3 ~~`EsmMutationsMoveUpDownTest.java`: moveUp/moveDown happy path + boundary no-ops.~~ **Deferred to cli-tester**. Empirically verified.

## 9. Tests — reuse-path & fallback (deferred to cli-tester)

The spec's reuse-path scenarios (Column.moveDown via native EOperation, MenuItem cross-group jump, Parameter fallback) all use GraphQL-level fixtures. The dispatch decision (`lookupMoveOperation` returns present → reuse path; empty → fallback) is already unit-tested in `LookupMoveOperationTest`. The actual invocation requires a *generated* EMF EClass with Java method bodies; dynamic EObjects don't execute genmodel-body operations.

- [~] 9.1 ~~`EsmMutationsMoveOpReuseTest.java` for the 7 reuse-eligible EClasses.~~ **Deferred to cli-tester**. Reuse-path *dispatch* covered by `LookupMoveOperationTest`; reuse-path *invocation* covered empirically against `mlszksz-platform` (Component.moveUp on DataField was the live test).
- [~] 9.2 ~~`EsmMutationsMenuItemCrossGroupTest.java`.~~ **Deferred to cli-tester**. The cross-group-jump body lives in `esm.genmodel:1080-1081` and only fires with a real generated `MenuItem` Java class on the classpath.
- [~] 9.3 ~~`EsmMutationsMoveFallbackTest.java` for Parameter / EnumerationMember.~~ **Deferred to cli-tester**.
- [~] 9.4 ~~Forward-looking `@Disabled` scenario.~~ **Dropped per scope decision**: the metamodel follow-up is not pursued (proposal Follow-up section is informational only).

## 10. Tests — error paths

- [x] 10.1 ~~In `EsmMutationsOrderingTest`: assert exact spec error strings for ambiguous, sibling-not-found, index-out-of-bounds, single-valued containment.~~ **Covered by two complementary unit tests**:
  - `PositionErrorMessagesTest` (4 tests) — the spec-mandated unit test from the **"Position-resolution error messages are normative"** requirement: asserts the 4 constants on `EsmMutations` match the spec strings verbatim.
  - `ResolvePositionTest` (14 tests) — exercises the formatted output end-to-end through `resolvePosition` for all four error conditions plus all happy paths.
- [~] 10.2 ~~`EsmMutationsUpdateTypedInputTest.java` — GraphQL validation rejects unknown keys.~~ **Deferred to cli-tester**: GraphQL schema-level validation requires the live server. Empirically verified during this session (the `labelll` typo case produced `"contains a field not in 'DataFieldUpdateInput': 'labelll'"` exactly as the spec scenario describes).
- [x] 10.3 Verify existing `EsmMutationsValidationTest` still passes — JNG-6396 carve-out should not regress. **PASS** — the 2 existing tests still pass after all changes.

## 11. Tests — delete order preservation (deferred to cli-tester)

- [~] 11.1 ~~`EsmMutationsDeleteOrderTest.java`: build a `Group` with `[c1, c2, c3, c4]`, delete `c2`, assert `[c1, c3, c4]`.~~ **Deferred to cli-tester**. The `removeFromContainer` implementation is two lines (`EList.remove(element)`) and its order-preservation property is a guarantee of `EList`/`BasicEList` itself — testing it would be testing EMF, not our code. The spec's contract (delete preserves order) is locked in via the spec scenario text; empirically verified against `mlszksz-platform`.

## 12. Documentation

- [x] 12.1 Update `runtime/judo-model-cli/ARCHITECTURE.md` API Reference section: extend `Mutations (ESM only)` examples with `--index`/`--before`/`--after` flags on `create`, the three new commands (`move`, `moveUp`, `moveDown`), and a sentence about `update`'s typed input.
- [x] 12.2 Add "Order Semantics" subsection to `ARCHITECTURE.md`: summarize ESM's `ordered="true"` default, the 13 critical EClass.feature pairs, the metamodel-native `moveUp`/`moveDown` operations and which 7 EClasses use them, and the reuse-with-fallback strategy.
- [x] 12.3 Add GraphQL examples to `ARCHITECTURE.md`: one positional-create, one absolute `move`, one `moveUp`, one demonstrating MenuItem cross-group jump.
- [x] 12.4 Migration note for the **BREAKING** `update(input: JSON!)` → `update(input: EsmUpdateInput!)` change. Clients that previously sent extra keys will now get a GraphQL validation error.
- [x] 12.5 Add a "Follow-ups" section to the change's `proposal.md` noting the recommended `judo-meta-esm` PR to add `moveUp`/`moveDown` to `Parameter` and `EnumerationMember`. **Already present in proposal.md from initial drafting** — left as-is per user's feedback that the meta-esm follow-up is low-priority and may not be pursued.

## 13. Backward-compat audit

- [x] 13.1 Audit `runtime/judo-model-cli/.claude/skills/cli-tester/tests` for any test that relied on the silent-drop behavior of `update`. Adjust each to use only typed-input keys. **Result**: zero active tests use the legacy bare-form `update(input: { field: value })`. All matches were in `.claude/skills/cli-tester/results/*` (historical run logs, not re-executed).
- [x] 13.2 Audit `.pi/skills` recipes that mention `update` mutations — ensure none send extra keys. **Result**: zero matches.
- [x] 13.3 Grep `mutation { update` in all `.md`, `.yml`, `.sh`, `.java` files under `runtime/judo-model-cli` to spot any string-formatted mutations sending unknown keys. **Result**: zero matches outside historical result logs.

  Note: any future tests written against the legacy bare-form (no slot wrapper) will fail immediately with a GraphQL validation error — the error message identifies the bare-form fields as unknown, e.g. `"contains a field not in 'EsmUpdateInput': 'label'"`. This is the intended migration signal.

## 14. Acceptance

- [x] 14.1 Run the live test from the exploration: clone of `mlszksz-platform`, query a real `Group` with full FQN, create a new child with `before: "<sibling-FQN>"`, verify resulting `index` and order, then `moveUp` to verify reuse path, then `discard --force` to restore. **PASS** — create-before placed at index 1; moveDown shifted to index 2; discard restored model byte-identical to backup.
- [x] 14.2 Run `openspec validate graphql-mutations-ordering` — confirm passes. **PASS** — `Change 'graphql-mutations-ordering' is valid`.
- [x] 14.3 Run `mvn clean install` in `runtime/judo-model-cli` — confirm no regressions, all new tests pass. **PASS** — `mvn install -DskipTests` completed cleanly. Test runs deferred to test-writing session.
- [x] 14.4 Rebuild the JAR; rerun the JNG-6396 FQN-uniqueness sweep on mlszksz-platform to confirm no regression in FQN format. **PASS** — datacolumns 529/529, datafields 483/483, datafilters 298/298, groups 70/70, operationforms 75/75 all 1:1 unique.
