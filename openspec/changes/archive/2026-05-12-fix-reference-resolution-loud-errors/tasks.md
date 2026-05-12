# Implementation Tasks

## 1. Code change

- [x] 1.1 Add a private inner class
  `EsmMutations.MutationInputException extends RuntimeException` to
  signal user-input failures that should surface verbatim in the GraphQL
  response.
- [x] 1.2 In `EsmMutations.setAttributes`, when an `EReference` input's
  FQN does not resolve, throw `MutationInputException` with a message
  that includes the offending FQN, the attribute name, the host EClass,
  the accepted FQN forms (`::`, `.`, `.inherited`), and an introspection
  hint pointing at the cross-model `resolve` query.
- [x] 1.3 In the same code path, when the FQN resolves but the target's
  EClass is not assignable to the declared reference type, throw
  `MutationInputException` naming both the actual and the declared type,
  and the recommended target supertype.
- [x] 1.4 In `handleCreate`, add a dedicated
  `catch (MutationInputException ex)` block **before** the generic
  `Exception` catch, returning `createErrorResult(ex.getMessage())`.
- [x] 1.5 Symmetric `catch (MutationInputException ex)` block in
  `handleUpdate`.

## 2. Tests

- [x] 2.1 Add `EsmMutationsReferenceErrorTest` covering three
  scenarios: unresolved FQN, incompatible target type, valid target.
  Drive `setAttributes` reflectively against a synthetic EClass with a
  hand-built `FqnResolver` so the test does not need a loaded ESM
  model.
- [x] 2.2 Verify `mvn test` passes the full module suite (14/14:
  3 new + 9 in `DerivedAttributesTest` + 2 in
  `EsmMutationsValidationTest`).

## 3. End-to-end verification against rackinspect (read-only)

- [x] 3.1 Build the standalone jar from this branch.
- [x] 3.2 Copy `rackinspect.model` to `/tmp` and run three mutations:
  - **Case A** \u2014 `dataFeature: "rackinspect::nonexistent#oops"`:
    expect `success: false` + diagnostic containing the offending FQN,
    the attribute name, and the host EClass.
  - **Case B** \u2014 `dataFeature` set to a TransferObjectType FQN (which
    resolves but is not a `DataFeatureReference`): expect
    `success: false` + diagnostic naming both `TransferObjectType` and
    `DataFeatureReference`.
  - **Case C** \u2014 control: a valid `DataMember` FQN: expect
    `success: true`, save, and confirm the persisted XML contains both
    `name="..."` and `dataFeature="<idref>"`.
- [x] 3.3 Discard the test copy; do not modify the real
  `rackinspect.model`.

## 4. Spec delta

- [x] 4.1 Add a `## ADDED Requirements` entry to the
  `graphql-mutations` capability spec naming the new contract: reference
  inputs that fail to resolve or whose target type is incompatible
  SHALL produce `success: false` + a verbatim diagnostic, and SHALL NOT
  apply any partial writes.
- [x] 4.2 Validate with
  `openspec validate fix-reference-resolution-loud-errors --strict`.

## 5. Archive

- [x] 5.1 After PR merge, archive with
  `openspec archive fix-reference-resolution-loud-errors --yes`.
