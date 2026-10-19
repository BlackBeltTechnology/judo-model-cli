# Merge Tests — deterministic (1300-1349)

Parallel editing works only on **copies**: one model = one daemon session = one writer.
These tests edit two copies of the demo model, merge one into the other with `merge` and resolve
every conflict **with CLI commands only** (the printed `fix` lines, or `merge … --take <key>`).
Contract: `docs/commands/merge.md`.

## Setup (every test)

```bash
S=.pi/skills/cli-tester/scripts
BASE=$($S/clone-demo.sh 1300-base)     # common ancestor, never edited
A=$($S/clone-demo.sh 1300-a)           # mine   (merge target, -m)
B=$($S/clone-demo.sh 1300-b)           # theirs (merged in)
a() { java -jar "$CLI_JAR" -m "$A" "$@"; }
b() { java -jar "$CLI_JAR" -m "$B" "$@"; }
```

Pick the elements from the model at test time (e.g. the first two EntityTypes: `E1`, `E2`, the
first package with entities: `P`). Edits in A and B **may run in parallel**: they are different
copies (different daemons). Unless a test says otherwise, `b save` before merging (theirs is a file).

## Report requirements (every test)

Record the exact `merge` command, its complete output (`created/changed/removed`, `merged`,
`conflict` blocks, `conflicts N`) and the exit code. For each conflict record which `fix` was
run and the re-merge result. **A test only PASSes when the final state was reached with CLI
commands only** (no file edits, no copying).

---

## Test 1301: Clean Merge of Disjoint Changes
**Action**: A creates entity `MergeAlpha` in `P`; B creates `MergeBeta` in `P` and sets
`documentation` of `E2`; `b save`; `a merge $B --base $BASE`.
**Expected**: exit 0; output has `created EntityType …::MergeBeta`, `changed EntityType …E2`,
`merged <n> changes from …`, `conflicts 0`; A contains `MergeAlpha`, `MergeBeta` and E2's doc.

## Test 1302: Merged State Is Unsaved, Save Writes It
**Action**: after 1301, `a status`; `a save`; reload (`a server stop --force`, query again).
**Expected**: `status` shows unsaved edits with intent `merge …`; after save + reload both
entities exist; `status` clean.

## Test 1303: Unsaved Edits of Mine Take Part
**Action**: A renames `E1` (do NOT save A); B sets doc of `E2`; `b save`; merge.
**Expected**: exit 0, `conflicts 0`; A has the rename and E2's doc.

## Test 1304: Nothing to Merge
**Action**: B unchanged; merge.
**Expected**: `merged 0 changes`, `conflicts 0`, exit 0, `a status` unchanged.

## Test 1305: Change-Change Conflict, Resolve Take Theirs
**Action**: A renames `E1` → `MineName`; B renames `E1` → `TheirName`; `b save`; merge.
**Expected**: exit 4; one block `conflict 1 change-change … name` with base/mine/theirs values;
A keeps `MineName`. Run the printed `fix take theirs` command; re-run the merge with
`--dry-run`: `conflicts 0`; E1 is `TheirName`.

## Test 1306: Change-Change Conflict, Resolve Keep Mine
**Action**: as 1305, run the `fix keep mine` line (or nothing when it says nothing to do).
**Expected**: re-merge `--dry-run` reports the same single conflict with mine `MineName`
unchanged (keep-mine conflicts reappear by design); no other changes pending.

## Test 1307: Delete-Change Conflict
**Action**: pick an existing leaf element without incoming references (e.g. a DataMember of
`E2`, check with `delete --dry-run`); A deletes it; B sets its `documentation`; `b save`; merge.
**Expected**: exit 4, `delete-change` conflict; element stays deleted in A; the only
`take theirs` fix is `merge … --take <key>`. Run it: the element exists again with B's
documentation and its **original** `xmi:id` (query `xmiId` before/after); references A's
delete removed are back; re-merge `--dry-run`: `conflicts 0`.

## Test 1308: Change-Delete Conflict
**Action**: mirror of 1307: A changes doc, B deletes; merge; run `fix take theirs`.
**Expected**: exit 4, `change-delete` conflict; after the fix the element is gone; re-merge
`--dry-run`: `conflicts 0`.

## Test 1309: Add-Add Name Clash
**Action**: A and B both create entity `Gamma` in `P`; `b save`; merge.
**Expected**: exit 4, `add-add` conflict for `Gamma`, the incoming one is present as
`Gamma_theirs` (no duplicate names, `validate --skip esm2ui,transform` passes). Run
`fix keep mine` → `Gamma_theirs` removed, only A's `Gamma` remains; re-run with fresh copies
and `fix take theirs` → only B's `Gamma` remains (named `Gamma`).

## Test 1310: Prefer Theirs
**Action**: setup of 1305; `a merge $B --base $BASE --prefer theirs`.
**Expected**: exit 0; conflict listed as `resolved theirs`; E1 is `TheirName`.

## Test 1311: Dry Run
**Action**: setup of 1305; `merge --dry-run`.
**Expected**: same report and exit code (4) as the real run; `a status` unchanged.

## Test 1312: JSON Report
**Action**: setup of 1305; `merge --json`.
**Expected**: one JSON object `{from, dryRun, merged, changes[], open, conflicts[]}`;
`conflicts[0]` has `id, key, kind, fqn, feature, base, mine, theirs, fixKeepMine[],
fixTakeTheirs[], resolved`; running `fixTakeTheirs[0]` resolves it.

## Test 1313: Many Conflicts, All Resolved by Fix Lines
**Action**: A and B each rename 3 entities differently and change 2 docs differently (5
conflicts) plus 2 disjoint creates each; merge; run every `fix take theirs`.
**Expected**: exit 4 with `conflicts 5`; after the fixes re-merge `--dry-run` → `conflicts 0`;
disjoint creates of both sides present.

## Test 1314: Three Copies, Sequential Merges
**Action**: copies A, B, C from BASE, each with disjoint changes; `b save`, `c save`;
`a merge $B --base $BASE`; `a merge $C --base $BASE`.
**Expected**: both exit 0; A holds all three sets of changes.

## Test 1315: Missing Base
**Action**: `a merge $B` (no `--base`).
**Expected**: exit 2, `error --base is required …` + `fix`; nothing changes.

## Test 1316: Unrelated Model
**Action**: `a merge <some other ESM model, e.g. a tatami test model> --base $BASE`.
**Expected**: exit 2, `error … is not a copy of …`; nothing changes.

## Test 1317: Missing File
**Action**: `a merge /tmp/nope.model --base $BASE`.
**Expected**: exit 2, `error` + `fix`; nothing changes.

## Test 1318: No Git
**Action**: run 1301 inside a git repo (`git init` in `~/demo-runs/1300-a`), then `git log`.
**Expected**: merge works; no commit exists; `git status` shows only the edited model file
after `save`.

## Test 1319: Take One Conflict by Key
**Action**: A and B rename `E1` and `E2` differently (2 conflicts); `merge --take <key of E1>`.
**Expected**: exit 4, `resolved theirs 1 …E1… name`, one open conflict for E2; E1 has B's
name, E2 keeps A's.

## Test 1320: Repeated Merge Counts Nothing
**Action**: after 1301, run the same merge again (`--dry-run`).
**Expected**: `merged 0 changes`, `conflicts 0`, exit 0.

## Test 1321: Delete vs Change to the Default Value
**Action**: pick an element and a feature whose change **to the default value** keeps B valid
(e.g. an `abstract=true` entity set to `false`, or a boolean flag; run `b validate --skip
esm2ui,transform` before saving B, and pick another if it fails); A deletes the element
(`delete --cascade`); B makes that change; `b save`; merge.
**Expected**: exit 4, `delete-change … <feature>` (B's edit is not dropped silently). Run the
`--take` fix: the element is back with B's value, its own references (e.g. `dataType`) and the
inbound references A's delete removed are restored; `validate --skip esm2ui,transform` passes.

## Test 1322: Validation Conflict Is Reported, Merge Kept
**Action**: provoke a merged state that fails quick ESM validation but no other conflict
(e.g. A and B each add a different required identifier pattern that clashes; if no clash
can be built, mark SKIP with the reason).
**Expected**: `conflict n validation`, `finding …`, `fix inspect: validate --skip esm2ui,transform`;
merged changes stay.

## Cleanup
`.pi/skills/cli-tester/scripts/clone-demo.sh --clean`
