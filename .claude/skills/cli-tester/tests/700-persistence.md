# Persistence & Recovery Tests (700-799)

Tests for data persistence and crash recovery. Use `--help` to discover exact command syntax.

---

## Test 701: Changes Survive Server Restart (Dirty File)

### Purpose
Verify unsaved changes recovered after restart

### Precondition
- Server running

### Action
1. Make mutation (creates dirty state)
2. Force stop server (leave dirty file)
3. Start server again
4. Query for created element

### Expected
- Element still exists
- Changes recovered from dirty file

### Cleanup
Discard changes

---

## Test 702: Crash Recovery - Dirty File Loaded

### Purpose
Verify crash recovery loads dirty file

### Precondition
- Server running
- Dirty file exists (mutation made)

### Action
1. Kill server abruptly (simulate crash)
2. Start server
3. Check for changes

### Expected
- Changes present
- Dirty state indicator shows

### Cleanup
Discard changes

---

## Test 703: Save Persists Permanently

### Purpose
Verify saved changes survive full restart

### Precondition
- Server running
- Backup original model

### Action
1. Make mutation
2. Save changes
3. Stop server
4. Clean all session data
5. Start fresh server
6. Query for changes

### Expected
- Changes present
- Loaded from original file (not dirty file)

### Cleanup
Restore original model

---

## Test 704: Dirty File Format Valid

### Purpose
Verify dirty file is loadable model

### Precondition
- Dirty file exists

### Action
Attempt to load dirty file as model directly

### Expected
- File is valid model format
- Contains model structure

### Cleanup
Discard changes

---

## Test 705: Clean Start - No Dirty File

### Purpose
Verify clean state when no dirty file exists

### Precondition
- No dirty file
- Clean session

### Action
Start server and check status

### Expected
- Clean state
- Model loaded from original file

---

## Test 706: Dirty File Takes Precedence

### Purpose
Verify dirty file loaded instead of original when present

### Precondition
- Original model
- Dirty file with different content

### Action
Start server and query

### Expected
- Gets content from dirty file
- Not from original file

### Cleanup
Discard changes

---

## Test 707: Save Updates Original File

### Purpose
Verify save modifies the source file

### Precondition
- Backup original model

### Action
1. Make mutation
2. Note original file timestamp
3. Save
4. Check file timestamp/content

### Expected
- File modified
- Contains new content

### Cleanup
Restore original model

---

## Test 708: Multiple Restarts Preserve Changes

### Purpose
Verify changes survive multiple restart cycles

### Precondition
- Server running

### Action
1. Make mutation
2. Restart server (force stop)
3. Make another mutation
4. Restart server
5. Query both changes

### Expected
- Both changes present

### Cleanup
Discard changes

---

## Test 709: Discard After Crash Recovery

### Purpose
Verify discard works after crash recovery

### Precondition
- Dirty file from previous crash

### Action
1. Start server (recovers from dirty)
2. Discard changes

### Expected
- Returns to original model
- Dirty file deleted

---

## Test 710: Save After Crash Recovery

### Purpose
Verify save works after crash recovery

### Precondition
- Backup original model
- Dirty file from previous crash

### Action
1. Start server (recovers from dirty)
2. Save changes

### Expected
- Original file updated
- Dirty file deleted

### Cleanup
Restore original model
