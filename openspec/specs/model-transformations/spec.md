# model-transformations Specification

## Purpose
The `transform` command runs the JUDO model transformation pipeline (ESM → PSM → ASM → RDBMS → Liquibase) using the `EsmDefaultWorkflow` from the `judo-tatami-workflow` library.

## Architecture
- `TransformCommand` — Picocli command that builds `DefaultWorkflowSetupParameters` with skip flags and output directory, invokes `EsmDefaultWorkflow`, then saves generated models via `DefaultWorkflowSave`.
- Transformations run in parallel by default; `--sequential` forces serial execution.
- Output directory resolution: `--model-dir` > `--output-dir` > default (derived from project layout).
- After transformation, derived models can be reloaded via `discard --all --from <output-dir>`.

## Requirements

### Requirement: Full pipeline execution
The `transform` command SHALL execute the complete ESM → PSM → ASM → RDBMS transformation pipeline by default.

#### Scenario: Default transformation
- **GIVEN** a loaded ESM model
- **WHEN** `transform` is invoked without skip flags
- **THEN** PSM, ASM, RDBMS, and Liquibase models are generated in the output directory

### Requirement: Skip specific steps
The `--skip` option SHALL allow skipping named transformation steps as a comma-separated list.

#### Scenario: Skip RDBMS and Liquibase
- **GIVEN** a loaded ESM model
- **WHEN** `transform --skip rdbms,liquibase` is invoked
- **THEN** PSM and ASM models are generated but RDBMS and Liquibase are skipped

#### Scenario: Generate only PSM
- **GIVEN** a loaded ESM model
- **WHEN** `transform --skip psm2asm` is invoked
- **THEN** only the PSM model is generated

### Requirement: Parallel execution
Transformations SHALL run in parallel by default for performance.

#### Scenario: Sequential mode
- **GIVEN** a loaded ESM model
- **WHEN** `transform --sequential` is invoked
- **THEN** transformation steps run sequentially

### Requirement: Custom output directory
The `--model-dir` and `--output-dir` options SHALL direct generated model output to a custom location.

#### Scenario: Custom model directory
- **GIVEN** a loaded ESM model
- **WHEN** `transform --model-dir /tmp/models` is invoked
- **THEN** generated models are written to `/tmp/models`

### Requirement: Post-transform validation
The `--validate` flag SHALL trigger model validation after transformation completes.

#### Scenario: Validate after transform
- **GIVEN** a loaded ESM model
- **WHEN** `transform --validate` is invoked
- **THEN** generated models are validated and any issues are reported

### Requirement: Exit code reflects workflow status
The command SHALL return exit code 0 on success and non-zero if the workflow reports errors.

#### Scenario: Transformation failure
- **GIVEN** an ESM model with errors preventing transformation
- **WHEN** `transform` is invoked
- **THEN** the command returns a non-zero exit code and prints error details
