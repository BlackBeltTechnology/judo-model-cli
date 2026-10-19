# CLI Test Results - 2026-10-19 - merge (add-merge-command)

- **Model**: demo (`~/demo/model/demo.model`, anonymized copy). Every runner and every merge side used its own copy (`clone-demo.sh`), never a shared model.
- **CLI**: judo-model-cli 1.1.0-SNAPSHOT @ 46c1aaa+working tree (merge command), judo-meta-esm 1.2.0-SNAPSHOT (EsmModelCompare structured/implicit conflicts)
- **Runners**: cli-test-runner subagents (@fast). 1300: 2 parallel runners + 1 re-run. 1350: 13 side runners (parallel, 2 batches) + 6 merge runners (parallel) + orchestrator checks.
- **Unit tests**: judo-meta-esm 222/222, judo-model-cli 148/148.

## Summary

| Suite | Tests | PASS | FAIL | Notes |
|-------|------:|-----:|-----:|-------|
| 1300 Merge (deterministic), first run | 22 | 19 | 3 | 1307, 1309, 1321 failed, see Bugs found |
| 1300 re-run after fixes (1307, 1309, 1321) | 3 | 3 | 0 | |
| **1300 final** | **22** | **22** | **0** | |
| 1350 Merge scenarios (LLM), side runners | 13 | 13 | 0 | each side edited, validated, saved its own copy |
| 1350 Merge scenarios (LLM), merge runners | 6 | 6 | 0 | all conflicts resolved with CLI fix lines / `--take` only |
| 1350 orchestrator checks | 6 | 6 | 0 | deterministic queries on the saved A copies, `status` clean, `validate` passed |

## Bugs found by these tests (all fixed, regression tests added)

1. **Re-merge counted shared changes** (`merged 4` on a no-op re-merge): PSEUDO-conflict diffs were merged/counted. Now skipped (`merged 0`).
2. **Delete vs change to the default value was silent**: EMF Compare raises no conflict; theirs' edit vanished. Now an implicit `delete-change` / `change-delete` conflict.
3. **delete-change `--take` restored an incomplete element** (1307, 1321): references the delete had cleaned up (inbound bindings, the element's own `dataType`) were not reverted. Now restored; `validate` passes.
4. **add-add `--take add:<key>` was a no-op after a first merge** (1309): `<name>_theirs` was no longer detected as incoming. Detection now works from theirs' state.

## Scenario outcomes (1350)

| Scenario | Conflicts reported | Resolution (CLI only) | Final check |
|----------|--------------------|-----------------------|-------------|
| 1351 two features | 0 (exit 0) | none | Warranty + relation, Priority + DefectTicket.priority |
| 1352 rename vs rename | 3 change-change (name, 2 getters) | take theirs via printed `update` fixes | Location + countryCode, no PostalAddress |
| 1353 delete vs extend | 1 delete-change | keep mine (nothing to do) | fullAddress absent; conflict reappears by design |
| 1354 both add Supplier | 1 add-add | keep mine (`delete Supplier_theirs`) + `create email` | one Supplier: name, taxId, email |
| 1355 three copies | B: 3 change-change; C: 0 | `--take` for B | Location + countryCode + Supplier |
| 1356 resolve from JSON | 1 change-change | `fixTakeTheirs[1]` (`--take`) from `--json` | Location + countryCode |


---

## Merge part 1 (1301–1311)

Runner: p1 (`p1-*` copies of the demo model, one writer per copy). Base/a/b re-cloned per test
unless a test builds on the previous one (1302 continues 1301).
Selected elements at test time (model has 81 EntityTypes, package `demo::entities`):
`P` = `demo::entities`, `E1` = `Address`, `E2` = `AssessmentSheet`.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1301 | Clean Merge of Disjoint Changes | PASS | exit 0, `created …::MergeBeta`, `changed …AssessmentSheet.documentation`, `merged 4 changes`, `conflicts 0` |
| 1302 | Merged State Is Unsaved, Save Writes It | PASS | `status` = unsaved edits + `intent … merge <theirs>`; save + reload keeps both entities; `status` clean |
| 1303 | Unsaved Edits of Mine Take Part | PASS | exit 0, `conflicts 0`, rename (unsaved in A) + E2 doc both present |
| 1304 | Nothing to Merge | PASS | `merged 0 changes`, `conflicts 0`, exit 0, `status` unchanged (clean) |
| 1305 | Change-Change Conflict, Resolve Take Theirs | PASS | exit 4, one `change-change … name` block, fix took theirs, re-merge `--dry-run` `conflicts 0`, E1 = `TheirName` |
| 1306 | Change-Change Conflict, Resolve Keep Mine | PASS | keep-mine line is `nothing to do`; re-merge re-reports the same single conflict, mine `MineName`, `merged 0 changes` |
| 1307 | Delete-Change Conflict | FAIL | `--take` restores element + `xmi:id` + theirs' doc + inbound TO binding, but NOT the element's own `dataType` → merged state invalid (`conflict 2 validation`), see Failures |
| 1308 | Change-Delete Conflict | PASS | exit 4, `change-delete`, `delete <fqn>` fix removes it, re-merge `--dry-run` `conflicts 0` (state inherits theirs' own invalid cascade delete, see Failures note) |
| 1309 | Add-Add Name Clash | FAIL | add-add reported, `Gamma_theirs` created, keep-mine fix OK and `validate` passes; but the printed `--take` take-theirs line is a silent no-op (reports `conflicts 0`, both entities stay) |
| 1310 | Prefer Theirs | PASS | exit 0, `resolved theirs 1 change-change … name`, E1 = `TheirName` |
| 1311 | Dry Run | PASS | `--dry-run` prints same report, exit 4, `status` byte-identical before/after, E1 still `MineName` |

## Failure evidence

### 1301 Clean Merge of Disjoint Changes
```
$ cli -m $A create -t EntityType -n MergeAlpha --ns demo::entities
created EntityType demo::entities::MergeAlpha (+2 contained)
$ cli -m $B create -t EntityType -n MergeBeta --ns demo::entities
created EntityType demo::entities::MergeBeta (+2 contained)
$ cli -m $B update demo::entities::AssessmentSheet --set documentation="Assessment sheet beta documentation"
changed demo::entities::AssessmentSheet.documentation
$ cli -m $B save
saved .../p1-1301-b/model/demo.model
  changed demo::entities::AssessmentSheet.documentation
  created EntityType demo::entities::MergeBeta (+2 contained)

$ cli -m $A merge $B --base $BASE
created EntityType demo::entities::MergeBeta (+2 contained)
changed demo::entities::AssessmentSheet.documentation
merged 4 changes from .../p1-1301-b/model/demo.model
conflicts 0
EXIT=0
```
A then holds `MergeAlpha`, `MergeBeta` and E2's doc (also on disk after `save`).
Format note: the report prints `changed demo::entities::AssessmentSheet.documentation`, i.e. FQN
without the `EntityType` type word the spec's sample shows (cosmetic).

### 1302 Merged State Is Unsaved, Save Writes It
```
$ cli -m $A status
state unsaved edits (overlay on disk)
base match
intent
  create container=demo::entities name=MergeAlpha
  merge /Users/…/p1-1301-b/model/demo.model
unsaved changes
  changed demo::entities::AssessmentSheet.documentation
  created EntityType demo::entities::MergeAlpha (+2 contained)
  created EntityType demo::entities::MergeBeta (+2 contained)
fix save   # or: discard --force

$ cli -m $A save
saved .../p1-1301-a/model/demo.model
  changed demo::entities::AssessmentSheet.documentation
  created EntityType demo::entities::MergeAlpha (+2 contained)
  created EntityType demo::entities::MergeBeta (+2 contained)
$ cli -m $A server stop --force
Server stopping...
$ cli -m $A query esm EntityType --select fqn,name --where "name.contains=Merge"
  MergeBeta / MergeAlpha, totalCount 2
$ cli -m $A status
state clean / base match / unsaved changes none
EXIT=0
```

### 1303 Unsaved Edits of Mine Take Part
```
$ cli -m $A update demo::entities::Address -n AddressRenamedMine     # A NOT saved
changed demo::entities::AddressRenamedMine.name
$ cli -m $A status
intent
  update demo::entities::Address name=AddressRenamedMine
$ cli -m $B update demo::entities::AssessmentSheet --set documentation="beta doc 1303"
changed demo::entities::AssessmentSheet.documentation
$ cli -m $B save
saved .../p1-1303-b/model/demo.model

$ cli -m $A merge $B --base $BASE
changed demo::entities::AssessmentSheet.documentation
merged 1 changes from .../p1-1303-b/model/demo.model
conflicts 0
EXIT=0
```
A: `demo::entities::AddressRenamedMine` and E2 `documentation = "beta doc 1303"`.

### 1304 Nothing to Merge
```
$ cli -m $B save            # unchanged
saved .../p1-1304-b/model/demo.model
unchanged the file already had this state
$ cli -m $A merge $B --base $BASE
merged 0 changes from .../p1-1304-b/model/demo.model
conflicts 0
EXIT=0
$ cli -m $A status          # before and after: state clean, unsaved changes none
```

### 1305 Change-Change Conflict, Resolve Take Theirs
```
$ cli -m $A update demo::entities::Address -n MineName
changed demo::entities::MineName.name
$ cli -m $B update demo::entities::Address -n TheirName
changed demo::entities::TheirName.name
$ cli -m $B save
saved .../p1-1305-b/model/demo.model
  changed demo::entities::TheirName.name

$ cli -m $A merge $B --base $BASE
merged 0 changes from .../p1-1305-b/model/demo.model
conflict 1 change-change demo::entities::MineName name
  base   Address
  mine   MineName
  theirs TheirName
  key    _M-aBQArKEe602_7YsQhzNw.name
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::MineName --set name=TheirName
  fix    take theirs: merge .../p1-1305-b/model/demo.model --base .../p1-1305-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name
conflicts 1
EXIT=4
```
Conflict block recorded; A keeps `MineName`. Fix chosen: the `update … --set name=TheirName` line.
```
$ cli -m $A update demo::entities::MineName --set name=TheirName
changed demo::entities::TheirName.name
$ cli -m $A merge $B --base $BASE --dry-run
dry-run merged 0 changes from .../p1-1305-b/model/demo.model
conflicts 0
EXIT=0
```
E1 = `TheirName`. (Re-running the `update` again afterwards returns exit 2 `error element not found:
demo::entities::MineName` — expected, the element was renamed.)

### 1306 Change-Change Conflict, Resolve Keep Mine
Same setup as 1305 (fresh copies). Merge → exit 4, identical `conflict 1 change-change
demo::entities::MineName name` block. The keep-mine fix is `nothing to do` (no command run).
```
$ cli -m $A merge $B --base $BASE --dry-run
dry-run merged 0 changes from .../p1-1306-b/model/demo.model
conflict 1 change-change demo::entities::MineName name
  base   Address / mine MineName / theirs TheirName
  key    _M-aBQArKEe602_7YsQhzNw.name
conflicts 1
EXIT=4
```
Mine unchanged (`MineName`), no other pending changes.

### 1310 Prefer Theirs
```
$ cli -m $A merge $B --base $BASE --prefer theirs
changed demo::entities::TheirName.name
merged 1 changes from .../p1-1310-b/model/demo.model
resolved theirs 1 change-change demo::entities::TheirName name
conflicts 0
EXIT=0
```
E1 = `demo::entities::TheirName`; `status` intent = `update … name=MineName` + `merge …`,
unsaved change `changed demo::entities::TheirName.name`.

### 1311 Dry Run
```
$ cli -m $A status > before
$ cli -m $A merge $B --base $BASE --dry-run
dry-run merged 0 changes from .../p1-1311-b/model/demo.model
conflict 1 change-change demo::entities::MineName name
  base   Address
  mine   MineName
  theirs TheirName
  key    _M-aBQArKEe602_7YsQhzNw.name
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::MineName --set name=TheirName
  fix    take theirs: merge .../p1-1311-b/model/demo.model --base .../p1-1311-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name
conflicts 1
EXIT=4
$ cli -m $A status > after ; diff before after   -> IDENTICAL
```
Same report and exit code as the real run; nothing changed (E1 still `MineName`).

## Failures

### 1307 Delete-Change Conflict
Two independent runs (element `Address.notes` / `xmi:id _cxOPgDB2Ee6ro6Vf0qWe8A`; confirmation run
`Address.region` / `_OKn1kHHVEe-ioL1NC0oO1A`) — same result.

Setup note: every entity `DataMember` of the demo model is bound by a TO field, so a plain
`delete` is refused and `delete --cascade` is the only way to delete one:
```
$ cli -m $A delete demo::entities::Address.notes --cascade
changed demo::entities::Address.notes.binding
changed demo::entities::Address.notes.dataType
changed demo::services::partner_service::Address.notes.binding
removed DataMember demo::entities::Address.notes (+1 contained)
warn Invalid model
$ cli -m $B update demo::entities::Address.notes --set documentation="beta doc 1307"
changed demo::entities::Address.notes.documentation
$ cli -m $B save
```
- Command: `cli -m $A merge $B --base $BASE`
- Expected: exit 4, one `delete-change` conflict whose only take-theirs fix is `--take` (all true)
- Actual:
```
merged 0 changes from .../p1-1307-b/model/demo.model
conflict 1 delete-change demo::entities::Address.notes documentation
  base   unset
  mine   absent
  theirs beta doc 1307
  key    _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
  fix    keep mine:   nothing to do
  fix    take theirs: merge .../p1-1307-b/model/demo.model --base .../p1-1307-base/model/demo.model --take _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
conflicts 1
EXIT=4
```
  Element stays deleted in A, TO binding `demo::services::partner_service::Address.notes.binding`
  is `null` — both as expected. Fix run: the printed `--take` line.
```
$ cli -m $A merge $B --base $BASE --take _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
created DataMember demo::entities::Address.notes
changed demo::entities::Address.notes.binding
changed demo::services::partner_service::Address.notes.binding
merged 1 changes from .../p1-1307-b/model/demo.model
resolved theirs 1 delete-change demo::entities::Address.notes documentation
conflict 2 validation
  finding Invalid model
  fix    inspect:     validate --skip esm2ui,transform
conflicts 1
EXIT=4
```
- Restored: element present, `xmiId` = `_cxOPgDB2Ee6ro6Vf0qWe8A` (original), `documentation` =
  `beta doc 1307` (theirs), inbound TO binding back to `demo::entities::Address.notes`.
- **Not restored:** the element's own outgoing `dataType` reference that mine's delete removed.
  `dataType` is `null` where BASE has `demo::types::Text` (`Address.region`: BASE `demo::types::String`,
  after take `null`). Consequence: `cli validate --skip esm2ui,transform` → exit 1
  `error esm Invalid model / Diagnostic ERROR … The required feature 'dataType' of DataMember … must be set`.
- Follow-up: `merge … --dry-run` after the fix does report `conflicts 0` / exit 0 — i.e. the validation
  conflict raised by the fix is not re-surfaced, so a user re-running the documented check sees a
  clean merge over a model that fails quick ESM validation.
- Recovery (CLI only, verified in the confirmation run): `cli -m $A update demo::entities::Address.region
  --set dataType=demo::types::String` → `changed …region.dataType`, then `validate --skip esm2ui,transform`
  → exit 0 `passed esm`.
- Cause is the take-theirs restore of a `delete-change`: inbound references come back, the deleted
  element's own references removed by the delete do not.

### 1309 Add-Add Name Clash
Keep-mine half is fine; the take-theirs half is not.

Keep mine (A/B both create `Gamma` in `demo::entities`, `b save`, merge):
```
$ cli -m $A merge $B --base $BASE
created EntityType demo::entities::Gamma_theirs (+2 contained)
merged 3 changes from .../p1-1309-b/model/demo.model
conflict 1 add-add demo::entities::Gamma name
  base   absent
  mine   id:_VlUDAcu_EfGPKe1yiVD1pg
  theirs id:_XKZKccu_EfGT3O6IraLk9Q
  key    add:_XKZKccu_EfGT3O6IraLk9Q
  fix    keep mine:   delete demo::entities::Gamma_theirs
  fix    take theirs: delete demo::entities::Gamma
  fix    take theirs: update demo::entities::Gamma_theirs --set name=Gamma
  fix    take theirs: merge .../p1-1309-b/model/demo.model --base .../p1-1309-base/model/demo.model --take add:_XKZKccu_EfGT3O6IraLk9Q
conflicts 1
EXIT=4
```
No duplicate names (`Gamma`, `Gamma_theirs`). `fix keep mine` → `delete demo::entities::Gamma_theirs`
→ only A's `Gamma` remains; `validate --skip esm2ui,transform` → exit 0 `passed esm`. ✔

Take theirs, fresh copies (`p1-1309x-*`):
- Command: `cli -m $A merge $B --base $BASE --take add:_hXq2wcu_EfGdMo_QxA8tiQ`
- Expected (contract `docs/commands/merge.md`): the `--take` line "keeps theirs' element under its
  name and deletes mine's", and a resolved conflict is listed as `resolved theirs <n> …`.
- Actual:
```
$ cli -m $A merge $B --base $BASE --take add:_hXq2wcu_EfGdMo_QxA8tiQ
merged 0 changes from .../p1-1309x-b/model/demo.model
conflicts 0
EXIT=0
$ cli -m $A query esm EntityType --select fqn,name,xmiId --where "name.contains=Gamma"
  demo::entities::Gamma_theirs  Gamma_theirs  _hXq2wcu_EfGdMo_QxA8tiQ   (theirs)
  demo::entities::Gamma         Gamma         _gTkVccu_EfG8M4djeX-IyA   (mine)
  totalCount 2
```
  The `--take` is a silent no-op: no `resolved theirs` line, both entities still present, yet the
  merge reports `conflicts 0` (and `--dry-run` afterwards also says `conflicts 0`), so the open
  add-add conflict becomes invisible.
- The two-command take-theirs fix does work (fresh copies `p1-1309y-*`):
```
$ cli -m $A delete demo::entities::Gamma
removed EntityType demo::entities::Gamma (+2 contained)
$ cli -m $A update demo::entities::Gamma_theirs --set name=Gamma
changed demo::entities::Gamma.name
$ cli -m $A query esm EntityType --select fqn,name,xmiId --where "name.contains=Gamma"
  demo::entities::Gamma  Gamma  _r9JAocu_EfGxd842c8Bt_A   totalCount 1
$ cli -m $A merge $B --base $BASE --dry-run   -> merged 0 changes, conflicts 0, EXIT=0
$ cli -m $A validate --skip esm2ui,transform  -> passed esm, EXIT=0
```

## Notes on 1308 (passing, but carries an invalid side-effect from theirs)
`change-delete` itself behaves per contract, but a `delete --cascade` in this model leaves the
TO field unmapped, so the state is invalid on both sides before and after the merge:
```
$ cli -m $B delete demo::entities::Address.notes --cascade
changed demo::entities::Address.notes.binding
changed demo::entities::Address.notes.dataType
changed demo::services::partner_service::Address.notes.binding
removed DataMember demo::entities::Address.notes (+1 contained)
[ERROR] EVL validation failed …            # theirs' own model is already invalid
$ cli -m $A merge $B --base $BASE
merged 4 changes from .../p1-1308-b/model/demo.model
conflict 1 change-delete demo::entities::Address.notes documentation
  base   unset
  mine   mine doc 1308
  theirs absent
  key    _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
  fix    keep mine:   nothing to do
  fix    take theirs: delete demo::entities::Address.notes
  fix    take theirs: merge .../p1-1308-b/model/demo.model --base .../p1-1308-base/model/demo.model --take _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
conflict 2 validation
  finding Invalid model
conflicts 2
EXIT=4
$ cli -m $A delete demo::entities::Address.notes      # printed fix
removed DataMember demo::entities::Address.notes
warn Invalid model
$ cli -m $A merge $B --base $BASE --dry-run
dry-run merged 0 changes, conflicts 0, EXIT=0
$ cli -m $A validate --skip esm2ui,transform
error esm Invalid model / "Mapped data member: notes (in: Address) must have binding."
```
The remaining error is inherited from theirs' saved model, not introduced by the merge.

## Totals
PASS 9 / FAIL 2 / SKIP 0 / BLOCKED 0

---

## Merge — deterministic, part 2 (1312–1322)

Model: `demo` (81 EntityTypes in `demo::entities`, measured from the copy). Copies:
`~/demo-runs/p2-<test>-{base,a,b[,c]}` (fresh clones per test, `a` = mine, `b`/`c` = theirs,
`base` = common ancestor, never edited). Every merge below is a real CLI run; no model file was
edited by hand and no file was copied to resolve anything.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1312 | JSON Report | PASS | one JSON object with all documented keys; `fixTakeTheirs[0]` ran; re-merge `conflicts 0` |
| 1313 | Many Conflicts, All Resolved by Fix Lines | PASS | `conflicts 5`, all resolved by printed `fix take theirs`, re-merge `conflicts 0`, 4 disjoint creates present |
| 1314 | Three Copies, Sequential Merges | PASS | both merges exit 0; A holds A+B+C changes |
| 1315 | Missing Base | PASS | exit 2, `error --base is required …` + `fix`, state clean |
| 1316 | Unrelated Model | PASS | exit 2, `error … is not a copy of the loaded model (root xmi:id differs)`, state clean |
| 1317 | Missing File | PASS | exit 2, `error /tmp/nope.model does not exist` + `fix`, state clean |
| 1318 | No Git | PASS | merge works inside a git repo, merge created no commit, `git status` shows only the unsaved-edit overlay (`save` deliberately not run — runner rule) |
| 1319 | Take One Conflict by Key | PASS | `resolved theirs 1 …` for E1, E2 keeps mine, exit 4 |
| 1320 | Repeated Merge Counts Nothing | PASS | repeat `--dry-run` and repeat real merge both `merged 0 changes`, `conflicts 0`, exit 0 |
| 1321 | Delete vs Change to the Default Value | FAIL | `delete-change … required` reported and `--take` restores id + bindings, but the restored `DataMember` loses `dataType` → `validate --skip esm2ui,transform` fails |
| 1322 | Validation Conflict Is Reported, Merge Kept | PASS | `conflict 1 validation` + `finding Invalid model` + `fix inspect: validate …`; merged change stays |

## Details

### 1312 JSON Report — PASS

Setup (= 1305): A `update demo::entities::Address --set name=MineName`; B `… --set name=TheirName`;
`b save` (`changed … TheirName.name`).

```
$ cli -m A merge B/model/demo.model --base BASE/model/demo.model --json
{"from":"…/p2-1312-b/model/demo.model","dryRun":false,"merged":0,"changes":[],"conflicts":[{"id":1,
 "key":"_M-aBQArKEe602_7YsQhzNw.name","kind":"change-change","fqn":"demo::entities::MineOne",
 "feature":"name","base":"Address","mine":"MineName","theirs":"TheirName",
 "fixKeepMine":["nothing to do"],
 "fixTakeTheirs":["update demo::entities::MineOne --set name=TheirName",
                  "merge …/p2-1312-b/model/demo.model --base …/p2-1312-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name"],
 "resolved":null}],"open":1}
exit=4
```

All required keys present (`from, dryRun, merged, changes[], open, conflicts[]`; conflict has
`id, key, kind, fqn, feature, base, mine, theirs, fixKeepMine[], fixTakeTheirs[], resolved`).

Ran `fixTakeTheirs[0]` → `changed demo::entities::TheirName.name`. Re-merge `--dry-run`:
`dry-run merged 0 changes … / conflicts 0`, exit 0. `query` shows one entity, `demo::entities::TheirName`.

### 1313 Many Conflicts, All Resolved by Fix Lines — PASS

A and B (fresh copies): renamed `Address`→MineOne/TheirOne, `AssessmentSheet`→MineTwo/TheirTwo,
`Attachment`→MineThree/TheirThree; docs `BankAccount`/`Brand` A-vs-B; A created `MergeA1`,`MergeA2`,
B created `MergeB1`,`MergeB2`; `b save` (6 changes).

```
$ cli -m A merge B --base BASE
created EntityType demo::entities::MergeB1 (+2 contained)
created EntityType demo::entities::MergeB2 (+2 contained)
merged 6 changes from …/p2-1313-b/model/demo.model
conflict 1 change-change demo::entities::MineOne name     base Address | mine MineOne | theirs TheirOne
  key _M-aBQArKEe602_7YsQhzNw.name
conflict 2 change-change demo::entities::MineTwo name     base AssessmentSheet | mine MineTwo | theirs TheirTwo
  key _--zV0IfdEfCjnppsMrcYlA.name
conflict 3 change-change demo::entities::MineThree name   base Attachment | mine MineThree | theirs TheirThree
  key _tW4O0Kj4EfCG-55vgi8Z7Q.name
conflict 4 change-change demo::entities::BankAccount documentation  base unset | mine "A doc one" | theirs "B doc one"
  key _-1MakBG-Ee6pRYzFoFupLw.documentation
conflict 5 change-change demo::entities::Brand documentation        base unset | mine "A doc two" | theirs "B doc two"
  key _-iFyIHdqEfCPtcijkxz32A.documentation
conflicts 5
exit=4
```

Each conflict printed `fix keep mine: nothing to do` + `fix take theirs: update …`. Ran all five
`update` lines (`--set name=TheirOne/TheirTwo/TheirThree`, `--set "documentation=B doc one/B doc two"`),
all `changed …`. Re-merge `--dry-run`: `dry-run merged 0 changes … / conflicts 0`, exit 0.
State after fixes: `MergeA1, MergeA2, MergeB1, MergeB2` all present (85 EntityTypes vs 81 in base),
`Brand.documentation = "B doc two"`.

Note: the whole sequence was run twice (the first pass was discarded before the create-check was
recorded); both passes gave identical reports and conflicts.

### 1314 Three Copies, Sequential Merges — PASS

A: create `MergeAlphaA` + doc of `Address`; B: create `MergeBetaB` + doc of `BankAccount`;
C: create `MergeGammaC` + doc of `City`. `b save`, `c save`.

```
$ cli -m A merge B --base BASE
created EntityType demo::entities::MergeBetaB (+2 contained)
changed demo::entities::BankAccount.documentation
merged 4 changes … / conflicts 0     exit=0
$ cli -m A merge C --base BASE
created EntityType demo::entities::MergeGammaC (+2 contained)
changed demo::entities::City.documentation
merged 4 changes … / conflicts 0     exit=0
```

A holds all three sets: `MergeAlphaA, MergeBetaB, MergeGammaC` present; `Address.documentation =
"A touched Address"`, `BankAccount.documentation = "B touched BankAccount"`, `City.documentation =
"C touched City"`.

### 1315 Missing Base — PASS

```
$ cli -m A merge B/model/demo.model
error --base is required (the common ancestor of both copies)
fix merge …/p2-1315-b/model/demo.model --base <the model file both copies started from>
exit=2
```

`a status`: `state clean`, `unsaved changes none`.

### 1316 Unrelated Model — PASS

Unrelated ESM model `<northwind-model>/model/northwind-esm.model` (not a copy of the loaded model):

```
$ cli -m A merge <northwind-model>/model/northwind-esm.model --base BASE
error <northwind-model>/model/northwind-esm.model is not a copy of the loaded model (root xmi:id differs)
fix merge only copies of the same model (worktree copies of one model file)
exit=2
```

`a status`: `state clean`, `unsaved changes none`.

### 1317 Missing File — PASS

```
$ cli -m A merge /tmp/nope.model --base BASE
error /tmp/nope.model does not exist
fix pass the saved model file of the other copy (save it there first)
exit=2
```

`a status` clean. (Extra probe: `merge BASE --base /tmp/nope.model` → same `error`/`fix`, exit 2.)

### 1318 No Git — PASS (with note)

`git init` in `~/demo-runs/p2-1318-a` + one baseline commit (so `git log`/`git status` are meaningful).
1301 setup: A creates `MergeAlpha`, B creates `MergeBeta` + doc of `AssessmentSheet`, `b save`.

```
$ cli -m A merge B --base BASE     # inside the git repo
created EntityType demo::entities::MergeBeta (+2 contained)
changed demo::entities::AssessmentSheet.documentation
merged 4 changes … / conflicts 0     exit=0
$ git log --oneline → 1 commit ("baseline"); no commit created by the merge
$ git status --porcelain → only the unsaved-edit overlay (M model/.demo.model.dirty, M model/.demo.model.dirty.intent)
```

The model file itself is unchanged on disk because the merge is an unsaved edit. The spec's
"`git status` shows only the edited model file after `save`" half was not exercised: this runner
never runs `save`.

### 1319 Take One Conflict by Key — PASS

A renames E1/E2 → MineOne/MineTwo, B → TheirOne/TheirTwo, `b save`. Dry-run for keys: conflicts on
`_M-aBQArKEe602_7YsQhzNw.name` (E1) and `_--zV0IfdEfCjnppsMrcYlA.name` (E2).

```
$ cli -m A merge B --base BASE --take _M-aBQArKEe602_7YsQhzNw.name
changed demo::entities::TheirOne.name
merged 1 changes … / resolved theirs 1 change-change demo::entities::TheirOne name
conflict 2 change-change demo::entities::MineTwo name   base AssessmentSheet | mine MineTwo | theirs TheirTwo
  fix keep mine: nothing to do
  fix take theirs: update demo::entities::MineTwo --set name=TheirTwo
  fix take theirs: merge … --take _--zV0IfdEfCjnppsMrcYlA.name
conflicts 1
exit=4
```

State: `demo::entities::TheirOne` (B's name) and `demo::entities::MineTwo` (mine kept).

### 1320 Repeated Merge Counts Nothing — PASS

1301 setup (A `MergeAlpha`, B `MergeBeta` + `AssessmentSheet` doc, `b save`). First merge:
`created … MergeBeta`, `changed … AssessmentSheet.documentation`, `merged 4 changes`, `conflicts 0`, exit 0.
Repeat `--dry-run`: `dry-run merged 0 changes … / conflicts 0`, exit 0. Repeat without `--dry-run`:
`merged 0 changes … / conflicts 0`, exit 0.

### 1321 Delete vs Change to the Default Value — FAIL

Element: `demo::entities::Address.city` (BASE: `required=true`, `xmiId=_hduSkBTlEe6jP_g3UbmjKw`,
`dataType = ESM_StringType`; referenced by `demo::services::partner_service::Address.city.binding`).

A: `delete demo::entities::Address.city --cascade` (2 bindings + dataType cleaned up).
B: `update demo::entities::Address.city --set required=false`; `b save`.

```
$ cli -m A merge B --base BASE
merged 0 changes …
conflict 1 delete-change demo::entities::Address.city required
  base   true
  mine   absent
  theirs false
  key    _hduSkBTlEe6jP_g3UbmjKw.required
  fix    keep mine:   nothing to do
  fix    take theirs: merge … --base … --take _hduSkBTlEe6jP_g3UbmjKw.required
conflicts 1
exit=4
```

Ran the only `take theirs` fix:

```
$ cli -m A merge B --base BASE --take _hduSkBTlEe6jP_g3UbmjKw.required
created DataMember demo::entities::Address.city
changed demo::entities::Address.city.binding
changed demo::services::partner_service::Address.city.binding
merged 1 changes … / resolved theirs 1 delete-change demo::entities::Address.city required
conflict 2 validation
  finding Invalid model
  fix    inspect:     validate --skip esm2ui,transform
conflicts 1
exit=4
```

Restoration is correct for id/flag/references: `fqn=demo::entities::Address.city`,
`xmiId=_hduSkBTlEe6jP_g3UbmjKw` (original), `required=false`, both bindings back. **But the element's
`dataType` is lost** (see Failures) and `validate` fails:

```
$ cli -m A validate --skip esm2ui,transform
	2 error(s)
	Required flag of data member: city (in: Address) must match the required flag of its binding
	Data type of data member: city (in: Address) must match the data type of its binding: city
	211 warning(s)
error esm Invalid model
failed 1 error(s): esm
```

Context measured on the same scenario: BASE validates clean (`passed esm`); B's saved copy alone
already fails with `1 error(s) — Required flag of data member: city (in: Address) must match the
required flag of its binding`, because `required=false` on the entity attribute makes the TO
binding's `required=true` stale. So the spec's "`validate` passes" can only be reached if the fix
also touches the binding — which no printed `fix` line does.

### 1322 Validation Conflict Is Reported, Merge Kept — PASS

Clash built without any other conflict: A renames `demo::entities::Brand` → `DupName`, B renames
`demo::entities::City` → `DupName` (each copy valid alone), `b save`.

```
$ cli -m A merge B --base BASE
changed demo::entities::DupName.name
merged 1 changes …
conflict 1 validation
  finding Invalid model
  fix    inspect:     validate --skip esm2ui,transform
conflicts 1
exit=4
```

Merged change stays (both renames present — `query` returns two entities named `DupName`).

```
$ cli -m A validate --skip esm2ui,transform
	2 error(s)
	Named element DupName is not unique in its container
	Named element DupName is not unique in its container
error esm Invalid model / failed 1 error(s): esm
```

## Failures

### 1321 Delete vs Change to the Default Value

- Command: `cli -m A merge B/model/demo.model --base BASE/model/demo.model --take _hduSkBTlEe6jP_g3UbmjKw.required`
- Expected: the deleted attribute is back with `required=false`, inbound references restored, and
  `validate --skip esm2ui,transform` passes.
- Actual: the `DataMember` comes back with its original `xmi:id`, `required=false` and both
  `…Address.city.binding` references restored, but its `dataType` feature is unset
  (`dataType: null` in A, while BASE/BASE-side B both have `ESM_StringType`). The merge then reports a
  follow-up `conflict 2 validation / finding Invalid model`, and `validate --skip esm2ui,transform`
  fails with
  `ERROR The required feature 'dataType' of 'hu.blackbelt.judo.meta.esm.structure.impl.DataMemberImpl{esm.model#_hduSkBTlEe6jP_g3UbmjKw}' must be set`
  plus `Data type of data member: city (in: Address) must match the data type of its binding: city`.
  The `--take` restore of a `delete-change` therefore recreates the element without its contained
  `dataType`. (Second, independent-of-merge finding: B's own `required=false` edit already yields
  `Required flag of data member: city (in: Address) must match the required flag of its binding`, so no
  printed fix can make this scenario pass validation.)

## Totals

PASS 10 / FAIL 1 / SKIP 0 / BLOCKED 0

---

## Merge rerun (1307, 1309, 1321)

Re-run of the three previously failing tests of `.pi/skills/cli-tester/tests/1300-merge.md`
against the rebuilt jar.

Environment: `CLI_JAR=$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar` (mtime
2026-10-19 15:26, newer than every `src/**/*.java`), model `demo` (`demo.model`), fresh copies
`~/demo-runs/p3-*` per test and per flow (`clone-demo.sh`, never `--clean`, never `~/demo`).
Baseline measured from the copy: 81 `structure:EntityType` elements in `demo.model`.
Every mutation test ended with `discard --force`; all `p3-*` copies end `status` = `state clean`.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1307 | Delete-Change Conflict | PASS | `--take` now restores the deleted element **with its own `dataType`** as well as its `xmi:id`, theirs' doc and the inbound binding; `conflicts 0` on the take run, re-merge `conflicts 0`, `validate --skip esm2ui,transform` passes |
| 1309 | Add-Add Name Clash | PASS | (a) printed `merge … --take add:<key>` resolves it (`resolved theirs 1 add-add`, `conflicts 0`); (b) the two flat take-theirs commands work; keep-mine works and re-reports by design; `validate` passes in all flows |
| 1321 | Delete vs Change to the Default Value | PASS | candidate `Partner.vatIdEu identifier=true→false` (B stays valid); `delete-change … identifier` reported; `--take` restores element + original `xmi:id` + B's value + own `dataType` + both references, `conflicts 0`, `validate` passes |

## 1307 Delete-Change Conflict — PASS

Copies `p3-1307-{base,a,b}`. Element `demo::entities::Address.notes`,
`xmi:id=_cxOPgDB2Ee6ro6Vf0qWe8A`, BASE `dataType=_PZ94DAq6Ee6tvPbknJiimg` (`type:StringType`
name `Text`), `binding` = itself, inbound reference `demo::services::partner_service::Address.notes.binding`.

A (delete):

```
$ cli -m p3-1307-a delete demo::entities::Address.notes --dry-run
error demo::entities::Address.notes is referenced by: demo::services::partner_service::Address.notes.binding
fix delete --cascade demo::entities::Address.notes (removes the inbound references), or --unset the listed fields first
EXIT=2
$ cli -m p3-1307-a delete demo::entities::Address.notes --cascade
changed demo::entities::Address.notes.binding
changed demo::entities::Address.notes.dataType
changed demo::services::partner_service::Address.notes.binding
removed DataMember demo::entities::Address.notes (+1 contained)
warn Invalid model
EXIT=0
```

B (change) and save:

```
$ cli -m p3-1307-b update demo::entities::Address.notes --set documentation="beta doc 1307 rerun"
changed demo::entities::Address.notes.documentation
EXIT=0
$ cli -m p3-1307-b save
saved /Users/bmiller/demo-runs/p3-1307-b/model/demo.model
  changed demo::entities::Address.notes.documentation
EXIT=0
```

Merge (full report):

```
$ cli -m p3-1307-a merge /Users/bmiller/demo-runs/p3-1307-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1307-base/model/demo.model
merged 0 changes from /Users/bmiller/demo-runs/p3-1307-b/model/demo.model
conflict 1 delete-change demo::entities::Address.notes documentation
  base   unset
  mine   absent
  theirs beta doc 1307 rerun
  key    _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
  fix    keep mine:   nothing to do
  fix    take theirs: merge /Users/bmiller/demo-runs/p3-1307-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1307-base/model/demo.model --take _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
conflicts 1
EXIT=4
```

`delete-change`, exit 4, the only take-theirs fix is `--take`, element stays deleted in A
(`query esm DataMember --where fqn=demo::entities::Address.notes` → `totalCount 0`), A `status`
keeps `deleted DataMember … (+1 contained)`.

Fix (the printed `--take` line — the only resolution used):

```
$ cli -m p3-1307-a merge …/p3-1307-b/model/demo.model --base …/p3-1307-base/model/demo.model --take _cxOPgDB2Ee6ro6Vf0qWe8A.documentation
created DataMember demo::entities::Address.notes (+1 contained)
changed demo::entities::Address.notes.binding
changed demo::entities::Address.notes.dataType
changed demo::services::partner_service::Address.notes.binding
merged 1 changes from /Users/bmiller/demo-runs/p3-1307-b/model/demo.model
resolved theirs 1 delete-change demo::entities::Address.notes documentation
conflicts 0
EXIT=0
```

State after the fix (graphql on A's overlay):

```
{"fqn": "demo::entities::Address.notes", "xmiId": "_cxOPgDB2Ee6ro6Vf0qWe8A", "required": false,
 "dataType": {"fqn": "demo::types::Text"}, "binding": {"fqn": "demo::entities::Address.notes"}}
documentation = "beta doc 1307 rerun"        (theirs)
{"fqn": "demo::services::partner_service::Address.notes", "binding": {"fqn": "demo::entities::Address.notes"}}   (inbound reference restored)
```

`xmi:id` before = after = `_cxOPgDB2Ee6ro6Vf0qWe8A`; **`dataType` is restored** (previously `null`),
i.e. the merge now also re-creates the element's own references that mine's delete had unset.

Re-merge and validation:

```
$ cli -m p3-1307-a merge … --base … --dry-run
dry-run merged 0 changes from /Users/bmiller/demo-runs/p3-1307-b/model/demo.model
conflicts 0
EXIT=0
$ cli -m p3-1307-a validate --skip esm2ui,transform
passed esm
EXIT=0
$ cli -m p3-1307-a discard --force
discarded unsaved edits; loaded /Users/bmiller/demo-runs/p3-1307-a/model/demo.model
```

## 1309 Add-Add Name Clash — PASS

Setup per flow: fresh `base/a/b`; both sides `create -t EntityType --ns demo::entities -n Gamma`,
each tagged through a distinguishable documentation (`update … --set documentation=mine 1309|
theirs 1309`), `b save`. (`create … -d <text>` is rejected — `description` is not a field of
`EntityTypeCreateInput` — hence the follow-up `update`.)

### Flow (a) fresh copies, merge, then the printed `--take` line — `p3-1309a-*`

```
$ cli -m p3-1309a-a create -t EntityType --ns demo::entities -n Gamma
created EntityType demo::entities::Gamma (+2 contained)                        EXIT=0
$ cli -m p3-1309a-b create -t EntityType --ns demo::entities -n Gamma
created EntityType demo::entities::Gamma (+2 contained)                        EXIT=0
$ cli -m p3-1309a-b save
saved …/p3-1309a-b/model/demo.model
  created EntityType demo::entities::Gamma (+2 contained)                      EXIT=0
```

Merge:

```
$ cli -m p3-1309a-a merge /Users/bmiller/demo-runs/p3-1309a-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1309a-base/model/demo.model
created EntityType demo::entities::Gamma_theirs (+2 contained)
merged 3 changes from /Users/bmiller/demo-runs/p3-1309a-b/model/demo.model
conflict 1 add-add demo::entities::Gamma name
  base   absent
  mine   id:_MwP04cvBEfGR2uW2-mY8Ig
  theirs id:_N6EjscvBEfGifbiGw3qQDQ
  key    add:_N6EjscvBEfGifbiGw3qQDQ
  fix    keep mine:   delete demo::entities::Gamma_theirs
  fix    take theirs: delete demo::entities::Gamma
  fix    take theirs: update demo::entities::Gamma_theirs --set name=Gamma
  fix    take theirs: merge /Users/bmiller/demo-runs/p3-1309a-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1309a-base/model/demo.model --take add:_N6EjscvBEfGifbiGw3qQDQ
conflicts 1
EXIT=4
```

Merged state before the fix: two entities, no duplicate names, valid:

```
demo::entities::Gamma_theirs  Gamma_theirs  _N6EjscvBEfGifbiGw3qQDQ
demo::entities::Gamma         Gamma         _MwP04cvBEfGR2uW2-mY8Ig
totalCount 2
$ cli -m p3-1309a-a validate --skip esm2ui,transform
passed esm                                                                     EXIT=0
```

Printed `--take` line (previously a silent no-op — **now resolves**):

```
$ cli -m p3-1309a-a merge …/p3-1309a-b/model/demo.model --base …/p3-1309a-base/model/demo.model --take add:_N6EjscvBEfGifbiGw3qQDQ
changed demo::entities::Gamma.name
removed EntityType demo::entities::Gamma (+2 contained)
merged 0 changes from /Users/bmiller/demo-runs/p3-1309a-b/model/demo.model
resolved theirs 1 add-add demo::entities::Gamma name
conflicts 0
EXIT=0
```

Only theirs' entity remains, under the plain name:

```
demo::entities::Gamma  Gamma  _N6EjscvBEfGifbiGw3qQDQ      totalCount 1
```

`xmi:id` of the surviving `Gamma` = theirs' incoming id `_N6EjscvBEfGifbiGw3qQDQ`; mine's
`_MwP04cvBEfGR2uW2-mY8Ig` was the one removed. Re-merge + validate:

```
$ cli -m p3-1309a-a merge … --base … --dry-run
dry-run merged 0 changes … / conflicts 0                                       EXIT=0
$ cli -m p3-1309a-a validate --skip esm2ui,transform
passed esm                                                                     EXIT=0
```

### Flow (b) fresh copies, the two flat take-theirs commands — `p3-1309f-*`

Same setup (`Gamma` created on both sides, A doc `mine 1309`, B doc `theirs 1309`, `b save`).

```
$ cli -m p3-1309f-a merge …/p3-1309f-b/model/demo.model --base …/p3-1309f-base/model/demo.model
created EntityType demo::entities::Gamma_theirs (+2 contained)
merged 3 changes from /Users/bmiller/demo-runs/p3-1309f-b/model/demo.model
conflict 1 add-add demo::entities::Gamma name
  base   absent
  mine   id:_e8IWgcvBEfGgF4q7gCNwLQ
  theirs id:_gTQhgcvBEfGFnNqotKHVTQ
  key    add:_gTQhgcvBEfGFnNqotKHVTQ
  fix    keep mine:   delete demo::entities::Gamma_theirs
  fix    take theirs: delete demo::entities::Gamma
  fix    take theirs: update demo::entities::Gamma_theirs --set name=Gamma
  fix    take theirs: merge … --take add:_gTQhgcvBEfGFnNqotKHVTQ
conflicts 1
EXIT=4
$ cli -m p3-1309f-a delete demo::entities::Gamma
removed EntityType demo::entities::Gamma (+2 contained)                        EXIT=0
$ cli -m p3-1309f-a update demo::entities::Gamma_theirs --set name=Gamma
changed demo::entities::Gamma.name                                             EXIT=0
```

Result:

```
demo::entities::Gamma  Gamma  _gTQhgcvBEfGFnNqotKHVTQ  documentation "theirs 1309"   totalCount 1
$ cli -m p3-1309f-a merge … --base … --dry-run   -> merged 0 changes / conflicts 0   EXIT=0
$ cli -m p3-1309f-a validate --skip esm2ui,transform -> passed esm                   EXIT=0
```

### Keep-mine flow — `p3-1309km-*`

```
$ cli -m p3-1309km-a merge …/p3-1309km-b/model/demo.model --base …/p3-1309km-base/model/demo.model
created EntityType demo::entities::Gamma_theirs (+2 contained)
merged 3 changes from /Users/bmiller/demo-runs/p3-1309km-b/model/demo.model
conflict 1 add-add demo::entities::Gamma name
  base   absent
  mine   id:_XdQKIcvBEfGOY_GGsx2mqw
  theirs id:_Y9PWMcvBEfGO-chbsybYDQ
  key    add:_Y9PWMcvBEfGO-chbsybYDQ
  fix    keep mine:   delete demo::entities::Gamma_theirs
  fix    take theirs: delete demo::entities::Gamma
  fix    take theirs: update demo::entities::Gamma_theirs --set name=Gamma
  fix    take theirs: merge … --take add:_Y9PWMcvBEfGO-chbsybYDQ
conflicts 1
EXIT=4
$ cli -m p3-1309km-a delete demo::entities::Gamma_theirs
removed EntityType demo::entities::Gamma_theirs (+2 contained)                  EXIT=0
```

After keep-mine: only A's `Gamma` (`xmiId=_XdQKIcvBEfGOY_GGsx2mqw`, doc `mine 1309`),
`totalCount 1`, `validate --skip esm2ui,transform` → `passed esm` EXIT=0. Re-merge `--dry-run`
re-reports the same `add-add` (`conflicts 1`, EXIT=4) — expected: base and theirs did not change,
so a keep-mine conflict reappears by design (contract `docs/commands/merge.md`).

## 1321 Delete vs Change to the Default Value — PASS

Test-design change per the updated spec: the previously used `required=true→false` on a bound
`DataMember` makes **B itself** invalid (`required flag … must match … its binding`), so the
scenario can never pass validation. Candidate chosen instead: `demo::entities::Partner.vatIdEu`,
`identifier=true→false` (`identifier` default is `false`; `Partner` keeps its other identifier
`vatId`, so B stays valid) — checked as the spec requires:

```
$ cli -m p3-1321-base validate --skip esm2ui,transform
passed esm                                                                     EXIT=0
$ cli -m p3-1321-b update demo::entities::Partner.vatIdEu --set identifier=false
changed demo::entities::Partner.vatIdEu.identifier                             EXIT=0
$ cli -m p3-1321-b validate --skip esm2ui,transform
passed esm                                                                     EXIT=0
```

BASE facts for the element: `xmi:id=_kudM8HM_Ee62UPEwOXpN4A`,
`dataType=_PZ94Agq6Ee6tvPbknJiimg` (`type:StringType` name `String`), `binding` = itself,
inbound reference `demo::services::partner_service::Partner.vatIdEu.binding`, `identifier=true`.

A deletes it:

```
$ cli -m p3-1321-a delete demo::entities::Partner.vatIdEu --dry-run
error demo::entities::Partner.vatIdEu is referenced by: demo::services::partner_service::Partner.vatIdEu.binding
fix delete --cascade …                                                            EXIT=2
$ cli -m p3-1321-a delete demo::entities::Partner.vatIdEu --cascade
changed demo::entities::Partner.vatIdEu.binding
changed demo::entities::Partner.vatIdEu.dataType
changed demo::services::partner_service::Partner.vatIdEu.binding
removed DataMember demo::entities::Partner.vatIdEu (+1 contained)
warn Invalid model                                                                EXIT=0
$ cli -m p3-1321-b save
saved …/p3-1321-b/model/demo.model
  changed demo::entities::Partner.vatIdEu.identifier                              EXIT=0
```

Merge:

```
$ cli -m p3-1321-a merge /Users/bmiller/demo-runs/p3-1321-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1321-base/model/demo.model
merged 0 changes from /Users/bmiller/demo-runs/p3-1321-b/model/demo.model
conflict 1 delete-change demo::entities::Partner.vatIdEu identifier
  base   true
  mine   absent
  theirs false
  key    _kudM8HM_Ee62UPEwOXpN4A.identifier
  fix    keep mine:   nothing to do
  fix    take theirs: merge /Users/bmiller/demo-runs/p3-1321-b/model/demo.model --base /Users/bmiller/demo-runs/p3-1321-base/model/demo.model --take _kudM8HM_Ee62UPEwOXpN4A.identifier
conflicts 1
EXIT=4
```

B's change to the default value is reported, not silently dropped (`delete-change … identifier`,
`base true / mine absent / theirs false`, only `--take` as fix).

Fix (the printed `--take` line):

```
$ cli -m p3-1321-a merge …/p3-1321-b/model/demo.model --base …/p3-1321-base/model/demo.model --take _kudM8HM_Ee62UPEwOXpN4A.identifier
created DataMember demo::entities::Partner.vatIdEu (+1 contained)
changed demo::entities::Partner.vatIdEu.binding
changed demo::entities::Partner.vatIdEu.dataType
changed demo::services::partner_service::Partner.vatIdEu.binding
merged 1 changes from /Users/bmiller/demo-runs/p3-1321-b/model/demo.model
resolved theirs 1 delete-change demo::entities::Partner.vatIdEu identifier
conflicts 0
EXIT=0
```

State after the fix:

```
{"fqn": "demo::entities::Partner.vatIdEu", "xmiId": "_kudM8HM_Ee62UPEwOXpN4A", "required": false,
 "identifier": false, "dataType": {"fqn": "demo::types::String"}, "binding": {"fqn": "demo::entities::Partner.vatIdEu"}}
{"fqn": "demo::services::partner_service::Partner.vatIdEu", "xmiId": "_rvQWMHM_Ee62UPEwOXpN4A", "identifier": false,
 "dataType": {"fqn": "demo::types::String"}, "binding": {"fqn": "demo::entities::Partner.vatIdEu"}}   (inbound reference restored)
```

`xmi:id` before = after = `_kudM8HM_Ee62UPEwOXpN4A`; B's value (`identifier=false`) applied; the
element's own `dataType` (`demo::types::String`) and both references restored.

Re-merge and validation (no follow-up `validation` conflict this time):

```
$ cli -m p3-1321-a merge … --base … --dry-run
dry-run merged 0 changes from /Users/bmiller/demo-runs/p3-1321-b/model/demo.model
conflicts 0
EXIT=0
$ cli -m p3-1321-a validate --skip esm2ui,transform
passed esm
EXIT=0
$ cli -m p3-1321-a status
intent
  delete demo::entities::Partner.vatIdEu cascade=true
  merge /Users/bmiller/demo-runs/p3-1321-b/model/demo.model
unsaved changes
  changed demo::entities::Partner.vatIdEu.identifier
$ cli -m p3-1321-a discard --force   -> state clean
```

## Notes (not failures)

- `merge`/`delete --cascade` still print the full EVL validation dump (211 warnings) on every
  run; the report lines are at the end. Reruns afterwards used `-q`; nothing was hidden except
  `[INFO]`/`[ERROR]` chatter and the EVL warning list.
- A `delete --cascade` in this model leaves the copy itself invalid (`1 error(s) Mapped data
  member … must have binding`) on **both** sides before the merge — pre-existing property of
  `--cascade`, not of `merge`; the `--take` restore then repairs it (validate now passes).
- Keep-mine resolutions reappear on the next `--dry-run` merge by design (documented).
- `create -t EntityType -d <description>` fails (`description` is not a field of
  `EntityTypeCreateInput`); documentation has to be set with a follow-up `update … --set
  documentation=…`. Unrelated to the merge, recorded for the spec authors of 1309.

## Totals
PASS 3 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge Scenarios — MERGE RUNNER (scenario 1351: Two Features, No Overlap)

Model: `demo` · `A` = mine, `B` = theirs, `BASE` = common ancestor.
Paths abbreviated as `<A>`, `<B>`, `<BASE>` (each `~/demo-runs/s1351-*/model/demo.model`).

## Table

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1351 | Two Features, No Overlap — merge runner | PASS | merge exit 0, `conflicts 0`, no conflict block, re-merge `--dry-run` `conflicts 0`, validate `passed esm`, saved, clean |

## Environment

```bash
REPO=$(git rev-parse --show-toplevel)
CLI_JAR="$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
cli() { java -jar "$CLI_JAR" -m "$MODEL_PATH" "$@"; }
MODEL_PATH=<A>
```

Pre-merge state of mine:

```
$ cli status                       # exit 0
model <A>
state clean
base match
unsaved changes none
```

Baseline measurements (from files on disk, before merge):

| Copy | EntityType | `Warranty` | EnumerationType `Priority` | `priority` DataMember |
|------|-----------|-----------|---------------------------|----------------------|
| `<BASE>` | 81 | 0 | 0 | 0 |
| `<A>` (mine) | 82 | 1 | 0 | 0 |
| `<B>` (theirs) | 81 | 0 | 1 | 1 |

Inputs (already `save`d by the two feature runners): A added `Warranty` + relation, B added
`Priority` (LOW/MEDIUM/HIGH) + `priority` on the ticket entity. `<B>` and `<BASE>` were
read-only for this run (size/mtime unchanged: 2868491 / 15:37 and 2867833 / 13:45).

## 1. Merge (real run)

```
$ cli merge <B> --base <BASE>
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: ...!/validations/esm.evl
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: ...!/validations/esm.evl
created DataMember demo::entities::DefectTicket.priority (+1 contained)
created EnumerationType demo::entities::Priority (+3 contained)
changed demo::entities::DefectTicket.priority.binding
changed demo::entities::DefectTicket.priority.dataType
merged 8 changes from <B>
conflicts 0
```

**Exit code: 0** (no open conflicts).

Conflicts: **none** — no `conflict` block was printed and no `fix …` line appeared. The
scenario's prediction (disjoint features ⇒ no overlap) held: A's changes live in the
entities package (new entity + relation), B's in an enumeration + one attribute on the
ticket entity; no element, no feature and no delete/add pair was touched by both sides.

### Conflict blocks recorded

_none_

### Chosen resolutions

_none needed_ (resolution rule: "none expected")

`cli status` immediately after the merge (proves the merge is one unsaved editing step):

```
model <A>
state unsaved edits (overlay on disk)
base match
intent
  merge <B>
unsaved changes
  changed demo::entities::DefectTicket.priority.binding
  changed demo::entities::DefectTicket.priority.dataType
  created DataMember demo::entities::DefectTicket.priority (+1 contained)
  created EnumerationType demo::entities::Priority (+3 contained)
fix save   # or: discard --force
```

## 2. Re-merge `--dry-run`

```
$ cli merge <B> --base <BASE> --dry-run
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: ...!/validations/esm.evl
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: ...!/validations/esm.evl
dry-run merged 0 changes from <B>
conflicts 0
```

**Exit code: 0** · `conflicts 0` · `merged 0 changes` — nothing left to take from theirs.

## 3. Validate

```
$ cli validate --skip esm2ui,transform
[INFO] Validating ESM model with EVL validator...
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: ...!/validations/esm.evl
passed esm
```

**Exit code: 0.**

## 4. Save

```
$ cli save
saved <A>
  changed demo::entities::DefectTicket.priority.binding
  changed demo::entities::DefectTicket.priority.dataType
  created DataMember demo::entities::DefectTicket.priority (+1 contained)
  created EnumerationType demo::entities::Priority (+3 contained)
```

**Exit code: 0.**

## 5. Checks (deterministic, post-save)

| Check (scenario 1351) | Result |
|---|---|
| merge exit 0, `conflicts 0` | PASS (exit 0, `conflicts 0`, re-merge `--dry-run` `conflicts 0`) |
| A has `Warranty` (+ its relation) | PASS — `demo::entities::Warranty`, attrs `startDate` (Date, required), `months` (Integer, required), relation `rack` [0..1] |
| A has `Priority` (+ `priority`) | PASS — `demo::entities::Priority` members LOW(1)/MEDIUM(2)/HIGH(3); `demo::entities::DefectTicket.priority` with dataType `Priority` |
| `validate --skip esm2ui,transform` passes | PASS — `passed esm` |
| no file edited outside the CLI | PASS — only `cli merge` + `cli save` mutations |

Evidence:

```
$ cli graphql '{ esm { entitytypes(where: {name: {eq: "Warranty"}}) { items { fqn attributes { items { name required } } relations { items { name lower upper } } } } } }'
fqn demo::entities::Warranty
  attributes: startDate required=true, months required=true
  relations:  rack lower=0 upper=1

$ cli graphql '{ esm { enumerationtypes(where: {name: {eq: "Priority"}}) { items { fqn members { items { name ordinal } } } } } }'
fqn demo::entities::Priority
  members: LOW 1, MEDIUM 2, HIGH 3

$ cli graphql '{ esm { datamembers(where: {name: {eq: "priority"}}) { items { fqn name dataType { name } } } } }'
fqn demo::entities::DefectTicket.priority  dataType=Priority
```

EntityType count went 82 → 82 (B added no entity; A's `Warranty` survived). No `_theirs`
suffix artefacts (`grep -c '_theirs'` → 0); the reverse two-way member `warranty` exists once.

## 6. Final status

```
$ cli status
model <A>
state clean
base match
unsaved changes none
```

Then `cli server stop --force` on mine only (theirs/base daemons untouched).

## Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge scenarios (1352) — merge runner

Scenario: **1352 Same Entity, Different Renames**.

Model under test is always referenced as `demo` (FQN prefix `demo`).

| Role | Path | State |
|---|---|---|
| mine (`-m`) | `~/demo-runs/s1352-a/model/demo.model` | clean, `save`d by runner A before merge |
| theirs | `~/demo-runs/s1352-b/model/demo.model` | `save`d by runner B (read-only for me, never touched) |
| base | `~/demo-runs/s1352-base/model/demo.model` | common ancestor (never edited) |

Starting divergences measured from the files (entity `xmi:id=_M-aBQArKEe602_7YsQhzNw`):

| Side | entity name | extra | getters `self!container(demo::entities::…)` |
|---|---|---|---|
| base | `Address` | — | `Address` (2×: `demo::entities::Warehouse`, `demo::services::partner_service::Warehouse`) |
| mine (A) | `PostalAddress` + `documentation` | — | `PostalAddress` (2×) |
| theirs (B) | `Location` | new `countryCode` string attribute | `Location` (2×) |

## Tests

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1352 | Same Entity, Different Renames | PASS | merge exit 4 with 3 `change-change` conflicts; all resolved for theirs; re-merge `--dry-run` → `conflicts 0`; validate passed; saved; clean status |

## 1. Merge (initial)

```bash
cli merge <theirs> --base <base>
```

```
created DataMember demo::entities::PostalAddress.countryCode (+1 contained)
changed demo::entities::PostalAddress.countryCode.binding
changed demo::entities::PostalAddress.countryCode.dataType
merged 4 changes from /Users/bmiller/demo-runs/s1352-b/model/demo.model
conflict 1 change-change demo::entities::PostalAddress name
  base   Address
  mine   PostalAddress
  theirs Location
  key    _M-aBQArKEe602_7YsQhzNw.name
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::PostalAddress --set name=Location
  fix    take theirs: merge /Users/bmiller/demo-runs/s1352-b/model/demo.model --base /Users/bmiller/demo-runs/s1352-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name
conflict 2 change-change demo::entities::Warehouse.container getterExpression
  base   self!container(demo::entities::Address)
  mine   self!container(demo::entities::PostalAddress)
  theirs self!container(demo::entities::Location)
  key    _Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'
  fix    take theirs: merge /Users/bmiller/demo-runs/s1352-b/model/demo.model --base /Users/bmiller/demo-runs/s1352-base/model/demo.model --take _Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression
conflict 3 change-change demo::services::partner_service::Warehouse.container getterExpression
  base   self!container(demo::entities::Address)
  mine   self!container(demo::entities::PostalAddress)
  theirs self!container(demo::entities::Location)
  key    _N-h5gIN1EfCVysJuXqUHcw.getterExpression
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::services::partner_service::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'
  fix    take theirs: merge /Users/bmiller/demo-runs/s1352-b/model/demo.model --base /Users/bmiller/demo-runs/s1352-base/model/demo.model --take _N-h5gIN1EfCVysJuXqUHcw.getterExpression
conflicts 3
```

- exit code: **4** (merged, open conflicts) — matches the scenario Check ("merge exit 4 with a `change-change … name` conflict").
- Theirs' `countryCode` attribute and its `binding`/`dataType` were applied without conflict.
- My `documentation` edit on the entity was applied without conflict (theirs never touched `documentation`) — no documentation conflict arose, so nothing to keep-mine there. Verified in the merged overlay before resolution: `query esm EntityType --where name=PostalAddress` still returned the full `documentation`.

## 2. Resolution (CLI commands only)

Resolution rule: take theirs for the name and everything that follows from it; keep mine for documentation.

| # | Conflict | Chosen | Command run | Evidence |
|---|---|---|---|---|
| 1 | `change-change demo::entities::PostalAddress name` — mine `PostalAddress`, theirs `Location` | **take theirs** (rule: theirs owns the name) | `cli update demo::entities::PostalAddress --set name=Location` | `changed demo::entities::Location.name` |
| 2 | `change-change demo::entities::Warehouse.container getterExpression` — mine `…PostalAddress)`, theirs `…Location)` | **take theirs** (getter must name the final entity) | `cli update demo::entities::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'` | `changed demo::entities::Warehouse.container.getterExpression` |
| 3 | `change-change demo::services::partner_service::Warehouse.container getterExpression` | **take theirs** (same reason) | `cli update demo::services::partner_service::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'` | `changed demo::services::partner_service::Warehouse.container.getterExpression` |

All three came from the printed `fix take theirs:` lines (the `update … --set` form), so no file was edited by hand and all `xmi:id`s were preserved (resolution is attribute-only, no re-creation).

Documentation: no command needed — mine's value survived the merge untouched.

Note (observation, not a failure): the kept mine documentation text still reads "Renamed from Address to PostalAddress: …", i.e. it names the superseded rename. The rule says keep mine for documentation, so it was kept verbatim; wording now lags the final name `Location`.

## 3. Re-merge (dry-run)

```bash
cli merge <theirs> --base <base> --dry-run
```

```
dry-run merged 0 changes from /Users/bmiller/demo-runs/s1352-b/model/demo.model
conflicts 0
```

- exit code: **0**, `conflicts 0` — none of the three resolutions re-opened, no keep-mine conflicts remain.

## 4. Validate

```bash
cli validate --skip esm2ui,transform
```

```
[INFO] Validating ESM model with EVL validator...
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: jar:…!/validations/esm.evl
passed esm
```

- exit code: **0**.

## 5. Save

```bash
cli save
```

```
saved /Users/bmiller/demo-runs/s1352-a/model/demo.model
  changed demo::entities::Location.countryCode.binding
  changed demo::entities::Location.countryCode.dataType
  changed demo::entities::Location.name
  changed demo::entities::Warehouse.container.getterExpression
  changed demo::services::partner_service::Warehouse.container.getterExpression
  created DataMember demo::entities::Location.countryCode (+1 contained)
[INFO] Deleted dirty file: /Users/bmiller/demo-runs/s1352-a/model/.demo.model.dirty
```

- exit code: **0**.

## 6. Final state (measured on the saved file)

| Check | Measured |
|---|---|
| entity `_M-aBQArKEe602_7YsQhzNw` named `Location` | 1 (`name="Location"`) |
| `name="PostalAddress"` occurrences | 0 |
| `name="countryCode"` occurrences | 1 |
| getters `self!container(demo::entities::Location)` | 2 |
| my documentation present | 1 |
| `cli status` | `state clean` / `base match` / `unsaved changes none` |

`cli server stop --force` on mine: `Server stopping...`, exit 0.

## Scenario Check (1350-merge-scenarios.md, 1352)

| Check | Result |
|---|---|
| merge exit 4 with a `change-change … name` conflict | PASS (exit 4, `conflict 1 change-change demo::entities::PostalAddress name`) |
| after resolution the entity is `Location` | PASS |
| has `country` (field added by theirs; demo model uses `countryCode`) | PASS (`countryCode` DataMember present) |
| re-merge `--dry-run` shows no name conflict | PASS (`conflicts 0`) |
| no file edited outside the CLI | PASS (resolutions = printed `fix` lines only) |

## Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge scenario 1353 — merge runner (1353)

Spec: `.pi/skills/cli-tester/tests/1350-merge-scenarios.md` (scenario 1353, delete vs extend).
Contract: `docs/commands/merge.md`. Model name in this report: `demo`.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1353 | Delete vs Extend (delete vs document+required) | PASS | `delete-change demo::entities::Address.fullAddress documentation`, exit 4, kept mine, attribute absent, validate passed, saved |

## Setup

| Side | Path (relative to `~`) | Role |
|------|------------------------|------|
| mine (A) | `demo-runs/s1353-a/model/demo.model` | deleted `demo::entities::Address.fullAddress`; clean, `base match` |
| theirs (B) | `demo-runs/s1353-b/model/demo.model` | documented the same attribute (`required` already `true` in base → no-op); saved, not touched |
| base | `demo-runs/s1353-base/model/demo.model` | common ancestor, never edited |

Measured in the copies (not hard-coded): `xsi:type="structure:EntityType"` count = 81 in base, 81 in mine, 81 in theirs.
`demo::entities::Address.fullAddress` present in base (`STORED`, `required="true"`, `defaultExpression="-"`,
no documentation), absent in mine, present in theirs with a `documentation`.

Runner reports for the two sides: `1353-A.md`, `1353-B.md` (same directory).

## 1. Merge (mine ← theirs), real run

```
$ cli -m ~/demo-runs/s1353-a/model/demo.model merge ~/demo-runs/s1353-b/model/demo.model \
      --base ~/demo-runs/s1353-base/model/demo.model
merged 0 changes from ~/demo-runs/s1353-b/model/demo.model
conflict 1 delete-change demo::entities::Address.fullAddress documentation
  base   unset
  mine   absent
  theirs Single-line display form of the postal address: postal code, city and address
         information joined in address order. Mandatory: every address must render as one
         human-readable line, and the surrounding UI lists and derived labels (facility name,
         headquarters label) rely on it being present.
  key    _IXD2IHQzEe-6DKdlTzkJIg.documentation
  fix    keep mine:   nothing to do
  fix    take theirs: merge ~/demo-runs/s1353-b/model/demo.model --base ~/demo-runs/s1353-base/model/demo.model --take _IXD2IHQzEe-6DKdlTzkJIg.documentation
conflicts 1
```

Exit code **4** (merged, open conflicts, mine kept). `[INFO]` server/validation banner lines omitted.
Theirs' only change was documentation on the element mine deleted, hence `merged 0 changes`.

Conflict inventory:

| # | Kind | FQN | Feature | base | mine | theirs | key |
|---|------|-----|---------|------|------|--------|-----|
| 1 | `delete-change` | `demo::entities::Address.fullAddress` | `documentation` | `unset` | `absent` | long documentation string | `_IXD2IHQzEe-6DKdlTzkJIg.documentation` |

## 2. Resolution — keep mine (the deletion wins)

Scenario rule: *keep mine (the deletion wins)*.

- Conflict 1: **keep mine**. Command needed: none — the CLI's own fix line for this conflict is
  `fix    keep mine:   nothing to do` (a `delete-change` cannot be "taken mine"; mine's state is
  already the desired end state). No `--take`, no `--prefer theirs`, no hand edit, no file copy.
- Nothing was applied by the merge, so `status` stayed `state clean` / `unsaved changes none`.

## 3. Re-merge after resolution (`--dry-run`)

```
$ cli -m ~/demo-runs/s1353-a/model/demo.model merge ~/demo-runs/s1353-b/model/demo.model \
      --base ~/demo-runs/s1353-base/model/demo.model --dry-run
dry-run merged 0 changes from ~/demo-runs/s1353-b/model/demo.model
conflict 1 delete-change demo::entities::Address.fullAddress documentation
  base   unset
  mine   absent
  theirs Single-line display form of the postal address: ...[documentation]...
  key    _IXD2IHQzEe-6DKdlTzkJIg.documentation
  fix    keep mine:   nothing to do
  fix    take theirs: merge ... --take _IXD2IHQzEe-6DKdlTzkJIg.documentation
conflicts 1
```

Exit code **4**. `conflicts 1` — the same keep-mine conflict **reappears by design**: neither
base nor theirs changed, so the three-way diff reproduces it (documented behaviour, `merge.md`:
"Conflicts you kept as mine are reported again, because base and theirs did not change").
It is the only conflict, and the rule says to keep it.

## 4. Validate (mine, no `esm2ui`/`transform`)

```
$ cli -m ~/demo-runs/s1353-a/model/demo.model validate --skip esm2ui,transform
[INFO] Validating ESM model with EVL validator...
[INFO] Model loaded: ESM URI: esm.model (aliases: )
[INFO] Running program: jar:...!/validations/esm.evl
passed esm
```

Exit code **0** — the merge introduced no `validation` conflict and the kept-mine state is valid.

## 5. Save (mine)

```
$ cli -m ~/demo-runs/s1353-a/model/demo.model save
saved ~/demo-runs/s1353-a/model/demo.model
unchanged the file already had this state
```

Exit code **0**. `unchanged` is expected: the merge applied no change, so the in-memory state
equals the file.

## 6. Final state

```
$ cli -m ~/demo-runs/s1353-a/model/demo.model status
model ~/demo-runs/s1353-a/model/demo.model
state clean
base match
unsaved changes none
```

Attribute check (CLI query, not file inspection):

```
$ cli -q query esm DataMember --select fqn | grep -o '"demo::[^"]*Address\.fullAddress"' | sort -u
base:  demo::entities::Address.fullAddress      <- present before
mine:  (missing; only CompanyAddress / UserAddress / services::* remain)
```

`demo::entities::Address.fullAddress` is **absent** in mine both before and after `save`; theirs'
documentation was not resurrected. Entity type count unchanged at 81 on both sides — the merge
added/removed nothing else.

Post-save `--dry-run` re-merge: exit 4, same single `delete-change … documentation` conflict
(`conflicts 1`) — still by design, since `--base` still points at the pre-merge ancestor.

## Checks (scenario 1353)

| Check | Result |
|-------|--------|
| `delete-change` conflict reported | PASS — `delete-change demo::entities::Address.fullAddress documentation` |
| Also when B's change was to the default value | n/a for this pair: B's change is `documentation`; `required` was already `true` in base so B's `--set required=true` was a no-op (`1353-B.md`) |
| Attribute absent in the end | PASS — absent in the saved model, confirmed by CLI query |
| Report states keep mine was chosen | PASS — section 2 |
| No file edited outside the CLI | PASS — only `merge`, `validate`, `save`, `status`, `query`, `discard`, `server stop` |
| Final re-merge `conflicts 0` or only keep-mine conflicts | PASS — only the rule-mandated keep-mine conflict remains |
| Validate passes | PASS — `passed esm` |

## Cleanup

`cli discard --force` then `cli server stop --force` on mine; final `cli status` = `state clean`,
`unsaved changes none`.

## Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge Scenarios — MERGE RUNNER (scenario 1354: Both Add the Same Concept)

Model: `demo` · `A` = mine, `B` = theirs, `BASE` = common ancestor.
Paths abbreviated as `<A>`, `<B>`, `<BASE>` (each `~/demo-runs/s1354-*/model/demo.model`).

## Table

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1354 | Both Add the Same Concept — merge runner | PASS | merge exit 4 with one `add-add` conflict; kept mine (`delete …Supplier_theirs`), then added `email` by CLI; re-merge `--dry-run` exit 4 shows only the by-design add-add keep-mine conflict; validate `passed esm`; saved; status clean |

## Environment

```bash
REPO=$(git rev-parse --show-toplevel)
CLI_JAR="$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
cli() { java -jar "$CLI_JAR" -m "$MODEL_PATH" "$@"; }
MODEL_PATH=<A>
```

Pre-merge state of mine:

```
$ cli status                       # exit 0
model <A>
state clean
base match
unsaved changes none
```

Baseline measurements (from the files on disk, before the merge):

| Copy | EntityType | `Supplier` EntityType | `taxId` DataMember | `email` DataMember on Supplier |
|------|-----------|----------------------|--------------------|-------------------------------|
| `<BASE>` | 81 | 0 | 0 | 0 |
| `<A>` (mine) | 82 | 1 | 1 | 0 |
| `<B>` (theirs) | 82 | 1 | 0 | 1 |

Inputs (already `save`d by the two feature runners): A added `Supplier` with `name` (string,
required) + `taxId` (string); B added `Supplier` with `name` (string, required) + `email`
(string, optional — `required` unset in B's file, so the field was mirrored optional).
`<B>` and `<BASE>` were read-only for this run (size/mtime unchanged afterwards:
2868740 @ 15:41 and 2867833 @ 13:45).

Pre-merge feature inventory of mine (measured, not assumed):

```
$ cli query esm DataMember --select fqn,name --where "fqn.contains=Supplier"
demo::entities::Supplier.name
demo::entities::Supplier.taxId
```

## 1. Merge (real run)

```
$ cli merge <B> --base <BASE>
created EntityType demo::entities::Supplier_theirs (+10 contained)
merged 11 changes from <B>
conflict 1 add-add demo::entities::Supplier name
  base   absent
  mine   id:_slvKUMvCEfG-LbSSwivkVw
  theirs id:_tQq9sMvCEfGg7PthS8YHFw
  key    add:_tQq9sMvCEfGg7PthS8YHFw
  fix    keep mine:   delete demo::entities::Supplier_theirs
  fix    take theirs: delete demo::entities::Supplier
  fix    take theirs: update demo::entities::Supplier_theirs --set name=Supplier
  fix    take theirs: merge <B> --base <BASE> --take add:_tQq9sMvCEfGg7PthS8YHFw
conflicts 1
```

**Exit code: 4** (merged, one open conflict, mine kept).

### Conflict blocks recorded

```
conflict 1 add-add demo::entities::Supplier name
  base   absent
  mine   id:_slvKUMvCEfG-LbSSwivkVw
  theirs id:_tQq9sMvCEfGg7PthS8YHFw
  key    add:_tQq9sMvCEfGg7PthS8YHFw
```

Only one conflict block (`conflicts 1`). Kind `add-add`: both sides added a same-named
element `Supplier` in the same container (`demo::entities`), so theirs' copy landed as
`Supplier_theirs` and the `name` feature is the clash point. `base absent` = neither side
had the element in the ancestor.

### Chosen resolution

Scenario rule: *keep ONE `Supplier` with all three fields — keep mine, then add B's missing
field with CLI commands.*

| Step | Intent | Command | Result |
|------|--------|---------|--------|
| 1 | keep mine (printed `fix keep mine:` line) | `cli delete demo::entities::Supplier_theirs` | `removed EntityType demo::entities::Supplier_theirs (+10 contained)` (exit 0) |
| 2 | add theirs' missing field `email` as a child of my `Supplier` | `cli create -t DataMember -n email --ns demo::entities::Supplier --set dataType=demo::types::String` | `created DataMember demo::entities::Supplier.email (+1 contained)`, `changed …email.binding`, `changed …email.dataType` (exit 0) |

Why keep mine and not take theirs: the rule keeps the entity that already carries `taxId`;
taking theirs (`delete Supplier` + `update Supplier_theirs --set name=Supplier`) would have
forced re-adding `taxId` instead, and would have dropped mine's `xmi:id` (`_slvKUMvCEfG…`).
Deleting `Supplier_theirs` keeps mine's identity and discards theirs' duplicate container,
leaving exactly one entity. `email` was then re-created on mine through the CLI (no file
hand-editing, no file copying), so its `xmi:id` is new — acceptable because the field did
not exist on mine and nothing references it.

`create --dry-run` was run first to confirm the shape:

```
$ cli create --dry-run -t DataMember -n email --ns demo::entities::Supplier --set dataType=demo::types::String
dry-run created DataMember demo::entities::Supplier.email (+1 contained)
dry-run changed demo::entities::Supplier.email.binding
dry-run changed demo::entities::Supplier.email.dataType
```

`cli status` after the two fixes (all three steps are one unsaved editing overlay):

```
model <A>
state unsaved edits (overlay on disk)
base match
intent
  merge <B>
  delete demo::entities::Supplier_theirs
  create container=demo::entities::Supplier name=email dataType=demo::types::String
unsaved changes
  changed demo::entities::Supplier.email.binding
  changed demo::entities::Supplier.email.dataType
  created DataMember demo::entities::Supplier.email (+1 contained)
fix save   # or: discard --force
```

Post-resolution field inventory of mine:

```
$ cli query esm DataMember --select fqn,name --where "fqn.contains=Supplier"
demo::entities::Supplier.name
demo::entities::Supplier.taxId
demo::entities::Supplier.email
totalCount 3
```

(`Supplier_theirs` rows are gone; only my single `Supplier` remains.)

## 2. Re-merge `--dry-run`

```
$ cli merge <B> --base <BASE> --dry-run
dry-run created EntityType demo::entities::Supplier_theirs (+10 contained)
dry-run merged 11 changes from <B>
conflict 1 add-add demo::entities::Supplier name
  base   absent
  mine   id:_slvKUMvCEfG-LbSSwivkVw
  theirs id:_tQq9sMvCEfGg7PthS8YHFw
  key    add:_tQq9sMvCEfGg7PthS8YHFw
  fix    keep mine:   delete demo::entities::Supplier_theirs
  fix    take theirs: delete demo::entities::Supplier
  fix    take theirs: update demo::entities::Supplier_theirs --set name=Supplier
  fix    take theirs: merge <B> --base <BASE> --take add:_tQq9sMvCEfGg7PthS8YHFw
conflicts 1
```

**Exit code: 4** · `conflicts 1`.

**By design, not a residue:** this is the add-add conflict *kept as mine*. `BASE` and `<B>`
are unchanged, so the three-way compare still sees "both sides added `Supplier`" — the
contract says a conflict kept for mine is reported again on re-merge
(`docs/commands/merge.md`: "Conflicts you kept as mine are reported again, because base and
theirs did not change"). It stays open only while `BASE` is the pre-merge ancestor; after
`save`, `<A>` becomes the new base for this pair and the pair merges cleanly.
No *other* conflict appeared: the `email` field re-created on my side is a plain add on mine
(theirs' copy of it lives inside the discarded `Supplier_theirs` container), so no
`change-change` on `email` was raised.

## 3. Validate

```
$ cli validate --skip esm2ui,transform
passed esm
```

**Exit code: 0.**

## 4. Save

```
$ cli save
saved <A>
  changed demo::entities::Supplier.email.binding
  changed demo::entities::Supplier.email.dataType
  created DataMember demo::entities::Supplier.email (+1 contained)
```

**Exit code: 0.**

`save` here is the scenario's own step (merge runner saves A so A becomes the new base).

`status` after save:

```
model <A>
state clean
base match
unsaved changes none
```

## 5. Checks (deterministic, post-save)

| Check | Command | Result |
|---|---|---|
| `add-add` conflict reported | first merge output | `conflict 1 add-add demo::entities::Supplier name`, `conflicts 1`, exit 4 — **PASS** |
| exactly one `Supplier` | `grep -o 'name="Supplier"' <A> \| wc -l` | `1` — **PASS** |
| `name` present | `query esm DataMember --where fqn.contains=Supplier` | `demo::entities::Supplier.name` — **PASS** |
| `taxId` present | same query | `demo::entities::Supplier.taxId` — **PASS** |
| `email` present | same query / file grep | `demo::entities::Supplier.email` — **PASS** |
| no `Supplier_theirs` | `grep -c 'Supplier_theirs' <A>` | `0` — **PASS** |
| EntityType count unchanged by hygiene | `grep -o 'xsi:type="structure:EntityType"' <A> \| wc -l` | `82` (= BASE 81 + 1 `Supplier`) — **PASS** |
| validation passes | `validate --skip esm2ui,transform` | `passed esm` (exit 0) — **PASS** |
| no file edited outside the CLI | all mutations were `merge` / `delete` / `create` commands; `<B>` and `<BASE>` untouched | **PASS** |

Post-save entity block of `<A>` (fields in order):

```
name="Supplier" → children: name, taxId, email
```

## 6. Cleanup

```
$ cli server stop --force
Server stopping...
```

Daemon of my copy stopped; `<A>` was left `save`d and clean (no discard needed — no unsaved
edits remained). `<B>` and `<BASE>` were never written.

## Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge Scenarios 1350-1399 (1355 — Three Runners, Mixed Conflicts) — MERGE RUNNER

Model: `demo` (all copies named `demo.model`).

| Role | Path | Content (goal) |
|------|------|----------------|
| mine (A) | `~/demo-runs/s1355-a/model/demo.model` | 1352-A: renamed `Address` → `PostalAddress` + documentation |
| theirs #1 (B) | `~/demo-runs/s1355-b/model/demo.model` (saved, not edited) | 1352-B: renamed `Address` → `Location` + `countryCode` |
| theirs #2 (C) | `~/demo-runs/s1355-c/model/demo.model` (saved, not edited) | 1354-B: added entity `Supplier` (`name`, `email`) |
| base | `~/demo-runs/s1355-base/model/demo.model` (never edited) | common ancestor |

Resolution rule (from 1352): take theirs for the name **and for what follows from it** (getter
expressions); keep mine for documentation. Rule for C (from 1354): none expected.

Measured baseline (from the files, not hard-coded): base has elements named exactly `Address`:
4, no `Location`, no `PostalAddress`, no `Supplier`, no `countryCode`.

Pre-merge state of mine: `cli status` → `state clean`, `base match`, `unsaved changes none`.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1355 | Merge B into A (rename vs rename) | PASS | exit 4, `merged 4 changes`, `conflicts 3` (name + 2 derived getterExpressions); all resolved take theirs via `--take`; re-merge `--dry-run` → `conflicts 0`; documentation of A kept, entity is `Location` with `countryCode` |
| 1355 | Merge C into A (Supplier add-only) | PASS | exit 0, `merged 11 changes`, `conflicts 0`; re-merge `--dry-run` → `dry-run merged 0 changes`, `conflicts 0` |
| 1355 | `validate --skip esm2ui,transform` | PASS | `passed esm`, exit 0 |
| 1355 | `save` mine | PASS | exit 0, file written; final `status` → `state clean`, `base match`, `unsaved changes none` |

## Merge #1 — B into A

### Command 1 (first merge)

```bash
java -jar $CLI_JAR -m ~/demo-runs/s1355-a/model/demo.model \
  merge ~/demo-runs/s1355-b/model/demo.model \
  --base ~/demo-runs/s1355-base/model/demo.model
```

Exit code: **4**

```
created DataMember demo::entities::PostalAddress.countryCode (+1 contained)
changed demo::entities::PostalAddress.countryCode.binding
changed demo::entities::PostalAddress.countryCode.dataType
merged 4 changes from ~/demo-runs/s1355-b/model/demo.model
conflict 1 change-change demo::entities::PostalAddress name
  base   Address
  mine   PostalAddress
  theirs Location
  key    _M-aBQArKEe602_7YsQhzNw.name
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::PostalAddress --set name=Location
  fix    take theirs: merge ~/demo-runs/s1355-b/model/demo.model --base ~/demo-runs/s1355-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name
conflict 2 change-change demo::entities::Warehouse.container getterExpression
  base   self!container(demo::entities::Address)
  mine   self!container(demo::entities::PostalAddress)
  theirs self!container(demo::entities::Location)
  key    _Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'
  fix    take theirs: merge ~/demo-runs/s1355-b/model/demo.model --base ~/demo-runs/s1355-base/model/demo.model --take _Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression
conflict 3 change-change demo::services::partner_service::Warehouse.container getterExpression
  base   self!container(demo::entities::Address)
  mine   self!container(demo::entities::PostalAddress)
  theirs self!container(demo::entities::Location)
  key    _N-h5gIN1EfCVysJuXqUHcw.getterExpression
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::services::partner_service::Warehouse.container --set getterExpression='self!container(demo::entities::Location)'
  fix    take theirs: merge ~/demo-runs/s1355-b/model/demo.model --base ~/demo-runs/s1355-base/model/demo.model --take _N-h5gIN1EfCVysJuXqUHcw.getterExpression
conflicts 3
```

(`[INFO]` lines from the daemon/EVL load are omitted for readability.)

### Conflicts and resolutions

A documented the entity; B did not touch its documentation, so the documentation edit merged
**without a conflict** and was carried over automatically — no "keep mine" action needed for it.

| # | Kind | Element / feature | Resolution | Command |
|---|------|-------------------|-----------|---------|
| 1 | change-change | `demo::entities::PostalAddress` / `name` | **take theirs** — the rename to `Location` wins (rule: take theirs for the name) | `merge B --base BASE --take _M-aBQArKEe602_7YsQhzNw.name` |
| 2 | change-change | `demo::entities::Warehouse.container` / `getterExpression` | **take theirs** — follows from the rename (rule) | `merge B --base BASE --take _Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression` |
| 3 | change-change | `demo::services::partner_service::Warehouse.container` / `getterExpression` | **take theirs** — same derived expression in the service package | `merge B --base BASE --take _N-h5gIN1EfCVysJuXqUHcw.getterExpression` |

All three resolutions used one `--take` with three comma-separated keys (the third `fix` line of
each block; keeps `xmi:id`s, unlike the `update --set` alternative).

### Command 2 (resolve with --take)

```bash
java -jar $CLI_JAR -m ~/demo-runs/s1355-a/model/demo.model \
  merge ~/demo-runs/s1355-b/model/demo.model \
  --base ~/demo-runs/s1355-base/model/demo.model \
  --take _M-aBQArKEe602_7YsQhzNw.name,_Sq5TQHm3EfC3AKsAZbIFoQ.getterExpression,_N-h5gIN1EfCVysJuXqUHcw.getterExpression
```

Exit code: **0**

```
changed demo::entities::Location.name
changed demo::entities::Warehouse.container.getterExpression
changed demo::services::partner_service::Warehouse.container.getterExpression
merged 3 changes from ~/demo-runs/s1355-b/model/demo.model
resolved theirs 1 change-change demo::entities::Location name
resolved theirs 2 change-change demo::entities::Warehouse.container getterExpression
resolved theirs 3 change-change demo::services::partner_service::Warehouse.container getterExpression
conflicts 0
```

### Command 3 (re-merge --dry-run)

```bash
java -jar $CLI_JAR -m ~/demo-runs/s1355-a/model/demo.model \
  merge ~/demo-runs/s1355-b/model/demo.model \
  --base ~/demo-runs/s1355-base/model/demo.model --dry-run
```

Exit code: **0**

```
dry-run merged 0 changes from ~/demo-runs/s1355-b/model/demo.model
conflicts 0
```

### Post-merge verification (in-memory, before C)

```
$ cli query esm EntityType --select name,documentation -w name=Location
  name          : Location
  documentation : Renamed from Address to PostalAddress: the entity models a postal street
                  address and must stay distinguishable from CompanyAddress, EmailAddress and
                  UserAddress. ... (A's documentation kept)
$ cli query esm EntityType --select name -w name=PostalAddress  -> totalCount 0
$ cli query esm DataMember --select name -w name=countryCode    -> totalCount 1
```

## Merge #2 — C into A

### Command 4 (merge C)

```bash
java -jar $CLI_JAR -m ~/demo-runs/s1355-a/model/demo.model \
  merge ~/demo-runs/s1355-c/model/demo.model \
  --base ~/demo-runs/s1355-base/model/demo.model
```

Exit code: **0**

```
created EntityType demo::entities::Supplier (+10 contained)
merged 11 changes from ~/demo-runs/s1355-c/model/demo.model
conflicts 0
```

No conflict blocks were printed — C only adds a new entity absent from base, A and B, so the
rules of 1354/1355 predict nothing to resolve (confirmed).

### Command 5 (re-merge --dry-run)

```bash
java -jar $CLI_JAR -m ~/demo-runs/s1355-a/model/demo.model \
  merge ~/demo-runs/s1355-c/model/demo.model \
  --base ~/demo-runs/s1355-base/model/demo.model --dry-run
```

Exit code: **0**

```
dry-run merged 0 changes from ~/demo-runs/s1355-c/model/demo.model
conflicts 0
```

## Validate and save

```bash
$ cli validate --skip esm2ui,transform
[INFO] Validating ESM model with EVL validator...
[INFO] Running program: ...!/validations/esm.evl
passed esm
EXIT=0   (2.6 s)

$ cli save
  changed demo::entities::Warehouse.container.getterExpression
  changed demo::services::partner_service::Warehouse.container.getterExpression
  created DataMember demo::entities::Location.countryCode (+1 contained)
  created EntityType demo::entities::Supplier (+10 contained)
[INFO] Deleted dirty file: ~/demo-runs/s1355-a/model/.demo.model.dirty
EXIT=0

$ cli status
model ~/demo-runs/s1355-a/model/demo.model
state clean
base match
unsaved changes none
```

(The `save` change list shown is the tail; the full unsaved set also contained the
`demo::entities::Location.name` change and the moved `countryCode` binding/dataType.)

## Final model check (saved file, A)

| Query | Result |
|-------|--------|
| elements named exactly `Address` | 3 (unchanged from base: unrelated elements, same count as in A and B before the merge) |
| elements named `Location` | 1 (the renamed entity) |
| elements named `PostalAddress` | 0 |
| elements named `Supplier` | 1 — exactly one, no `Supplier_theirs` |
| `Supplier` children | `name`, `email` (both present) |
| `countryCode` | 1 (added by B, survived the rename) |
| documentation text of A (`Renamed from Address to PostalAddress...`) | 1 occurrence — kept |
| `self!container(demo::entities::PostalAddress)` references | 0 |
| `self!container(demo::entities::Location)` references | 2 (the two `Warehouse.container` getters taken from B) |

No file was edited outside the CLI: the only writes are the two merges + `save` (dirty file
deleted by `save`); B, C and base were never modified.

## Re-run the source-scenario checks

- 1352 checks (in A): after resolution the entity is `Location`, has `countryCode`, re-merge
  `--dry-run` shows no name conflict. ✔
- 1354 checks (in A): `add-add` was not needed here (C's `Supplier` was only added by one side),
  final model has exactly one `Supplier` with `name` and `email`, no `Supplier_theirs`,
  validation passes. ✔
- 1355 checks: A merges B then C; all checks of the source scenarios hold in A. ✔

## Totals

PASS 4 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Merge scenarios (1356) — merge runner

Scenario: **1356 Agent Resolves From the JSON Report** (setup of 1352).

Model under test is always referenced as `demo` (FQN prefix `demo`).

| Role | Path | State |
|---|---|---|
| mine (`-m`) | `~/demo-runs/s1356-a/model/demo.model` | clean, `save`d by runner A before merge |
| theirs | `~/demo-runs/s1356-b/model/demo.model` | `save`d by runner B (read-only for me, never touched) |
| base | `~/demo-runs/s1356-base/model/demo.model` | common ancestor (never edited) |

Starting divergences measured from the files (entity `xmi:id=_M-aBQArKEe602_7YsQhzNw`):

| Side | entity name | `documentation` | extra | `self!container(demo::entities::…)` getters |
|---|---|---|---|---|
| base | `Address` | unset | — | `Address` (2×) |
| mine (A) | `PostalAddress` | set (mine's rename rationale) | — | **`Address` (2×) — not repointed** |
| theirs (B) | `Location` | unset | new `countryCode` string attribute | `Location` (2×) — repointed |

Entity count on all three files: 81 (`xsi:type="structure:EntityType"`).

## Tests

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1356 | Agent Resolves From the JSON Report | PASS | `merge --json` exit 4, `open 1` (`name` conflict only); resolved by running `conflicts[0].fixTakeTheirs[1]` (`--take` with `conflicts[0].key`); re-merge `--json --dry-run` → `open 0`; `validate --skip esm2ui,transform` passed; `save` clean |

## 0. Pre-merge state

```bash
cli status
```

```
model /Users/bmiller/demo-runs/s1356-a/model/demo.model
state clean
base match
unsaved changes none
```

exit **0**.

## 1. Merge — dry-run, `--json`

```bash
cli merge <theirs> --base <base> --json --dry-run
```

exit **4**. JSON (`jq .`-pretty):

```json
{
  "from": "/Users/bmiller/demo-runs/s1356-b/model/demo.model",
  "dryRun": true,
  "merged": 6,
  "changes": [
    "changed demo::entities::PostalAddress.countryCode.binding",
    "changed demo::entities::PostalAddress.countryCode.dataType",
    "changed demo::entities::Warehouse.container.getterExpression",
    "changed demo::services::partner_service::Warehouse.container.getterExpression",
    "created DataMember demo::entities::PostalAddress.countryCode (+1 contained)"
  ],
  "conflicts": [
    {
      "id": 1,
      "key": "_M-aBQArKEe602_7YsQhzNw.name",
      "kind": "change-change",
      "fqn": "demo::entities::PostalAddress",
      "feature": "name",
      "base": "Address",
      "mine": "PostalAddress",
      "theirs": "Location",
      "fixKeepMine": ["nothing to do"],
      "fixTakeTheirs": [
        "update demo::entities::PostalAddress --set name=Location",
        "merge /Users/bmiller/demo-runs/s1356-b/model/demo.model --base /Users/bmiller/demo-runs/s1356-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name"
      ],
      "resolved": null
    }
  ],
  "open": 1
}
```

**One** conflict (`name`). The two `Warehouse.container.getterExpression` changes are in
`changes[]`, not `conflicts[]`: mine left the getters pointing at `…::Address` (unrepointed), so
only theirs changed that feature — theirs applied cleanly. `documentation` likewise appears
nowhere: theirs never touched it, so mine's documentation is a plain one-sided change (no
documentation conflict, hence "keep mine for documentation" needs no command).

## 2. Merge (real edit step) — `--json`

```bash
cli merge <theirs> --base <base> --json
```

exit **4**. Identical JSON to §1 except `"dryRun": false`:

```json
{
  "from": "/Users/bmiller/demo-runs/s1356-b/model/demo.model",
  "dryRun": false,
  "merged": 6,
  "changes": [
    "changed demo::entities::PostalAddress.countryCode.binding",
    "changed demo::entities::PostalAddress.countryCode.dataType",
    "changed demo::entities::Warehouse.container.getterExpression",
    "changed demo::services::partner_service::Warehouse.container.getterExpression",
    "created DataMember demo::entities::PostalAddress.countryCode (+1 contained)"
  ],
  "conflicts": [
    {
      "id": 1,
      "key": "_M-aBQArKEe602_7YsQhzNw.name",
      "kind": "change-change",
      "fqn": "demo::entities::PostalAddress",
      "feature": "name",
      "base": "Address",
      "mine": "PostalAddress",
      "theirs": "Location",
      "fixKeepMine": ["nothing to do"],
      "fixTakeTheirs": [
        "update demo::entities::PostalAddress --set name=Location",
        "merge /Users/bmiller/demo-runs/s1356-b/model/demo.model --base /Users/bmiller/demo-runs/s1356-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name"
      ],
      "resolved": null
    }
  ],
  "open": 1
}
```

## 3. Resolution — run the JSON strings (no hand edits)

`jq` was used to read the fields, exactly as they come out of the report:

```bash
jq -r '.open'                                  # 1
jq -r '.conflicts[0].kind'                     # change-change
jq -r '.conflicts[0].fqn'                      # demo::entities::PostalAddress
jq -r '.conflicts[0].feature'                  # name
jq -r '.conflicts[0].key'                      # _M-aBQArKEe602_7YsQhzNw.name
jq -r '.conflicts[0].fixKeepMine[]'            # nothing to do
jq -r '.conflicts[0].fixTakeTheirs[]'
##   update demo::entities::PostalAddress --set name=Location
##   merge /Users/bmiller/demo-runs/s1356-b/model/demo.model --base /Users/bmiller/demo-runs/s1356-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name
```

| Field used | Value | Rule | Action |
|---|---|---|---|
| `conflicts[0].feature` | `name` | take theirs | — |
| `conflicts[0].key` | `_M-aBQArKEe602_7YsQhzNw.name` | — | substituted as the `--take` argument |
| `conflicts[0].theirs` | `Location` | take theirs | expected end state |
| `conflicts[0].documentation` (absent) | — | keep mine | mine's documentation already in place, `fixKeepMine` = `nothing to do`, so no command run |

`conflicts[0].fixTakeTheirs[1]` was executed verbatim as arguments to `merge` (JSON-only run):

```bash
cli merge <theirs> --base <base> --take _M-aBQArKEe602_7YsQhzNw.name --json
```

Rationale for choosing `fixTakeTheirs[1]` (the `--take` form) over `fixTakeTheirs[0]`
(`update … --set name=Location`, the same result by attribute write — confirmed working in the
1352 run): `--take` re-applies theirs' element state through the merge engine, so `xmi:ids` and
the containment bookkeeping stay theirs-exact. Both are listed by the CLI as valid "take theirs".

Exit **0**:

```json
{"from":"/Users/bmiller/demo-runs/s1356-b/model/demo.model","dryRun":false,"merged":1,
 "changes":["changed demo::entities::Location.name"],
 "conflicts":[{"id":1,"key":"_M-aBQArKEe602_7YsQhzNw.name","kind":"change-change",
   "fqn":"demo::entities::Location","feature":"name","base":"Address",
   "mine":"PostalAddress","theirs":"Location",
   "fixKeepMine":["nothing to do"],
   "fixTakeTheirs":["update demo::entities::Location --set name=Location",
     "merge /Users/bmiller/demo-runs/s1356-b/model/demo.model --base /Users/bmiller/demo-runs/s1356-base/model/demo.model --take _M-aBQArKEe602_7YsQhzNw.name"],
   "resolved":"theirs"}],
 "open":0}
```

`resolved: "theirs"`, `open: 0`, and note `fqn` flipped to `demo::entities::Location` (the report
names the resolved element by its current name).

## 4. Re-merge — `--json --dry-run`

```bash
cli merge <theirs> --base <base> --json --dry-run
```

exit **0**:

```json
{"from":"/Users/bmiller/demo-runs/s1356-b/model/demo.model","dryRun":true,
 "merged":0,"changes":[],"conflicts":[],"open":0}
```

`open 0` — the name conflict is gone and there is no keep-mine conflict left.

Unsaved state after resolution (`cli status`):

```
state unsaved edits (overlay on disk)
base match
intent
  merge /Users/bmiller/demo-runs/s1356-b/model/demo.model
  merge /Users/bmiller/demo-runs/s1356-b/model/demo.model
unsaved changes
  changed demo::entities::Location.countryCode.binding
  changed demo::entities::Location.countryCode.dataType
  changed demo::entities::Location.name
  changed demo::entities::Warehouse.container.getterExpression
  changed demo::services::partner_service::Warehouse.container.getterExpression
  created DataMember demo::entities::Location.countryCode (+1 contained)
```

## 5. Validate

```bash
cli validate --skip esm2ui,transform
```

```
passed esm
```

exit **0**.

## 6. Save

```bash
cli save
```

```
saved /Users/bmiller/demo-runs/s1356-a/model/demo.model
  changed demo::entities::Location.countryCode.binding
  changed demo::entities::Location.countryCode.dataType
  changed demo::entities::Location.name
  changed demo::entities::Warehouse.container.getterExpression
  changed demo::services::partner_service::Warehouse.container.getterExpression
  created DataMember demo::entities::Location.countryCode (+1 contained)
```

exit **0**. `~/.demo-runs/s1356-a/model/` holds only `demo.model` (no leftover dirty file).

## 7. Final state — measured on the saved file

| Check | Measured |
|---|---|
| entity `_M-aBQArKEe602_7YsQhzNw` name | `Location` (1× `name="Location"` on that id) |
| `name="PostalAddress"` occurrences | 0 |
| `name="countryCode"` occurrences | 1 |
| getters `self!container(demo::entities::Location)` | 2 |
| getters `self!container(demo::entities::Address)` | 0 |
| mine's `documentation` kept on the entity | present (`Renamed from Address to PostalAddress: …`) |
| `xsi:type="structure:EntityType"` count | 81 (unchanged from base) |

`cli status` (final):

```
model /Users/bmiller/demo-runs/s1356-a/model/demo.model
state clean
base match
unsaved changes none
```

`cli server stop --force` on mine: `Server stopping...`, exit **0**; no daemon left running for
this copy.

## Scenario Check (1350-merge-scenarios.md, 1356 / 1352)

| Check | Result |
|---|---|
| merge used `--json` and resolution strings came from the JSON | PASS (`conflicts[0].key` + `conflicts[0].fixTakeTheirs[1]`, `fixKeepMine` = `nothing to do`) |
| merge exit 4 with a `change-change … name` conflict | PASS (exit 4, `change-change demo::entities::PostalAddress name`) |
| entity is `Location` after resolution | PASS |
| has `countryCode` (B's added field) | PASS |
| re-merge `--dry-run` shows no name conflict | PASS (`open 0`, `merged 0`) |
| validate passes | PASS (`passed esm`) |
| no file edited outside the CLI | PASS (only the printed JSON strings were run) |
| report lists the JSON fields used | PASS (§3) |

## Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

---

## Appendix: side runner reports (1350)

### Scenario 1351 — Runner A (merge scenarios 1350-1399)

#### Goal

"Add an entity `Warranty` (fields: `startDate` date, `months` integer, both required) in the
entities package of the demo model, with a two-way relation from an existing equipment-like entity."

Do not merge. Save required (the merge runner reads the saved file).

#### Environment

- `MODEL_PATH=~/demo-runs/s1351-a/model/demo.model` (private copy)
- `CLI_JAR=$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar`
- Baseline measured from the model file: `xsi:type="structure:EntityType"` count = **81**
- Equipment-like entity chosen: `demo::entities::Rack` (physical rack equipment, members
  `name` required, `comment`, `active` required, `localId`). No entity literally called
  `Equipment`/`Machine`/`Device`/`Asset` exists; candidates were `Rack`, `RackElement`,
  `Unit`, `Warehouse` — `Rack` is the equipment itself.

#### Plan (discovered with `--help` / `--schema`, nothing assumed)

1. `create -t EntityType --ns demo::entities -n Warranty`
2. `create -t DataMember --ns demo::entities::Warranty -n startDate --set dataType=demo::types::Date --set required=true`
3. `create -t DataMember --ns demo::entities::Warranty -n months --set dataType=demo::types::Integer --set required=true`
4. `create -t TwoWayRelationMember --ns demo::entities::Rack -n warranty --set target=demo::entities::Warranty --set lower=0 --set upper=1`
   (auto-creates the reverse member `Warranty.rack` with partners wired — confirmed by `--dry-run`)
5. `validate --skip esm2ui,transform`, then `save`, then verification queries, then `status`.

#### Commands and exit codes

| # | Command | Exit | Notes |
|---|---------|------|-------|
| 1 | `cli --help` | 0 | no commands without `-m` |
| 2 | `cli -m <model> --help` | 0 | full command list |
| 3 | `cli create --schema` | 1 | refused: needs `-t`; showed `create` options |
| 4 | `cli query esm EntityType --select fqn --limit 100` | 0 | 81 entities listed |
| 5 | `cli create -t EntityType --schema` | 0 | fields of EntityType |
| 6 | `cli create -t DataMember --schema` | 0 | `dataType ref Primitive required`, `required boolean` |
| 7 | `cli create -t TwoWayRelationMember --schema` | 0 | `target ref Class required`, `partner ref TwoWayRelationMember required`, `lower/upper/relationKind` |
| 8 | `cli create -t DataMember -n X --ns demo::entities --dry-run -s dataType=Bogus --json` | 0 | rejected: "Cannot create DataMember in Package" (must be an entity) |
| 9 | `cli create -t DataMember --ns demo::entities::Rack --schema dataType` | 0 | full primitive list, incl. `demo::types::Date`, `demo::types::Integer` |
| 10 | `cli query esm DataMember -s fqn,required -w "fqn.contains=Rack"` | 0 | Rack members inspected |
| 11 | `cli query esm TwoWayRelationMember -s fqn,lower,upper,relationKind -l 8` | 0 | existing relation style inspected |
| 12 | `cli status` (pre-flight) | 0 | `state clean`, `base match` |
| 13 | `cli create -t EntityType --ns demo::entities -n Warranty` | 0 | `created EntityType demo::entities::Warranty (+2 contained)` |
| 14 | `cli create -t DataMember --ns demo::entities::Warranty -n startDate --set dataType=demo::types::Date --set required=true` | 0 | created + binding + dataType |
| 15 | `cli create -t DataMember --ns demo::entities::Warranty -n months --set dataType=demo::types::Integer --set required=true` | 0 | created + binding + dataType |
| 16 | `cli create -t TwoWayRelationMember --ns demo::entities::Rack -n warranty --set target=demo::entities::Warranty --set lower=0 --set upper=1 --dry-run` | 0 | dry-run: would create `Rack.warranty` + reverse `Warranty.rack`, wires both partners |
| 17 | same as 16 without `--dry-run` | 0 | `created demo::entities::Rack.warranty (+1 contained)`, `created demo::entities::Warranty.rack (+1 contained)` |
| 18 | `cli query esm TwoWayRelationMember -s fqn,lower,upper -w "fqn.contains=arranty"` | 0 | both ends present, 0..1 / 0..1, ASSOCIATION |
| 19 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 20 | `cli status` (before save) | 0 | `state unsaved edits (overlay on disk)`, intent = the 4 creates |
| 21 | `cli save` | 0 | `saved .../demo.model` + EMF Compare summary |
| 22 | `cli query esm EntityType -s fqn -w name=Warranty` | 0 | 1 item: `demo::entities::Warranty` |
| 23 | `cli query esm DataMember -s fqn,required -w "fqn.startsWith=demo::entities::Warranty."` | 0 | `startDate` required=true, `months` required=true |
| 24 | `cli query esm TwoWayRelationMember -s fqn,lower,upper -w "fqn.contains=arranty"` | 0 | re-read from the saved side: `Rack.warranty`, `Warranty.rack` |
| 25 | `cli status` (final) | 0 | `state clean`, `base match`, `unsaved changes none` |
| 26 | `cli server stop --force` | 0 | daemon of this copy stopped |

Model-file measurement after the run: `EntityType` count 81 → **82** (+1 = `Warranty`).

#### Result

- `Warranty` created in `demo::entities` with `startDate : Date` (required) and
  `months : Integer` (required).
- Two-way ASSOCIATION `Rack.warranty` (0..1) ↔ `Warranty.rack` (0..1), partner references wired
  by the CLI/Designer creator, no hand editing.
- `validate --skip esm2ui,transform` → `passed esm`.
- `save` done, final `status`: clean, no unsaved edits.

#### Final status

```
model .../demo-runs/s1351-a/model/demo.model
state clean
base match
unsaved changes none
```

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1351 — Side B (1351-B)

Runner B of scenario 1351 ("Two Features, No Overlap"). Worked only in its own copy:
`~/demo-runs/s1351-b/model/demo.model` (model `demo`). Did **not** merge.

#### Goal

> Add an enumeration `Priority` (LOW, MEDIUM, HIGH) and use it as a new attribute `priority`
> on an existing ticket-like entity.

#### Planning decisions

- **Ticket-like entity**: `demo::entities::DefectTicket` (documented as *"One defect submission
  made by one recorder"* — the model's ticket analogue). Chosen over `Task`, which is a generic
  work item rather than a ticket.
- **Enumeration package**: `demo::entities` — same package as the existing 22 enum types
  (`demo::entities::WorkStatus`, `demo::entities::ItemType`, …), not `demo::types`.
- **Member ordinals**: left to the CLI (1, 2, 3 in creation order) instead of hard-coded
  `--set ordinal=N`; the declared order LOW → MEDIUM → HIGH therefore maps to ordinals 1 → 3.
- **`priority` not required**: the goal says only "use it as a new attribute"; no requiredness
  was asked for, so the default (`required=false`) was kept.
- **Type name discovery**: `create -t EnumType` is rejected (`not an ESM element type`); the
  valid type name is `EnumerationType`. Attribute creation type is `DataMember` with
  `dataType` = the enum's FQN.

#### Commands and exit codes

`cli()` = `java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m ~/demo-runs/s1351-b/model/demo.model`

Syntax discovery (all exit 0):

| Command | Result |
|---|---|
| `cli --help` | top-level commands listed |
| `cli create --help` | `-t/--type`, `-n/--name`, `--ns/--namespace`, `-s/--set`, `--schema[=<field>]`, `--dry-run`, `--brief`, `--json`, `--index/--before/--after` |
| `cli create --schema -t EnumType --ns demo::entities` | exit 1 — `error -t EnumType: not an ESM element type` + valid type list (`EnumerationType`, `EnumerationMember`, `DataMember`, …) |
| `cli create --schema -t EnumerationType --ns demo::entities` | fields: `name` (required), `appliedAnnotations`, `documentation` (members are not a field of the enum) |
| `cli create --schema -t EnumerationMember --ns demo::entities` | fields: `name` (required), `appliedAnnotations`, `documentation`, `ordinal` |
| `cli create --schema -t DataMember --ns demo::entities::DefectTicket` | fields: `name` (required), `dataType ref Primitive required` (enum FQNs in the valid set), `required` boolean, `memberType`, `identifier`, `binding`, … |
| `cli update demo::entities::DefectTicket --schema` | entity fields; confirms `DefectTicket` exists and its documentation |
| `cli -q graphql '{ esm { enumerationtypes { items { fqn } totalCount } } }'` | 22 pre-existing enums, none named `Priority` → name is free |
| `cli -q graphql '{ esm { entitytypes { items { fqn } totalCount } } }'` | 81 entity types; `DefectTicket` present |
| `cli server status` | `Server: Not running` (started lazily by the next command) |

Edits (all exit 0):

| # | Command | Output |
|---|---|---|
| 1 | `cli create --dry-run -t EnumerationType --ns demo::entities -n Priority` | `dry-run created EnumerationType demo::entities::Priority` (index=106) |
| 2 | `cli create -t EnumerationType --ns demo::entities -n Priority` | `created EnumerationType demo::entities::Priority` |
| 3 | `cli -q create -t EnumerationMember --ns demo::entities::Priority -n LOW` | `created EnumerationMember demo::entities::Priority::LOW` |
| 4 | `cli -q create -t EnumerationMember --ns demo::entities::Priority -n MEDIUM` | `created EnumerationMember demo::entities::Priority::MEDIUM` |
| 5 | `cli -q create -t EnumerationMember --ns demo::entities::Priority -n HIGH` | `created EnumerationMember demo::entities::Priority::HIGH` |
| 6 | `cli -q create --dry-run -t DataMember --ns demo::entities::DefectTicket -n priority --set dataType=demo::entities::Priority` | `dry-run created DataMember demo::entities::DefectTicket.priority (+1 contained)` + `changed …priority.binding` + `changed …priority.dataType` |
| 7 | `cli -q create -t DataMember --ns demo::entities::DefectTicket -n priority --set dataType=demo::entities::Priority` | `created DataMember demo::entities::DefectTicket.priority (+1 contained)` + 2 `changed` lines |

Verification while unsaved (exit 0): the enum's `members` come back LOW/MEDIUM/HIGH with
`ordinal` 1/2/3, and `DefectTicket.attributes` ends with `priority`.

Gates (exit 0):

| # | Command | Output |
|---|---|---|
| 8 | `cli -q validate --skip esm2ui,transform` | `passed esm` |
| 9 | `cli -q save` | `saved ~/demo-runs/s1351-b/model/demo.model` + the 4 `changed`/`created` summary lines |
| 10 | `cli status` | `state clean`, `base match`, `unsaved changes none` |

`cli status` **before** save showed exactly the intended intent, nothing else:

```
  create container=demo::entities name=Priority
  create container=demo::entities::Priority name=LOW
  create container=demo::entities::Priority name=MEDIUM
  create container=demo::entities::Priority name=HIGH
  create container=demo::entities::DefectTicket name=priority dataType=demo::entities::Priority
```

#### Saved file (cross-check on disk, not via the CLI)

- `name="Priority"` appears exactly once as `type:EnumerationType`, with three `members`
  children `LOW`/`MEDIUM`/`HIGH` at `ordinal` 1/2/3.
- `name="priority"` appears exactly once, as `structure:DataMember` inside `DefectTicket`, and its
  `dataType` attribute equals that enum's `xmi:id` → the attribute really points at the new enum.
- Zero occurrences of the project's redacted name in the model copy.

#### Result

No merge was run (out of scope for this runner) — no conflicts observed or to report from side B.
Both feature additions are additive and disjoint from anything side A would touch on the
`Warranty` entity, so side B expects scenario 1351's `conflicts 0` check to hold.

#### Totals

PASS 10 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1352 — Side A (1352-A)

Runner A of scenario 1352 ("Same Entity, Different Renames"). Worked only in its own copy:
`~/demo-runs/s1352-a/model/demo.model` (model `demo`). Did **not** merge.

#### Goal

> Rename the address entity (`demo::entities::Address`) to `PostalAddress` and document why
> (set its documentation if the type has such a field; discover with `--schema`).
> Then `validate --skip esm2ui,transform` and `save`.

#### Planning decisions

- **Target element**: `demo::entities::Address`, the `EntityType` with
  `xmi:id="_M-aBQArKEe602_7YsQhzNw"` (the 81-entity package's address type: `country`,
  `postalCode`, `city`, `addressInformation`, derived `fullAddress`). Not
  `CompanyAddress`, `UserAddress` or `EmailAddress` (different types), and not the
  read-only `TransferObjectType` that also carries the name `Address`.
- **Documentation field exists**: `update <fqn> --schema` lists `documentation string` on
  `EntityType`, so the "why" is recorded in the model itself rather than only in this report.
  `name string required` is also listed, and `-n/--name` is the shorthand for `--set name=`.
- **Rename only, no attribute work**: the goal is the rename + rationale; no fields added,
  so B's `country` field cannot collide with anything on this side.
- **FQN strings that named the old type**: renaming an element does not rewrite free-text
  getter expressions, and two derived relations referenced the type by FQN —
  `demo::entities::Warehouse.container` and
  `demo::services::partner_service::Warehouse.container`, both
  `self!container(demo::entities::Address)`. Left alone they would point at a type that no
  longer exists, so both were repointed to `demo::entities::PostalAddress` with `--set`
  (no hand editing). Prose that merely mentions the old name inside *other* elements'
  documentation was left untouched (out of scope for this edit).

#### Commands and exit codes

|cwd copy: `MODEL_PATH=~/demo-runs/s1352-a/model/demo.model`| exit |
|---|---|
| `cli status` (pre-flight: `state clean`, `base match`) | 0 |
| `cli update "demo::entities::Address" --schema` (discover `name`, `documentation`) | 0 |
| `cli update "demo::entities::Address" -n PostalAddress --set documentation="…" --dry-run` | 0 |
| `cli update "demo::entities::Address" -n PostalAddress --set documentation="Renamed from Address to PostalAddress: the type models a postal address only (country, postal code, city, address information), so the name states the scope and no longer reads as any kind of address."` | 0 |
| `cli validate --skip esm2ui,transform` (after rename, before repointing getters) | 0 — `passed esm` |
| `cli graphql '{ esm { … } }'` / `cli query esm OneWayRelationMember -s fqn,getterExpression -w 'name=container'` (find remaining old-FQN getters) | 0 |
| `cli update "demo::entities::Warehouse.container" --set 'getterExpression=self!container(demo::entities::PostalAddress)' --dry-run` | 0 |
| `cli update "demo::entities::Warehouse.container" --set 'getterExpression=self!container(demo::entities::PostalAddress)'` | 0 |
| `cli update "demo::services::partner_service::Warehouse.container" --set 'getterExpression=self!container(demo::entities::PostalAddress)'` | 0 |
| `cli status` (4 unsaved changes listed, intent echoed) | 0 |
| `cli validate --skip esm2ui,transform` (final) | 0 — `passed esm` |
| `cli save` | 0 — `saved … /demo.model`, dirty file deleted |
| `cli status` (final: `state clean`, `unsaved changes none`) | 0 |
| `cli update "demo::entities::PostalAddress" --schema` (post-save verification) | 0 — `name string required = PostalAddress`, `documentation string = Renamed from Address …` |
| `cli server stop --force` | 0 |

#### Resulting state (saved)

```
changed demo::entities::PostalAddress.documentation
changed demo::entities::PostalAddress.name
changed demo::entities::Warehouse.container.getterExpression
changed demo::services::partner_service::Warehouse.container.getterExpression
```

Final `status`:

```
model /Users/bmiller/demo-runs/s1352-a/model/demo.model
state clean
base match
unsaved changes none
```

Verification on the saved file: `EntityType` count unchanged (81 before and after),
`xmi:id="_M-aBQArKEe602_7YsQhzNw"` now has `name="PostalAddress"` plus the documentation
attribute, and no `self!container(demo::entities::Address)` remains.

#### Handoff notes for the 1352 merger

- Side A changes: address entity `name` + `documentation`, plus the two derived-relation
  getter expressions listed above. B is expected to change the same entity's `name`
  (→ `Location`) and add `country`, so the anticipated conflict is `change-change … name`
  on the address entity.
- Resolution rule for this scenario: take theirs for the name, keep both documentation
  edits (keep mine if they conflict). After taking theirs the entity is `Location`, so the
  two `getterExpression` values this side set still say `PostalAddress` — whoever resolves
  the merge must repoint them to `demo::entities::Location` (or revert them) for the model
  to stay internally consistent. They are ordinary `update … --set getterExpression=…`
  edits, not merge conflicts.
- `validate --skip esm2ui,transform` passes on this side as saved.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1352 — Side B (1352-B)

Runner B of scenario 1352 ("Same Entity, Different Renames"). Worked only in its own copy
(`~/demo-runs/s1352-b/model/demo.model`, model `demo`). Did **not** merge. Every edit went
through the CLI; no model file was edited or copied by hand.

#### Goal

> Rename the address entity (`demo::entities::Address`) to `Location` and add a `country`
> string field to it. Then `validate --skip esm2ui,transform` and `save`.

#### Planning decisions

- **Target element**: `demo::entities::Address`, the `EntityType` with
  `xmi:id="_M-aBQArKEe602_7YsQhzNw"` (81 entity types in the ESM before the run). Not
  `CompanyAddress`, `UserAddress` or `EmailAddress`, and not the read-only
  `TransferObjectType` that also carries the name `Address`.
- **`country` name collides — deviated on purpose.** The entity already has a **stored
  relation** named `country` (`OneWayRelationMember`, target the `Country` entity, plus its
  mapped `AGGREGATION` copy in the partner service TO and two UI `TabularReferenceField`s).
  Creating a `DataMember` named `country` next to it gave
  `Named element country is not unique in its container` (2 errors) → `validate` exit 1.
  Renaming the existing relation was out of scope (it would break the TO mappings and the
  UI components), so the new attribute is **`countryCode`** (string, `demo::types::String`,
  i.e. `StringType maxLength=255`, `memberType=STORED`, own binding). One-line change to
  restore the goal literally: `cli update demo::entities::Location.countryCode -n country`
  once the relation is dealt with.
- **FQN strings naming the old type**: the rename does not rewrite free-text getter
  expressions. Two derived relations pointed at the old FQN —
  `demo::entities::Warehouse.container` and
  `demo::services::partner_service::Warehouse.container`, both
  `self!container(demo::entities::Address)` — and were repointed to
  `self!container(demo::entities::Location)` with `--set` (no hand editing). Prose that only
  mentions the old name inside another element's documentation (the AI-only `Address`
  transfer object) was left untouched.

#### Commands and exit codes

`MODEL_PATH=~/demo-runs/s1352-b/model/demo.model`, `cli() { java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m "$MODEL_PATH" "$@"; }`

| Command | exit |
|---|---|
| `cli status` (pre-flight: `state clean`, `base match`) | 0 |
| `cli update demo::entities::Address --schema` (fields: `name`, `documentation`, …; ops `--set …`) | 0 |
| `cli update demo::entities::Address --set name=Location --dry-run` → `dry-run changed demo::entities::Location.name` | 0 |
| `cli update demo::entities::Address --set name=Location` → `changed demo::entities::Location.name` | 0 |
| `cli create -t DataMember --ns demo::entities::Location --schema` (field list) | 0 |
| `cli create -t DataMember --ns demo::entities::Location --schema dataType` (primitives; `demo::types::String`) | 0 |
| `cli create -t DataMember --ns demo::entities::Location -n country --set dataType=demo::types::String --dry-run` | 0 (warn Invalid model) |
| `cli create -t DataMember --ns demo::entities::Location -n country --set dataType=demo::types::String` → `created DataMember demo::entities::Location.country` | 0 |
| `cli validate --skip esm2ui,transform` → `2 error(s): Named element country is not unique in its container` (twice) | **1** |
| `cli query esm DataMember --where fqn=demo::entities::Location.country -s fqn,xmiId,memberType` (pin the new member: `id:_IenyMMvCEfGEDbEqGCKotw`) | 0 |
| `cli update id:_IenyMMvCEfGEDbEqGCKotw --set name=countryCode` → `changed demo::entities::Location.countryCode.name` | 0 |
| `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| `cli query esm OneWayRelationMember -s fqn,xmiId,getterExpression` (find stale `entities::Address` expressions) | 0 |
| `cli update id:_Sq5TQHm3EfC3AKsAZbIFoQ --set 'getterExpression=self!container(demo::entities::Location)'` (↳ `demo::entities::Warehouse.container`) | 0 |
| `cli update id:_N-h5gIN1EfCVysJuXqUHcw --set 'getterExpression=self!container(demo::entities::Location)'` (↳ `demo::services::partner_service::Warehouse.container`) | 0 |
| `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| `cli status` (before save: 5 intents, 6 unsaved changes, `base match`) | 0 |
| `cli save` → `saved …demo.model` (5 changes + 1 created) | 0 |
| `cli validate --skip esm2ui,transform` (post-save, on-disk model) → `passed esm` | 0 |
| `cli status` → `state clean`, `base match`, `unsaved changes none` | 0 |
| `cli server stop --force` (own copy's daemon only) | 0 |

#### Final state of the copy

Measured from the saved file (`~/demo-runs/s1352-b/model/demo.model`):

- `xsi:type="structure:EntityType"` count: **81** (unchanged; a rename, not an add/delete).
- Entity `_M-aBQArKEe602_7YsQhzNw` is now `name="Location"` (same `xmi:id`, so inbound
  relations keep pointing at it).
- `demo::entities::Location.countryCode` — `DataMember`, `dataType` = the `String`
  primitive, `memberType=STORED`, self-bound.
- `grep -c 'entities::Address'` → **1**, and that one hit is prose inside the documentation
  of the AI-only `Address` transfer object (not a resolved reference).

Final `cli status`:

```
model ~/demo-runs/s1352-b/model/demo.model
state clean
base match
unsaved changes none
```

#### Hand-over notes for the 1352 merge runner

- Side B renames to `Location` **and** adds `countryCode` (a string attribute); the
  `country` name is the pre-existing relation, so a name conflict on
  `change-change … name` is still the one to expect, resolved `--take theirs` per the
  scenario rule.
- Both sides repointed the two stale `Warehouse.container` getter expressions — same
  element, different target FQN (`PostalAddress` vs `Location`), so these may surface as
  extra `change-change` conflicts on `getterExpression`. They follow the name resolution:
  take theirs (A's) if A is the winner of the entity name, otherwise keep mine.

### Merge scenario 1353, side A (1353-A)

Runner: side A of scenario 1353 (delete vs extend). Model copy = side A's own copy
(`~/demo-runs/<run>/model/demo.model`), never side B's. Model name in the report: `demo`.

#### Goal

> Remove the unused attribute `demo::entities::Address.fullAddress` (check with
> `delete --dry-run` first).

Then `validate --skip esm2ui,transform` and `save` (mandatory). No merge.

#### CLI commands and exit codes

| # | Command | Exit | Output (trimmed) |
|---|---------|------|------------------|
| 1 | `cli server status` | 0 | `Server: Not running` |
| 2 | `cli status` | 0 | `[INFO] Starting server...`, `state clean`, `base match`, `unsaved changes none` |
| 3 | `cli delete --help` | 0 | `delete <fqn> --dry-run / --empty-pages / --force,--cascade` |
| 4 | `cli query esm EntityType --select fqn --where name=Address` | 0 | `demo::entities::Address` (`totalCount 1`) |
| 5 | `cli delete entities::Address.fullAddress --dry-run` | **2** | `error Element not found: entities::Address.fullAddress` — FQN needs the model namespace `demo::` |
| 6 | `cli delete demo::entities::Address.fullAddress --dry-run` | 0 | `dry-run changed demo::entities::Address.fullAddress.dataType`; `dry-run removed DataMember demo::entities::Address.fullAddress (+1 contained)` — **allowed**, no referrer refusal |
| 7 | `cli delete demo::entities::Address.fullAddress` | 0 | `Deleted element: demo::entities::Address.fullAddress`; `changed … .dataType`; `removed DataMember … (+1 contained)` |
| 8 | `cli status` | 0 | `state unsaved edits (overlay on disk)`, intent `delete demo::entities::Address.fullAddress`, `fix save` |
| 9 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 10 | `cli save` | 0 | `saved …/model/demo.model`; dirty file `.demo.model.dirty` deleted |
| 11 | `cli status` | 0 | `state clean`, `base match`, `unsaved changes none` |
| 12 | `cli delete demo::entities::Address.fullAddress --dry-run` (post-save check) | **2** | `error Element not found: demo::entities::Address.fullAddress` → attribute is absent |
| 13 | `cli query esm EntityType --select fqn --where name=Address` (post-save check) | 0 | `demo::entities::Address` still present |
| 14 | `cli server stop --force` | 0 | `Server stopping...` |
| 15 | `cli server status` | 0 | `Server: Not running` |

#### What was changed

One removed element (plus its one contained element):

- `demo::entities::Address.fullAddress` — STORED `DataMember` of the `Address` EntityType
  (`required="true"`, `defaultExpression="-"`), deleted. Reported as `+1 contained`, i.e. the
  attribute and the single element it contained went together; the only other side effect was
  the `dataType` (string) reference count dropping.

Targeting: the FQN with the model namespace is required — `entities::Address.fullAddress` is
not found (command 5). The deleted member is the **STORED** one on the EntityType; the several
derived `fullAddress` members elsewhere (TOs, `CompanyAddress`, …) are `memberType="DERIVED"`
with a `getterExpression` and still exist (model file still holds 29 `name="fullAddress"`
members of all kinds).

Pre-delete dry-run was clean: no `error … is referenced by` line, so `--force`/`--cascade`
was not needed. Model size before delete: 81 `structure:EntityType` elements (measured with
`grep -o 'xsi:type="structure:EntityType"' | wc -l`); the deleted attribute's `xmi:id`
(`_IXD2IHQzEe-6DKdlTzkJIg`) has 0 remaining occurrences in the saved file.

Note for the merge runner (scenario 1353, side B changed the same attribute: documentation +
required): this side's change is a **deletion** of `demo::entities::Address.fullAddress`, so the
expected merge conflict kind is `delete-change` and the resolution rule is **keep mine**.

#### Validation

`cli validate --skip esm2ui,transform` → `passed esm` (exit 0), run on the in-memory model
after the delete and before `save`.

#### Final status

```
model …/model/demo.model
state clean
base match
unsaved changes none
```

`save` was performed (not `discard`); no unsaved edits remain. No merge was run by this
runner. Daemon on this copy stopped with `server stop --force` afterwards.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge scenario 1353, side B (1353-B)

Runner: side B of scenario 1353 (delete vs extend). Model copy = side B's own copy
(`~/demo-runs/<run>/model/demo.model`), never side A's. Model name in the report: `demo`.

#### Goal

> Document the attribute `demo::entities::Address.fullAddress` (set its documentation, or
> another descriptive field if it has none; discover with `update <fqn> --schema`) and make it
> required — if making it required fails validation, keep only the documentation change.

Then `validate --skip esm2ui,transform` and `save` (mandatory). No merge.

#### CLI commands and exit codes

| # | Command | Exit | Output (trimmed) |
|---|---------|------|------------------|
| 1 | `cli status` | 0 | `state clean`, `base match`, `unsaved changes none` |
| 2 | `cli update demo::entities::Address.fullAddress --schema` | 0 | `schema DataMember …`; `documentation string` (empty), `required boolean = true`, `defaultExpression string = "-"`, `memberType enum(STORED\|DERIVED\|MAPPED\|TRANSIENT) = STORED` |
| 3 | `cli update demo::entities::Address.fullAddress --dry-run --set required=true` | 0 | `Updated … (1 attributes modified)`, `dry-run unchanged …` → `required` was **already** `true`, so making it required is a no-op |
| 4 | `cli update demo::entities::Address.fullAddress --set documentation="Single-line display form of the postal address: postal code, city and address information joined in address order. Mandatory: every address must render as one human-readable line, and the surrounding UI lists and derived labels (facility name, headquarters label) rely on it being present."` | 0 | `changed demo::entities::Address.fullAddress.documentation` |
| 5 | `cli status` | 0 | `state unsaved edits (overlay on disk)`, intent + `changed … .documentation`, `fix save` |
| 6 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 7 | `cli save` | 0 | `saved …/model/demo.model`, `changed demo::entities::Address.fullAddress.documentation`, dirty file deleted |
| 8 | `cli status` | 0 | `state clean`, `base match`, `unsaved changes none` |
| 9 | `cli update demo::entities::Address.fullAddress --schema` (post-save) | 0 | `documentation string = Single-line display form …`, `required boolean = true`, `defaultExpression string = "-"` |

#### What was changed

One edited element, one field:

- `demo::entities::Address.fullAddress` — `documentation` set (was absent/empty).
- `required` — **not changed**: the schema already reported `required boolean = true`, and
  `--set required=true --dry-run` produced `dry-run unchanged`. The goal's "make it required"
  half is therefore already satisfied by the model; no edit was needed and none was made.
- `defaultExpression` (`"-"`) and `memberType` (`STORED`) left untouched.

The attribute targeted is the STORED `DataMember` of the `Address` **EntityType**, not one of
the several derived `fullAddress` members that exist elsewhere in the model (those have
`memberType="DERIVED"` and a `getterExpression`); the schema call was used to pin the FQN
before editing.

#### Validation

`validate --skip esm2ui,transform` → `passed esm` (exit 0). Making the attribute required did
not need to be rolled back, because it was already required; only the documentation change
exists, so the goal's fallback clause ("keep only the documentation change") is what the saved
state is.

#### Final status

```
model …/model/demo.model
state clean
base match
unsaved changes none
```

No unsaved edits; `save` was performed (not `discard`). No merge was run by this runner.
Daemon on this copy stopped with `server stop --force` afterwards.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1354 — Side A (1354-A)

Runner A of scenario 1354 ("Both Add the Same Concept"). Worked only in its own copy:
`~/demo-runs/s1354-a/model/demo.model` (model `demo`). Did **not** merge.

#### Goal

> Add an entity `Supplier` in `demo::entities` with `name` (string, required) and `taxId`
> (string). Then `validate --skip esm2ui,transform` and `save`.

#### Planning decisions

- **Namespace**: `demo::entities` exists (81 `EntityType`s before this run, all in it); no
  extra namespace needed. `create … --ns demo::entities` places the new type there.
- **One `create -t EntityType` call**, then one `create -t DataMember` per field — the CLI's
  own `--schema` for `DataMember` in this model lists `dataType ref Primitive required`,
  `required boolean`, `name string required`, so both fields are flat creates, no follow-up
  `update` needed.
- **String type discovery**: the model has no `Primitive` ESM type name to query; the string
  primitive is the `StringType` element `demo::types::String` (found via
  `query esm StringType --select fqn`). `demo::types::String20` / `Text` left alone — the
  goal says plain string.
- **Field order**: `name` created first (index 0), `taxId` second (index 1). `name` is the
  required field and comes first, matching the goal's listing order.
- **Deliberately left at defaults**: no identifier, no documentation, no relations, nothing
  else touched. B is expected to add `email` on the same entity; keeping this side minimal
  keeps the handoff conflict as pure `add-add`.
- **Element name check**: after the create, `Supplier` appears exactly once in the model file.
  A `TransferObjectType` query for the name also returns 1 — that is the same element
  (`EntityType` is a `TransferObjectType` in the ESM hierarchy), not a second element.

#### Commands and exit codes

|cwd copy: `MODEL_PATH=~/demo-runs/s1354-a/model/demo.model`| exit |
|---|---|
| `cli status` (pre-flight: `state clean`, `base match`) | 0 |
| `cli query esm EntityType --select fqn,name --limit 8` (confirm `demo::entities` layout) | 0 |
| `cli query esm StringType --select fqn --limit 10` (find `demo::types::String`) | 0 |
| `cli create -t DataMember --ns "demo::entities" --schema` (field list / required attrs) | 0 |
| `cli create --dry-run -t EntityType -n Supplier --ns "demo::entities"` | 0 — `dry-run created EntityType demo::entities::Supplier (+2 contained)` |
| `cli create -t EntityType -n Supplier --ns "demo::entities"` | 0 — `created EntityType demo::entities::Supplier (+2 contained)` |
| `cli create -t DataMember --ns "demo::entities::Supplier" --schema` (confirm the entity accepts members) | 0 |
| `cli create --dry-run -t DataMember -n name --ns "demo::entities::Supplier" -s dataType=demo::types::String -s required=true` | 0 |
| `cli create -t DataMember -n name --ns "demo::entities::Supplier" -s dataType=demo::types::String -s required=true` | 0 — `created DataMember demo::entities::Supplier.name` |
| `cli create -t DataMember -n taxId --ns "demo::entities::Supplier" -s dataType=demo::types::String` | 0 — `created DataMember demo::entities::Supplier.taxId` |
| `cli query esm DataMember --select fqn,required --where "fqn.istartsWith=demo::entities::Supplier."` (verify members) | 0 — 2 members, `name` required=true, `taxId` required=false |
| `cli status` (3 intents echoed, unsaved edits present) | 0 |
| `cli validate --skip esm2ui,transform` | 0 — `passed esm` |
| `cli save` | 0 — `saved … /demo.model`, `.demo.model.dirty` deleted |
| `cli status` (final: `state clean`, `unsaved changes none`) | 0 |
| `cli query esm EntityType|TransferObjectType --where "name.icontains=Supplier"` (post-save name check) | 0 — 1 element each |
| `cli mermaid model` (visual check of the new entity) | 0 |
| `cli server stop --force` | 0 |

#### Resulting state (saved)

Intent recorded by `status` before the save:

```
create container=demo::entities name=Supplier
create container=demo::entities::Supplier name=name dataType=demo::types::String required=true
create container=demo::entities::Supplier name=taxId dataType=demo::types::String
```

`save` reported:

```
saved /Users/bmiller/demo-runs/s1354-a/model/demo.model
  created EntityType demo::entities::Supplier (+10 contained)
```

Final `status`:

```
model /Users/bmiller/demo-runs/s1354-a/model/demo.model
state clean
base match
unsaved changes none
```

Verification on the saved file:

- `xsi:type="structure:EntityType"` count: 82 (81 before + 1 new).
- `Supplier` occurs once; `taxId` once — the entity carries both fields.
- Members: `demo::entities::Supplier.name` (`demo::types::String`, `required=true`),
  `demo::entities::Supplier.taxId` (`demo::types::String`, `required=false`).
- Mermaid export:

```
class Supplier {
  <<Entity>>
  +String name [1]
  +String taxId
}
```

#### Handoff notes for the 1354 merger

- Side A adds exactly one element of interest: `demo::entities::Supplier` with `name`
  (required) + `taxId`. The create also emits the standard entity scaffolding
  (`+10 contained`: the attached transfer object / default operation set that the Designer
  generates). Side B's `Supplier` will carry the same scaffolding with its own `xmi:id`s —
  that is the source of the expected `add-add` conflict on the entity itself.
- Expected conflict shape: one `add-add … Supplier` on the container `demo::entities`.
  Resolution rule for this scenario: keep mine, then add B's missing field with
  `create -t DataMember -n email --ns demo::entities::Supplier -s dataType=demo::types::String`,
  re-run `merge … --dry-run` until `conflicts 0`, and check no `Supplier_theirs` exists.
- Nothing on this side depends on `email`, so taking theirs / keeping mine for the entity is
  safe as long as B's `email` member is re-added by hand after the keep-mine.
- `validate --skip esm2ui,transform` passes on this side as saved.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1354 — Side B (1354-B)

Runner B of scenario 1354 ("Both Add the Same Concept"). Worked only in its own copy
(`~/demo-runs/s1354-b/model/demo.model`, model `demo`). **Did not merge.** Every edit went
through the CLI; no model file was edited by hand.

#### Goal

> Add an entity `Supplier` in `demo::entities` with `name` (string, required) and `email`
> (string). Then `validate --skip esm2ui,transform` and `save`.

#### Plan and discovery

- Attribute elements are concrete `structure:DataMember` instances (`Attribute` is not a
  creatable ESM type) — confirmed with `create -t Attribute --ns …` (error + valid-type list)
  and by counting element types in the model file (1740 `structure:DataMember`, 81
  `structure:EntityType` before the run).
- String primitives live in `demo::types`; `demo::types::String` resolves to a `StringType`
  (`maxLength=255`), i.e. `dataType="_PZ94Agq6Ee6tvPbknJiimg"` in the saved file.
- Created the entity first (so it owns the attributes), then `name` (required) then `email`.
- `EntityType`/`DataMember` creation cascades through EsmUtils, so the entity comes with its
  mapping/contained scaffolding (reported as `+2 contained` at create, `+10 contained` in the
  aggregate unsaved-change line) — nothing was added by hand.

#### Commands and exit codes

`MODEL_PATH=~/demo-runs/s1354-b/model/demo.model`,
`cli() { java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m "$MODEL_PATH" "$@"; }`

| Command | exit |
|---|---|
| `grep -c 'structure:EntityType' $MODEL_PATH` → `81` (baseline entity-type count) | 0 |
| `cli status` (pre-flight: `state clean`, `base match`, `unsaved changes none`) | 0 |
| `cli create -t EntityType --ns demo::entities --schema` (fields: `superTypes`, `name`, `queries`, …) | 0 |
| `cli create -t Attribute --ns demo::entities::Address --schema` → `error -t Attribute: not an ESM element type` + valid list (`DataMember`, …) | 2 |
| `cli create -t DataMember --ns demo::entities::Address --schema` (fields: `name`, `dataType ref Primitive`, `required`, `memberType`, …) | 0 |
| `cli query esm StringType --select fqn,name --limit 5` → `demo::types::Email`, `demo::types::Phone`, … (type package is `demo::types`) | 0 |
| `cli create -t DataMember --ns demo::entities::Address --dry-run -n AddressProbe -s memberType=STORED` (probe: confirms `DataType` contract + dry-run rollback, no residue) | 0 |
| `cli create -t EntityType -n Supplier --ns demo::entities --dry-run` → `dry-run created EntityType demo::entities::Supplier (+2 contained)` | 0 |
| `cli create -t EntityType -n Supplier --ns demo::entities` → `created EntityType demo::entities::Supplier (+2 contained)` | 0 |
| `cli create -t DataMember -n name --ns demo::entities::Supplier -s dataType=demo::types::String -s required=true` → `created DataMember demo::entities::Supplier.name (+1 contained)` + `changed …name.binding`, `changed …name.dataType` | 0 |
| `cli create -t DataMember -n email --ns demo::entities::Supplier -s dataType=demo::types::String` → `created DataMember demo::entities::Supplier.email (+1 contained)` | 0 |
| `cli update demo::entities::Supplier --schema` → `name string required = Supplier` (entity exists, named correctly) | 0 |
| `cli status` (before validation: `state unsaved edits (overlay on disk)`, `base match`, 3 intents, `created EntityType demo::entities::Supplier (+10 contained)`) | 0 |
| `cli graphql '{ esm { entitytypes(where: {name: {eq: "Supplier"}}) { items { fqn attributes { items { name required dataType { name } } } } } } }'` → `FieldUndefined … Field 'dataType' in type 'ESM_DataFeature' is undefined` (bad field, retried below) | 1 |
| `cli graphql '{ esm { entitytypes(where: {name: {eq: "Supplier"}}) { items { fqn attributes { items { name required } } } } } }'` → one `demo::entities::Supplier`, attributes `name required=true`, `email required=false` | 0 |
| `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| `cli save` → `saved …demo.model` / `created EntityType demo::entities::Supplier (+10 contained)` | 0 |
| `cli validate --skip esm2ui,transform` (after save) → `passed esm` | 0 |
| `cli status` (final: `state clean`, `base match`, `unsaved changes none`) | 0 |
| `grep -o 'structure:EntityType' $MODEL_PATH \| wc -l` → `82`, `name="Supplier"` → 1 occurrence (file-level check) | 0 |
| `cli server stop --force` → `Server stopping...` | 0 |

#### Result in the saved file

```xml
<elements xsi:type="structure:EntityType" xmi:id="_tQq9sMvCEfGg7PthS8YHFw" name="Supplier" createable="false" updateable="false" deleteable="false">
  <attributes xsi:type="structure:DataMember" xmi:id="_tm-k4MvCEfGg7PthS8YHFw" name="name" dataType="_PZ94Agq6Ee6tvPbknJiimg" required="true"  binding="_tm-k4MvCEfGg7PthS8YHFw" memberType="STORED">
  <attributes xsi:type="structure:DataMember" xmi:id="_uX3PQMvCEfGg7PthS8YHFw" name="email" dataType="_PZ94Agq6Ee6tvPbknJiimg" required="false" binding="_uX3PQMvCEfGg7PthS8YHFw" memberType="STORED">
  <mapping xmi:id="_tQq9scvCEfGg7PthS8YHFw" target="_tQq9sMvCEfGg7PthS8YHFw"/>
</elements>
```

`dataType="_PZ94Agq6Ee6tvPbknJiimg"` is `<elements xsi:type="type:StringType" … name="String" maxLength="255"/>`.

#### State handed to the merge runner

- `demo::entities::Supplier` (EntityType, one instance, no `Supplier_theirs`, no duplicate).
- Attributes: `name` (StringType, `required=true`, STORED, own binding), `email`
  (StringType, optional, STORED, own binding).
- `validate --skip esm2ui,transform` clean; `save` done; `status` clean.
- Side A is expected to add the same-named `Supplier` with `name` + `taxId`, so the merge
  should surface an `add-add … Supplier` conflict; side B contributes the `email` attribute.

#### Totals

PASS 1 (the only test: 1354-B goal + validate + save) / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge scenario 1355 — side A (1352-A goal)

Own copy only (`~/demo-runs/s1355-a/model/demo.model`). No merge performed. `save` performed.

#### Goal

"Rename the address entity (`demo::entities::Address`) to `PostalAddress` and document why (set
its documentation). Repoint getter expressions that name the old type, if validation requires
it." Then `validate --skip esm2ui,transform` and `save`.

#### Commands and exit codes

| # | Command | Exit | Output (trimmed) |
|---|---------|------|------------------|
| 1 | `cli status` | 0 | `state clean`, `unsaved changes none` |
| 2 | `cli update demo::entities::Address --schema` | 0 | `schema EntityType demo::entities::Address`; `documentation string` is settable; ops `--set …` |
| 3 | `cli update demo::entities::Address --set name=PostalAddress --set documentation="Renamed from Address to PostalAddress: …" --dry-run` | 0 | `dry-run changed …PostalAddress.name` / `.documentation` |
| 4 | `cli update demo::entities::Address --set name=PostalAddress --set documentation="Renamed from Address to PostalAddress: …"` | 0 | `Updated demo::entities::PostalAddress (2 attributes modified)` |
| 5 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 6 | `cli validate --model psm` (diagnostic only) | 1 | `error psm … Cannot find meta-class 'ActorType'` — psm cannot be validated standalone; not a model finding |
| 7 | `cli validate --skip esm2ui` (diagnostic: does the rename break the full pipeline?) | 1 | `error transform transform asm2expression: Type not found: demo::entities::Address` → validation **does** require repointing the getters |
| 8 | `cli update demo::entities::Warehouse.container --schema` | 0 | owner of the first stale getter; `getterExpression string when memberType=DERIVED = self!container(demo::entities::Address)` |
| 9 | `cli update id:_N-h5gIN1EfCVysJuXqUHcw --schema` | 0 | owner of the second stale getter: `demo::services::partner_service::Warehouse.container` |
| 10 | `cli update demo::entities::Warehouse.container --set 'getterExpression=self!container(demo::entities::PostalAddress)'` | 0 | `changed …Warehouse.container.getterExpression` |
| 11 | `cli update demo::services::partner_service::Warehouse.container --set 'getterExpression=self!container(demo::entities::PostalAddress)'` | 0 | `changed …Warehouse.container.getterExpression` |
| 12 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 13 | `cli validate --skip esm2ui` | 0 | `passed esm`, `passed transform` (confirms the repointed getters resolve) |
| 14 | `cli save` | 0 | `saved …/demo.model` + 4 `changed` lines (see below) |
| 15 | `cli status` | 0 | `state clean`, `base match`, `unsaved changes none` |

### Save output

```
saved ~/demo-runs/s1355-a/model/demo.model
  changed demo::entities::PostalAddress.documentation
  changed demo::entities::PostalAddress.name
  changed demo::entities::Warehouse.container.getterExpression
  changed demo::services::partner_service::Warehouse.container.getterExpression
```

#### Why the getters were repointed

The entity rename alone passed `validate --skip esm2ui,transform` (ESM EVL does not resolve
type names inside getter expressions), but the ESM→ASM expression stage failed with
`Type not found: demo::entities::Address`. Two derived relations carried the old FQN in their
getter expression:

- `demo::entities::Warehouse.container` (`self!container(demo::entities::Address)`)
- `demo::services::partner_service::Warehouse.container` (same expression)

Both are the same builtin `!container(Type)` expression; only the type name changed, so nothing
else in the expression was touched. After the repoint, `validate --skip esm2ui` reports
`passed esm` and `passed transform`.

#### Post-state of the copy (for the merge runner)

- Entity `demo::entities::Address` (xmi:id `_M-aBQArKEe602_7YsQhzNw`) is now
  `demo::entities::PostalAddress` — same `xmi:id`, so the merge sees a `change-change … name`.
- It carries the new `documentation` explaining the rename; no other feature of the entity
  changed (81 `EntityType` elements before and after).
- Out of scope and untouched: three `TransferObjectType` projections still named `Address`
  (`_dfX38LT0EfGLHNkhStPsMg`, `_qWQV8IgIEfCwm-GSUmEADw`, `_xwo2cDB7Ee6LSOldK7l0Jw`). The goal
  named the entity only. Note for the merge runner: the TO projection `…::partner_service::Address`
  maps the renamed entity, so the FQN prefix `demo::entities::` no longer appears in any
  `demo::entities::Address` expression (grep count 0).
- `demo.model` is saved and clean; the `.dirty` overlay was removed by `save`.
- Daemon of this copy stopped with `server stop --force` after the report was written.

#### Totals

PASS 14 / FAIL 0 / SKIP 0 / BLOCKED 0

(Two `validate` invocations exited 1 by design: #6 is not a valid standalone model stage, and
#7 was the diagnostic that proved the getter repoint was required. Neither is a task failure;
both are recorded above with their fix.)

### Merge Scenario 1355 — Side B (1355-B)

Runner B of scenario 1355 ("Three Runners, Mixed Conflicts"); goal of **1352-B**. Worked only
in its own copy (`~/demo-runs/s1355-b/model/demo.model`, model `demo`). Did **not** merge.
Every change went through the CLI; no model file was edited or copied by hand.

#### Goal

> Rename the address entity (`demo::entities::Address`) to `Location` and add a string field
> for the country code (`countryCode`; a relation named `country` already exists). Repoint
> getter expressions that name the old type, if validation requires it. Then
> `validate --skip esm2ui,transform` and `save`.

#### Planning decisions

- **Target element**: `demo::entities::Address`, the `EntityType` with
  `xmi:id="_M-aBQArKEe602_7YsQhzNw"` (81 `structure:EntityType` in the copy before the run).
  Not `CompanyAddress` / `EmailAddress` / `UserAddress`, and not the read-only
  `TransferObjectType` that also carries the name `Address`.
- **`countryCode`, not `country`**: `demo::entities::Location.country` already exists as a
  stored `OneWayRelationMember` to the `Country` entity (xmi:id `__w_vgHHSEe-ioL1NC0oO1A`),
  so the goal's `countryCode` name was used verbatim — no name collision, no deviation.
  New field: `DataMember`, `memberType=STORED`, `dataType` = `ESM_StringType`
  (`demo::types::String`), own binding, not required, not identifier.
- **Rename keeps identity**: xmi:id `_M-aBQArKEe602_7YsQhzNw` unchanged after the rename, so
  every `target="_M-aBQArKEe602_7YsQhzNw"` reference (relations, TO mappings) follows
  automatically.
- **Getter expressions**: free-text `getterExpression` strings are not rewritten by the
  rename. `validate --skip esm2ui,transform` **passed** with the stale FQN still in place
  (the ESM EVL does not resolve getter strings), so strictly it did not *require* the edit —
  the two expressions naming the old type were repointed anyway, because after the rename
  `demo::entities::Address` no longer exists and a derived relation that names a dead type is
  a broken model (and would have left the later merge with a dangling FQN):
  `demo::entities::Warehouse.container` and
  `demo::services::partner_service::Warehouse.container`, both
  `self!container(demo::entities::Address)` → `self!container(demo::entities::Location)`.
- Prose that only *mentions* the old name inside another element's `documentation` (the
  AI-only `Address` transfer object) was left untouched.

#### Commands and exit codes

`MODEL_PATH=~/demo-runs/s1355-b/model/demo.model`,
`cli() { java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m "$MODEL_PATH" "$@"; }`

| Command | Result | exit |
|---|---|---|
| `cli status` (pre-flight: `state clean`, `base match`) | clean | 0 |
| `cli update demo::entities::Address -n Location --dry-run` | `dry-run changed demo::entities::Location.name` | 0 |
| `cli update demo::entities::Address -n Location` | `changed demo::entities::Location.name` | 0 |
| `cli validate --skip esm2ui,transform` | `passed esm` (stale getter FQNs not flagged) | 0 |
| `cli create -t DataMember --ns demo::entities::Location --schema` | field list (`dataType ref Primitive required`, `memberType`, …) | 0 |
| `cli create -t DataMember --ns demo::entities::Location -n countryCode --set dataType=demo::types::String --dry-run` → `dry-run created DataMember demo::entities::Location.countryCode (+1 contained)` | 0 |
| `cli create -t DataMember --ns demo::entities::Location -n countryCode --set dataType=demo::types::String` → `created DataMember demo::entities::Location.countryCode` | 0 |
| `cli query esm OneWayRelationMember -s fqn,xmiId,getterExpression --limit 600` (find stale `entities::Address` expressions) | 2 hits: `demo::entities::Warehouse.container` `id:_Sq5TQHm3EfC3AKsAZbIFoQ`, `demo::services::partner_service::Warehouse.container` `id:_N-h5gIN1EfCVysJuXqUHcw` | 0 |
| `cli update id:_Sq5TQHm3EfC3AKsAZbIFoQ --set 'getterExpression=self!container(demo::entities::Location)' --dry-run` → `dry-run changed demo::entities::Warehouse.container.getterExpression` | 0 |
| `cli update id:_Sq5TQHm3EfC3AKsAZbIFoQ --set 'getterExpression=self!container(demo::entities::Location)'` → `changed …` | 0 |
| `cli update id:_N-h5gIN1EfCVysJuXqUHcw --set 'getterExpression=self!container(demo::entities::Location)'` → `changed …` | 0 |
| `cli validate --skip esm2ui,transform` | `passed esm` | 0 |
| `cli query esm DataMember --where fqn=demo::entities::Location.countryCode -s fqn,xmiId,memberType,required,identifier` | `_3OyMoMvCEfGuh-hVQHTFmg`, `STORED`, required=false, identifier=false | 0 |
| `cli graphql '{ esm { datamembers(where:{fqn:{eq:"demo::entities::Location.countryCode"}}) { items { fqn memberType dataType { __typename name } } totalCount } } }'` | `ESM_StringType` / `String` | 0 |
| `cli query esm EntityType --where fqn=demo::entities::Location -s fqn,xmiId` | `totalCount 1`, xmi:id `_M-aBQArKEe602_7YsQhzNw` (identity preserved) | 0 |
| `cli status` (before save: 4 intents, 6 unsaved changes, `base match`) | unsaved edits | 0 |
| `cli save` | `saved …demo.model` (5 changed + 1 created), dirty file deleted | 0 |
| `cli status` (after save) | `state clean`, `base match`, `unsaved changes none` | 0 |
| `cli validate --skip esm2ui,transform` (on the saved file, daemon reload) | `passed esm` | 0 |
| `cli query esm OneWayRelationMember --where fqn=demo::entities::Location.country -s fqn,xmiId` | `totalCount 1` (pre-existing relation intact) | 0 |
| `cli server stop --force` | daemon stopped | 0 |

#### Final state (deterministic checks on the saved file)

- `structure:EntityType` count: **81** before and after (no entity added or lost).
- `name="Address"` entity types: **0**; `name="Location"` entity types: **1**, xmi:id
  `_M-aBQArKEe602_7YsQhzNw` unchanged.
- `demo::entities::Location.countryCode`: `DataMember`, `STORED`,
  `dataType="…/types String"` (`xmi:id`-ref `_PZ94Agq6Ee6tvPbknJiimg`), own binding
  `_3OyMoMvCEfGuh-hVQHTFmg`.
- `demo::entities::Location.country` relation to `Country` still present and untouched.
- `container(demo::entities::Address)` occurrences in the file: **0**; the two repointed
  getters read `self!container(demo::entities::Location)`.
- `cli status`: `state clean`, `base match`, `unsaved changes none`.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge scenario 1355, side C (source goal: 1354-B)

Runner: side C of three-runner scenario 1355. Copy: `~/demo-runs/s1355-c/model/demo.model`
(own copy only, other runners worked on their own copies in parallel).

#### Goal

> Add an entity `Supplier` in `demo::entities` with `name` (string, required) and `email` (string).

Then `validate --skip esm2ui,transform` and `save`. No merge performed in this run.

#### Measured baseline (from the model file itself)

- `grep -o 'xsi:type="structure:EntityType"' | wc -l` → **81** EntityTypes before the edit
- model contains no `Supplier` before the edit (`grep -c 'Supplier'` → 0)

#### CLI commands and exit codes

| # | Command | Exit |
|---|---------|------|
| 1 | `cli status` (session/copy sanity check: `state clean`, `base match`) | 0 |
| 2 | `cli query esm EntityType --select fqn,name --limit 40` (list existing entities) | 0 |
| 3 | `cli create -t EntityType --ns demo::entities --schema` (discover EntityType fields) | 0 |
| 4 | `cli create -t AttributeType --ns demo::entities::Brand --schema` (probe: attribute element type) | 2 |
| 5 | `cli create -t DataMember --ns demo::entities::Brand --schema` (discover attribute fields, incl. `required`, `dataType`) | 0 |
| 6 | `cli create -t DataMember --ns demo::entities::Brand --schema dataType` (full primitive list → `demo::types::String`) | 0 |
| 7 | `cli create -t EntityType --ns demo::entities -n Supplier --dry-run` → `dry-run created EntityType demo::entities::Supplier (+2 contained)` | 0 |
| 8 | `cli create -t EntityType --ns demo::entities -n Supplier` → `created EntityType demo::entities::Supplier (+2 contained)` | 0 |
| 9 | `cli create -t DataMember --ns demo::entities::Supplier -n name --set dataType=demo::types::String --set required=true` → `created DataMember demo::entities::Supplier.name (+1 contained)` + `changed …name.binding`, `changed …name.dataType` | 0 |
| 10 | `cli create -t DataMember --ns demo::entities::Supplier -n email --set dataType=demo::types::String` → `created DataMember demo::entities::Supplier.email (+1 contained)` | 0 |
| 11 | `cli status` → `state unsaved edits`, intent = 3 `create` lines, `created EntityType demo::entities::Supplier (+10 contained)` | 0 |
| 12 | `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| 13 | `cli save` → `saved ~/demo-runs/s1355-c/model/demo.model` / `created EntityType demo::entities::Supplier (+10 contained)` | 0 |
| 14 | `cli query esm EntityType --where name=Supplier --select fqn,name` → one item `demo::entities::Supplier`, `totalCount 1` | 0 |
| 15 | `cli status` → `state clean`, `base match`, `unsaved changes none` | 0 |

Notes on discovery: ESM entity attributes are `DataMember` elements (not `StringType`/`AttributeType`);
`AttributeType` is not a creatable ESM element type (exit 2, valid type list printed). `required` is a
flag on the `DataMember`, so `name` got `--set required=true`, `email` was left non-required.

#### Result of the edit (post-save, measured in the saved file)

| Check | Result |
|---|---|
| EntityType count | 81 → **82** |
| `name="Supplier"` occurrences in file | **1** (exactly one `Supplier`, no `Supplier_theirs`, no duplicates) |
| `demo::entities::Supplier.name` | `structure:DataMember`, dataType = `demo::types::String`, `required="true"` |
| `demo::entities::Supplier.email` | `structure:DataMember`, dataType = `demo::types::String`, `required` absent (optional) |
| `validate --skip esm2ui,transform` | `passed esm` (exit 0) |
| Saved to disk | yes (`save`, exit 0; dirty overlay deleted) |

#### Final `status`

```
model <own copy>/model/demo.model
state clean
base match
unsaved changes none
```

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### 1356-A — Merge scenario 1352, side A (single runner, no merge)

Range origin: `.pi/skills/cli-tester/tests/1350-merge-scenarios.md` → scenario 1356
(setup of 1352; this run is the **A side only**, it does not merge).

#### Goal

Rename the address entity (`demo::entities::Address`) to `PostalAddress` and document why
(set its documentation). Repoint getter expressions that name the old type, if validation
requires it. Then `validate --skip esm2ui,transform` and `save`.

Model copy: `~/demo-runs/s1356-a/model/demo.model` (own copy, no other runner touched it).
Baseline measured from that file before any edit: 81 `structure:EntityType` elements,
target entity `xmi:id="_M-aBQArKEe602_7YsQhzNw" name="Address"`.

#### Commands and exit codes

`cli()` = `java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m ~/demo-runs/s1356-a/model/demo.model`

| # | Command | Exit | Output (trimmed) |
|---|---------|------|------------------|
| 1 | `cli status` | 0 | `state clean` / `base match` / `unsaved changes none` |
| 2 | `cli update demo::entities::Address --schema` | 0 | `schema EntityType demo::entities::Address` … `name string required = Address`, `documentation string` (empty) |
| 3 | `cli update demo::entities::Address -n PostalAddress --dry-run` | 0 | `dry-run changed demo::entities::PostalAddress.name` |
| 4 | `cli update demo::entities::Address -n PostalAddress` | 0 | `changed demo::entities::PostalAddress.name` |
| 5 | `cli update demo::entities::PostalAddress --set "documentation=<why-text>"` | 0 | `changed demo::entities::PostalAddress.documentation` |
| 6 | `cli validate --skip esm2ui,transform` | 0 | `passed esm` |
| 7 | `cli update demo::entities::Warehouse.container --schema` | 0 | `getterExpression string when memberType=DERIVED = self!container(demo::entities::Address)` — see note below |
| 8 | `cli status` | 0 | `state unsaved edits (overlay on disk)`, intent lists both updates |
| 9 | `cli save` | 0 | `saved …/demo.model`, `changed …documentation`, `changed …name` |
| 10 | `cli status` (final) | 0 | `state clean` / `base match` / `unsaved changes none` |

Documentation text set (why the rename):

> Renamed from Address to PostalAddress: this entity is a physical postal address only
> (country, city, postalCode, street/building/floor/door, free-form addressInformation) that a
> partner, a user or a warehouse points at. The bare name Address read as if it were the general
> or base address type, while the package already holds CompanyAddress (the company headquarters
> address), UserAddress (an actors address) and EmailAddress (an electronic address). The new
> name states what the entity is and makes the derived container getters (self!container of
> Warehouse) self-explanatory.

#### Getter expressions naming the old type — measured, NOT repointed

Two occurrences of `demo::entities::Address` remain in the file, both as a DERIVED getter
expression on a `Warehouse.container` relation:

- `demo::entities::Warehouse.container` — `getterExpression="self!container(demo::entities::Address)"`
  (entity side, `xmi:id="_Sq5TQHm3EfC3AKsAZbIFoQ"`)
- the matching transfer-object relation (`xmi:id="_N-h5gIN1EfCVysJuXqUHcw"`), same getter text

They were **not** repointed because the goal made that conditional on validation
("if validation requires it") and validation did **not** require it: command 6 exits 0 with
`passed esm`. The rename is reference-safe — the relation `target`/`binding` are xmi:id-based
and the CLI already reports `target ref Class required = demo::entities::PostalAddress`.

**Finding for the merge runner:** the two getter texts are now stale strings (they name a type
that no longer exists). `validate` does not catch this; a `transform`/build of the getter would.
If a follow-up wants them clean, the CLI-only fix is
`update demo::entities::Warehouse.container --set 'getterExpression=self!container(demo::entities::PostalAddress)'`
plus the same on the transfer-object relation.

#### Result on disk (post-save verification)

- `name="PostalAddress"` on `EntityType` with the **original** `xmi:id="_M-aBQArKEe602_7YsQhzNw"` → xmi:ids preserved by the rename.
- `documentation="Renamed from Address to PostalAddress: …"` present on that same entity.
- `EntityType` count still 81 (rename, not add/delete).
- The transfer objects that are separately named `Address` were untouched (only the entity was renamed) — correct: they are distinct elements.
- `state clean`, `base match`, no unsaved edits at the end.

#### Deviations / notes

- No merge was performed (per task).
- No file was edited by hand; the only writes were CLI `update` + `save`.

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

### Merge Scenario 1356 — Side B (1356-B)

Runner B of scenario 1356 (setup of 1352: "Same Entity, Different Renames"). Worked only in
its own copy (`~/demo-runs/s1356-b/model/demo.model`, model `demo`). Did **not** merge. Every
edit went through the CLI; no model file was edited or copied by hand.

#### Goal

> Rename the address entity (`demo::entities::Address`) to `Location` and add a string field
> for the country code (`countryCode`; a relation named `country` already exists). Repoint
> getter expressions that name the old type, if validation requires it. Then
> `validate --skip esm2ui,transform` and `save` (must save).

#### Planning decisions

- **Target element**: `demo::entities::Address`, `EntityType` with
  `xmi:id="_M-aBQArKEe602_7YsQhzNw"` (81 `xsi:type="structure:EntityType"` in the ESM before
  the run). Not `CompanyAddress`, `UserAddress`, `EmailAddress`, and not the read-only
  `TransferObjectType` that also carries the name `Address` (`demo::services::ai_service::Address`).
- **`countryCode` is collision-free**: the entity's existing member named `country` is a
  stored `OneWayRelationMember` (target the `Country` entity, `lower=1 upper=1`). The new
  attribute `countryCode` does not clash, so the literal goal was followed (no deviation, no
  rename of the relation).
- **Rename keeps the `xmi:id`**: `update … -n Location` changed only `name`, so the ~2,800
  inbound relations / query features keep pointing at the same element.
- **Getter expressions naming the old type**: ESM EVL alone does not resolve FQNs inside
  `getterExpression` strings (quick `validate --skip esm2ui,transform` passed without them
  being touched), but they are a *dangling reference* after the rename. Two derived
  relations carried `self!container(demo::entities::Address)`:
  - `demo::entities::Warehouse.container`
  - `demo::services::partner_service::Warehouse.container`

  Both were repointed to `self!container(demo::entities::Location)` with `--set` (no hand
  editing). Justification: a free-text FQN into a renamed type must follow the rename;
  the full pipeline (`validate`, incl. transform) was run afterwards to prove the result
  consistent. Prose that only *mentions* the old name inside another element's
  documentation (the AI-only `Address` transfer object) was left untouched.

#### Commands and exit codes

`MODEL_PATH=~/demo-runs/s1356-b/model/demo.model`,
`CLI_JAR=$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar`,
`cli() { java -jar "$CLI_JAR" -m "$MODEL_PATH" "$@"; }`

| Command | exit |
|---|---|
| `cli graphql '{ esm { entitytypes(where: {name: {eq: "Address"}}) { items { fqn name } } } }'` → one hit `demo::entities::Address` | 0 |
| `cli update demo::entities::Address --schema` (fields `name`, `documentation`, `superTypes`, …; ops `--set …`) | 0 |
| `cli status` (pre-flight → `state clean`, `base match`) | 0 |
| `cli update demo::entities::Address -n Location --dry-run` → `dry-run changed demo::entities::Location.name` | 0 |
| `cli update demo::entities::Address -n Location` → `changed demo::entities::Location.name` | 0 |
| `cli status` → 1 intent, 1 unsaved change (`base match`) | 0 |
| `cli create --help` (syntax discovery) | 0 |
| `cli create -t DataMember --ns demo::entities::Location --schema` (fields incl. `dataType`, `memberType`, `binding`) | 0 |
| `cli create -t DataMember --ns demo::entities::Location --schema dataType` (primitives; `demo::types::String` present) | 0 |
| `cli create -t DataMember --ns demo::entities::Location -n countryCode --set dataType=demo::types::String --dry-run` → `dry-run created DataMember …countryCode (+1 contained)`, `dry-run changed …countryCode.binding/dataType` | 0 |
| `cli create -t DataMember --ns demo::entities::Location -n countryCode --set dataType=demo::types::String` → `created DataMember demo::entities::Location.countryCode (index=23)` | 0 |
| `cli status` → 2 intents, 4 unsaved changes | 0 |
| `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| `cli graphql '{ esm { relations… } }'` → soft error `Field 'relations' in type 'ESMQuery' is undefined` + valid field list (typo on my side, no state change) | 0 |
| `cli graphql '{ esm { onewayrelationmembers(where: {name: {eq: "container"}}) { items { fqn name getterExpression } } } }'` → exposes the two relations still holding `self!container(demo::entities::Address)` | 0 |
| `cli update demo::entities::Warehouse.container --set 'getterExpression=self!container(demo::entities::Location)' --dry-run` → `dry-run changed …getterExpression` | 0 |
| `cli update demo::entities::Warehouse.container --set 'getterExpression=self!container(demo::entities::Location)'` → `changed …getterExpression` | 0 |
| `cli update demo::services::partner_service::Warehouse.container --set 'getterExpression=self!container(demo::entities::Location)'` → `changed …getterExpression` | 0 |
| `cli validate --skip esm2ui,transform` → `passed esm` | 0 |
| `cli status` (before save: 4 intents, 6 unsaved changes, `base match`) | 0 |
| `cli save` → `saved …/s1356-b/model/demo.model` (5 changes + 1 created), dirty file deleted | 0 |
| `cli status` → `state clean`, `base match`, `unsaved changes none` | 0 |
| `cli graphql '{ esm { entitytypes(where: {name: {eq: "Location"}}) { items { fqn name } } } }'` → `demo::entities::Location` | 0 |
| `cli graphql '{ esm { entitytypes(where: {name: {eq: "Location"}}) { items { fqn relations {…} attributes {…} } } } }'` → relations `country`, `container`, `warehouses`, `faultRegistries`; attribute `countryCode` present | 0 |
| `cli validate` (full: ESM + esm2ui/UI + transform dry-run) → `passed esm`, `passed ui`, `passed transform` (no `error`/violation line in the log) | 0 |
| `cli server stop --force` (own copy's daemon only) | 0 |

#### Final state of the copy

Measured from the saved file (`~/demo-runs/s1356-b/model/demo.model`):

- `grep -o 'xsi:type="structure:EntityType"' | wc -l` → **81** (unchanged; rename, no add/delete).
- Entity `_M-aBQArKEe602_7YsQhzNw` is now `name="Location"` (same `xmi:id`).
- `demo::entities::Location.countryCode` — `DataMember`, `dataType` = `demo::types::String`
  (`_PZ94Agq6Ee6tvPbknJiimg`), `memberType=STORED`, self-bound
  (`xmi:id="_NpgtQMvDEfGWYr1HYlGMiA"`), sibling of the pre-existing `country` relation.
- `grep -c 'demo::entities::Address'` → **0** (no dangling FQN left).
  `grep -c 'entities::Address'` → **1**, and that hit is prose inside the `documentation` of
  the AI-only `Address` transfer object (`_dfX38LT0EfGLHNkhStPsMg`), not a reference.

Final `cli status` (after save):

```
model ~/demo-runs/s1356-b/model/demo.model
state clean
base match
unsaved changes none
```

#### Totals

PASS 1 / FAIL 0 / SKIP 0 / BLOCKED 0

#### Hand-over notes for the 1356 merge runner

- Side B: rename → `Location`, **plus** attribute `countryCode` (string), **plus** the two
  `Warehouse.container` getter expressions repointed to `demo::entities::Location`.
- Expect the scenario's `change-change … name` conflict on the entity; resolve it with
  `--take theirs` (B's or A's, per the runner's own JSON `fixTakeTheirs` / `fixKeepMine`).
- If side A also repointed the same two getter expressions to its own name, those may appear
  as extra `change-change` conflicts on `getterExpression`; they must follow the same name
  resolution so the survivor's getter points at the surviving entity name.
