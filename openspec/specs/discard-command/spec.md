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

The `discard` command SHALL support a `--derived` flag that reloads only derived models (PSM, ASM, RDBMS, UI) while preserving the in-memory ESM state.

#### Scenario: Reload derived models with dirty ESM preserved
- **GIVEN** ESM has unsaved changes (dirty state)
- **WHEN** user runs `discard --derived --force`
- **THEN** derived models are invalidated and will reload on next query
- **AND** ESM remains in dirty state with unsaved changes intact
- **AND** dirty file marker is NOT deleted

#### Scenario: Reload derived from custom path
- **GIVEN** transformed models exist in `/tmp/cli-generated`
- **WHEN** user runs `discard --derived --from /tmp/cli-generated --force`
- **THEN** custom derived model path is set to `/tmp/cli-generated`
- **AND** derived models are invalidated
- **AND** next PSM/ASM/RDBMS query loads from `/tmp/cli-generated`

#### Scenario: Derived flag without force prompts for confirmation
- **WHEN** user runs `discard --derived` without `--force`
- **THEN** command prompts for confirmation
- **AND** shows message about reloading derived models

### Requirement: From Flag Requires Derived

The `--from <path>` option SHALL require the `--derived` flag.

#### Scenario: From without derived fails
- **WHEN** user runs `discard --from /tmp/models`
- **THEN** command returns error
- **AND** shows message: "--from requires --derived flag"

#### Scenario: From with derived succeeds
- **WHEN** user runs `discard --derived --from /tmp/models --force`
- **THEN** command sets custom path and invalidates derived models

