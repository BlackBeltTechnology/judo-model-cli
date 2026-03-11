# model-validation Specification

## Purpose
The `validate` command runs model-specific validators (EVL-based) against loaded JUDO models to check structural and semantic correctness.

## Architecture
- `ValidateCommand` — Picocli command that delegates to `ModelSchemaRegistry` validators.
- Each `GenericModelSchema` holds a `ModelValidator` implementation from the corresponding `judo-meta-*` library (e.g., `EsmValidatorImpl`, `PsmValidatorImpl`, `AsmValidatorImpl`, `RdbmsValidatorImpl`, `UiValidatorImpl`).
- Validators are invoked via `ModelSchemaRegistry.validate(modelType, logger)` or `validateAll(logger)`.

## Requirements

### Requirement: Validate specific models
The `--model` option SHALL accept a comma-separated list of model types to validate.

#### Scenario: Validate ESM only
- **GIVEN** ESM and PSM models are loaded
- **WHEN** `validate --model esm` is invoked
- **THEN** only the ESM model is validated

#### Scenario: Validate multiple models
- **GIVEN** all models are loaded
- **WHEN** `validate --model esm,psm,asm` is invoked
- **THEN** ESM, PSM, and ASM models are validated

### Requirement: Validate all models
The `--all` flag SHALL validate every loaded model.

#### Scenario: Validate all
- **GIVEN** ESM, PSM, ASM, and RDBMS models are loaded
- **WHEN** `validate --all` is invoked
- **THEN** all four models are validated and results are reported

### Requirement: Strict mode
The `--strict` flag SHALL cause the command to return a non-zero exit code if any validation issues are found.

#### Scenario: Strict mode with failures
- **GIVEN** an ESM model with validation warnings
- **WHEN** `validate --model esm --strict` is invoked
- **THEN** the command returns exit code 1

#### Scenario: Non-strict mode with failures
- **GIVEN** an ESM model with validation warnings
- **WHEN** `validate --model esm` is invoked (without `--strict`)
- **THEN** warnings are printed but the command returns exit code 0
