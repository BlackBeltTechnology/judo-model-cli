# model-persistence Specification

## Purpose
The save/discard commands and the `PersistenceThread` manage in-memory model changes, dirty state tracking, and crash recovery for ESM models.

## Architecture
- `SaveCommand` — Writes the in-memory ESM model to the original `.model` file using EMF resource serialization (UTF-8). Clears dirty state and deletes the `.dirty` file.
- `DiscardCommand` — Reloads the ESM model from file, discarding in-memory changes. With `--all`, also reloads derived models. With `--all --from <dir>`, loads derived models from a custom directory.
- `PersistenceThread` — Background thread (500ms interval) that periodically writes dirty model state to a `.dirty` file for crash recovery. Uses a shared `ReentrantLock` with mutation commands.
- Dirty file path: `model.xmi` → `.model.xmi.dirty` (hidden file).

## Requirements

### Requirement: Save in-memory changes
The `save` command SHALL persist the current in-memory ESM model to the original model file.

#### Scenario: Save after mutations
- **GIVEN** ESM elements have been created/updated/deleted in memory
- **WHEN** `save` is invoked
- **THEN** the model file is overwritten with the current in-memory state and the dirty flag is cleared

### Requirement: Discard changes
The `discard` command SHALL reload the ESM model from file, reverting all in-memory changes.

#### Scenario: Discard without force
- **GIVEN** unsaved changes exist
- **WHEN** `discard` is invoked without `--force`
- **THEN** a confirmation prompt is shown before discarding

#### Scenario: Discard with force
- **GIVEN** unsaved changes exist
- **WHEN** `discard --force` is invoked
- **THEN** the model is reloaded immediately without confirmation

### Requirement: Reload all models
The `discard --all` command SHALL reload both ESM and all derived models (PSM, ASM, RDBMS, UI).

#### Scenario: Reload from custom directory
- **GIVEN** derived models were generated to `/tmp/output`
- **WHEN** `discard --force --all --from /tmp/output` is invoked
- **THEN** ESM is reloaded from the original file and derived models are loaded from `/tmp/output`

### Requirement: Dirty state tracking
The `PersistenceThread` SHALL maintain an atomic dirty flag that is set on any ESM mutation and cleared on save/discard.

#### Scenario: Dirty file creation
- **GIVEN** a clean model (no dirty file)
- **WHEN** an ESM element is created or updated
- **THEN** the persistence thread writes a `.dirty` file within 500ms

#### Scenario: Dirty file removal on save
- **GIVEN** a dirty model with a `.dirty` file
- **WHEN** `save` is invoked
- **THEN** the `.dirty` file is deleted

### Requirement: Thread-safe model access
All mutation and persistence operations SHALL use a shared `ReentrantLock` to prevent concurrent model access.

#### Scenario: Concurrent mutation and persistence
- **GIVEN** a mutation is in progress
- **WHEN** the persistence thread attempts to write
- **THEN** the persistence thread blocks until the mutation completes
