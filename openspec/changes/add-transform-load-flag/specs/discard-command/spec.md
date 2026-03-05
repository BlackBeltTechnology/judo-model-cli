## MODIFIED Requirements

### Requirement: Derived-Only Model Reload

The `discard --derived` command SHALL reload derived models (PSM, ASM, RDBMS, UI) from the official Maven build output directory (`generated-resources/model/`), resetting to the official build state.

#### Scenario: Reload official derived models
- **GIVEN** derived models exist in `generated-resources/model/`
- **WHEN** user runs `discard --derived --force`
- **THEN** derived models are invalidated
- **AND** models reload from `generated-resources/model/` on next query
- **AND** any experimental model path is cleared
- **AND** ESM state is preserved

#### Scenario: Discard derived clears experimental path
- **GIVEN** user previously ran `transform --load` (experimental models loaded)
- **WHEN** user runs `discard --derived --force`
- **THEN** experimental path is cleared
- **AND** derived models reload from official `generated-resources/model/`

#### Scenario: Derived flag without force prompts for confirmation
- **WHEN** user runs `discard --derived` without `--force`
- **THEN** command prompts for confirmation
- **AND** shows message about reloading official derived models

## REMOVED Requirements

### Requirement: From Flag Requires Derived

**Reason**: The `--from` flag is removed. Loading from custom paths is now handled by `transform --load`. The `discard --derived` command should always reset to official Maven build state.

**Migration**: Use `transform -o <path> --load` instead of `discard --derived --from <path>`.

#### Scenario: From flag removed
- **WHEN** user runs `discard --derived --from /tmp/models`
- **THEN** command shows error: "Unknown option: '--from'"
