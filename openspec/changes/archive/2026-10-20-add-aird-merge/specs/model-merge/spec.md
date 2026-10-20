# Spec Delta

## MODIFIED Requirements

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
