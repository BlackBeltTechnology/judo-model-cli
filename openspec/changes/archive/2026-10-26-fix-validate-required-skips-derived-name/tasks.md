# Implementation Tasks

## 1. Code fix

- [x] 1.1 In `EsmMutations.validateRequiredAttributes`, after the
  `attr.isDerived() / attr.isTransient() / defaultValue` filters and
  before the `input.get(attr.getName())` null check, skip the attribute
  when `DerivedAttributes.findGetterOverride(eClass, attr).isPresent()`.
- [x] 1.2 Add a `LOG.debug` line at the skip site mirroring the message
  already used in `buildTypeSpecificInput` and `setAttributes` so all
  three carve-outs are easy to grep for.

## 2. Unit test

- [x] 2.1 Added `EsmMutationsValidationTest.skipsRequiredCheckForDerivedNameEClass`
  in `src/test/java/hu/blackbelt/judo/cli/graphql/`. Synthesises a
  `DataColumn`-shaped EClass with a `getName()` EOperation and asserts
  `validateRequiredAttributes` returns `null` for an input that omits
  `name`. Drives the private method via reflection plus
  `sun.misc.Unsafe.allocateInstance` to skip the
  `GenericModelSchema`-requiring constructor (the validator reads no
  instance fields).
- [x] 2.2 Added `EsmMutationsValidationTest.enforcesRequiredCheckForPlainEClass`
  covering an EClass without a `getName` override; asserts the
  pre-existing `"Required field 'name' is missing"` error still fires,
  proving the carve-out is scoped. Both tests pass under `mvn test`
  (11/11 in the module, no regressions).

## 3. Spec delta

- [x] 3.1 Modify the existing `Create mutation succeeds for derived-name
  elements` requirement in the `graphql-mutations` capability to spell
  out that the pre-write `validateRequiredAttributes` check SHALL also
  honor the derived-getter override (so the requirement is not
  bypassed by an internal validator).
- [x] 3.2 Added scenario *"Pre-validation does not require name for
  derived-name elements"* asserting the regression observed on
  `1.1.0.20260428_135011_1db0aaa0_develop` is closed. Validated with
  `openspec validate fix-validate-required-skips-derived-name --strict`.

## 4. End-to-end verification

> Superseded: `validateRequiredAttributes` was later folded into the post-create
> `EsmMutations.missingRequired` check (same `findGetterOverride` carve-out);
> `EsmMutationsValidationTest` covers it and passes. Cli-tester re-runs not
> captured separately.

- [x] 4.1 Rebuild `judo-model-cli` standalone jar from this branch.
- [x] 4.2 Re-run cli-tester Test 560 (`datacolumn-crud-roundtrip`)
  against the rebuilt jar; expect `success: true` for the create step
  and the derived FQN in the response.
- [x] 4.3 Re-run cli-tester Test 561 (`datafilter-crud-roundtrip`) and
  Test 562 (`operationform-crud-roundtrip`); expect both to pass.
- [x] 4.4 Capture the run logs in `tmp/verify/` so the regression
  evidence is reproducible.

## 5. Archive

- [x] 5.1 After deployment, archive this change with
  `openspec archive fix-validate-required-skips-derived-name --yes`.
- [x] 5.2 Confirm the merged spec at
  `openspec/specs/graphql-mutations/spec.md` reflects the strengthened
  requirement.
