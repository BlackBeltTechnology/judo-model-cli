# aird-merge Specification

## Purpose
Let a person or an agent merge the designer representation (`.aird`) files of parallel model
copies with the CLI, together with the model merge, and resolve every reported aird conflict with
CLI commands.

## Requirements

### Requirement: Merge the aird files with the model
With `--aird`, `merge <theirs> --base <base>` SHALL, after merging the model, three-way merge the
`.aird` files of base, mine and theirs: theirs' non-conflicting changes are applied to mine's
`.aird`, conflicts keep mine unless resolved for theirs. Each copy's `.aird` SHALL be the one whose
model links point to that copy's model file, unless given with `--mine-aird`, `--theirs-aird` or
`--base-aird`. Without `--aird` the merge SHALL behave exactly as before.

#### Scenario: Parallel layout changes merge cleanly
- **GIVEN** copies A and B of a model with its `.aird`, A moves diagram node X and B moves node Y
- **WHEN** the user runs `-m A/model/m.model merge B/model/m.model --base M/model/m.model --aird`
- **THEN** A's `.aird` contains both moves, the output has a `merged <n> aird changes` line and `conflicts 0`
- **AND** the exit code is 0

#### Scenario: No aird found
- **WHEN** `--aird` is given and one copy has no `.aird` linking to its model and no explicit path was given
- **THEN** the merge prints an error naming the copy and the option to use, merges nothing and exits 2

#### Scenario: Without --aird
- **WHEN** `merge` runs without `--aird` on copies that have `.aird` files
- **THEN** no `.aird` file is read or written

### Requirement: The aird result is written at merge time
The merged `.aird` SHALL be written to mine's `.aird` file when the merge runs, replacing it
atomically; base's and theirs' `.aird` and all `.model` files SHALL NOT be written by the aird
merge. With `--dry-run` no file SHALL be written. The output SHALL state that `discard` does not
revert the `.aird`.

#### Scenario: Dry run
- **WHEN** an aird merge with an open conflict runs with `--dry-run`
- **THEN** the conflict is reported and every `.aird` file is byte-identical afterwards

#### Scenario: Other files unchanged
- **WHEN** an aird merge runs
- **THEN** base's and theirs' `.aird` and `.model` files are byte-identical afterwards

### Requirement: Aird conflicts with CLI resolutions
Each open aird conflict SHALL be printed after the model conflicts as a `conflict` block with its
key prefixed `aird:`, the representation, the element type and feature, the base, mine and theirs
values, the model element it shows and, if any, the model conflict or change that caused it,
followed by `fix keep mine: nothing to do` and
`fix take theirs: merge <theirs> --base <base> --aird --take aird:<key>`. Running that fix line
SHALL resolve the conflict for theirs.

#### Scenario: Layout conflict
- **WHEN** A sets a node's x to 100 and B sets it to 200 from base 0
- **THEN** one `conflict` block with key `aird:<uid>.x` and values base 0, mine 100, theirs 200 is printed, A's `.aird` keeps 100, and the exit code is 4

#### Scenario: Take an aird conflict
- **WHEN** the printed `fix take theirs` line is run
- **THEN** A's `.aird` has x = 200, the conflict is reported as resolved and the exit code is 0

#### Scenario: Conflict caused by a model conflict
- **WHEN** an entity is renamed differently in A and B and its node is resized differently
- **THEN** the aird conflict names the entity and carries the model rename conflict as its cause

### Requirement: Noise and generated content are not reported as conflicts
Bookkeeping differences (`changeId`, computed tooltip text, UI state) and content the designer
generates from the model SHALL NOT be printed as conflicts. Representations whose generated content
kept mine SHALL be listed as `refresh <representation>`; the merged count SHALL be split into noise,
generated and user changes.

#### Scenario: changeId bumped on both sides
- **WHEN** A and B both touched the same representation
- **THEN** no conflict is printed for it and the merge exits 0

#### Scenario: Regenerated tree
- **WHEN** B regenerated a model tree that A only expanded
- **THEN** no conflict is printed and the tree is listed in a `refresh` line

### Requirement: Links to deleted model elements are reported
The aird merge SHALL print a `dangling` line for every representation element of the result whose
model element existed in mine's model before the merge and does not exist in the merged model.
Links that already pointed to no model element of mine before the merge SHALL only be counted in
one `already dangling <n>` line. The JSON SHALL list all of them with a `new` flag.

#### Scenario: Node of a deleted entity
- **WHEN** B deletes an entity and A moves that entity's diagram node
- **THEN** a `dangling` line names the node and the entity's `xmi:id`

#### Scenario: Stale links before the merge
- **WHEN** mine's `.aird` already links to model elements its model does not have, and the merge removes none
- **THEN** no `dangling` line is printed and one `already dangling <n>` line counts them

### Requirement: Repeatable aird merge
Running the same merge again SHALL merge no aird change again and SHALL report the still-open aird
conflicts with the same keys.

#### Scenario: Second run
- **WHEN** a merge that left one aird conflict open is run again
- **THEN** `merged 0 aird changes` is printed and the same `aird:` key is reported
