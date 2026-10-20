# Model Validation Tests (950-969)

Tests for ESM model validation. Use `--help` to discover exact command syntax.

---

## Test 951: Validate Clean Model

### Purpose
Verify validation succeeds on valid model

### Precondition
- Server running
- Model has no validation errors

### Action
Run `validate`

### Expected
- Exit code 0
- Message: "Validation successful - no errors found"
- No error details shown

---

## Test 952: Validate with Strict Mode

### Purpose
Verify --strict flag fails on warnings

### Precondition
- Server running
- Model may have warnings but no errors

### Action
Run `validate --strict` and `validate` on a model with an ESM error

### Expected
- Both exit non-zero when errors exist (`--strict` is deprecated; plain `validate` is already strict on errors)
- Warnings alone: exit code 0

---

## Test 953: Validate with Quiet Mode

### Purpose
Verify --quiet flag suppresses detailed output

### Precondition
- Server running

### Action
Run `validate --quiet`

### Expected
- Only summary shown (count of issues)
- Individual validation messages suppressed
- Exit code still reflects validation result

---

## Test 954: Validate with Strict and Quiet

### Purpose
Verify --strict and --quiet work together

### Precondition
- Server running

### Action
Run `validate --strict --quiet`

### Expected
- Only summary shown
- Exit code non-zero on errors
- Minimal output

---

## Test 955: Validate Invalid Model

### Purpose
Verify validation reports errors correctly

### Precondition
- Server running
- Model has validation errors (or create invalid state via mutation)

### Action
1. Create invalid element (missing required field or constraint violation)
2. Run `validate`

### Expected
- Reports validation errors
- Shows specific issues
- Non-strict mode: may return 0 or warning code
- Strict mode: returns 1

### Cleanup
Discard changes

---

## Test 956: Validate After Mutation

### Purpose
Verify validation works on modified model

### Precondition
- Server running
- Clean model

### Action
1. Create valid element
2. Run `validate`

### Expected
- Validation succeeds
- New element validated

### Cleanup
Discard changes

---

## Test 957: Validate Shows Issue Count

### Purpose
Verify validation reports count of issues

### Precondition
- Server running
- Model with multiple validation issues

### Action
Run `validate`

### Expected
- Shows count: "X issue(s) found" or "X warning(s)"
- Count is accurate

---

## Test 958: Validate Without Server

### Purpose
Verify validation requires server

### Precondition
- No server running

### Action
Run `validate` (which should auto-start server)

### Expected
- Server auto-starts
- Validation runs
- Works correctly

---

## Test 959: Validate Reports ESM-Specific Issues

### Purpose
Verify validation is ESM-aware

### Precondition
- Server running
- ESM model loaded

### Action
Run `validate` with known ESM constraint violations

### Expected
- Reports ESM-specific validation rules
- Error messages reference ESM concepts (EntityType, etc.)

---

## Test 960: Validate Does Not Modify Model

### Purpose
Verify validation is read-only

### Precondition
- Server running
- Clean state

### Action
1. Check dirty state
2. Run `validate`
3. Check dirty state again

### Expected
- Dirty state unchanged
- No mutations triggered
- Model remains unchanged

---

## Test 961: Validate Performance

### Purpose
Verify validation completes in reasonable time

### Precondition
- Server running
- Large model

### Action
Time `validate` execution

### Expected
- Completes within reasonable time (< 10 seconds for typical model)
- No timeout

---

## Test 962: Validate Output Format

### Purpose
Verify validation output is clear and actionable

### Precondition
- Server running
- Model with validation issues

### Action
Run `validate`

### Expected
- Issues clearly listed
- Each issue shows: type, message, location/FQN (if applicable)
- Human-readable format

---

## Test 963: Validate Help Documentation

### Purpose
Verify validate command is documented

### Action
Run `validate --help`

### Expected
- Describes validation purpose
- Documents --strict flag
- Documents --quiet flag
- Shows usage examples

---

## Test 964: Validate in CI/CD Context

### Purpose
Verify validation suitable for automation

### Precondition
- Server running

### Action
Run `validate` and capture exit code

### Expected
- Exit code 0 for valid model
- Exit code 1 for invalid model (or with --strict and warnings)
- Output parseable for CI logs

---

## Test 965: Validate After Discard

### Purpose
Verify validation state after discard

### Precondition
- Server running

### Action
1. Create invalid element
2. Validate (should fail)
3. Discard
4. Validate (should succeed if original model was valid)

### Expected
- Second validation succeeds
- Discarded changes not validated

---

## Test 966: Validate After Save

### Purpose
Verify validation after persisting changes

### Precondition
- Server running
- Valid mutations made

### Action
1. Create valid element
2. Save
3. Validate

### Expected
- Validation succeeds
- Saved changes validated correctly

### Cleanup
Restore original model

---

## Test 967: Validate Server Not Initialized

### Purpose
Verify error handling when server is not initialized

### Precondition
- Server running but error injected (manual test)

### Action
Run `validate` with server in error state

### Expected
- Clear error message
- Exit code 1
- Message: "Server not initialized" or similar

---

## Test 968: Validate ESM Not Loaded

### Purpose
Verify error handling when ESM model not loaded

### Precondition
- Server running but ESM model not bound

### Action
Run `validate`

### Expected
- Error message: "ESM model not loaded"
- Exit code 1

---

## Test 969: Validate Version Compatibility

### Purpose
Verify validation works with current ESM metamodel version

### Precondition
- Server running
- Current ESM metamodel loaded

### Action
Run `validate`

### Expected
- No metamodel version errors
- Validation rules apply correctly
- Compatible with current ESM version

---

## Test 960: Validate Sees Unsaved Edits

### Purpose
Validation runs on the in-memory model, not the file on disk (field report 0002)

### Precondition
- Server running, clean model

### Action
1. `create -t TransferObjectType --ns <pkg> -n Bare`
2. `validate --skip esm2ui,transform`

### Expected
- The ESM step reflects the new element (no save needed)
- `--skip esm2ui,transform` finishes in seconds

### Cleanup
`discard --force`

---

## Test 961: UI Validation Reports Real Constraints

### Purpose
UI EVL never reports "All constraints have been satisfied" as a failure (field report 0004)

### Action
Run `validate --model ui` (esm2ui + UI EVL on the in-memory model; takes minutes on a large model)

### Expected
- Each finding: `error ui <constraint> <element>: <message>` or `warn ...`
- The masking message never appears
- Exit non-zero only when there are UI errors

---

## Test 962: Transform Dry-Run Names the Stage

### Action
Run `validate --skip esm2ui` (transform dry-run included)

### Expected
- `Transform dry-run passed`, or `error transform <stage>: <message>` with a non-zero exit
- Nothing is written to the output directory

---

## Test 963: Edits Never Run the Expensive Steps

### Action
`create`/`update` any element; time the command

### Expected
- Returns in seconds; output has no esm2ui/transform log lines
- ESM EVL findings appear as `warn` lines
