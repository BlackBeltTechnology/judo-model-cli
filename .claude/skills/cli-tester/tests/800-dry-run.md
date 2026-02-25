# Dry-Run Mode Tests (800-899)

Tests for preview/dry-run functionality. Use `--help` to discover exact command syntax.

---

## Test 801: Create Dry-Run Shows Preview

### Purpose
Verify create dry-run shows what would be created

### Precondition
- Server running

### Action
Run create with dry-run flag

### Expected
- Shows element that would be created
- Shows type, name, namespace
- Shows any attributes specified

---

## Test 802: Create Dry-Run No Actual Change

### Purpose
Verify dry-run doesn't modify model

### Precondition
- Server running
- Note element count

### Action
1. Run create with dry-run
2. Check element count
3. Check dirty state

### Expected
- Count unchanged
- State still clean

---

## Test 803: Update Dry-Run Shows Changes

### Purpose
Verify update dry-run shows what would change

### Precondition
- Server running
- Element exists

### Action
Run update with dry-run flag

### Expected
- Shows target element
- Shows attributes that would change
- May show before/after values

---

## Test 804: Update Dry-Run No Actual Change

### Purpose
Verify update dry-run doesn't modify

### Precondition
- Server running
- Element exists

### Action
1. Run update with dry-run
2. Query element
3. Check dirty state

### Expected
- Element unchanged
- State still clean

---

## Test 805: Delete Dry-Run Shows Target

### Purpose
Verify delete dry-run shows what would be deleted

### Precondition
- Server running
- Element exists

### Action
Run delete with dry-run flag

### Expected
- Shows target element FQN
- Shows any options (force, recursive)

---

## Test 806: Delete Dry-Run No Actual Deletion

### Purpose
Verify delete dry-run doesn't remove element

### Precondition
- Server running
- Element exists

### Action
1. Run delete with dry-run
2. Query for element

### Expected
- Element still exists
- State still clean

---

## Test 807: Dry-Run with Force Flag

### Purpose
Verify dry-run shows force option

### Precondition
- Server running

### Action
Run mutation with both dry-run and force flags

### Expected
- Output shows force would be applied
- No actual change

---

## Test 808: Dry-Run with Recursive Flag

### Purpose
Verify dry-run shows recursive option

### Precondition
- Server running

### Action
Run delete with dry-run and recursive flags

### Expected
- Output shows recursive would be applied
- Lists affected elements if applicable

---

## Test 809: Dry-Run with All Options

### Purpose
Verify dry-run works with complex options

### Precondition
- Server running

### Action
Run mutation with multiple options plus dry-run

### Expected
- All options shown in preview
- No actual change

---

## Test 810: Dry-Run Exit Code

### Purpose
Verify dry-run returns success exit code

### Precondition
- Server running

### Action
Run valid dry-run command

### Expected
- Exit code 0
- Preview shown

---

## Test 811: Dry-Run Invalid Operation

### Purpose
Verify dry-run catches errors

### Precondition
- Server running

### Action
Run invalid operation with dry-run (e.g., update non-existent)

### Expected
- Error reported
- Non-zero exit code
- No change attempted

---

## Test 812: Dry-Run Output Format

### Purpose
Verify dry-run output is clear and readable

### Precondition
- Server running

### Action
Run dry-run command

### Expected
- Clear indication this is dry-run
- Structured preview information
- Easy to understand what would happen
