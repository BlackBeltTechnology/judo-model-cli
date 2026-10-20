# Merge Tests — designer .aird (1330-1339)

`merge --aird` also merges the designer `representations.aird` of the copies (contract:
`docs/commands/merge.md`, section "Designer .aird files"). The CLI cannot edit an `.aird`, so the
setup **simulates the designer** by editing the copies' `.aird` with `perl` (layout values only).
Every resolution afterwards uses **CLI commands only** (printed `fix` lines, `--take`, `--prefer`).

## Setup (every test)

```bash
S=.pi/skills/cli-tester/scripts
BASE=$($S/clone-demo.sh 1330-base)     # common ancestor, never edited
A=$($S/clone-demo.sh 1330-a)           # mine   (-m)
B=$($S/clone-demo.sh 1330-b)           # theirs
AIRD() { echo "$(dirname "$(dirname "$1")")/representations.aird"; }   # copy's .aird
a() { java -jar "$CLI_JAR" -m "$A" "$@"; }
# two diagram nodes: the first two notation:Bounds with an x attribute
N1=$(grep -oE 'notation:Bounds" xmi:id="[^"]+" x=' "$(AIRD $BASE)" | sed -n 1p | grep -oE '_[^"]+')
N2=$(grep -oE 'notation:Bounds" xmi:id="[^"]+" x=' "$(AIRD $BASE)" | sed -n 2p | grep -oE '_[^"]+')
setx() { perl -0pi -e "s/(xmi:id=\"$2\" x=\")[0-9-]+\"/\${1}$3\"/" "$(AIRD $1)"; }
getx() { grep -oE "xmi:id=\"$2\" x=\"[0-9-]+\"" "$(AIRD $1)" | grep -oE '[0-9-]+"$' | tr -d '"'; }
M() { a merge "$B" --base "$BASE" --aird "$@"; }
```

Use fresh copies per test (`clone-demo.sh` recreates them). The demo `.aird` is ~38 MB: a merge
takes a few seconds.

## Report requirements (every test)

Record the `merge` command, the complete aird section of the output (`merged <n> aird changes
(...)`, `conflict` blocks, `refresh`, `dangling`, `already dangling`, `aird saved|not written`,
`aird conflicts N`), the exit code and the checked values (`getx`).

---

## Test 1330: Clean Merge of Disjoint Layout Changes
**Action**: `setx $A $N1 4242`; `setx $B $N2 4343`; `M`.
**Expected**: exit 0; `merged 1 aird changes (noise 0, generated 0, user 1)`; `aird saved …`;
`aird conflicts 0`; `getx $A $N1` = 4242 and `getx $A $N2` = 4343.

## Test 1331: Layout Conflict, Take Theirs via the Fix Line
**Action**: `setx $A $N1 100`; `setx $B $N1 200`; `M`; then run the printed `fix take theirs` line.
**Expected**: first run exit 4, block `conflict 1 change-change … Bounds x` with mine 100,
theirs 200, `key aird:$N1.x`, `model <xmi:id>`; A keeps 100. After the fix: exit 0,
`resolved theirs 1 …`, `aird conflicts 0`, `getx $A $N1` = 200.

## Test 1332: Layout Conflict, Keep Mine
**Action**: as 1331 first run; then `M --dry-run`.
**Expected**: the same conflict with the same `aird:` key is reported again (keep-mine conflicts
reappear); `aird not written (dry run)`; `getx $A $N1` = 100.

## Test 1333: Prefer Theirs
**Action**: as 1331 setup; `M --prefer theirs`.
**Expected**: exit 0; `resolved theirs`; `getx $A $N1` = 200.

## Test 1334: Dry Run Writes Nothing
**Action**: as 1331 setup; `shasum` of A's `.aird`; `M --dry-run`; `shasum` again.
**Expected**: exit 4, conflict reported, checksums equal, `aird not written (dry run)`.

## Test 1335: Only Mine's .aird Is Written
**Action**: `shasum` of BASE's and B's `.aird` and of all three `model/demo.model`; 1331 setup; `M`.
**Expected**: all those checksums are unchanged; only A's `.aird` changed.

## Test 1336: changeId Noise Is No Conflict
**Action**: pick the first `DRepresentationDescriptor` uid `D` with a `changeId`; set its
`changeId` to `1800000000001` in A and `1800000000009` in B (perl); `M`.
**Expected**: exit 0; no conflict; `(noise 1, …)`; A's `.aird` has `changeId="1800000000009"` for `D`.

## Test 1337: Model Cause From Unsaved Edits
**Action**: find the model element `X` of `N1` (the `model` line of a 1331 dry run); rename `X`
in A with the CLI (do NOT save) and rename it differently in B (`-m $B update …`, `save`); 1331
layout setup; `M --dry-run`.
**Expected**: the model `conflict … name` block and the aird conflict on `N1` with a
`cause` line naming the model conflict (`CHANGE_CHANGE`).

## Test 1338: Missing .aird Is Rejected
**Action**: `rm "$(AIRD $B)"`; `M`.
**Expected**: exit 2; `error no .aird links to …` and `fix pass it with --theirs-aird <file.aird>`;
`a status` unchanged (nothing merged).

## Test 1339: Repeated Merge and JSON
**Action**: 1330 setup; `M`; then `M --dry-run --json`.
**Expected**: second run exit 0, JSON `aird.merged` 0, `aird.open` 0, `aird.saved` false,
`aird.mergedByOrigin` has `noise/generated/user`, `aird.dangling[].new` all false.
