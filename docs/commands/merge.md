# merge Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > merge

Merge a copy of the model (another worktree or directory) into the loaded model. Conflicts are
reported with CLI commands that resolve them.

## Synopsis

```bash
judo-cli -m <mine> merge <theirs> --base <base> [--take <key>[,<key>...]] [--prefer mine|theirs] [--dry-run] [--json]
         [--aird [--mine-aird <f>] [--theirs-aird <f>] [--base-aird <f>]]
```

| Argument / option | Meaning |
|---|---|
| `-m <mine>` | The model you merge **into**. Its unsaved edits take part. |
| `<theirs>` | The other copy's **saved** model file (run `save` there first) |
| `--base <base>` | The common ancestor: the model file both copies started from |
| `--take <keys>` | Resolve these conflicts for theirs (keys from the report) |
| `--prefer theirs` | Resolve every conflict for theirs (default `mine`: report, keep mine) |
| `--dry-run` | Print the report, change nothing |
| `--json` | One JSON object on stdout |
| `--aird` | Also merge the designer `.aird` files of the three copies ([below](#designer-aird-files---aird)) |
| `--mine-aird`, `--theirs-aird`, `--base-aird` | Explicit `.aird` paths (default: the `.aird` that links to that copy's model) |

## Why

One model has one daemon session and one writer, so parallel edits on the same model are not
supported. To work in parallel, give every editor (person, agent, worktree) its own **copy**,
then merge the copies:

```bash
cp model/app.model /tmp/app-base.model                  # the common ancestor
# ... worktree A and worktree B edit their own copy, each runs `save` ...
judo-cli -m A/model/app.model merge B/model/app.model --base /tmp/app-base.model
judo-cli -m A/model/app.model save
```

The merge matches elements by `xmi:id` (EMF Compare three-way merge, `EsmModelCompare`). It is
**one** editing step `merge <theirs>`: `status` shows it, `save` writes it, `discard --force`
drops it. **No git**: inputs are plain files, nothing is committed.

## Output

```
$ judo-cli -m A/model/demo.model merge B/model/demo.model --base base.model
created EntityType demo::entities::MergeBeta (+2 contained)
merged 3 changes from B/model/demo.model
conflict 1 change-change demo::entities::PostalAddress name
  base   Address
  mine   PostalAddress
  theirs Location
  key    _M-aBQArKEe602_7YsQhzNw.name
  fix    keep mine:   nothing to do
  fix    take theirs: update demo::entities::PostalAddress --set name=Location
  fix    take theirs: merge B/model/demo.model --base base.model --take _M-aBQArKEe602_7YsQhzNw.name
conflicts 1
```

Renaming a transfer object also renames its pages, so when both sides renamed the same TO the
page name/label conflicts are folded into its one `name` conflict: resolving it resolves the pages.

Non-conflicting changes of theirs are applied. In a conflict, mine keeps its value until you
run one of the fixes. Values are shown as `unset` (feature not set) or `absent` (element does
not exist on that side).

| Kind | Meaning | Take theirs |
|------|---------|-------------|
| `change-change` | both changed one feature differently | `update … --set/--unset/--clear`, or `--take` |
| `delete-change` | mine deleted an element theirs changed (also a change to the default value) | `--take` only: restores the element with its `xmi:id`, theirs' change and the references mine's delete cleaned up |
| `change-delete` | theirs deleted an element mine changed | `delete <fqn>`, or `--take` |
| `add-add` | both added a same-named element in one container; theirs' is kept as `<name>_theirs` | `delete <mine>` + `update <name>_theirs --set name=<name>`, or `--take` |
| `validation` | a quick ESM validation finding the merge introduced | inspect with `validate --skip esm2ui,transform`, fix with edits |

After resolving, re-run the merge with `--dry-run`. Conflicts you resolved for theirs are gone.
Conflicts you kept as mine are reported again, because base and theirs did not change. After
`save`, the merged file is the new base for that pair. A repeated merge of the same copy prints
`merged 0 changes`.

`--take` resolved conflicts are listed as `resolved theirs <n> <kind> <fqn> [<feature>]`.

## Designer .aird files (`--aird`)

With `--aird`, the merge also three-way merges the designer's `representations.aird` of the three
copies (judo-meta-esm `EsmRepresentationMerge`), after the model. Each copy's `.aird` is the one in
the model's directory or up to two parents whose model links point to that copy's model file;
none or more than one is exit 2 with the option to pass instead.

```
$ judo-cli -m A/model/app.model merge B/model/app.model --base base/model/app.model --aird
...
conflicts 0
merged 1 aird changes (noise 0, generated 0, user 1)
conflict 1 change-change Measure Diagram Bounds x
  base   2616
  mine   100
  theirs 200
  model  _oNT8IB1REemwg4NgOjaKeA
  key    aird:_S6E1Yj0iEeqIVaQvnDI9DA.x
  fix    keep mine:   nothing to do
  fix    take theirs: merge B/model/app.model --base base/model/app.model --aird --take aird:_S6E1Yj0iEeqIVaQvnDI9DA.x
already dangling 14 (links to model elements mine did not have before this merge)
aird saved A/representations.aird (discard does not revert it)
aird conflicts 1
```

- **Written at once.** Unlike the model (an unsaved session step), mine's `.aird` is written when
  the merge runs (atomically). `discard` does not revert it; run `--dry-run` first, git has the
  previous version. Base's and theirs' files and every `.model` are never written.
- **Keys** of aird conflicts start with `aird:`; `--take` and `--prefer` apply to both parts.
- **Only user changes conflict** (layout, style, expanded state, hand-made representations).
  `changeId` and tooltip text are noise (larger `changeId` wins); content the designer generates
  from the model keeps mine and is listed as `refresh <representation>`: open it in the designer.
- `cause` names the model conflict or change behind an aird conflict (mine's unsaved edits included).
- `dangling <representation> <element> -> <xmi:id>` lists elements whose model element this merge
  removed; links that already pointed nowhere are only counted (`already dangling <n>`).
- Large files: about 1.5 s per `.aird` to read (38 MB real-world file); give the daemon enough heap.
- `.aird` files written by Sirius before 7 are rejected (exit 2): open and save them in the designer.

## Exit Codes

| Code | Meaning |
|------|---------|
| 0 | Merged, no open conflicts (model and, with `--aird`, aird) |
| 4 | Merged, open conflicts (mine kept) in the model or the aird, see the `fix` lines |
| 2 | Rejected, nothing changed: missing `--base`/file, not an ESM model, not a copy of the loaded model (root `xmi:id` differs), no or ambiguous `.aird`, unreadable `.aird` |

## JSON

`--json` prints `{from, dryRun, merged, changes[], open, conflicts[]}`; each conflict has
`id, key, kind, fqn, feature, base, mine, theirs, fixKeepMine[], fixTakeTheirs[], resolved`.
With `--aird` it adds `aird: {file, merged, mergedByOrigin{noise,generated,user}, conflicts[], refresh[],
dangling[{representation, element, modelElement, modelCause, new}], saved, open}`; aird conflicts
have `key` (with `aird:`), `representation`, `elementType`, `modelElement`, `modelCause` and the fix arrays.

## See Also

- [save](save.md): write the merged state
- [status](status.md): unsaved changes and intent (`merge <theirs>`)
- [discard](discard.md): drop the merge
