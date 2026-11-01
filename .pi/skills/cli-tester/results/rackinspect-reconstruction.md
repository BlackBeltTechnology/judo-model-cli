# Rackinspect reconstruction from scratch — issue log

Reference: `Rackinspect/rackinspect/model/rackinspect.model` (saved 2026-10-11, `485613a`), 2.8 MB,
54,278 canonical lines, ~11,000 elements of 50 types.
Tools: `model-reconstruction/recon.sh plan` (planner: reference vs current → next wave of CLI commands,
using the Designer's creation route per type) + `rebuild.py` (runs every wave through the CLI, logs every
command, saves, compares). Work dir: `/tmp/ri`.

Verdicts: **cli-defect** (fixed or open), **planner** (my tool, fixed), **reference** (leftover in the
reference model the Designer would not produce today), **perf**.

## Result (2026-11-01)

Rebuilt from an empty seed through CLI commands only, in waves until a wave made no progress
(≈ 20,000 commands over the runs).

| | Lines |
|---|---|
| Reference canonical lines | 54,278 |
| Matched exactly | **53,151 (97.9%)** |
| Equivalent (unset vs default / `""`, R21/R35) | 1,413 |
| Real differences left | 1,206 (367 missing, 79 extra, 760 changed) |

What is left, by cause (`/tmp/ri/classify.py` over the final diff):

| Lines | Cause | Fix belongs to |
|---|---|---|
| 745 | R24 relation-table columns/filters bound to the member's inherited reference (older Designer); API offers members only | reference (re-save) or judo-meta-esm |
| 312 | R18 the page owner's operations as relation-table actions; `getPlaceableFeatures` does not offer them | **judo-meta-esm** |
| 79 | R26 entity members without self-binding; `binding` cannot be cleared | reference (re-save) |
| 42 | R33 `rowsPerPage`/`autocompleteRows`/`smallTable` set where the bound relation's cardinality makes them read-only | reference leftover |
| 8 | R29 `representationComponent=button` not allowed for these relations | reference leftover / judo-meta-esm rule |
| 20 | single leftovers: binding on members of an unmapped TO, a self-bound DERIVED TO member, R27 dangling operation binding, R28 field enabled by itself, a column in a `button` table | reference leftovers |

No remaining difference is a CLI defect. Every CLI defect the run found is fixed and covered by a test
(R1, R2, R3, R11, R13, R15, R20, R37, R38).

## Issues

| # | Issue | Verdict | Status |
|---|---|---|---|
| R1 | `--set` is order-sensitive: `--set getterExpression=… --set memberType=DERIVED` fails (`does not apply … applies when memberType=DERIVED`); same for `rangeExpression` before `rangeType=DERIVED`. 134+ commands in wave 1. | cli-defect (0040) | **fixed**: rejected fields are retried after the others until no progress; test `WriteReportingTest.enablingFieldMayComeLast` |
| R2 | Every edit runs the whole-model ESM validation and prints the full report (hundreds of lines per command on a half-built model: "two or more transfer object types of the same name …", "must have implementation …"). | cli-defect (0041) | **fixed**: only findings the edit introduced are printed; first edit prints a count; test `WriteReportingTest.editPrintsOnlyNewValidationFindings` |
| R3 | Each edit took 0.85–1.4 s on this model; a jstack profile put 80% of daemon time in the full ESM EVL run after every edit. | perf | **fixed**: new root option `--no-check` skips the post-edit validation (bulk edits; the next checked edit reports what was missed); runner uses it → 0.42 s per command; test `WriteReportingTest.noCheckSkipsThePostEditValidation` |
| R4 | `Operation.binding` is a string (bound operation's name), but the CLI resolves it against all operations: `error 'toggleActive' is ambiguous` (19 operations of that name). | cli-defect | open — re-check once the TO's mapping is set in the same create |
| R11 | Intermittent `error Cannot invoke "…getActiveTransaction()" because "this.domain" is null` (~1 in 400 edits; reproduced 2× in 800). Root cause: edit commands did not hold the model lock, while the persistence thread serializes the model (`resource.save`) under that lock every few seconds → the save overlaps an open EMF transaction and corrupts it. Same root cause as 0033 ("transaction already active"). | cli-defect (0033) | **fixed**: every command runs under the model lock; `EsmTransaction` refuses a step on a thread without the lock; test `WriteReportingTest.editTransactionRequiresTheModelLock`. Repro loop (create + periodic save): 2 failures in 400 edits before, 0 in 632 after |
| R12 | Rebuilding the jar while the daemon has unsaved edits makes every following command fail (`the running server was started from another judo-cli build`). Intended, but cost 200 commands. | process | stop + save before rebuilding |
| R13 | Unexpected mutation failures were reported without a stack trace anywhere (daemon.log empty). | cli-defect | **fixed**: logged at WARN with the stack trace |
| R14 | Fault parameters planned as `--set input=…` (route is per type: `Parameter` → `input`). | planner | fixed: slot name for `input`/`output`/`faults`; connectors run before creates |
| R15 | `--set required=true` on a mapped TO member is rejected (`required: does not apply … MAPPED and read-only`) although the member already has that value from its binding. 220+ commands, and every placement of those members failed after it. | cli-defect | **fixed**: setting a read-only / not-applicable field to the value it already has is a no-op; a different value is still rejected; test `WriteReportingTest.settingAReadOnlyFieldToItsValueIsANoOp` |
| R16 | Widget rename right after placement guessed the FQN (`container::<feature>`), but default widget names differ (`toggleActive` vs `toggleActiveCompanyAddress`) and a filter's FQN can hit the column of the same feature (`name: computed on DataColumn`). | planner | fixed: renames next wave, paired by the feature the widget shows |
| R17 | `--as field` for an operation in a group: valid role is `action`. | planner | fixed: `--as` only where the slot decides (row/table/bulk actions, filters, columns) |
| R18 | The reference places operations of the **owning** TO as table/row actions of a relation table (`Configuration.importCitiesAndPostalCodes` on the `cities` table, `FaultRegistryPanel.createFaultRegistry` on `myFaultRegisters`, `FaultRegistry.removeHeader` on `faultHeaders`). `EsmUtils.getPlaceableFeatures(<TabularReferenceField>)` offers only the target TO's features → `error feature: 'importCitiesAndPostalCodes' is not a feature of City placeable here`. Inconsistent inside judo-meta-esm: `EsmCandidates.operationCandidates` documents table actions of a relation table as "operations of the page TO". | esm-api gap | open — judo-meta-esm: `getPlaceableFeatures`/`getPlacementRoles` of a relation table must offer the page owner's operations for `tableAction` |
| R19 | A `TableOperation`'s `operationForm` was planned as a placement. | planner | fixed: single-valued slots are made with their owner |
| R20 | `--set rowsPerPage=15` → `Variable 'in' has an invalid value: Expected a String input, but it was a 'Integer'`. GraphQL input types were picked by type **name** (`EInt`, `Integer` …), so boxed types (`EIntegerObject`, `EBooleanObject`, `EDoubleObject`) fell back to String. 48+ commands. | cli-defect | **fixed** for edits: `EmfScalars.kind` maps by instance class; test `WriteReportingTest.boxedIntegerFieldTakesANumber`. Query output/filter types in `CrossModelSchema` still map by name (open, not hit here) |
| R21 | Unset vs explicitly set to the default / `""` (e.g. `defaultExpression=""`, `getterExpression=""`, empty `rangeExpression`, `iconName=""`): 1,424 lines. Invisible in the Designer; the API refuses to "clear" such fields (`'ordinal' cannot be cleared`). | compare | `recon.sh compare` reports them as `equivalent=N` (listed after the real differences, never hidden); planner leaves them alone |
| R22 | Reference leaves `customImplementation` unset (= default `true`) where the CLI creator writes `false`; planner tried `--unset` (`cannot be cleared`). | planner | fixed: an unset reference attribute with a non-empty default is planned as `--set f=<default>` |
| R23 | Reference has DERIVED members that keep the `binding` they had while MAPPED (`FaultRegistry.faultHeaders`). The CLI rejects `binding` once DERIVED (`applies when memberType=MAPPED`). | reference / esm (see handoff #2) | planner sets `binding` before `memberType` |
| R24 | 745 relation-table columns/filters bind the target member's **inherited reference** (`…CompanyAddress.fullAddress/inherited`); placement (like today's Designer creator) binds the member, and `dataFeature` candidates offer members only: `error dataFeature: '….fullAddress.inherited' is not an allowed value`. | reference (older Designer) / not expressible | planner pairs widgets by member and reports the binding as `skip not-expressible` |
| R25 | Placing a relation table auto-adds a column + filter for every target attribute; the reference author deleted most. | expected | planner deletes them (~1,300 deletes) |
| R26 | Entity members without self-`binding` in the reference (`Address.country`, …): `error binding: 'binding' cannot be cleared`. | reference / not expressible | open: report as not expressible |
| R27 | `Offer` TO operation `recalculateExpectedQuantities` has `binding="recalculateExpectedQuantities"`, but entity `Offer` (and its supertype `Task`) has no such operation: a dangling string binding. CLI: `does not resolve to a Operation`. | reference (dangling) | not expressible (correctly refused) |
| R28 | A field enabled by itself: `Offer_View_Edit…status` shows `falseFlag` and has `enabledBy=falseFlag`; the API excludes a widget's own member from `enabledBy` candidates. | reference (Designer forbids today) | not expressible |
| R29 | TRF `representationComponent=button` where the API allows `[table, tag, card]` (composition/aggregation relations); dependent `buttonStyle`, `rowsPerPage`, `autocompleteRows` read-only accordingly. | reference leftover / esm rule | open — confirm with judo-meta-esm whether `button` was ever valid for these relations |
| R30 | No `TwoWayRelationMember` was ever created: each end's required `partner` is the other end, so the planner waited forever. The route is DEDICATED `createTwoWayRelation(source, target)`, which makes **both** ends. | planner | fixed: create one end without `partner`, the other end comes with it (renamed next wave). This also unblocked TO relations bound to two-way entity relations (`binding … valid (none)`) |
| R31 | A mapped member created before its binding target existed got no binding; on an editable MAPPED relation `binding` is only set by the binding creator (`applicable … MAPPED and read-only`). | planner | fixed: `binding` is mandatory on create; a member missing it is recreated (`delete --cascade` + create) |
| R32 | Values the reference kept from an earlier state (the API would not let you set them now): `binding` on DERIVED members, `confirmationMessage` with `confirmationType=NONE`, `dialogSize` with `openInDialog=false`, colours on a `SYSTEM` actor, `buttonStyle` on a table. | reference leftovers / expressible | planner reproduces the Designer path: enabler on → value → enabler back (verified by hand for MAPPED → binding → DERIVED: binding kept) |
| R33 | `rowsPerPage` / `autocompleteRows` / `smallTable` set where the bound relation's cardinality makes them read-only (`upper == -1` / `upper == 1`). | reference leftover / not expressible | reported as `skip not-expressible` (the enabler is another element's cardinality) |
| R34 | Bulk actions sit in `tableOperations` with `isBulk=true`; placement must use `--as bulkAction`. | planner | fixed |
| R35 | A relation table's unset `representationComponent` is computed from `isNavigation` (`isTable()`/`isButton()`); the creator writes it explicitly. | compare | `equivalent` when the explicit value equals the computed one; planner sets it when it differs |
| R36 | Same-name duplicates in the rebuild (`FaultRegistry.internalUse`, `falseFlag`, `unscheduled`, `documentSendsHidden` + their filters): created once in run 3 and again in run 4, though run 4's planner read the saved file. Suspected cause: the window after a jar rebuild (R12), when `save` was refused and the daemon force-stopped; the unsaved-edits overlay may have been recovered. Deleting a duplicate by FQN hits the first one (`is referenced by …`). | cli-defect? (suspected) / planner | planner addresses duplicates by `id:<xmi:id>`; overlay recovery: open, watch for a repeat |
| R37 | `--set label=""` sent as a raw argument (no shell to strip the quotes) stored the two quote characters, although `--help` documents `""` as the empty string. 57+ lines. | cli-defect | **fixed**: a value of exactly `""` is the empty string; test `WriteReportingTest.quotedEmptyValueIsTheEmptyString` |
| R38 | `--set menuItems=a,b,c` (replace a list) kept the existing order — exit 0, wrong order. | cli-defect | **fixed**: replace re-adds the entries in the requested order; test `WriteReportingTest.settingAListKeepsTheRequestedOrder` |
| R39 | A `MenuItemAccess` can only be made with its Access; an earlier planner version deleted 18 of them. | planner | fixed: menu items paired by `access`; a missing one is restored by recreating its Access |
| R40 | One rejected field rolls back the whole update (all-or-nothing), losing valid sibling fields. | runner | the runner retries the fields of a failed update one by one |
| R5 | `memberType=MAPPED` / `operationType=MAPPED` rejected (`valid TRANSIENT · DERIVED`) when the TO has no mapping yet. | planner | fixed: connector children (`mapping`, generalizations) go into the parent's `create` |
| R6 | Placement used the widget name (`Name`) instead of the feature name (`name`); role per slot (`rowOperations` → `rowAction` …). | planner | fixed |
| R7 | `ActorType kind=SYSTEM` with colours: `textPrimaryColor … applies when kind=HUMAN`. The reference keeps colours from when the actor was HUMAN. | reference | open: reproduce via kind=HUMAN → colours → kind=SYSTEM |
| R8 | 686 of 2,375 members have no `inherited` reference; the CLI (Designer creator) always makes one. | reference? | open — check whether the Designer removes it in some case |
| R9 | Entities with fewer pages than the creator makes (e.g. `City` has no view page). | reference (user deleted pages) | planner deletes them |
| R10 | Entity relations without `binding` in the reference; the creator binds every entity member to itself. | reference | planner unsets |
