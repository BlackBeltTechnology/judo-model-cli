# Discard Command

## Purpose

The `discard` command manages model state by reloading ESM from the original source file or reloading derived models from configured directories.

## Requirements

### Requirement: ESM Discard

The `discard` command SHALL reload ESM from the original source file when run without the `--derived` flag, clearing the dirty state.

#### Scenario: Discard dirty ESM
- **GIVEN** ESM has unsaved changes (dirty state)
- **WHEN** user runs `discard --force`
- **THEN** ESM is reloaded from the original file
- **AND** dirty state is cleared
- **AND** dirty file marker is deleted

#### Scenario: No changes to discard
- **GIVEN** ESM has no unsaved changes
- **WHEN** user runs `discard`
- **THEN** command outputs "No unsaved changes to discard"
- **AND** returns success (exit code 0)

### Requirement: Derived-Only Model Reload

The `discard --derived` command SHALL reset derived models (PSM, ASM, RDBMS, UI) while preserving the in-memory ESM state. Without `--from`, it SHALL clear any experimental model path (set by `transform --load`) and reload from the official Maven build output (`generated-resources/model/`), falling back to `cli-generated/`. With `--from <dir>`, that directory SHALL be searched first.

#### Scenario: Reload official derived models
- **GIVEN** derived models exist in `generated-resources/model/`
- **WHEN** user runs `discard --derived --force`
- **THEN** derived models are invalidated
- **AND** models reload from `generated-resources/model/` on next query
- **AND** any experimental model path is cleared
- **AND** ESM state is preserved (dirty file marker is NOT deleted)

#### Scenario: Reload derived models with dirty ESM preserved
- **GIVEN** ESM has unsaved changes (dirty state)
- **WHEN** user runs `discard --derived --force`
- **THEN** derived models are invalidated and will reload on next query
- **AND** ESM remains in dirty state with unsaved changes intact
- **AND** dirty file marker is NOT deleted

#### Scenario: Discard derived clears experimental path
- **GIVEN** user previously ran `transform --load` (experimental models loaded)
- **WHEN** user runs `discard --derived --force`
- **THEN** experimental path is cleared
- **AND** derived models reload from official `generated-resources/model/`

#### Scenario: Reload derived from custom path
- **GIVEN** transformed models exist in `/tmp/cli-generated`
- **WHEN** user runs `discard --derived --from /tmp/cli-generated --force`
- **THEN** `/tmp/cli-generated` is searched first for derived models
- **AND** derived models are invalidated
- **AND** output is `derived reset; first from /tmp/cli-generated`

#### Scenario: Derived flag without force prompts for confirmation
- **WHEN** user runs `discard --derived` without `--force`
- **THEN** command returns error `discard --derived resets derived models; confirm with --force`
- **AND** prints a `fix` line with the `--force` command

### Requirement: From Flag Requires Derived

The `--from <path>` option SHALL require the `--derived` or `--all` flag.

#### Scenario: From without derived fails
- **WHEN** user runs `discard --from /tmp/models`
- **THEN** command returns error `--from requires --derived (or --all)`

#### Scenario: From with derived succeeds
- **WHEN** user runs `discard --derived --from /tmp/models --force`
- **THEN** command sets the custom path and invalidates derived models

### Requirement: Discard All

The `discard` command SHALL support an `--all` flag that discards unsaved ESM edits AND resets derived models in one step, requiring `--force` and accepting `--from`.

#### Scenario: Discard all with force
- **GIVEN** ESM has unsaved changes and experimental derived models are loaded
- **WHEN** user runs `discard --all --force`
- **THEN** ESM is reloaded from the original file and dirty state is cleared
- **AND** derived models reset to the official build output

#### Scenario: Discard all without force is refused
- **WHEN** user runs `discard --all` without `--force`
- **THEN** command returns an error and a `fix` line with `--force`
