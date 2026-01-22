# Model Reload Tests (750-799)

Tests for reloading models after transformation. Use `--help` to discover exact command syntax.

**Note**: These tests document the EXPECTED behavior after implementing the proposal in `/openspec/changes/derived-model-loading-pipeline/`.

---

## Test 750: Current discard behavior (ESM only)

### Purpose
Document current behavior: `discard --force` only reloads ESM, not derived models

### Precondition
- Server running
- PSM loaded (query PSM to trigger load)

### Action
1. Query PSM to confirm it's loaded
2. Check server status (PSM should show "loaded")
3. Run `discard --force`
4. Check server status again

### Expected (Current Behavior)
- PSM remains "loaded" (NOT invalidated)
- Only ESM would be reloaded if dirty
- Output: "No unsaved changes to discard" if ESM is clean

### Cleanup
None needed

---

## Test 751: Transform writes to default directory

### Purpose
Verify transform command writes models to cli-generated directory

### Precondition
- Server running with model

### Action
1. Run `transform --skip keycloak,liquibase`
2. Check output directory exists

### Expected
- Models written to `application/model/target/cli-generated/`
- Files: `*-psm.model`, `*-asm.model`, `*-rdbms_*.model`

### Cleanup
None (directory can be deleted)

---

## Test 752: Transform with custom output directory

### Purpose
Verify transform command respects `-o` option

### Precondition
- Server running with model

### Action
1. Run `transform -o /tmp/cli-test-output --skip keycloak,liquibase`
2. Check output directory

### Expected
- Models written to `/tmp/cli-test-output/`
- Same files as default location

### Cleanup
`rm -rf /tmp/cli-test-output`

---

## Test 753: Load from custom directory using --from

### Purpose
Verify `discard --all --from` loads from custom directory

### Precondition
- Transformed models in `/tmp/cli-test-output/`
- Server running

### Action
1. Run `discard --force --all --from /tmp/cli-test-output`
2. Query PSM to trigger load
3. Check server status

### Expected
- PSM loaded from custom directory
- Server logs show "Using custom derived model directory"

### Cleanup
Clean directory

---

## Test 754: Transform + reload workflow (default directory)

### Purpose
Test the simplest workflow using default output location

### Precondition
- Server running

### Action
1. Transform to default dir: `transform --skip keycloak,liquibase`
2. Run `discard --force --all`
3. Query PSM

### Expected
- Transform succeeds (outputs to `cli-generated/`)
- Discard with `--all` invalidates all models
- PSM reloads from `cli-generated/` (default priority)

### Cleanup
None needed

---

## Test 754b: Transform + reload workflow (custom directory with --from)

### Purpose
Test workflow with custom output directory using `--from` flag

### Precondition
- Server running

### Action
1. Transform to custom dir: `transform -o /tmp/cli-workflow --skip keycloak,liquibase`
2. Run `discard --force --all --from /tmp/cli-workflow`
3. Query PSM

### Expected
- Transform succeeds
- Discard with `--all --from` updates load path and invalidates all models
- PSM reloads from `/tmp/cli-workflow`

### Note
No server restart needed! The `--from` flag updates the load path at runtime.

### Cleanup
`rm -rf /tmp/cli-workflow`

---

## Test 755: Server status shows model load paths

### Purpose
Verify server status shows where models are loaded from

### Precondition
- Server running

### Action
Run `server status --verbose`

### Expected
- Shows which directory derived models load from
- Shows custom path if set via `discard --all --from`

---

## Test 756: DerivedModelWatcher detects file changes

### Purpose
Verify file watcher invalidates models when files change

### Precondition
- Server running
- PSM loaded
- Models in watched directory

### Action
1. Query PSM (loads it)
2. Touch/modify PSM file in derived models directory
3. Wait for watcher to detect
4. Check server status

### Expected
- PSM shows as "pending" (invalidated)
- Will reload on next query

### Note
Watcher only monitors one directory. If models are in different location, changes won't be detected.

---

## Test 757: Restart server to reload all models

### Purpose
Document current workaround: restart server to reload derived models

### Precondition
- Server running with loaded models
- New transformed models available

### Action
1. Run `server stop --force`
2. Start server with same options
3. Query models

### Expected
- All models reload from current file state
- Fresh state with no dirty flag

### Note
This is the current workaround until `discard --all` is implemented.

---

## Test 758: Model load priority (cli-generated vs generated-resources)

### Purpose
Verify model loading priority order

### Precondition
- Models exist in both:
  - `application/model/target/cli-generated/`
  - `application/model/target/generated-resources/model/`

### Action
1. Query PSM
2. Check which file was loaded (via logs or timestamp)

### Expected
- `cli-generated/` takes priority over `generated-resources/model/`
- Unless custom path set via `discard --all --from` overrides both
