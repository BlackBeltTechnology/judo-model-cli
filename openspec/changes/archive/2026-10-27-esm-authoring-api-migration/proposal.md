## Why

The CLI still carries its own copy of ESM authoring rules: `ValidSets` scope rules, the `placeable*`
helpers, the `fill` subset branch, `setDefaultsForTransferObjectType` / `setSelfBindingIfNeeded`,
`SchemaDescriber.CONDITIONAL`, `isFallbackName`, the auto-type table, and hand-coded field side effects.
These copies drift from the Designer. Defects 0017 (`hiddenBy` on an embedded table's row action is checked
against the wrong TO) and 0018 (`create { dataField }` throws an NPE) come from that drift, and the tests
did not catch them because they compared the CLI with itself.

judo-meta-esm now publishes the Designer's rules as one API (`EsmUtils` authoring API, change
`add-esmutils-authoring-api`, `1.2.0-SNAPSHOT`, docs `judo-meta-esm/docs/authoring-api.md`). The CLI
should ask that API every rule question and keep only parsing, resolution, output and transactions.

## What Changes

- Depend on `judo-meta-esm 1.2.0-SNAPSHOT` while migrating (done), then pin a CI-published timestamped
  version before release.
- Replace each CLI rule copy with its API call, one at a time, with the full suite after every step
  and reconstruction runs on modern Designer models:
  - name rules: `isFallbackName` → `hasDerivedName` / `isNameFallback`
  - field metadata: `SchemaDescriber.CONDITIONAL` and `missingRequired` → `isFeatureApplicable`,
    `isFeatureEditable`, `getApplicabilityCondition`, `isUnsettable`, `getMissingRequiredFeatures`
  - allowed values: `ValidSets` → `getCandidates`, `getCandidateLabels`, `findCandidateByLabel`, `getFeatureValue`
  - creation: auto-type table, `createWithEsmUtils` / `createWithFactory`, TO defaults and self-binding →
    `getCreatableTypes`, `create`, `getCreationRoute` (`DEDICATED` routes through the EsmUtils creator they name)
  - placement: `placeable*`, `EsmMutator.placeFeature` / `featureSource` → `getFeatureSource`,
    `getPlaceableFeatures`, `getPlacementRoles`, `placeFeature`
  - fill: the page-subset branch → per-page creation + `addFeaturesToRepresentations(TO, Set<PageKind>)`
  - writes: the connector table and hand-coded side effects → `setValue` / `addValue` / `removeValue`;
    every `EditResult.changes` entry appears in the existing diff-based result, and rejections are collected
    per field as `error` lines with exit 2 and a full rollback, never an exception
- **Behaviour changes users will see** (all toward the Designer): `hiddenBy`/`enabledBy` on an embedded
  table's row action also accept the row TO's boolean members (0017); `create -t DataField` and the other
  feature-bound widgets fail with a placement hint instead of an NPE (0018); decimals and `0` are typed by the
  field (0019); `MeasuredType` is creatable (0020); `--schema` valid lists contain only EVL-valid values and
  the API's labels (FQN on collision); forms offer only STATIC operations for placement; writing a
  hidden/disabled field, a table action's operation or an inherited reference is rejected with the reason.
  An operation offering several table roles needs `--as`. Output format, field names, error and `fix`
  lines and `--json` stay as they are; `fill --pages` keeps creating only the selected pages.
- Tests first: a strict parity test against EsmUtils (zero mismatches), frozen
  normative strings, and failing regression tests for 0017–0020, fill subset and placement defaults.
- Reconstruction moves out of Maven into the `model-reconstruction` skill (agent rebuilds any ESM
  `.model`, `recon.sh compare` scores it); `ReconstructionTest` and its northwind target are removed.
  Northwind findings 0021/0025/0026 are ignored (reference too old).
- Re-run the usability benchmark (deferred `reconstruction-test` 9.2) after the migration and compare
  with the 2026-10-26 baseline.

## Capabilities

### New Capabilities

<!-- none -->

### Modified Capabilities

- `graphql-mutations`: rule questions come from the EsmUtils authoring API (modified: delegation,
  `--schema`, value validation, placement, fill; added: EsmUtils edits visible in the result).
- `model-reconstruction-test`: Maven test, targets and ledger removed; replaced by the
  `model-reconstruction` skill tools and agent-driven runs.

## Impact

- Code: `mutation/ValidSets.java` (removed), `mutation/SchemaDescriber.java`, `mutation/EsmMutator.java`,
  `graphql/EsmMutations.java`, `commands/SchemaOption.java`, `commands/FillCommand.java`, their tests and
  `AGENTS.md` rows. The GraphQL schema shape stays as it is (backward compatibility requirement).
- Dependency: `judo-meta-esm-version` in `pom.xml`.
- Tests: regression and parity tests pass as fixes land; findings 0017–0031 are closed or ignored.
- Docs: `.pi/skills/judo-cli/SKILL.md`, cli-tester specs whose expected output quotes valid lists.

## Discipline Skills

`doubt-driven-review` (cross-repo API boundary, removal of the rule layer), `systematic-debugging`
(regressions surfaced by tests and reconstruction runs), `code-simplification` (shrinking `EsmMutations`).
