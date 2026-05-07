# Fix Derived-Name FQN Resolution

## Why

Several ESM `ui` element families — `DataColumn`, `RelationColumn`, `DataFilter`,
`DataField`, `ReferenceField`, `OperationForm`, and `TableOperation` — define
their `name` as a *derived* property in `esm.genmodel`. The generated
`getName()` reads from a bound feature (`dataFeature.member.name`,
`relationFeature.member.name`, `operation`, …) rather than from the stored
`NamedElement.name` EAttribute, which is typically blank in persisted models
and in the Architect UI.

Both the FQN resolver and the GraphQL schema layer currently read the **stored
EAttribute** instead of invoking the derived getter. The result:

- `EsmFqnResolverImpl.computeFqn()` falls through to its `eClass.name + "::" + name`
  fallback, producing colliding FQNs like `DataColumn::` for *every* DataColumn
  in the model. `resolve(fqn)` is therefore unusable for these types and
  cross-model tracing collapses.
- `CrossModelSchema.addAttributeField()` returns blank `name` values in every
  GraphQL response that exposes a column/filter/field.
- `EsmMutations.buildTypeSpecificInput()` emits a `name` field in the
  generated `<Type>CreateInput`, which the user can fill in but is silently
  ignored on creation, then re-derived from the bound feature.

The seven types together account for the bulk of UI model content. They cannot
be queried by FQN, displayed correctly, created via the `create` mutation
without confusing inputs, or updated/deleted without first resolving them by
some other means. Yet the underlying bug is a **single property of the
metamodel** — derived `getName()` overrides — that is currently invisible to
the schema/resolver tooling.

## What Changes

- **FQN resolver (judo-meta-esm)**: extend `EsmFqnResolverImpl.computeFqn()`
  to compute precise, stable FQNs for any contained element with a name (not
  just derived-name ESM `ui` types). The existing generic fallback —
  `<eClass.name> + "::" + storedName` — collapses *every* contained element
  to a non-unique string when names are only locally unique within their
  parent (e.g. two `TransferObjectTable`s both named `Currency_Table` in
  different views, or any `DataColumn` whose stored name is blank).

  The fix uses the **judo-ng `parent::name` convention** already established
  elsewhere:

  - `judo-meta-ui` declares `NamedElement.getFQName()` (genmodel body) as
    `parent.getFQName() + getSeparator() + getName()` recursively, with
    `getSeparator() = "::"`.
  - `judo-tatami-esm2ui/operations/esm/ui/visualElement.eol` defines the
    same `fqName()` for ESM `VisualElement`: `self.eContainer.fqName() +
    "::" + self.name`.
  - The ETL transformation rules compose UI element names with
    `s.fqName() + "::" + ...` (e.g. `tabularReferenceFieldTableAddSelector.
    etl`, `operationFormInput.etl`).

  Concretely: when `computeFqn` reaches the generic fallback, instead of
  returning `<eClass.name>::<storedName>`, it computes
  `parentFqn + "::" + effectiveName`, recursively, where `effectiveName`
  invokes the `getName` EOperation override if one exists (the genmodel-
  derived getter pattern, e.g. `DataColumn.getName()` returning
  `dataFeature.member.name`). The recursion bottoms out at a
  `NamespaceElement` (Package, Model, EntityType, TransferObjectType) whose
  FQN is already namespace-unique via `EsmUtils.getNamespaceElementFQName`.

  The `<containerFqn>/<containment>[<name>]` form is **reserved** for the
  pre-existing slot-disambiguating cases (`Parameter` with its
  input/output/faults containment slots, `MeasureDefinitionTerm`,
  `Inherited*`) where multiple containment slots share a parent. It is
  **not** used for Tabular/Group/Container/DataColumn/RelationColumn/
  DataFilter/DataField/ReferenceField/OperationForm/TableOperation, which
  all have a single relevant containment slot per parent.
- **GraphQL attribute fetcher (judo-model-cli)**: in
  `CrossModelSchema.addAttributeField`, when an EClass declares a no-arg
  EOperation that shadows an EAttribute (the genmodel override pattern),
  register a fetcher that invokes the EOperation and falls back to `eGet` only
  when no override exists.
- **Element record builder (judo-model-cli)**: apply the same getter-aware
  lookup in `CrossModelSchema.createElementRecord` so the legacy
  `ElementRecord` output path is consistent with the new fetcher.
- **Create input generation (judo-model-cli)**: in
  `EsmMutations.buildTypeSpecificInput`, treat an EAttribute as derived when
  it is shadowed by a same-named no-arg EOperation, and skip it from the
  generated `<Type>CreateInput` slot.
- **Setter guard (judo-model-cli)**: in `EsmMutations.setAttributes`, silently
  skip attempts to set EAttributes that are shadowed by an EOperation override
  (no-op rather than error, mirroring how derived attributes already behave).
- **No new mutations or query verbs**: the existing `create` / `update` /
  `delete` mutation surface and the existing per-EClass query connections
  already cover this entire family — they only need the underlying derivation
  awareness to start working.

This is **not** a breaking change in the contractual sense — every
previously-unique, working FQN (Package, Model, EntityType,
TransferObjectType, DataMember, Operation, Parameter, etc.) is unchanged.
FQNs that were previously broken (`DataColumn::`, `TransferObjectTable::
Currency_Table` colliding across views, etc.) become deterministic and
unique. The new `parent::name` recursion only applies in the path that the
old generic fallback handled — so any code path relying on the colliding
fallback strings was already buggy.

Duplicate-FQN counts on the rackinspect ESM (verification on first patch
revealed the broader scope):

- **before**: 1196 DataColumns produced 1067 distinct FQNs → 129 duplicates
  (≈11% collision rate). Distinct duplicate-FQN values: 83. Worst case 4×
  collision (`Group::CountryAndRegionGroup/components[country]/columns[
  codeAndName]`).
- **after target**: 0 duplicates. The `parent::name` recursion bottoms out
  at a NamespaceElement, which is namespace-unique by design, and every
  intermediate name segment (Tabular within TransferObjectType, Column
  within Tabular, …) is locally unique within its parent.

## Capabilities

### New Capabilities

- (none — this change repairs existing capabilities)

### Modified Capabilities

- `simple-query`: querying ESM `ui` elements (DataColumn, RelationColumn,
  DataFilter, DataField, ReferenceField, OperationForm, TableOperation) by
  the existing per-EClass connection fields now returns the derived `name`
  and a unique, resolvable `fqn`.
- `cross-model-schema`: GraphQL attribute fetchers honour genmodel-derived
  `getName()` overrides for any EClass; the same logic applies to all
  metamodels managed by the registry, not just ESM.
- `graphql-mutations`: the auto-generated `<Type>CreateInput` slots no longer
  include attributes that are shadowed by a same-named EOperation; the
  generic `update` mutation silently skips attempts to write such attributes;
  rebinding a column or filter via `update(fqn, { dataFeature: "…" })`
  correctly returns the new derived FQN in the response.
- `model-tracing`: cross-model trace links to/from these element types
  resolve to unique FQNs instead of collapsing onto a shared `<EClass>::`
  string.

## Impact

- **Affected code**:
  - `judo-meta-esm/model/.../cli/EsmFqnResolverImpl.java` (new branches in
    `computeFqn`)
  - `judo-model-cli/.../graphql/CrossModelSchema.java` (`addAttributeField`,
    `createElementRecord`)
  - `judo-model-cli/.../graphql/EsmMutations.java`
    (`buildTypeSpecificInput`, `setAttributes`)
- **APIs**: GraphQL schema for these element types becomes correct;
  `<Type>CreateInput` loses derived-name fields. This is a *schema shape*
  change visible to clients, but the removed fields were already non-functional.
- **Dependencies**: depends on `judo-meta-esm` exposing the genmodel-generated
  `getName()` EOperations on the relevant EClasses (already present).
- **Backward compatibility**: existing FQNs for unaffected types are unchanged.
  FQNs for the affected types were previously broken (colliding or
  unresolvable), so changing them is a fix, not a break.
- **Test surface**: `cli-tester` scenarios should be added to verify
  query/create/update/delete round-trips for at least `DataColumn`,
  `DataFilter`, and `OperationForm` (representatives of each binding kind).
