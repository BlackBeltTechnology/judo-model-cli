# Fix validateRequiredAttributes skip for derived-name attributes

## Why

`fix-derived-name-fqn-resolution` (archived 2026-04-30) made the GraphQL
schema honest by hiding `name` from `<Kind>CreateInput` for EClasses with
a `getName()` EOperation override. Task 3.1 was implemented in
`EsmMutations.buildTypeSpecificInput` (the schema-builder path) and task
3.2 in `EsmMutations.setAttributes` (the write-application path), but the
**pre-write validator** `EsmMutations.validateRequiredAttributes` was not
updated.

Result, observed on `judo-model-cli:1.1.0.20260428_135011_1db0aaa0_develop`:

| Attempt | Outcome |
|---|---|
| `create(dataField: { name: "x", ... })` | ❌ schema rejects `name` (`WrongType`) |
| `create(dataField: { dataFeature: "...", ... })` (no `name`) | ❌ `validateRequiredAttributes` rejects with `Required field 'name' is missing` before `setAttributes` runs |

Every reference-derived element class (`DataColumn`, `DataField`,
`DataFilter`, `OperationForm`, `RelationColumn`, `ReferenceField`,
`Inherited*`) is therefore unbuildable on the deployed binary, even
though the archived spec requires creation to succeed without `name`.

This change closes the gap: `validateRequiredAttributes` SHALL apply the
same `findGetterOverride` carve-out that `buildTypeSpecificInput` and
`setAttributes` already apply.

## What Changes

- `EsmMutations.validateRequiredAttributes` skips any required EAttribute
  whose EClass declares a no-arg getter EOperation override (detection
  via the existing `DerivedAttributes.findGetterOverride`).
- The existing requirement *Create mutation succeeds for derived-name
  elements* in the `graphql-mutations` capability is reinforced with an
  explicit scenario covering the `validateRequiredAttributes` path so
  the regression cannot reappear.
- Unit test in `EsmMutationsTest` (or equivalent) covers the bug-fix
  path: a `create` payload that omits `name` for a derived-name EClass
  passes pre-validation and is created successfully.
- Cli-tester scenario `datacolumn-crud-roundtrip` (Test 560 from the
  archived change) is re-run end-to-end against the rebuilt binary as
  proof that the regression is closed.

## Impact

- **Affected capability:** `graphql-mutations`.
- **Affected code:** `EsmMutations.validateRequiredAttributes` — two-line
  carve-out, no new dependencies.
- **No schema change.** GraphQL introspection output is unchanged.
- **No breaking change.** The fix only enlarges the set of inputs that
  succeed; previously-succeeding inputs continue to succeed.
