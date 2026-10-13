# Tasks — Model-Authoring Wizards

> Draft-evolving. Tasks accrue as wizard rows in `design.md` are promoted from
> "proposed" to "ready". Do not start implementation until a slice is marked ready
> and a branch is cut (NOT yet).

## Slice 0 — ESM editing API dependency + CLI mutation layer (prerequisite for all slices; DECISIONS [50], [51])

Dependency stays model-cli → meta-esm → cli-api; `judo-cli-api` is unchanged. The required
`judo-meta-esm` changes (`extend-esm-utils` and `add-esm-editing-session`) are implemented. The
CLI SHALL consume those APIs rather than owning an EMF transaction or compare implementation.

**Dependencies and runtime packaging:**
- [x] Bump `judo-meta-esm` to the release containing the additive EsmUtils helpers,
  `EsmUtils.deleteAndCleanUp`, `EsmEditingSession` and `EsmModelCompare`.
- [x] Make the EMF Transaction and EMF Compare bundles required by those APIs available in the
  CLI standalone runtime and tests from the approved JUDO/Eclipse dependency source; do not
  vendor Edapt, persist a sidecar history, or add `org.eclipse.emf.ecore.change` for a CLI-owned
  recorder.

**judo-model-cli mutation layer:**
- [x] `MutationRequest` / `MutationResult` (created/changed/removed with fqn + eClass; errors with
  `error` + `valid`).
- [x] Create one `EsmEditingSession` for the loaded ESM model. Run each flat mutation and each
  complete GraphQL mutation document in one `execute(comment, work)` call; generate a stable,
  non-blank intent comment from the command.
- [x] Rollback comes from the editing session. Implement `--dry-run` as execute → compare/report
  → session undo; assert byte-identical model, unchanged comments and clean state afterwards.
- [x] Snapshot the pre-step model state and use `EsmModelCompare.diff` to derive the structured
  `MutationResult`, including auto-created children. Use `EsmEditingSession.isDirty` for dirty
  tracking; do not inspect a `ChangeDescription`.
- [x] `EsmMutator`: map each (verb, EClass, field) to EsmUtils calls; meet G4 preconditions as the
  Designer does; use `deleteAndCleanUp` for cascade deletion.
- [x] Flat and GraphQL parsers build `MutationRequest`; print `MutationResult` (text / `--json`).
  Remove reflective create/update from `EsmMutations.java`.
- [x] Tests: flat/GraphQL parity; rollback leaves the model byte-identical; a multi-mutation
  GraphQL failure rolls back all mutations; dry-run leaves no dirty state/comment; auto-created
  children appear in `created`; no mutation path changes the model outside the session.

## Slice 0a — auto-apply delegation (inherit Designer cascades from EsmUtils)
- [x] `EsmMutator` MUST call the real EsmUtils pipelines (no re-implemented subset) so cascades match the Designer exactly.
- [x] Verified cascades to expose: createEntity (self-Mapping+CRUD off), createTwoWayRelation (reverse member + setPartner), createOperation (output param), createOperationBinding (copy input/output/fault, MAPPED, binding=name).
- [x] Page pipelines: `addAllPages` (idempotent `<TO>_View_Edit`/`_Form`/`_Table`) + a `populate` verb (shipped as `fill`) wrapping `addFeaturesToRepresentations` (auto DataField/TabularRefField/DataColumn/DataFilter/OperationForm + default icon/label/filterOp).
- [x] `mappedTransferObject` from entity → `Services.addTransferObjectType` (mapping + AttributeBinding per attribute).
- [x] Reordering correctness: `move`/`relocate` perform a TRUE reorder (EMF EList is append-only via create); delete-and-reinsert preserving xmi:id + inbound refs when in-place impossible; result reports final order.
- [x] Tests: entity auto-self-maps; two-way auto-reverse; addAllPages idempotent; populate fills from members; mapped-TO-from-entity binds all attrs; move to index reorders (not appends); create appends to end.

## Slice 0b — return contract + --schema + value-discovery infrastructure
- [x] `--schema` flag infra: COMPLETE per-type field set (the element's properties window; see evidence/designer-property-panels.md), with enum literals inline + state-conditional markers.
- [x] `--schema` levels: type / in-context (`--ns`, `valid:` per ref field) / element (`update <fqn>`: values + valid + legal ops); `--schema <field>` full list; capped `+N more`; `--json fields[]/ops[]`. No `--candidates`.
- [x] One valid-set function (context scope table, Designer enum filters) shared by `--schema` and `--set` validation; reject with `error` + `valid`, exit 2, nothing written.
- [x] Candidate scope wiring: dataType->Types; mapping.target->Entity; dataFeature/relationFeature->owning-TO members; operation->owning-TO (or relation target TO) ops; binding->mapped-entity ops; target/principal->TOs.

## Slice 0c — Git-backed model versions and EMF Compare merge

- [x] `save` validates and writes the working model, loads the previous committed model state,
  runs `EsmModelCompare.diff`/`summarize`, and commits the model through git. Commit message =
  session comments (intent) + folded FQN summary (changes).
- [x] Flush `EsmEditingSession` only after both model write and git commit succeed. Keep the
  session dirty and report the exact phase when validation, write or commit fails.
- [x] Add a git merge-driver entry point that loads merge-base/ours/theirs as independent ESM
  resources and calls `EsmModelCompare.merge(base, ours, theirs)`.
- [x] On no REAL conflicts: validate and save ours. On conflicts: report every conflict, preserve
  conflicting mine values, exit non-zero and do not commit. Never replay transactions.
- [x] Tests: folded commit summary for create/change/delete/move/reorder; save failure keeps dirty;
  non-conflicting worktree changes merge; conflicting rename remains ours and blocks commit;
  merged model saves/reloads with no unresolved proxies.

## Slice 1 — flat create/update through EsmUtils (proves the seam)
- [x] `create -t <Type> --ns <parent> [-n] [--set f=v]...` routes standalone/nested types to the matching EsmUtils creator (createEntity, createTransferObject, createAttribute, createOneWayRelation, createTwoWayRelation, createOperation, createAccess, createActor, enum member with getNextOrdinal).
- [x] Reject nested types without a valid parent; reject auto types as `create -t` targets (error + fix).
- [x] Single-sided connector fields: `mapping.target`, `superTypes`, `input/output/faults`, `principal` (typed setter, eOpposite) create/wire the connector.
- [x] Operation input/output/faults → Parameters + InheritedOperationReference; enum ordinal auto-assigned (EsmUtils.getNextOrdinal: 1,2,3…), explicit honored.
- [x] Mutation result: created/changed/removed FQNs with EClass, incl. auto-created children.
- [x] Tests: entity self-maps; two-way reverse; op output param; enum 0,1,2 + explicit; actor principal both ends; nested without parent rejected.

## Slice 2 — fill + feature placement
- [x] `fill <toFqn> [--pages]` = addAllPages + addFeaturesToRepresentations (pages first; avoids the NPE); idempotent.
- [x] `update <container> --add feature --feature a,b [--as role]`: CLI picks DataField/TabularReferenceField/OperationForm/DataColumn/DataFilter/RelationColumn/TableOperation; short names resolved against the feature-source TO.
- [x] Non-feature widgets via `create -t` (Group, TabBar, Stepper, Divider, Icon, TextField, ActionGroup, ActionButton).
- [x] Tests: fill idempotent; same attribute → DataField in view, DataColumn in table; `--as filter`; list of features.

## Slice 5 — canonical unique FQNs
- [x] Decide scheme (positional vs xmi:id vs hybrid) — resolve Open Question. Decided: print name-path FQN; accept FQN | `id:<xmi:id>` | unique short name.
- [x] Extend `FqnCache`/resolver to expose `resolveAll(fqn)` (all matches, ordered). Lives in the CLI (`GenericModelSchema.resolveAll`); judo-cli-api unchanged per DECISIONS [50].
- [x] Query returns ordered matches + canonical FQN + xmi:id per match.
- [x] Round-trip test: save → reload → canonical FQNs stable.

## Slice 5b — granular edits in flat form (DECISIONS [48]; brace syntax superseded)
- [x] Batching = one GraphQL multi-mutation document, atomic in one `EsmEditingSession` step (no brace/op-bag syntax).
- [x] `add` widget = `create -t <Widget> --ns <container>`; `set` = `update --set/--unset/--add/--remove/--clear`; `remove` = `delete`; reorder = `move`.
- [x] `split <container> --layout VERTICAL|HORIZONTAL` wraps `EsmUtils.splitContainer`; reports the created Groups. `sort` dropped.
- [x] Tests: split creates two Groups and moves existing children; GraphQL batch create+move+update atomic.

## Slice 5d — delete (reference-aware) + relocate (cut+paste)
- [x] `delete <fqn>`: default refuses if referenced, lists referrers (cross-reference lookup).
- [x] `delete <fqn> --cascade`: clean dependents (EsmUtils.deleteOperation/deleteAttribute + UsageCrossReferencer).
- [x] `delete <fqn> --dry-run`: report only. `delete --empty-pages <toFqn>`.
- [x] `relocate <fqn> --to <newParent> [index|before|after]`: cut+paste; target-type + ancestor-cycle guards; return from/to FQN + ref warnings.
- [x] Naming discipline: `move` = reorder (within parent); `relocate` = change parent. NEVER share the name.
- [x] Tests: delete blocked-by-referrers; cascade clean; dry-run; relocate into group; reject incompatible/descendant target.

## Slice 5e — typed read commands + fill + session (fill the command surface)
- [x] `query`: keep for all models; `--json`; operate on the dirty state (DECISIONS [44], [48]).
- [x] `status [--json]`: dirty state, intent, changes since last commit (EMF Compare), base-hash match.
- [x] `fill <toFqn> [--pages view,form,table]`: wrap `addFeaturesToRepresentations`; create missing pages first; idempotent.
- [x] `save` / `discard [--all] [--derived [--from <dir>]] [--force]`: dirty-state persistence.
- [x] `graphql` mutations routed through the recipe runner; parity test with flat verbs; multi-mutation documents atomic (DECISIONS [48]).
- [x] `query` + `graphql` stay the read paths; reject unknown type/field/argument/operator with `error` + `valid`, never `[]`.
- [x] Global flags uniform across commands: `-m`, `--json`, `--verbose`, `--dry-run` (mutations); `--help` + `--schema` self-describe. (`--no-next` dropped: next-steps are out of scope, DECISIONS [46].)
- [x] Tests: status output, query/graphql read errors (ReadPathErrorsTest + smoke19/20 on rackinspect); fill idempotent + single-page (MutationLayerTest, SplitBatchRoundTripTest); save/discard round-trip (ModelVersioningTest + smoke18/20). `show/list/members` dropped with `show` (DECISIONS [48]).

## Slice 6 — move sugar removal (KEEP general move)
- [x] Remove ONLY `moveUp` / `moveDown` mutations + commands (`MoveUpCommand`, `MoveDownCommand`).
- [x] KEEP `move` (within-parent reorder) and add `relocate` (cross-parent). Update docs + migration note (`docs/commands/move.md`, `relocate.md`, `migration-authoring.md`, ARCHITECTURE.md).
- [x] Update `cli-tester` suites referencing moveUp/moveDown (none left; stale `-f`/`--yes`/`--strict` fixed; new `tests/560-authoring-commands.md`, validation tests 960-963).

## Slice 10 — field-report fixes (DECISIONS [44]; evidence research/rackinspect-spike.md)
- [x] Dirty state everywhere: transform/validate reload the in-memory model under the original URI; non-strict validate exits non-zero on errors.
- [x] Overlay base hash; refuse on mismatch (load + daemon reload) with save-and-rebase / discard fix; recreate PersistenceThread per load.
- [x] save: phase-specific errors + matching exit code; delete --cascade removes inbound references.
- [x] Engine: eUnset for `--unset`; `--set f=null` error; empty string kept.
- [x] Engine: resolve many-valued references; `--add/--remove/--clear`, `--set f=a,b` replacement.
- [x] Add judo-tatami-client (keep judo-tatami for transform; tatami-core/meta-ui/epsilon already aligned, no conflicts in dependency:tree); esm2ui + UI EVL on the in-memory model in validate/transform (`UiCheck`); UI EVL reads unsatisfied constraints directly; `--skip esm2ui`. Mutations run only quick ESM EVL (esm2ui ≈5 min on rackinspect).
- [x] validate = EVL + in-memory transform dry-run; report stage + element. (`--skip esm2ui,transform` for the expensive steps; ~3 min transform + ~5 min esm2ui on rackinspect)
- [x] OperationForm.operation: FQN → simple name normalization + resolve check.
- [x] Widget name: settable on OperationForm/DataField/ReferenceField; error+fix on computed-name widgets.
- [x] `-m` fail-fast with candidates; `id:<xmi:id>` accepted everywhere.
- [x] Atomic update via the Slice 0 `EsmEditingSession` transaction; list rejected fields; surface post-mutation validation.
- [x] Version from manifest; session stores jar version+hash; restart daemon on mismatch (refuse while dirty). `query --help` must not start the daemon.
- [x] Regression tests reproducing each spike case (rackinspect-shaped fixtures): FieldReportRegressionTest (0005, 0008, 0011), OverlayBaseTest (0001), UiCheckTest (0004), MutationLayerTest (atomic update, cascade), TransformStageMessageTest.

## Cross-cutting
- [x] Update `.claude/skills/judo-cli/docs` create/mutations docs (now `.pi/skills/judo-cli`: SKILL.md + docs synced from `docs/`).
- [x] Evolve `design.md` catalog as new wizards are invented (§1.5 verb map now lists the shipped commands).
