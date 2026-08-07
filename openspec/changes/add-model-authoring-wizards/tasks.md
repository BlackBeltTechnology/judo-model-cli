# Tasks — Model-Authoring Wizards

> Draft-evolving. Tasks accrue as wizard rows in `design.md` are promoted from
> "proposed" to "ready". Do not start implementation until a slice is marked ready
> and a branch is cut (NOT yet).

## Slice 0 — Seam (prerequisite for all wizards)
- [ ] Add `ModelMutator` interface to `judo-cli-api` (mirror `FqnResolver`: `bind`, `getModelType`, plus wizard methods returning created EObjects).
- [ ] Define `WizardResult` / `CreatedRef` carrier shape (cli-api, EObject-typed; GraphQL projection lives in model-cli).
- [ ] Implement `EsmModelMutator` in `judo-meta-esm/model` delegating to `EsmUtils` (typed casts legal here).
- [ ] Wire `.mutator(new EsmModelMutator())` in `JudoModelServer.loadModels` alongside the existing `.fqnResolver(...)`.

## Slice 0a — auto-apply delegation (inherit Designer cascades from EsmUtils)
- [ ] `EsmModelMutator` MUST call the real EsmUtils pipelines (no re-implemented subset) so cascades match the Designer exactly.
- [ ] Verified cascades to expose: createEntity (self-Mapping+CRUD off), createTwoWayRelation (reverse member + setPartner), createOperation (output param), createOperationBinding (copy input/output/fault, MAPPED, binding=name).
- [ ] Page pipelines: `addAllPages` (idempotent `<TO>_View_Edit`/`_Form`/`_Table`) + a `populate` verb wrapping `addFeaturesToRepresentations` (auto DataField/TabularRefField/DataColumn/DataFilter/OperationForm + default icon/label/filterOp).
- [ ] `mappedTransferObject` from entity → `Services.addTransferObjectType` (mapping + AttributeBinding per attribute).
- [ ] Reordering correctness: `move`/`relocate` perform a TRUE reorder (EMF EList is append-only via create); delete-and-reinsert preserving xmi:id + inbound refs when in-place impossible; result reports final order.
- [ ] Tests: entity auto-self-maps; two-way auto-reverse; addAllPages idempotent; populate fills from members; mapped-TO-from-entity binds all attrs; move to index reorders (not appends); create appends to end.

## Slice 0b — return contract + --schema + value-discovery infrastructure
- [ ] `WizardResult` { status, fqn, created[], message, nextActions[] } projection in model-cli.
- [ ] `nextActions` derivation by element type (trace only for mappable; move only for multi-valued-containment children).
- [ ] `--schema` flag infra: COMPLETE per-type field set (the element's properties window; see evidence/designer-property-panels.md), with enum literals inline + state-conditional markers.
- [ ] Value discovery: enums inline in `--schema`; reference candidates via `show --type <T>` and `--candidates <field>` (context-scoped per the deterministic candidate-scope table); invalid value -> 2-part error listing the valid set.
- [ ] Candidate scope wiring: dataType->Types; mapping.target->Entity; dataFeature/relationFeature->owning-TO members; operation->owning-TO (or relation target TO) ops; binding->mapped-entity ops; target/principal->TOs.

## Slice 1 — enumType wizard with nested members + auto-ordinal (proves the seam)
- [ ] `ModelMutator.createEnumType(ns, name)` + `addEnumMember(enumType, name)` → `EsmUtils.getNextOrdinal`.
- [ ] `enumType { name, members[] }` wizard; members nested inline.
- [ ] `update(enumTypeFqn, { add:{ members[] } })` appends; ordinal auto-assigned.
- [ ] Reject standalone `create enumMember` (no owner) with guidance.
- [ ] `--schema` returns enumType skeleton incl. `members[]` template.
- [ ] Return contract: DONE + fqns + nextActions.
- [ ] Tests: 3 members no ordinals → 0,1,2; explicit honored; gap-fill; update adds 4th.

## Slice 2 — entity wizard (nested attributes/relations/operations)
- [ ] `entity { name, abstract?, attributes[], relations[], operations[], queries[], generate* }` → `createEntity` (self-`Mapping`) + nested adders.
- [ ] `update(entityFqn, { add:{ attributes[]|relations[]|operations[] } })`.
- [ ] Reject standalone `create attribute`/`create operation` (no owner).
- [ ] operation template: `input?/output?/faults?[]` intent → Parameters + `InheritedOperationReference`; no `containment:` needed.
- [ ] twoWayRelation template → reverse member + `partner` both ways.
- [ ] Tests: inline attribute; update-added attribute; operation output-only & input+faults.

## Slice 3 — transferObject + page generation
- [ ] `transferObject { …, generate* }` → nested adders + `addView`/`addForm`/`addTable`.
- [ ] `update(toFqn, { generateUi:{…} })`; idempotent page reuse.
- [ ] Return page FQNs in `created`.

## Slice 4 — mappedTransferObject / actor (+principal) / package / annotation wizards
- [ ] `mappedTransferObject { entity, bindAll* }` → `createTransferObject` + bindings.
- [ ] `actor` wizard owns principal wiring: `principal:{ existing | create }` → set `ActorType.principal` + eOpposite `TransferObjectType.actorType`.
- [ ] `claims[]` template; reject claim whose attribute ∉ principal TO.
- [ ] `accesses[]`, `menuItems[]` nested templates (`createAccess`, MenuItem containment).
- [ ] Bare actor (no principal) returns a warning in result.
- [ ] `package`, `annotation` wizards.
- [ ] `--schema` for each.

## Slice 5 — canonical unique FQNs
- [ ] Decide scheme (positional vs xmi:id vs hybrid) — resolve Open Question.
- [ ] Extend `FqnCache`/resolver to expose `resolveAll(fqn)` (all matches, ordered).
- [ ] Query returns ordered matches + canonical FQN + xmi:id per match.
- [ ] Round-trip test: save → reload → canonical FQNs stable.

## Slice 5a — UI bulk wizards (create AND fill view/form/table)
- [ ] `create view|form|table <toFqn>` with `fill` strategies: ALL / [features] / explicit `components[]`.
- [ ] Recursive nested widget tree (group/tabs/dataField/actionGroup/operationForm/tabularReferenceField).
- [ ] table wizard: `columns[]`, `relationColumns[]`, `filters[]`, `rowActions[]`, `tableActions[]`, `bulkActions[]`.
- [ ] Idempotent (fill existing page; never duplicate). `--schema` surfaces the fill skeleton.
- [ ] TO/entity wizard returns `create view|form|table <toFqn>` in nextActions (NO generate* booleans).
- [ ] Tests: fill ALL; explicit grouped layout; partial fill; table with filters+actions.

## Slice 5b — granular `update` wizard (CO-EQUAL with bulk)
- [ ] `update <fqn> { add | move | remove | set }` operations, applied in one transaction.
- [ ] `move` as an operation of the update body (target + index|before|after), plus standalone `move`.
- [ ] `add` accepts the full ESM ui widget set (Group, DataField, TextField, Divider, Icon, Placeholder, ActionButton, ActionGroup, TabBar/Stepper, columns, filters, tableOperations, operationForm, tabularReferenceField).
- [ ] `set` edits element props (label, layout, widget variant, etc.).
- [ ] `update <fqn> --schema` lists legal operations for that element type.
- [ ] Tests: batched add+move+set atomic; reorder column; nested tabs; add operationForm to ActionGroup; remove widget.

## Slice 5c — update operation-bag (set/add/move/remove/sort/split)
- [ ] `update <fqn> { set, add, move, remove, sort, split }`, declaration-order, single transaction, rollback on any failure.
- [ ] `set` restricted to scalar/enum/non-containment-ref props (never containment).
- [ ] `add` reuses create nested templates; `move` reorders within parent.
- [ ] `update <fqn> --schema` lists legal ops for the element type.
- [ ] Tests: pure set; atomic add+move+set; rollback on bad op.

## Slice 5d — delete (reference-aware) + relocate (cut+paste)
- [ ] `delete <fqn>`: default refuses if referenced, lists referrers (cross-reference lookup).
- [ ] `delete <fqn> --cascade`: clean dependents (EsmUtils.deleteOperation/deleteAttribute + UsageCrossReferencer).
- [ ] `delete <fqn> --dry-run`: report only. `delete --empty-pages <toFqn>`.
- [ ] `relocate <fqn> --to <newParent> [index|before|after]`: cut+paste; target-type + ancestor-cycle guards; return from/to FQN + ref warnings.
- [ ] Naming discipline: `move` = reorder (within parent); `relocate` = change parent. NEVER share the name.
- [ ] Tests: delete blocked-by-referrers; cascade clean; dry-run; relocate into group; reject incompatible/descendant target.

## Slice 5e — typed read commands + fill + session (fill the command surface)
- [ ] `show <fqn>`: element features + current values (honors `--json`).
- [ ] `list <Type> [--ns <fqn>] [--where k=v]`: typed listing with scope + filters.
- [ ] `members <fqn>`: each member + the verbs applicable to it (by type).
- [ ] `status`: full drift-guard view (goal, open-mandatory list, breadcrumb).
- [ ] `fill <toFqn> [--pages view,form,table]`: wrap `addFeaturesToRepresentations`; create missing pages first; idempotent.
- [ ] `save` / `discard [--all] [--from] [--force]`: dirty-state persistence; goal stack persists in dirty-state area.
- [ ] `graphql` stays as power/escape hatch (queries + mutations); not the primary surface.
- [ ] Global flags uniform across commands: `-m`, `--json`, `--no-next`, `--verbose`, `--dry-run`; `--help` + `--schema` self-describe.
- [ ] Tests: show/list/members/status output; fill idempotent + single-page; save/discard round-trip.

## Slice 8 — acceptance: the canonical table-page flow (desired goal)
- [ ] Implement/verify `flows/build-table-page.md` end-to-end: following the top `MUST` next-step each time reaches a complete page with `open-mandatory: 0`.
- [ ] Assert auto-apply matches Designer (self-Mapping, page triplet, fill, paired MenuItemAccess, OperationForm child of TableOperation).
- [ ] Assert the missing-input-TO error is 2-part (`error`+`fix`) and fail-fast (nothing half-written).
- [ ] Golden-transcript test: run the flow's commands; diff printed `next:`/`status` against the doc (ASCII, MUST/OPT/PICK).

## Slice 6 — move sugar removal (KEEP general move)
- [ ] Remove ONLY `moveUp` / `moveDown` mutations + commands (`MoveUpCommand`, `MoveDownCommand`).
- [ ] KEEP `move` (within-parent reorder) and add `relocate` (cross-parent). Update docs + migration note.
- [ ] Update `cli-tester` suites referencing moveUp/moveDown.

## Slice 7 — guided flow (next-step suggestions)
- [ ] Deterministic `next` engine: pure fn of (element type + child types) → verb set (see design §2h table).
- [ ] `--next` / `--no-next` switch; default on for TTY/agent, off when piped.
- [ ] Tier-1 verb menu in every mutation result.
- [ ] `judo-cli next <verb> <fqn>`: slot-factored, copy-paste-ready Tier-2 template (frame once, candidates once).
- [ ] `judo-cli next --members <fqn>`: per-member capability map.
- [ ] One data source rendered as: Tier-1 / Tier-2 / --members / JSON / --schema.
- [ ] Tests: TO menu; view expansion enumerates features without repeating frame; member verbs by type (String vs Binary vs relation vs op); --no-next silent.
- [ ] Design ref: `mock/suggestions.html` (format candidates + recommendation).

## Slice 7b — semantic next-rules (domain conventions, grounded + cited)
- [ ] Grounded catalog (each rule cites agent-docs): mapped-TO-via-Access needs view+form+table; Access upper=-1→table≥1col, upper=1→view/form; Access needs paired MenuItemAccess or API-only; mapped op binding=name + input TO→form/output TO→view; enum ordinals before apply; two-way = ENTITY LAYER ONLY (never on a TO) + STORED, never COMPOSITION, AGGREGATION forces partner ASSOCIATION (one end lower=0 is a critique/warning only); relationKind by LAYER: entity->ASSOCIATION|COMPOSITION, TO->ASSOCIATION|AGGREGATION (COMPOSITION entity-only, AGGREGATION TO-only, binding projects COMPOSITION->AGGREGATION); RelationColumn on top-level table FORBIDDEN; managed actor→mapped principal+≥1 Claim.
- [ ] Emit conditionally on element state (not blanket); mark distinct from structural verbs; carry cardinality + citation.
- [ ] `WHEN predicate THEN advice (+WHY +source)` rule engine, separate from structural verbs, marked with SEM.
- [ ] Seed catalog from design §2i (S1–S9), each with a doc citation.
- [ ] Operation rules: with-input → fill input TO + operationForm dialog; without-input → button (+ optional confirmation/add-input).
- [ ] Entity→mapped TO (S5); TO→pages (S6); rangeType=ANY → range interceptor (S7); actor→principal (S8); input-only TO → Form (S9).
- [ ] Tests: paramless op = button hint; param op with empty input TO = warn+fill hint; hints carry source + SEM marker.
- [ ] Rule additions REQUIRE a doc citation (keeps catalog trustworthy).

## Slice 7b2 — end-to-end page-building workflows (grounded in rackinspect)
- [ ] Encode the 8-layer workflow (domain→service TO→I/O TOs→table→form→view→input forms→access) as the cross-element next-step chain; see design §1.6 + evidence/rackinspect-workflows.md.
- [ ] Reference-wiring map: each wiring next-step names its connecting feature (Mapping.target, DataMember.binding, DataColumn.dataFeature, OperationForm.operation, TableOperation.operation, Operation.input/output/faults.target, TabularReferenceField.relationFeature, Access.target, MenuItemAccess.access, ActorType.principal).
- [ ] Mark platform-AUTO leaves (Table/Form/View) as AUTO, not author steps; only children are next-steps.
- [ ] Dependency ordering: never suggest wiring a feature before its target exists.
- [ ] Embedded-table rule: rowOperations inside a TabularReferenceField bind to ops on the relation's TARGET TO, not the page TO.
- [ ] List vs singleton: Access 0..-1 (list) vs 0..1 (panel); panel may map an unrelated entity + DERIVED relation/getterExpression.
- [ ] Tests: new table → suggests columns+ops+access chain; dialog op → input-form sub-workflow; AUTO leaves not shown as manual; embedded-table ops scoped to target TO.

## Slice 7b3 — generative-feature awareness (model → generated artifact)
- [ ] Custom-impl signal: on operation create/inspect, derive generated signature from input/output/faults TOs (`Result accept(Input) throws E`), report customImplementation true(.java.default blueprint)/false(generated JCL); note prereqs (I/O TOs exist, MAPPED needs binding). See design §1.7(a).
- [ ] Attribute default-interface signal: on attribute create/inspect, map dataType→default widget + flags→behavior (required/DERIVED/TRANSIENT/regExp/maxLength) + note default DataColumn/DataField + typed API/SDK field. See design §1.7(b).
- [ ] Mark these as INFORMATIONAL (teaching), not MUST mandatory steps; keep token-lean.
- [ ] Tests: String>255→textarea note; DERIVED→read-only note; op with I/O→signature note; customImplementation flag note.

## Slice 7c — next-step cardinality (mandatory/optional/path)
- [ ] Tag every hint: MUST mandatory · OPT optional · PICK path (1-of-N | k-of-N).
- [ ] Mandatory steps form a completion checklist; element "done" only when no MUST remain.
- [ ] Semantic mandatory steps gate completion even when the model is structurally legal.
- [ ] Operation placement rendered as PICK path k-of-N: operationForm | rowAction | tableAction | bulkAction | actionGroup | menuItem.
- [ ] Result/`next` exposes open-mandatory count so agents can't declare success prematurely.
- [ ] Tests: op placement path lists all 6 slots; empty input TO = open mandatory; optional-only = done.

## Slice 7d — drift guard (evidence-tuned: minimal always-on, full on-demand)
- [ ] ALWAYS-ON: one-line guard in each mutation result — goal: goal label · open open-MUST count · `judo-cli status` pointer. NOT the full spine (avoid instruction-density penalty).
- [ ] `judo-cli status`: on-demand full view — breadcrumb + return chain + depth guard + enumerated open-MUST.
- [ ] Completeness scan: stateless global open-MUST set (pure fn of model; survives context reset).
- [ ] Breadcrumb/return: derived by walking reference/containment edges (no stored stack).
- [ ] Goal label: `goal push/pop/list` in session metadata, persisted to dirty-file area (the ONLY stored part).
- [ ] Return pointer: one line on child-for-parent creation; auto-pop on last MUST closed.
- [ ] Tests: always-on line is minimal (no full breadcrumb); status shows full spine; scan identical after reset; goal label survives reload.
- [ ] Evidence refs in design §2g (goal-drift vs instruction-density studies).

## Cross-cutting
- [ ] Decide surface: GraphQL mutations vs `create --wizard <type> --file x.json` vs both.
- [ ] Update `.claude/skills/judo-cli/docs` create/mutations docs.
- [ ] Evolve `design.md` catalog as new wizards are invented.
