# Model Reload Tests (750-799)

Tests for reloading models after transformation. Use `--help` to discover exact command syntax.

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

### Expected
- PSM remains "loaded" (NOT invalidated)
- Only ESM would be reloaded if dirty
- Output (stdout): `discarded nothing: no unsaved changes` if ESM is clean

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

## Test 753: discard --derived loads from official directory first

### Purpose
Verify `discard --derived --force` resets to official Maven build output (generated-resources/model/, falling back to cli-generated/)

### Precondition
- Server running
- Models exist in `application/model/target/generated-resources/model/`

### Action
1. Run `discard --derived --force`
2. Query PSM with verbose logging
3. Check which directory PSM is loaded from

### Expected
- PSM loaded from `generated-resources/model/` (cli-generated/ only if the official file is missing)
- Verbose log (stderr): "Reloading derived models (generated-resources/model/, then cli-generated/)..."
- Output (stdout): `derived reset`

### Cleanup
None needed

---

## Test 754: Transform + reload workflow using --load flag

### Purpose
Test the workflow using `transform --load` to auto-load transformed models

### Precondition
- Server running

### Action
1. Transform with auto-load: `transform --skip keycloak,liquibase --load`
2. Query PSM with verbose logging
3. Check which directory PSM is loaded from

### Expected
- Transform succeeds (outputs to `cli-generated/`)
- After transform, derived models are automatically loaded from `cli-generated/`
- PSM loads from `cli-generated/` (verbose log: "Using derived model directory: …/cli-generated")

### Cleanup
None needed

---

## Test 754b: Transform --load with custom output directory

### Purpose
Test workflow with custom output directory using `--load` flag

### Precondition
- Server running

### Action
1. Transform to custom dir with auto-load: `transform -o /tmp/cli-workflow --skip keycloak,liquibase --load`
2. Query PSM with verbose logging

### Expected
- Transform succeeds to `/tmp/cli-workflow`
- Derived models automatically loaded from `/tmp/cli-workflow`
- PSM loads from `/tmp/cli-workflow`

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
- Shows experimental path if set via `transform --load`

---

## Test 756: DerivedModelWatcher detects file changes

### Purpose
Verify file watcher invalidates models when files change

### Precondition
- Server running
- PSM loaded
- Models in watched directory (generated-resources/model/)

### Action
1. Query PSM (loads it)
2. Touch/modify PSM file in derived models directory
3. Wait for watcher to detect
4. Check server status

### Expected
- PSM shows as "pending" (invalidated)
- Will reload on next query

### Note
Watcher only monitors official directory (generated-resources/model/). cli-generated/ is NOT watched.

---

## Test 757: Restart server to reload all models

### Purpose
Document alternative: restart server to reload all models including ESM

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
Use this only if you need to reload ESM from file. For derived models only, use `discard --derived`.

---

## Test 758: Model load priority with transform --load

### Purpose
Verify model loading after `transform --load`

### Precondition
- Models exist in both:
  - `application/model/target/cli-generated/`
  - `application/model/target/generated-resources/model/`

### Action
1. Run `transform --load --skip keycloak,liquibase`
2. Query PSM with verbose logging
3. Check which file was loaded

### Expected
- After `transform --load`: PSM loads from `cli-generated/` (experimental)
- After `discard --derived --force`: PSM loads from `generated-resources/model/` (official)

---

## Test 759: discard --from requires --derived or --all

### Purpose
Verify `--from <dir>` works with `--derived` and is refused without it

### Precondition
- Server running
- Transformed models in `/tmp/test` (e.g. `transform -o /tmp/test`)

### Action
1. Run `discard --derived --from /tmp/test --force`
2. Run `discard --from /tmp/test --force`

### Expected
- Step 1: exit 0, output `derived reset; first from /tmp/test`; next PSM query loads from `/tmp/test`
- Step 2: exit 1, output `error --from requires --derived (or --all)` plus a `fix` line

### Note
`transform -o <path> --load` is the one-step alternative.

### Cleanup
`discard --derived --force`

---

## Test 760: Dirty ESM preservation with --derived

### Purpose
Verify `discard --derived` preserves dirty ESM state

### Precondition
- Server running with clean ESM

### Action
1. Create an entity (makes ESM dirty)
2. Verify entity exists and ESM is dirty
3. Run `discard --derived --force`
4. Verify ESM still dirty
5. Verify entity still exists

### Expected
- After `discard --derived`:
  - ESM remains dirty
  - Created entity still exists in ESM
  - Derived models are invalidated
- Output: `derived reset`

### Cleanup
`discard --force` (to reload clean ESM)

---

## Test 761: Dirty ESM + transform --load + query workflow

### Purpose
Test the complete workflow: edit ESM, transform with --load, query derived with consistent state

### Precondition
- Server running with clean ESM

### Action
1. Create entity: `create -t EntityType --ns demo -n WorkflowTest`
2. Transform with load: `transform --skip keycloak,liquibase --load`
3. Query ESM: verify entity exists
4. Query PSM: verify entity exists (transformed from dirty ESM)

### Expected
- ESM has entity (dirty in memory)
- PSM has entity (loaded from transform output)
- Tracing works (both models consistent)

### Cleanup
1. `discard --force` (reload clean ESM)
2. `discard --derived --force` (reset to official derived models)

---

## Test 762: transform --load auto-loads derived models

### Purpose
Verify `transform --load` automatically loads transformed models into memory

### Precondition
- Server running
- PSM currently loaded from official directory

### Action
1. Query PSM (loads from official)
2. Run `transform --load --skip keycloak,liquibase`
3. Query PSM with verbose logging

### Expected
- Output (stdout): `loaded derived models from <abs>/cli-generated`
- Verbose log (stderr): "Loading transformed models into memory..."
- PSM query shows loading from cli-generated/ directory

### Cleanup
`discard --derived --force`

---

## Test 763: discard --derived clears experimental path

### Purpose
Verify `discard --derived` resets from experimental to official models

### Precondition
- Server running
- Experimental models loaded via `transform --load`

### Action
1. Run `transform --load --skip keycloak,liquibase`
2. Verify PSM loads from cli-generated/
3. Run `discard --derived --force`
4. Query PSM with verbose logging

### Expected
- Before discard: PSM from cli-generated/
- After discard: PSM from generated-resources/model/
- Output: `derived reset`

### Cleanup
None needed

---

## Test 764: Transform without --load does not reload models

### Purpose
Verify `transform` without `--load` only generates files, doesn't reload

### Precondition
- Server running
- PSM loaded from official directory

### Action
1. Query PSM (loads from official)
2. Run `transform -o /tmp/no-load-test --skip keycloak,liquibase` (no --load)
3. Query PSM with verbose logging

### Expected
- Transform outputs files to /tmp/no-load-test
- No "Loading transformed models" message
- PSM still loads from official directory (unchanged)

### Cleanup
`rm -rf /tmp/no-load-test`
