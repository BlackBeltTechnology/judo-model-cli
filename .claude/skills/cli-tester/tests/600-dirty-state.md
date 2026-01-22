# Dirty State Management Tests (600-699)

Tests for tracking unsaved changes. Use `--help` to discover exact command syntax.

---

## Test 601: Initial State is Clean

### Purpose
Verify no dirty state when model first loaded

### Precondition
- Fresh server start
- No previous dirty file

### Action
Check dirty/unsaved status

### Expected
- Status shows clean/no unsaved changes
- No dirty file in model directory

---

## Test 602: Mutation Sets Dirty State

### Purpose
Verify mutation marks model as dirty

### Precondition
- Server running
- State is clean

### Action
1. Run any mutation
2. Check status

### Expected
- Status shows dirty/unsaved changes

### Cleanup
Discard changes

---

## Test 603: Dirty File Created

### Purpose
Verify dirty file appears in model directory

### Precondition
- Server running
- State is clean

### Action
1. Run mutation
2. Wait for persistence (may need short delay)
3. Check model directory

### Expected
- .dirty file exists
- File is valid model format

### Cleanup
Discard changes

---

## Test 604: Multiple Mutations Stay Dirty

### Purpose
Verify dirty state persists across mutations

### Precondition
- Server running

### Action
1. Run mutation A
2. Run mutation B
3. Check status

### Expected
- Status still shows dirty
- All changes in memory

### Cleanup
Discard changes

---

## Test 605: Query Does Not Set Dirty

### Purpose
Verify read operations don't mark dirty

### Precondition
- Server running
- State is clean

### Action
1. Run queries
2. Check status

### Expected
- State remains clean
- No dirty file created

---

## Test 606: Save Clears Dirty State

### Purpose
Verify save removes dirty indicator

### Precondition
- Server running
- Dirty state (mutation performed)

### Action
1. Save changes
2. Check status

### Expected
- Status shows clean
- Dirty indicator removed

### Cleanup
Restore original model if needed

---

## Test 607: Save Persists to Original File

### Purpose
Verify save writes to source model file

### Precondition
- Server running
- Backup original model

### Action
1. Make mutation
2. Save
3. Check file modification time/content

### Expected
- Original file updated
- Contains new element

### Cleanup
Restore original model

---

## Test 608: Save Deletes Dirty File

### Purpose
Verify dirty file removed after save

### Precondition
- Server running
- Dirty file exists

### Action
1. Save changes
2. Check model directory

### Expected
- Dirty file no longer exists

### Cleanup
Restore original model

---

## Test 609: Discard Reverts Changes

### Purpose
Verify discard removes unsaved changes

### Precondition
- Server running
- Made mutations

### Action
1. Note element count
2. Create element
3. Discard
4. Check element count

### Expected
- Count unchanged from original
- Created element not found

---

## Test 610: Discard Clears Dirty State

### Purpose
Verify discard removes dirty indicator

### Precondition
- Server running
- Dirty state

### Action
1. Discard changes
2. Check status

### Expected
- Status shows clean

---

## Test 611: Discard Deletes Dirty File

### Purpose
Verify discard removes dirty file

### Precondition
- Server running
- Dirty file exists

### Action
1. Discard
2. Check model directory

### Expected
- Dirty file removed

---

## Test 612: Discard Requires Confirmation

### Purpose
Verify discard prompts when dirty

### Precondition
- Server running
- Unsaved changes

### Action
Attempt discard without force/confirmation

### Expected
- Prompts for confirmation or requires flag
- Changes not lost without explicit consent

---

## Test 613: Discard Force Skips Confirmation

### Purpose
Verify force flag bypasses confirmation

### Precondition
- Server running
- Unsaved changes

### Action
Discard with force flag

### Expected
- Changes discarded immediately
- No prompt

---

## Test 614: Status Shows Dirty Indicator

### Purpose
Verify status command shows dirty state

### Precondition
- Server running
- Dirty state

### Action
Get server status

### Expected
- Indicates unsaved changes present
- Clear visual indicator

---

## Test 615: Server Stop Blocked When Dirty

### Purpose
Verify normal stop refuses when dirty

### Precondition
- Server running
- Unsaved changes

### Action
Attempt normal stop

### Expected
- Stop rejected
- Message about unsaved changes
- Suggests force or save/discard

---

## Test 616: Server Stop Force Works When Dirty

### Purpose
Verify force stop works despite dirty state

### Precondition
- Server running
- Unsaved changes

### Action
Force stop server

### Expected
- Server stops
- Changes may be lost (dirty file may remain)

### Cleanup
Clean up session and dirty file

---

## Test 617: Dirty File Location

### Purpose
Verify dirty file in correct location

### Precondition
- Server running

### Action
1. Make mutation
2. Find dirty file

### Expected
- In same directory as model
- Named based on model file name

---

## Test 618: Dirty File Is Valid Model

### Purpose
Verify dirty file can be loaded as model

### Precondition
- Dirty file exists

### Action
Inspect dirty file format

### Expected
- Valid model format (XMI or similar)
- Contains changes
