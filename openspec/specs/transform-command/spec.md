# transform-command Specification

## Purpose
The `transform` command runs the ESM → PSM/ASM/RDBMS/UI model pipeline, writing derived models to `cli-generated/` (or `-o <dir>`), and with `--load` makes them the in-memory derived models for querying without a server restart.

## Requirements

### Requirement: Load After Transform

The `transform` command SHALL support a `--load` flag that automatically loads the transformed derived models into memory after successful transformation.

#### Scenario: Transform with --load using default output
- **GIVEN** ESM is loaded (clean or dirty)
- **WHEN** user runs `transform --load`
- **THEN** transformation outputs to `cli-generated/`
- **AND** derived models are loaded from `cli-generated/`
- **AND** ESM state is preserved (dirty state not cleared)
- **AND** next query uses the newly transformed models

#### Scenario: Transform with --load and custom output
- **GIVEN** ESM is loaded
- **WHEN** user runs `transform -o /tmp/custom --load`
- **THEN** transformation outputs to `/tmp/custom`
- **AND** derived models are loaded from `/tmp/custom`
- **AND** next query uses models from `/tmp/custom`

#### Scenario: Transform without --load does not reload
- **GIVEN** derived models are loaded in memory
- **WHEN** user runs `transform` without `--load`
- **THEN** transformation outputs files
- **AND** in-memory derived models are NOT changed
- **AND** user must run `transform --load` or restart server to pick up changes

#### Scenario: Transform --load on failure does not reload
- **GIVEN** transformation will fail (e.g., validation errors)
- **WHEN** user runs `transform --load`
- **AND** transformation fails
- **THEN** derived models are NOT reloaded
- **AND** previous in-memory state is preserved
