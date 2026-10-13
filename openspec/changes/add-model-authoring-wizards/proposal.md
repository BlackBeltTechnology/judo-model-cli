# Add Model-Authoring Wizards (intent-shaped create), Unique FQNs, and Move Consolidation

> **Status: draft-evolving.** This proposal is a living document. The wizard
> catalog (see `design.md`) grows as new authoring features are invented. It is
> NOT ready to implement or archive. No branch, no commit yet.

> **Scope (DECISIONS [46]):** CLI command format + EsmUtils delegation + field-report
> fixes only. Agent guidance / JIT context injection is deferred to a separate pi package
> (`~/Downloads/judo-cli-guidance-deferred/`).

## Why

The CLI authors ESM by mutating **raw, type-erased EMF**: `handleCreate` calls
`eClass.getEFactoryInstance().create(eClass)` (`EsmMutations.java:1041-1044`),
sets scalar attributes reflectively, attaches the element to a containment
reference, and runs only two small post-steps (`setDefaultsForTransferObjectType`,
`setSelfBindingIfNeeded`). It never recovers the concrete type, so it cannot call
any of the 75+ typed pipelines in `judo-meta-esm`'s `EsmUtils` (7,829 lines) that
the Sirius Designer uses for every create action.

The consequences are a recurring family of bugs, all the same root cause:

- **Operations are created structurally incomplete.** The Designer's
  `EsmUtils.createOperation` auto-creates the `output` Parameter and the mandatory
  `InheritedOperationReference`, and sets `operationType`. The CLI creates a bare
  `<operations>` with none of these. Operation self-binding is *unreachable* by
  construction: `setSelfBindingIfNeeded` returns early unless `binding` is an
  `EReference`, but `Operation.binding` is an `EString` (`esm.ecore:599`).
- **`input`/`output`/`faults` are exposed as a confusing containment puzzle.**
  All three references share the type `Parameter` (`esm.ecore:584-589`), so the
  generic create path needs a `containment:` discriminator that nothing surfaces.
- **TransferObjectTypes are created without View/Form/Table.** The Designer calls
  `EsmUtils.addAllPages`; the CLI does nothing. The park-here model has
  `view:49 / form:48 / table:50` precisely because the Designer reflexively
  generates them; CLI-authored TOs have zero.
- **EntityTypes are created without their self-`Mapping`**, TwoWayRelations
  without their reverse member + `partner` wiring, members without their
  `Inherited*Reference` (the model has 296 of these; the CLI makes none).
- **EnumerationMembers reject on create** because `ordinal` is
  `lowerBound=1` with no ecore default (`esm.ecore:92`); the Designer auto-assigns
  it (`getNextOrdinal`, collision-proof) and the CLI has zero ordinal handling.
- **FQNs are not reliably unique.** Unnamed UI mirror nodes (203 DataFields,
  228 DataColumns, 46 filters, 46 tabular-ref fields in park-here) derive their
  FQN from the bound feature's name via a `getName()` override. Siblings binding
  the same feature collide; `FqnCache.findElementByFqn` resolves by `findFirst()`
  and `forwardIndex.putIfAbsent`, so all-but-the-first colliding element is
  **unaddressable** for `update`/`delete`/`move`.

Separately, the redundant `moveUp`/`moveDown` mutations (added in the archived
`2026-05-12-graphql-mutations-ordering` change) duplicate what absolute `move`
already does and add surface area without new capability.

The unifying insight from the design investigation: **the Designer never
serializes references.** GUI selection hands it a live typed `EObject`, so it
calls `EsmUtils` directly and never resolves an FQN. The CLI is stateless and
string-driven, so it must (a) reconstruct the object from an FQN via the
resolver, then (b) build/wire it correctly via EsmUtils. Today it does neither
for composite elements — it reflectively pokes fields and stops.

## What Changes

- **Flat authoring, mirroring the Designer.** Every element: `create -t <Type> --ns <parentFqn>
  [-n <name>] [--set f=v]...`; edits: `update <fqn> --set|--unset|--add|--remove|--clear|--move`.
  Containment is the parent FQN. Nested types require a valid parent; auto types (Mapping,
  Generalization, Parameter, Inherited*Reference, reverse two-way member, MenuItemAccess) are
  never `create -t` targets — they come from a single field on the owner.
- **EsmUtils delegation via the CLI's `EsmMutator`** (in `judo-model-cli`), using the
  existing and newly added `EsmUtils` functions from a `judo-meta-esm` release, so
  creates get the Designer's cascades (self-Mapping, reverse member, output Parameter,
  enum ordinal, pages, `fill`). `judo-cli-api` is unchanged.
- **`fill <toFqn>`** and **feature placement** (`update <container> --add feature --feature a,b`),
  the CLI picking the widget EClass.
- **`--schema`**: describes an element (fields, valid values in context, current values,
  legal ops); wrong values rejected with the valid set. Generated
  from the metamodel.
- **`delete --cascade` / `--dry-run`, `move`, `relocate`**; `moveUp`/`moveDown` removed.
- **Canonical unique FQNs**; `id:<xmi:id>` accepted.
- **Field-report fixes** (DECISIONS [44]): dirty-state consistency, stale overlay refusal,
  honest `save`, null vs empty, list references, atomic update, esm2ui validation, `-m`
  fail-fast, widget names, OperationForm FQN, daemon version check.
- **EMF Transaction through `EsmEditingSession`**: one flat command or GraphQL mutation document
  is one named transaction with exact rollback; `--dry-run` executes and undoes the real step.
  The CLI does not own a raw `ChangeRecorder` implementation.
- **EMF Compare through `EsmModelCompare`**: pre/post state differences produce the structured
  mutation result and folded FQN summaries. Git commits are durable model versions; the CLI
  merge driver performs a three-way model-state merge and reports REAL conflicts without
  applying conflicting changes.
- **Result**: created/changed/removed FQNs with EClass (incl. auto-created children) and
  2-part `error`/`fix` lines on stderr with a non-zero exit. No guidance output.

## Non-Goals

- Agent guidance, next-step suggestions, generation descriptions, hook keys, JIT doc
  injection — deferred to a separate pi package (DECISIONS [46]).

- Mutating derived models (PSM/ASM/RDBMS/UI). ESM is the only hand-edited source;
  the rest are tatami transform outputs. Wizards are ESM-only for now.
- Replacing the resolver. Wizards **consume** the resolver to turn FQN arguments
  into typed objects; the resolver stays.
- A general-purpose rules/scripting engine. Wizards are fixed, curated pipelines.
- Persisting or replaying EMF transactions, an Edapt/sidecar history, or invoking git from
  `judo-meta-esm`. The CLI owns files and git; `judo-meta-esm` supplies `EsmEditingSession` and
  `EsmModelCompare`.

## REQUIRED: Deep EsmUtils Research (this proposal only scratches the surface)

> **This proposal is provisional and incomplete by design.** The wizard catalog
> in `design.md` was assembled from a partial reading of `EsmUtils` (7,829 lines)
> and the Designer's context-menu/Services classes. It is a *starting hypothesis*,
> not a verified contract.

Before any slice beyond Slice 1 is implemented, a dedicated research task SHALL:

- **Enumerate the full `EsmUtils` surface.** Catalog all ~75+ public pipelines
  (`create*`, `add*`, `bind*`, `fix*`, `purify*`, `get*`, `is*`, `has*`,
  `getNextOrdinal`, `getUniqueName`, …), classify each as
  construction / wiring / navigation / normalization, and map which the CLI needs.
- **Confirm what the Designer ACTUALLY auto-creates per element.** Our findings
  are inferred, not proven end-to-end. Concretely unconfirmed:
  - **What exactly is created with a TransferObjectType?** We assume
    `createTransferObject` + (optionally) `addAllPages`. We have NOT confirmed
    whether the Designer always calls `addAllPages`, calls it conditionally, or
    whether additional scaffolding (default operations, mapping, annotations,
    representation entries via `addFeaturesToRepresentations`) is created.
  - The exact post-create sequence for EntityType, Operation, relations
    (order of wiring, which defaults, transaction boundaries).
  - Whether `Services.java` wraps `EsmUtils` calls with extra steps
    (`setDefaultIcon`, `removeEmptyPages`, `selectAndReveal`, representation
    refresh) that are semantically required, not just GUI niceties.
- **Trace the Designer's representation/Sirius layer** (`representations.aird`,
  `addFeaturesToRepresentations`) to determine whether any auto-created structure
  is diagram-only (irrelevant to the CLI) vs. model-semantic (required).
- **Validate against a real round-trip.** Create each element type via Designer
  in a scratch project, diff the resulting `*.model` XMI against a CLI-created
  one, and reconcile every delta into the catalog. This is the only way to be
  certain what "complete" means per element.

Until this research lands, every catalog row's "Auto" column is a **claim to be
verified**, and the EsmUtils pipeline citations may be incomplete or wrong.

## Accuracy Caveat (findings are not fully confirmed)

The root-cause analysis in this proposal is based on static code reading, not on
executing the Designer or the CLI against a controlled model. Specific items that
remain **unconfirmed** and could be partially incorrect:

- The precise set of children the Designer creates with a TO (see research above).
- Whether `setSelfBindingIfNeeded` truly never fires for operations in all paths
  (confirmed via the `binding`-is-EString reading, but not exercised at runtime).
- The real frequency/shape of FQN collisions (estimated from a static walk of
  park-here; not measured through the live `FqnCache`).
- Whether all listed `EsmUtils` pipelines are the ones the Designer actually
  invokes (some may be dead, test-only, or superseded).

These SHALL be confirmed empirically (copy a model to a scratch dir, exercise the
CLI jar and a Designer instance, diff outputs) before the affected slice is built.

## Open Questions (evolve here)

- Canonical FQN scheme: positional `parent::components[2]::actions[0]` vs.
  `xmi:id` suffix vs. hybrid. Must round-trip through save/reload.
- Idempotency: re-running `fill` when a page exists
  — reuse (Designer's `addView` is idempotent) vs. error.
- How far to push composite wizards (e.g. a full `mappedTransferObject` that binds
  every attribute + operation of a source entity in one call).
