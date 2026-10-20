# Model Merge

## Purpose

Merge a copy of the model that was edited in parallel (another worktree or directory) into the
loaded model with a three-way merge against a common base. Report every conflict together with
CLI commands that resolve it, so a person or an agent can finish the merge with the CLI alone.

## Requirements

### Requirement: Merge a model copy into the loaded model
The CLI SHALL provide `merge <theirs> --base <base>` that runs on the model given with `-m`
(`mine`, including its unsaved edits). `theirs` and `base` SHALL be ESM model files that are
loaded independently of the session. Elements SHALL be matched by `xmi:id`. Every change of
`theirs` relative to `base` that does not conflict with a change of `mine` relative to `base`
SHALL be applied to `mine` as one editing step. Nothing SHALL be written to disk: the result is
unsaved state like any other edit.

#### Scenario: Parallel changes merge cleanly
- **GIVEN** copies A and B of base model M, A adds entity `Alpha`, B adds entity `Beta` and
  changes the documentation of entity `Address`
- **WHEN** the user runs `-m A merge B --base M`
- **THEN** A contains `Alpha`, `Beta` and the new `Address` documentation
- **AND** the output lists `created EntityType ...::Beta` and `changed EntityType ...::Address`
  lines, a `merged <n> changes from <B>` line and `conflicts 0`
- **AND** the exit code is 0

#### Scenario: Merged state is unsaved
- **WHEN** a merge applied changes
- **THEN** `status` reports unsaved edits with intent `merge <theirs>`
- **AND** `save` writes the merged state to the model file and `discard --force` drops it

#### Scenario: Merge includes unsaved edits of mine
- **GIVEN** A has an unsaved rename of `Address` to `PostalAddress`
- **WHEN** B (which did not touch `Address`) is merged into A
- **THEN** the rename is kept and B's changes are added

#### Scenario: Nothing to merge
- **WHEN** `theirs` has no change relative to `base`
- **THEN** the output is `merged 0 changes from <theirs>` and `conflicts 0`, exit 0, and no unsaved
  step is added

#### Scenario: Merge runs no git
- **WHEN** any merge runs, including inside a git work tree
- **THEN** the CLI invokes no git or other version-control command and creates no commit

### Requirement: Merge reports conflicts with CLI resolutions
A conflict SHALL NOT be applied by default: `mine` keeps its value. Conflicts are: both sides
changed the same feature of the same element differently; one side deleted an element (or an
ancestor) that the other side changed, including a change to the default value; both sides
added a same-named element to one container (different `xmi:id`); and a quick ESM validation
finding that the merged state has and `mine` did not have before. Each conflict SHALL be reported as:

```
conflict <n> <kind> <element-fqn> [<feature>]
  base   <value | unset | absent>
  mine   <value | unset | absent>
  theirs <value | unset | absent>
  key    <key>
  fix    keep mine:   <cli command, or "nothing to do">
  fix    take theirs: <cli command>        (one line per command, in order)
```

`<kind>` SHALL be one of `change-change`, `delete-change`, `change-delete`, `add-add` and
`validation`. `<key>` SHALL be stable across runs on the same inputs. The last `take theirs`
line of every non-validation conflict SHALL be `merge <theirs> --base <base> --take <key>`,
which resolves the conflict exactly (it keeps `xmi:id`s). When a flat command also resolves it
(`update … --set/--unset/--clear`, `delete`), that command SHALL be printed first. A
`validation` conflict SHALL print the finding and `fix inspect: validate --skip esm2ui,transform`
instead of keep/take lines. The last line SHALL be `conflicts <open count>`. With open conflicts
the exit code SHALL be 4.

#### Scenario: Conflicting renames
- **GIVEN** A renames `Address` to `PostalAddress`, B renames it to `Location`
- **WHEN** B is merged into A
- **THEN** one `conflict 1 change-change ...::PostalAddress name` block is printed with base
  `Address`, mine `PostalAddress`, theirs `Location`
- **AND** `fix take theirs: update <fqn> --set name=Location` is printed, followed by the
  `merge … --take <key>` line
- **AND** the entity stays `PostalAddress`, all non-conflicting changes are applied, exit 4

#### Scenario: Delete versus change
- **GIVEN** A deletes entity `Address`, B changes its documentation
- **WHEN** B is merged into A
- **THEN** a `delete-change` conflict is reported, `Address` stays deleted in A
- **AND** the only `take theirs` fix is `merge … --take <key>`; running it restores `Address` with
  its `xmi:id`, B's change, and the references A's delete had cleaned up

#### Scenario: Delete versus change to the default value
- **GIVEN** A deletes attribute `Address.active` (`--cascade`), B changes its `required` from
  `true` to `false` (the default)
- **WHEN** B is merged into A
- **THEN** a `delete-change` conflict for `Address.active required` is reported (B's edit is not
  dropped silently)

#### Scenario: Change versus delete
- **GIVEN** A changes entity `Invoice`, B deletes it
- **WHEN** B is merged into A
- **THEN** a `change-delete` conflict is reported, `Invoice` stays in A, and the first
  `take theirs` fix is `delete <fqn>`

#### Scenario: Both sides add the same name
- **GIVEN** A and B each create an entity `Gamma` in the same package (different `xmi:id`)
- **WHEN** B is merged into A
- **THEN** an `add-add` conflict is reported for `Gamma` with key `add:<incoming xmi:id>`, and the
  incoming element is kept as `Gamma_theirs` (no duplicate name)
- **AND** keep mine is `delete <…::Gamma_theirs>`; take theirs is `delete <…::Gamma>`,
  `update <…::Gamma_theirs> --set name=Gamma` (or the `--take` line, which keeps theirs'
  element under its name and deletes mine's)

#### Scenario: Merged state violates validation
- **WHEN** the merged state fails the quick ESM validation that edits run
- **THEN** each finding that `mine` did not have before the merge is reported as a `validation`
  conflict with the EVL message and the inspect command, and the merge step is kept (not
  rolled back); findings `mine` already had are not reported

#### Scenario: Fix commands resolve the conflicts
- **WHEN** the user runs every printed `take theirs` fix (or every `keep mine` fix) and runs the
  same merge again with `--dry-run`
- **THEN** the second run reports `conflicts 0` for the conflicts taken from theirs; conflicts
  resolved as keep mine are reported again, unchanged, because base and theirs did not change

#### Scenario: JSON output
- **WHEN** `merge ... --json` runs
- **THEN** stdout is one JSON object with `from`, `dryRun`, `merged`, `changes[]`, `open` and
  `conflicts[]{id, key, kind, fqn, feature, base, mine, theirs, fixKeepMine[], fixTakeTheirs[], resolved}`

### Requirement: Merge modes
`--take <key>[,<key>…]` SHALL resolve the named conflicts for `theirs` (theirs' change applied,
mine's conflicting change reverted) and keep mine for the others. `--prefer theirs` SHALL do the
same for every conflict (validation conflicts are still reported). `--prefer mine` is the
default. Resolved conflicts SHALL be listed as `resolved theirs <n> <kind> <fqn> [<feature>]`.
`--dry-run` SHALL run the merge, print the same report and undo the step. Changes that both
sides already share SHALL NOT be counted in `merged` (a repeated merge reports `merged 0`).
Keys prefixed `aird:` SHALL name aird conflicts (see `aird-merge`). With `--aird`, `--take`,
`--prefer` and `--dry-run` SHALL apply to the aird merge as well, the exit code SHALL be 4 if
the model or the aird has open conflicts, and the JSON output SHALL contain an `aird` object
(`merged`, `mergedByOrigin`, `conflicts`, `refresh`, `dangling`, `saved`).

#### Scenario: Take one conflict
- **GIVEN** two conflicting renames (`Address`, `Order`)
- **WHEN** the merge runs with `--take <key of Address>`
- **THEN** `Address` gets theirs' name, `Order` keeps mine's, one conflict is open, exit 4

#### Scenario: Repeated merge
- **WHEN** the same `theirs` is merged again after a successful merge
- **THEN** the output is `merged 0 changes …`, `conflicts 0`

#### Scenario: Prefer theirs
- **WHEN** the conflicting-rename merge runs with `--prefer theirs`
- **THEN** the entity is `Location`, the output lists the conflict as `resolved theirs`, and
  the exit code is 0

#### Scenario: Dry run
- **WHEN** a merge with conflicts runs with `--dry-run`
- **THEN** the report and exit code equal those of the real run and `status` is unchanged

#### Scenario: Exit code covers the aird
- **WHEN** a merge with `--aird` merges the model cleanly and leaves one aird conflict open
- **THEN** the exit code is 4 and the JSON `aird.conflicts` array holds that conflict

### Requirement: Merge input errors
The CLI SHALL reject a merge with `error` + `fix` lines (exit 2) and change nothing when:
`--base` is missing, a file is missing or unreadable, `theirs` or `base` is not an ESM model,
or the root model `xmi:id` of `base`, `theirs` and `mine` differ (not copies of one model). The
CLI SHALL refuse (exit 1) under the same conditions as other edits (model file changed on disk).

#### Scenario: Missing base
- **WHEN** `merge B` runs without `--base`
- **THEN** `error --base is required (the common ancestor of both copies)` and a `fix` line are
  printed, exit 2

#### Scenario: Unrelated models
- **WHEN** `theirs` is a copy of a different model
- **THEN** `error <theirs> is not a copy of <mine> (root xmi:id differs)` is printed, exit 2,
  nothing changes
