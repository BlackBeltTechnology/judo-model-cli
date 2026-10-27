## Context

- Rule copies in the CLI (as of 2fed47b + reconstruction-test):

  | CLI code | Lines | Used by |
  |---|---|---|
  | `mutation/ValidSets.java` | 192 | `EsmMutator`, `SchemaDescriber`, `EsmMutations` (read and write paths) |
  | `SchemaDescriber.CONDITIONAL` (10 hard-coded cases), `SchemaDescriber.isFallbackName` | ~40 | `--schema` |
  | `EsmMutations.isFallbackName`, `missingRequired` | ~50 | create/update input, result `missing` |
  | `EsmMutator.AUTO_TYPES`, `autoTypeFix`, `targetField`, `createWithEsmUtils`, `createWithTarget`, `createWithFactory` | ~120 | `create` |
  | `EsmMutations.setDefaultsForTransferObjectType`, `setSelfBindingIfNeeded` | ~180 | `create` |
  | `EsmMutations.placeable`, `placeableFeature`, `EsmMutator.featureSource`, `placeFeature`, `SchemaOption.placeableFeatures` | ~110 | `update --add feature`, `--schema feature` |
  | `EsmMutator.fill(to, pages)` subset branch | ~35 | `fill --pages` |
  | `EsmMutator.isConnectorField`/`addConnector`/`removeConnector`/`connectorTargets`, `EsmMutations.setFeature`/`setOperationFormOperation`/`virtualRef`/`connectorTargetType` | ~250 | `update --set/--add/--remove` |

- The API (`EsmUtils`, judo-meta-esm `1.2.0-SNAPSHOT`, docs `judo-meta-esm/docs/authoring-api.md`),
  facts checked in its sources:
  - query functions are read-only and total and take an element attached to its container;
  - `setValue`/`addValue`/`removeValue` return `EditResult(applied, changes, rejection)`, never open a
    transaction, and undo a partial write; for many-valued features a `Change` carries the removed or
    added value (`EditResult.java:38-41`);
  - `create` covers the types in `EsmCreation.TABLE`; relations, `Access`, `Claim`, `MenuItemOperation`,
    `MeasuredType` (`createMeasuredType(namespace, storeUnit)`), `MeasureDefinitionTerm` and `MimeType` are
    `DEDICATED` routes; `Parameter`/`Mapping`/`Generalization` are `CONNECTOR`; inherited references,
    column/filter references, sequences and static data are `INHERITANCE`/`NOT_AUTHORED` (`EsmCreation.java`);
  - `addFeaturesToRepresentations(to, pages)` skips pages that do not exist (`EsmPlacement.java:270-276`);
  - `getPlacementRoles` returns the default role first; a table attribute gives `[COLUMN, FILTER]`, a table
    operation `[TABLE_ACTION, ROW_ACTION, BULK_ACTION]` filtered by availability (`EsmPlacement.roles`);
  - labels: simple name, the FQN on collision and for type pickers, a `#n` suffix as a last resort;
    `findCandidateByLabel` is empty for an ambiguous label (`EsmCandidates.java:1092-1150`).
- Baseline on the snapshot before any CLI change: 186 tests green; northwind reconstruction 593
  differences + 54 failed steps (JUnit = jar), ledger ok. Northwind was later found too old to judge
  the CLI by; the Maven reconstruction test was removed (task 7.0). Modern baseline: DebateTest
  1662/1662 via the `model-reconstruction` skill, with 4 workarounds.

## Goals / Non-Goals

**Goals:** no ESM rule left in the CLI; every rule question answered by EsmUtils; the user-visible CLI
contract (commands, field names, output format, exit codes, `--json` shape, GraphQL schema shape,
normative error strings) kept except where a modified requirement says otherwise; each step independently
verifiable.

**Non-Goals:** new commands; changes to judo-meta-esm (gaps go back as a handoff, task 8.4);
relocation targets through `getRelocationTargets`: `relocate` keeps performing the move with
`EsmUtils.relocate` and keeps checking the target with the generic EMF containment check (no ESM rule);
the API covers namespace elements only (anything else returns no target), so adopting it would remove
widget relocation; this gap goes into the handoff. `move`, `delete` and `split` already call EsmUtils and
are not changed. Unchanged requirements of `graphql-mutations` (e.g.
the derived-mapped-TO bullet, gap G1.10) keep their current behaviour.

## Decisions

### D1 One rule copy per step, gated
Order: safety net, metadata (read), allowed values (read side), creation, placement and fill, writes
(write side and the deletion of `ValidSets`), second target, closeout. Gate after each step:
`mvn -o test` with no failure other than the parity/regression tests a remaining task names; the
directory `AGENTS.md` rows of the touched files updated. A new test failure is a regression of that
step and is fixed before moving on. End-to-end check: `model-reconstruction` skill runs on modern
Designer models (group 7).
Alternative: one big switch. Rejected; a test failure could not be attributed to one step.

### D2 The CLI keeps only lexical work
For each value the CLI:
1. rejects the `null` literal and empty values on non-string fields (lexical rules of the
   "honest results" requirement);
2. maps the CLI field name to the API feature name (table below);
3. converts the literal: real attribute → its `EDataType` (`EcoreUtil.createFromString`, enum by literal);
   virtual feature (`getVirtualFeatures`) → its value domain (`cardinality` as `0..1|1..1|0..*`,
   booleans as `true|false`); reference → `findCandidateByLabel`, else FQN resolution checked against the
   candidates, else `error` (ambiguous short name → `error` + candidates' FQNs). Resolution always
   returns a candidate object: the token is matched against each candidate's label, its own FQN, or the
   FQN of the member it wraps (e.g. a `dataFeature` candidate is a `DataFeatureReference`, possibly an
   `InheritedDataFeatureReference` wrapping the member), never against an object outside the list;
4. maps with `getFeatureValue` and calls `setValue`/`addValue`/`removeValue`.
Using the feature's own type also fixes 0019.

| CLI field (spec, unchanged) | API feature |
|---|---|
| `mapping.target` | `mappedEntity` |
| operation `input` / `output` | `inputType` / `outputType` |
| `faults`, `superTypes`, `principal`, `claims` | same names |

The map is applied in both directions everywhere the CLI names a field: `--schema` (text, `--json`,
`ops[]`), validation, resolution, and `error`/`valid`/`fix` lines. Users only ever see the CLI names.

The "Reference inputs fail loudly" diagnostics (verbatim strings) and the position-resolution strings are
kept: the CLI formats them around the API result; task 1.4 freezes them before any change.

### D3 Allowed values and labels
`valid` lines (in `--schema` and errors) print `getCandidateLabels`, capped with `+N more`.
`Optional.empty()` = free value, no `valid` line; present but empty = `valid` shown empty, every value
rejected. `#n` labels are accepted by resolution as the API returns them; they are only stable within one
model state, which is documented in `--schema` help. `create -t T --ns P --schema` creates the element with
`EsmUtils.create` inside a session step that is undone before returning (the `--dry-run` mechanism), then
asks the API; types without a `create` show their route instead. The step is **aborted** (the rollback
path of a failed mutation), not undone, so it leaves no undo or redo entry; a test checks that the model,
dirty state and undo/redo stacks are unchanged afterwards.

### D4 Validate first, then write; change reporting
Fields in command order, keeping "Errors are actionable" (`error` + `fix`; any failure → nothing written).
Implementation note (after the 7.2 reconstruction run): a field is validated against the state the
earlier fields of the same command left, then written; all failures are collected and any failure rolls
the step back. Validating every field against the pre-command state rejected order-dependent input
(`accessType=DERIVED` then `getterExpression`). Per field:
1. validate every field read-only: lexical checks (D2), `isFeatureApplicable`, `isFeatureEditable`,
   and candidate resolution (`--unset f` is `setValue(f, null)`; whether clearing is allowed is decided by
   the API in phase 2, `isUnsettable` is only shown in `--schema`). Collect all failures; each is an `error` line
   (field, value, API condition text), a `valid` line when there are candidates, and a `fix` line only
   when a runnable command would resolve it (e.g. `--schema <field>`, a corrected `--set`); a rejection
   with no runnable remedy (inherited reference: edit it on its owner) gets a `why` line instead. stderr,
   exit 2, `--json {status:"error",error,fix,why,code}` and the byte-identical model stay as the
   "Errors are actionable" requirement says. Any failure → nothing written.
2. write with `setValue`/`addValue`/`removeValue`. A rejection here (a rule only the editor checks) is
   reported the same way, the step is rolled back, exit 2.
`EditResult.unchanged()` (value already set) is a success with no change, reported as today (frozen by
task 1.4). The result stays derived from `EsmModelCompare.diff` (unchanged output, `did` echoes,
`--json`); a test asserts that every `EditResult.changes` entry appears in it. `--set f=null` stays an
error; clearing goes through `--unset`, where the API applies the Designer's mapping (e.g. icon → `""`).

### D5 Creation by route
`create -t T --ns P`: `getCreatableTypes(P)` decides the containment (explicit containment still accepted
when several apply). Then, by `getCreationRoute(T)`:
- creatable → `EsmUtils.create(P, T, containment)`;
- `DEDICATED` → a CLI dispatch table, because a route carries only a description, not a callable:

  | Type | EsmUtils creator | Arguments from |
  |---|---|---|
  | `OneWayRelationMember` | `createOneWayRelation(Class source, Class target)`; query member: `createComplexQuery(owner)` | `--ns` = source, `--set target=` (`--set isQuery=true` → `createComplexQuery`) |
  | `TwoWayRelationMember` | `createTwoWayRelation(Class source, Class target)` | `--ns` = source, `--set target=` |
  | `Access` | `createAccess(ActorType actor, TransferObjectType target)` | `--ns` = actor, `--set target=` |
  | `Claim` | `addClaim(ActorType actor, ClaimType claimType, DataMember attribute)` | `--ns` = actor, `--set claimType= --set attribute=` |
  | `MenuItemOperation` | `addMenuItemOperation(ActorType actor, Operation operation, TransferObjectType target, MenuItemGroup parent)` (null target = the operation's owning TO) | `--ns` = actor or group, `--set operation= [--set target=]` |
  | `MeasuredType` | `createMeasuredType(Namespace namespace, Unit storeUnit)` | `--ns` = namespace, `--set storeUnit=` |
  | `MeasureDefinitionTerm` | `addMeasureDefinitionTerm(Measure measure, Unit unit)` | `--ns` = measure, `--set unit=` |
  | `MimeType` | `addMimeType(Model model, String type, String subType)` | `--ns` = model, `--set type= --set subType=` |
  | `MenuItemAccess` | none: created with its access | `error` + `why` |

  Source: `EsmCreation.java:159-167` (routes) and `EsmUtils.java` (creators) in the installed
  `1.2.0-SNAPSHOT` sources jar. Remaining `--set` values go through D2 after creation. A type missing from
  the table is an `error` quoting the route description;
- `PLACEMENT` → `error` + `fix update <container> --add feature --feature <f> --as <role>`;
- `CONNECTOR` → `error` + `fix` naming `--set <feature>` on the owner;
- `PAGE_FILL` → `fix fill`; `INHERITANCE` / `NOT_AUTHORED` → `error`, exit 2.
Positional create resolves the position (normative strings) before creating, then moves the new element
inside the same session step, so the command stays atomic.
`PLACEMENT` `fix` lines name the roles from `getPlacementRoles(container, feature)` when a feature is
known; for `create -t <widget>` (no feature) they show the `--add feature` command with every role legal
for that container kind (e.g. table: `column|filter|relationColumn|tableAction|rowAction|bulkAction`),
never a single route role.

### D6 Placement
`--as` maps to `PlacementRole`. Without `--as`: if `getPlacementRoles` returns one role, use it; for an
attribute in a table, use the first (`COLUMN`, the existing default); for an operation with more than one
role (table/row/bulk action availability differs per operation), fail with `error` + `valid <roles>`, so
the result never depends on which roles happen to be available. Spec: modified "Feature-bound widgets
are placed by feature".

### D7 Fill
For each selected page that does not exist: `addView`/`addForm`/`addTable` (named as `addAllPages` names
them); then `addFeaturesToRepresentations(to, pages)`. Unselected pages are not touched.

### D8 Tests compare the CLI with an independent source
- `EsmApiParityTest` asserts from its first commit: for every element and picker field of northwind, the
  CLI's `--schema` valid labels, conditional text and read-only flag equal the API's, and every label round
  trips through `findCandidateByLabel`. Virtual features are compared per element, only where
  `isFeatureApplicable` holds for that element. Labels are deterministic for the fixed northwind file. Any mismatch fails; there is no tolerated list (the remaining
  mismatches are the migration work itself). After the migration this test guards the wiring; the
  API's own correctness is guarded by judo-meta-esm's `CandidateEvlParityTest` and by reconstruction runs on
  Designer-made models.
- Regression tests written failing first: 0017, 0018, 0019, 0020, fill subset, placement defaults, the
  Designer-impossible writes, follow-on reporting, two-rejection rollback.
- Existing tests whose expected value encoded an old CLI rule are changed only with the API or Designer
  evidence cited in the commit.

### D9 Reconstruction as a skill, not a Maven test
A committed reference + script + ledger tied the gate to one old model (northwind) whose differences
were mostly reference age. Reconstruction is now the `model-reconstruction` skill: an agent rebuilds
any ESM `.model` through the CLI, and `recon.sh compare` scores it. The demo-slice target is dropped;
modern models (judo-tatami-tests) give the coverage.

### D10 Version
`1.2.0-SNAPSHOT` from the local `~/.m2` with `mvn -o` (the ESM change is not pushed; an online build would
fetch an older remote snapshot). The installed jar's SHA-256 is recorded in `esm-snapshot.sha256`, and
`scripts/check-esm-snapshot.sh` (run in each gate) fails when it changes unexpectedly. Release needs a
CI-published timestamped version (task 8.3).

## Risks / Trade-offs

- [`EsmMutations` is 2.7k lines; write-path rewiring may change error text] → task 1.4 freezes the
  normative strings first.
- [The API is EVL-strict where the Designer is lax] → a reconstruction run reports such a step as a
  `cli-defect`; it becomes a finding with independent evidence and goes into the handoff (8.4).
- [The ESM build is local to one workstation until CI publishes it] → accepted for the migration; task 1.2
  records the jar hash and its build commit; task 8.3 removes the dependency before release.
- [`#n` labels shift with model order] → accepted; resolution prefers FQNs, which are stable.
- [Findings 0021/0025/0026 may be reference age, not defects] → ignored: northwind is too old (task 4.4).

## Migration Plan

Each step is a commit; rollback = revert that commit. Release only after task 8.3.
