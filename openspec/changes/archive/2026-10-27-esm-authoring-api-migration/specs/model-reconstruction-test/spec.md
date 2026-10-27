## REMOVED Requirements

### Requirement: Reference targets
**Reason**: Reconstruction is no longer a Maven test with committed targets. Northwind is too old to judge the CLI by.
**Migration**: Run the `model-reconstruction` skill on any ESM `.model`.

### Requirement: Seed holds only the model root
**Reason**: Replaced by the skill's `recon.sh seed` (see "Reconstruction tools").
**Migration**: `recon.sh seed <ref> <out>`.

### Requirement: Scripts use only the public CLI surface
**Reason**: There are no committed scripts. The rule moves to the "Agent-driven reconstruction" requirement.
**Migration**: None.

### Requirement: Derived and automatic elements are not created explicitly
**Reason**: There are no committed scripts. The agent builds Designer-style through the CLI.
**Migration**: None.

### Requirement: No workarounds for CLI defects
**Reason**: An agent run may work around a defect to keep going. The report records every workaround as a `cli-defect`.
**Migration**: None.

### Requirement: Replay is deterministic
**Reason**: There is no script replay. Scoring stays deterministic (see "Reconstruction tools").
**Migration**: None.

### Requirement: Known-differences ledger
**Reason**: There are no committed targets, so there is no ledger. Remaining differences go into the run report and into findings.
**Migration**: None.

### Requirement: Coverage report
**Reason**: Not needed for the minimal skill.
**Migration**: None.

### Requirement: Run entry points
**Reason**: `ReconstructionTest` and the jar replay are removed.
**Migration**: `.pi/skills/model-reconstruction/recon.sh`.

## MODIFIED Requirements

### Requirement: Canonical comparison
`recon.sh compare <reference> <rebuilt>` SHALL compare both models in an xmi:id-free canonical form (`<containment path>|<feature>` → value, paths from names, references as target paths, `<feature>.order` for containment order). It SHALL print `score matched= missing= extra= changed= of=` followed by the difference lines, and SHALL exit 0 only when the models are identical. `--scope` limits the comparison to path prefixes and `--limit 0` prints all differences.

#### Scenario: Identical model passes
- **WHEN** a model is compared with itself
- **THEN** missing, extra and changed are 0 and the exit code is 0

#### Scenario: Difference is reported precisely
- **WHEN** the rebuilt model lacks, adds or changes a value
- **THEN** a `missing`, `extra` or `changed` line names the canonical key with the reference and/or rebuilt value, and the exit code is 1

## ADDED Requirements

### Requirement: Reconstruction tools
The `model-reconstruction` skill SHALL provide `recon.sh seed | describe | compare`. The tools compile on demand against the standalone jar and are not part of the Maven build. `seed` writes the reference root with its attributes only. `describe` prints the scoped reference as a readable element tree.

#### Scenario: Tools without a Maven test
- **WHEN** `mvn test` runs
- **THEN** no reconstruction test or reconstruction resource is part of it

### Requirement: Agent-driven reconstruction
An agent following the skill SHALL ask the user for the reference `.model` (the file or a path to it) and SHALL NOT choose one itself. It SHALL change the model only through CLI commands, SHALL read the reference only through `recon.sh describe`, and SHALL finish with a report: the final score, plus the remaining differences and workarounds grouped by cause, each with a verdict `cli-defect` or `not-expressible`. Every `cli-defect` SHALL become a finding.

#### Scenario: Reference comes from the user
- **WHEN** the skill starts without a reference
- **THEN** the agent asks the user for a `.model` file or a path before building anything

#### Scenario: Report of a run
- **WHEN** the agent finishes a run on the user's reference
- **THEN** the report shows the final score and lists each workaround as a `cli-defect` with its command and message
