## Context

The judo-model-cli exposes ESM (and other JUDO metamodels) over a generic
GraphQL surface composed of three layers:

1. **`FqnResolver`** (per metamodel, lives in the meta-model package).
   `EsmFqnResolverImpl` owns ESM FQN computation. For most NamespaceElements
   it delegates to `EsmUtils.getNamespaceElementFQName(...)`. For everything
   else it falls through to a generic branch that reads
   `eClass.getEStructuralFeature("name")` via `eGet` and produces
   `<eClass.name>::<storedName>`.
2. **`CrossModelSchema`** (judo-model-cli). Builds a GraphQL `GraphQLObjectType`
   per concrete EClass. For each EAttribute it registers a fetcher that calls
   `eObject.eGet(attr)`. It also exposes a legacy `ElementRecord` shape via
   `createElementRecord(EObject, GenericModelSchema)`.
3. **`EsmMutations`** (judo-model-cli). Auto-generates a typed
   `<Type>CreateInput` slot for every concrete EClass via
   `buildTypeSpecificInput`, including every non-derived non-transient
   EAttribute. Mutations are exposed as three generic verbs:
   `create(input: EsmCreateInput!)`, `update(fqn, input: JSON!)`,
   `delete(fqn, force)`.

The seven element types in scope here (DataColumn, RelationColumn, DataFilter,
DataField, ReferenceField, OperationForm, TableOperation) all share the same
metamodel pattern, declared in `esm.genmodel`:

- A `getName` EOperation overrides `NamedElement.name`. The genmodel-generated
  body pulls the name from a bound feature (e.g.
  `dataFeature.member.name`).
- The stored EAttribute `name` is *not* marked derived in `esm.ecore` (it
  comes from `NamedElement` and is `[1..1]` there).
- The Architect navigator (`EsmNavigatorLabelProvider`) calls
  `dc.getName()` (the EOperation) when displaying these types — that is the
  authoritative "simple name" the user sees.

All three CLI layers above call `eGet` on the EAttribute and never invoke
the EOperation override, so they all see the (typically blank) stored value.

This design defines a single, generic mechanism — *EOperation-aware attribute
access* — and applies it consistently in all three layers.

## Goals / Non-Goals

**Goals:**

- Produce unique, resolvable FQNs for the seven element types and any future
  EClass that uses the same genmodel-derived `getName()` pattern.
- Surface the correct `name` value in every GraphQL response (per-EClass
  connection, generic ElementRecord, mutation result).
- Make `create` / `update` / `delete` work on these types via the existing
  generic mutation surface, with no new verbs.
- Keep the change generic at the metamodel level so adding a new derived-name
  EClass requires no further code changes.

**Non-Goals:**

- Introducing per-type GraphQL mutations (`addColumn`, `addFilter`, …). The
  CLI is committed to three generic verbs + auto-generated typed inputs.
- Changing the FQN format for unaffected types. All currently working FQNs
  must continue to resolve unchanged.
- Touching the UI metamodel resolver (`UiFqnResolverImpl`) — `ui.ecore`
  uses `NamedElement.getFQName()`, which already produces stable paths.
  If a parallel issue is discovered there, it will be a follow-up change.
- Solving derived-attribute *write* semantics across the board. We only
  guarantee that derived-name attributes are silently no-op on write (since
  they are recomputed from the binding anyway).

## Decisions

### D1: Detect derivation by EOperation shadowing, not by genmodel inspection

**Decision**: An EAttribute is treated as derived if the same EClass (or any
of its supertypes) declares a no-arg, non-void EOperation whose name matches
the attribute's name and whose return type is assignment-compatible with the
attribute's type.

**Why**: The genmodel is a build-time artifact; it isn't available at runtime
in a generic way. EMF, however, *does* expose `EOperation`s on `EClass` at
runtime. The shadowing pattern (`EAttribute name` + `EOperation getName()`)
is exactly how genmodel surfaces a derived getter, so checking for the
EOperation is a faithful runtime detector.

**Alternatives considered**:

- **Hard-coded list of EClasses** (DataColumn, DataFilter, …). Rejected:
  brittle; adding a future derived-name EClass would require Java edits.
- **Mark the EAttribute as `derived=true`** in `esm.ecore`. Rejected: it
  would silence many EMF code paths that legitimately read/write the stored
  attribute (Architect, persistence, transformations). The stored attribute
  is genuinely persisted; only the *effective* name is derived.

### D2: Centralise the lookup in a small helper

**Decision**: Add a single utility (proposed location:
`hu.blackbelt.judo.cli.util.DerivedAttributes`) with two methods:

- `Optional<EOperation> findGetterOverride(EClass cls, EAttribute attr)`
- `Object readEffective(EObject obj, EAttribute attr)` — invokes the override
  if present, falls back to `eGet`.

`CrossModelSchema.addAttributeField`, `CrossModelSchema.createElementRecord`,
and `EsmMutations.setAttributes`/`buildTypeSpecificInput` all delegate to
this helper. The cache for `EOperation` lookups is keyed on
`(EClass, attrName)`.

**Why**: Three independent call sites need the same logic. A shared helper
keeps them in sync and makes the rule testable in isolation.

### D3: FQN convention for contained elements — follow judo-ng `parent::name`

**Decision**: For ANY contained element that has a name (stored or derived
via a `getName` EOperation override) and is not already special-cased
(NamespaceElement, Operation, Parameter, MeasureDefinitionTerm,
ClassReference, Access, Claim, Inherited*), compute its FQN as:

```
<parentFqn>::<effectiveName>
```

recursively, where `parentFqn = computeFqn(eContainer)` and
`effectiveName` is the result of invoking the `getName` EOperation
override (D1+D2) when present, otherwise the stored `name` EAttribute.
The recursion bottoms out at a `NamespaceElement` (Package, Model,
EntityType, TransferObjectType) whose FQN is already namespace-unique via
`EsmUtils.getNamespaceElementFQName`.

**Why this rule** (matches existing project conventions exactly):

- `judo-meta-ui` `ui.genmodel` declares
  `NamedElement.getFQName() = parent.getFQName() + getSeparator() + getName()`
  with `getSeparator() = "::"`. This is the production formula used by
  every UI metamodel reader.
- `judo-tatami-esm2ui/.../operations/esm/ui/visualElement.eol` defines
  the *same* recursion for ESM:
  `self.eContainer.fqName() + "::" + self.name`.
- The Esm→UI ETL transformation rules **already** compose downstream UI
  element names from this recursive walk (e.g.
  `tabularReferenceFieldTableAddSelector.etl`,
  `operationFormInput.etl`). The CLI was the only reader producing a
  divergent format.

**Examples** (rackinspect, after the fix):

```
demo::entities::Currency::Currency_Table::code
demo::entities::Currency::Currency_Table::name
demo::entities::Unit::Unit_Table::active
demo::services::OrderInfo::OrderTable::supplier        (RelationColumn)
demo::services::OrderInfo::OrderForm::CountryAndRegionGroup::country::codeAndName
demo::entities::Currency::Currency_Table::codeFilter   (DataFilter)
```

**Uniqueness**: every intermediate name segment is locally unique within
its container by construction (each Tabular has a unique `name` within
its TransferObjectType, each Column has a unique derived name within its
Tabular because each binds to a distinct `DataMember`, etc.). The chain
is namespace-anchored, so the resulting FQN is globally unique.

**Alternatives considered**:

- **`<containerFqn>/<containment>[<name>]`** — the bracketed slot form
  used today for `Parameter` and `MeasureDefinitionTerm`. Rejected as the
  default form because no other reader in judo-ng uses it for these
  element types; it would diverge from the UI metamodel's
  `getFQName()`, the ETL `fqName()` operation, and the way downstream
  ETL rules already address columns. The slot form is **kept** for the
  pre-existing cases that genuinely need slot disambiguation
  (`Parameter` has three slots input/output/faults sharing a parent;
  `MeasureDefinitionTerm` is a multi-valued unit reference).
- **Anchor on `getColumnsOwner()` (the data side, TransferObjectType)** —
  rejected: a single DataMember can be projected onto multiple Tabulars,
  collapsing FQNs again. Containment-recursive walk avoids this because
  it anchors on the UI side, which IS the unique placement.
- **Containment path with positional indices** (`...columns[0]`) —
  rejected: indices shift when the user reorders columns; trace links
  would silently re-target. The bound-feature name is stable across
  reorders.
- **Use the bound feature's FQN inside brackets**
  (`...columns[demo::entities::Order#code]`) — rejected: verbose; the
  simple member name suffices because the recursive container path
  already disambiguates the namespace.

### D4: Rebinding falls out of `update`

**Decision**: No new `rebind` verb. Updating the binding reference
(`dataFeature` / `relationFeature` / `operation`) via the existing
`update(fqn, input)` mutation rebinds the element. The mutation handler
already re-computes `getFqn(element)` after the mutation, so the response
naturally returns the new FQN.

**Why**: This matches the existing CLI pattern (no per-type verbs). It
also avoids inventing new behaviour: the FQN-changing side effect is a
direct consequence of the derived-name design, not a special case.

**Trade-off**: A client that wants stable FQNs across rebinds must re-read
the response `fqn`. Documented in the spec delta for `graphql-mutations`.

### D5: Skip derived attributes from CreateInput, no-op them on update

**Decision**: `EsmMutations.buildTypeSpecificInput` excludes any EAttribute
that is shadowed by a no-arg EOperation (D1). `EsmMutations.setAttributes`
silently skips writes to such attributes (logs at DEBUG level), instead of
returning an error.

**Why**: Returning an error for a `name` that the user *can't* meaningfully
set would be more annoying than helpful; the binding (`dataFeature` etc.)
is what determines the name. Silently no-oping matches how EMF treats
`derived=true` attributes elsewhere in the codebase.

**Alternative considered**: surface a validation error. Rejected: clients
constructing inputs from the schema introspection would have to special-case
these fields; silent no-op is friendlier and the field is gone from the
input type anyway after this change.

## Risks / Trade-offs

- **[Risk]** Reflection cost of invoking `EOperation.getName()` per row in
  large result sets. → **Mitigation**: cache the resolved
  `EOperation` per `(EClass, attrName)` in `DerivedAttributes`. EMF
  EOperations are stable for the lifetime of the EPackage.

- **[Risk]** Some user models may have manually authored `name` attributes
  on Column/Filter/Field that *differ* from the derived value. After this
  change, the GraphQL `name` field will reflect the derived value, hiding
  the stored one. → **Mitigation**: expose `xmiId` (already present) for
  unique reference and consider exposing `_storedName` later if a real use
  case appears. The Architect itself uses the derived value, so this aligns
  CLI output with Architect display.

- **[Risk]** FQN format change for the seven element types. Trace files,
  test fixtures, and external scripts that captured the *old* broken FQNs
  will need to be regenerated. → **Mitigation**: previous FQNs were already
  non-unique (`DataColumn::`), so they cannot have been used as stable
  references. Document the new pattern in spec deltas; provide before/after
  examples in the change archive.

- **[Trade-off]** The derivation detector (D1) keys on EOperation name and
  signature. If a metamodel ever ships an EOperation that *coincidentally*
  matches an EAttribute's name without being a getter override, it would be
  treated as derivation. → **Mitigation**: scope the detector to no-arg
  operations whose return type is assignment-compatible with the attribute
  type. This is the same shape genmodel emits and matches no other realistic
  EOperation in the JUDO metamodels.

- **[Trade-off]** Other metamodels (PSM, ASM, RDBMS, UI) may have their own
  derived-name patterns that this change does not address. → **Mitigation**:
  the helper (D2) is metamodel-agnostic; the schema-side fix (D1+D2 in
  `CrossModelSchema`) automatically applies to every metamodel, and only the
  *FQN* side (D3 in `EsmFqnResolverImpl`) is ESM-specific. Other metamodels'
  resolvers can adopt the same pattern in follow-up changes if needed.

## Migration Plan

This is a non-breaking fix. Steps:

1. Land the helper (`DerivedAttributes`) in `judo-model-cli`.
2. Wire it into `CrossModelSchema.addAttributeField` and
   `createElementRecord`. Verify GraphQL `name` field correctness on a
   reference model (rackinspect ESM).
3. Wire it into `EsmMutations.buildTypeSpecificInput` and `setAttributes`.
   Verify `<Type>CreateInput` no longer exposes `name` for the seven types.
4. Update `EsmFqnResolverImpl.computeFqn` with the contained-element branch
   (D3). Verify FQNs are unique and resolvable on the same reference model.
5. Add `cli-tester` round-trip scenarios for DataColumn, DataFilter, and
   OperationForm covering query/create/update/delete and rebinding.

Rollback is simple: revert each of the five changes independently. They are
additive; existing FQNs and mutations are unchanged for non-derived types.

## Open Questions

- Should `EsmFqnResolverImpl` also emit a *secondary* lookup index keyed on
  the bound feature FQN (e.g. "find all DataColumns for member `Order#code`")?
  Useful for impact analysis on a member rename. Out of scope for this
  change; would slot into `model-tracing` or a new capability.
- The existing `update(fqn, input: JSON!)` is loosely typed. Once
  `<Type>CreateInput` is precise, should we also generate a typed
  `<Type>UpdateInput` per EClass? Not required for this fix but worth
  considering separately.
