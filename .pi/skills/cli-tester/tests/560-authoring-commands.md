# Model Authoring Tests (560-589)

Tests for the authoring commands of `add-model-authoring-wizards`: EsmUtils cascades, one
transaction per command, `--schema`, feature placement, move/relocate, save (no git).
Run against a **copy** of a real application model (`/tmp/...`), never the original project. Use `discard --force`
after each test unless the test saves.

Every rejection has the same shape: `error ...`, then `valid ...` and/or `fix ...`, exit 2,
nothing written (check with `status`).

---

## Test 560: Entity Create Cascades Like the Designer

### Action
`create -t EntityType --ns demo::entities -n T560`

### Expected
- `created EntityType demo::entities::T560 (+2 contained)` (self-Mapping folded)
- `update T560 --schema` shows `createable boolean = false`

---

## Test 561: Two-Way Relation Creates the Reverse Member

### Action
`create -t TwoWayRelationMember --ns T560 -n others --set target=<another entity>`

### Expected
- Two `created TwoWayRelationMember` lines, one on each entity; partners wired

---

## Test 562: Auto Types Are Not Create Targets

### Action
`create -t Mapping --ns T560`

### Expected
- `error Mapping is created automatically, not with create -t`, `fix update <transferObject> --set mapping=<entity>`, exit 2

---

## Test 563: Enum Ordinals

### Action
Create an EnumerationType and three members, the last with `--set ordinal=10`

### Expected
- Ordinals 1, 2, 10 (EsmUtils.getNextOrdinal starts at 1)

---

## Test 564: Null Is Not Empty

### Action
1. `update T560 --set documentation=null`
2. `update T560 --set documentation=""`
3. `update T560 --unset documentation`

### Expected
1. `error documentation: null is not a value`, `fix --unset documentation`, exit 2
2. `changed ...T560.documentation` (empty string stored)
3. `changed ...T560.documentation` (unset)

---

## Test 565: Update Is Atomic

### Action
`update T560 --set createable=true --unset noSuchField`

### Expected
- Exit 2 naming `noSuchField`; `createable` is still false

---

## Test 566: Lists and Connector Fields

### Action
1. Create entities A566, B566; `update B566 --add superTypes=A566`
2. `update A566 --add superTypes=B566`
3. `update B566 --clear superTypes`

### Expected
1. Generalization created
2. Rejected: cycle, exit 2
3. Generalization removed

---

## Test 567: --schema Levels

### Action
1. `create -t DataMember --schema`
2. `create -t DataColumn --ns demo::entities::Currency::Currency_Table --schema`
3. `update demo::entities::Currency::Currency_Table::code --schema`
4. `update ... --schema --json`

### Expected
1. `memberType enum(...)`, `getterExpression ... when memberType=DERIVED`
2. `dataFeature ... valid code · name · formattedString · scale · paymentMethodForSap`
3. Current values (`= ...`), `name` computed (read-only), `ops ...` line
4. `{fields[...], ops[...]}`
- `status` shows nothing changed

---

## Test 568: Same Valid Set for --set

### Action
`update demo::entities::Currency::Currency_Table::code --set dataFeature=foo`

### Expected
- `error dataFeature: 'foo' is not an allowed value`
- `valid` line identical to the `--schema` list of Test 567.2

---

## Test 569: Place Features

### Action
1. `update demo::entities::Currency::Currency_View_Edit --schema feature`
2. `create -t Group --ns demo::entities::Currency::Currency_View_Edit -n g569`
3. `update ...::Currency_View_Edit::g569 --add feature --feature code,scale`
4. `update demo::entities::Currency::Currency_Table --add feature --feature code --as filter`
5. `update ...::Currency_Table --add feature --feature code --as bulkAction`
6. `update ...::Currency_View_Edit --add feature --feature nope`

### Expected
1. Placeable features listed with a `fix` line
2. Group created
3. Two `created DataField` lines
4. `created DataFilter ...::codeFilter`
5. `error --as bulkAction is not a role for a table attribute`, `valid column · filter`
6. `error feature: 'nope' is not a feature of Currency` + `valid` list; nothing placed

---

## Test 570: Fill Is Idempotent

### Action
Run `fill <TO>` twice

### Expected
- Second run reports `unchanged`

---

## Test 571: Move vs Relocate

### Action
1. `move <member> --index 0`
2. `relocate <widget> --to <Group>`
3. `relocate <Group> --to <its own child Group>`

### Expected
1. `reordered` / position changes in place; xmi:id kept (`update id:<old id> --schema` works)
2. New FQN under the group; xmi:id kept
3. Rejected (descendant target), nothing written

---

## Test 572: Delete Is Reference-Aware

### Action
1. `delete demo::entities::City`
2. `delete demo::entities::City --dry-run --cascade`
3. `delete demo::entities --empty-pages --dry-run`

### Expected
1. `error ... is referenced by: ...`, `fix delete --cascade ...`, exit 2
2. `dry-run removed ...`; `status` still clean
3. `dry-run removed TransferObjectForm ...` lines for empty pages only

---

## Test 573: Split

### Action
`split demo::entities::User::User_View_Edit --layout VERTICAL --dry-run`, then `--layout DIAGONAL`

### Expected
- `dry-run created Group ...::Bottom` / `...::Top (+N contained)`
- `error layout: 'DIAGONAL' is not valid`, `valid VERTICAL · HORIZONTAL`

---

## Test 574: Multi-Mutation GraphQL Document Is Atomic

### Action
One `graphql` document: create `X574`, move it, then update it with `_unset: ["noSuchField"]`

### Expected
- Exit 2; `X574` does not exist afterwards

---

## Test 575: Save Writes the File and Never Runs Git

### Precondition
Model copy inside a git repo (`git init`, commit the base)

### Action
Create an element, `status`, then `save`

### Expected
- `status` lists intent and `unsaved changes`
- `save` prints `saved <file>` and the change lines
- `git log` still has one commit; `git diff --cached` is empty; `git status` shows the model file modified
- `status` clean afterwards

---

## Test 576: Failed Write Keeps the Session Dirty

### Action
Create an element, `chmod a-w` the model directory, `save`; restore the permission, `save` again

### Expected
- First save: `error save failed in phase write: AccessDeniedException ...`, exit 3; `status` still dirty with the same unsaved changes
- Second save: written; overlay removed; `server stop` (without `--force`) exits 0

---

## Test 577: Stale Overlay Is Refused

### Action
Create an element, `server stop --force`, append a line to the model file, run any command

### Expected
- `error <model> changed on disk since the unsaved edits were made` + two `fix` lines, exit 2
- `discard --force` works and loads the current file

---

## Test 579: Daemon From Another Build

### Action
Copy the jar (new mtime), run a command with the copy; then with unsaved edits

### Expected
- Without edits: daemon restarts transparently
- With edits: `error the running server was started from another judo-cli build ...` + `fix save` / `fix server stop --force`, exit 2

---

## Test 580: Page Owner's Operation as Relation-Table Action

Relation table on a page of transfer object X that lists X.r (rows Y); X and Y both have an operation `op`.

### Action
1. `update <table> --schema feature`
2. `update <table> --add feature --feature op --as tableAction`
3. `update <table> --schema feature` again; repeat step 2
4. `update <table> --add feature --feature <Y>::op --as tableAction`

### Expected
- 1: `op operation tableAction` (X's) and `op operation rowAction` (Y's) both listed
- 2: `created TableOperation …::opTableOperation (+1 contained)`, bound to **X**.op; its operation form accepts a
  boolean member of X as `hiddenBy` / `enabledBy`
- 3: X's `op` no longer offered; placing again: exit 2
- 4: exit 2 (a row type's operation is not a table action)
- Automated: `OwnerTableActionTest`

---

## Test 581: Icon Names

### Action
1. `icons warehouse`; `icons warehose`
2. `update <widget> --set iconName=warehose`; `--set iconName=warehouse`; `--set iconName=chevron_right`
3. Same as 2 with `--json`; `update <actor> --set applicationIcon=<unknown>`

### Expected
- 1: icon names containing the query (name, alias or tag), exit 0; no match: `error no icon matches …; similar: warehouse`, exit 2
- 2: unknown name written (free text) **and** `warn iconName: 'warehose' is not a known icon …; similar: warehouse`;
  known MDI names and the legacy underscore names: no warning
- 3: `--json`: no warn line; `applicationIcon` warned like `iconName`
- Automated: `WriteReportingTest` (`*Icon*`, `icons*`)
