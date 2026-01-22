# Error Handling Tests (900-999)

Tests for error conditions and edge cases. Use `--help` to discover exact command syntax.

---

## Test 901: Invalid Model Path

### Purpose
Verify handling of non-existent model file

### Precondition
- File does not exist at path

### Action
Run command with invalid model path

### Expected
- Error about file not found
- Non-zero exit code
- Helpful error message

---

## Test 902: Invalid Model Format

### Purpose
Verify handling of non-model file

### Precondition
- File exists but is not a valid model

### Action
Run command with invalid model file

### Expected
- Error about invalid format
- Non-zero exit code

---

## Test 903: Permission Denied - Model File

### Purpose
Verify handling of unreadable model file

### Precondition
- Model file exists but no read permission

### Action
Run command against unreadable file

### Expected
- Permission denied error
- Non-zero exit code

---

## Test 904: Permission Denied - Session Directory

### Purpose
Verify handling of unwritable session directory

### Precondition
- Session base directory not writable

### Action
Run command

### Expected
- Appropriate error
- Non-zero exit code

---

## Test 905: Invalid Query Syntax

### Purpose
Verify handling of malformed query

### Precondition
- Server running

### Action
Run query with invalid syntax

### Expected
- Parse/syntax error
- Non-zero exit code
- Points to error location if possible

---

## Test 906: Unknown Query Field

### Purpose
Verify handling of non-existent field

### Precondition
- Server running

### Action
Query unknown field name

### Expected
- Error about unknown field
- Non-zero exit code

---

## Test 907: Unknown Type

### Purpose
Verify handling of non-existent type

### Precondition
- Server running

### Action
Query/create with unknown type

### Expected
- Error about unknown type
- Non-zero exit code

---

## Test 908: Element Not Found for Update

### Purpose
Verify handling of update to non-existent element

### Precondition
- Server running

### Action
Update non-existent FQN

### Expected
- Error about element not found
- Non-zero exit code

---

## Test 909: Element Not Found for Delete

### Purpose
Verify handling of delete of non-existent element

### Precondition
- Server running

### Action
Delete non-existent FQN

### Expected
- Error about element not found
- Non-zero exit code

---

## Test 910: Duplicate Element Name

### Purpose
Verify handling of name collision

### Precondition
- Server running
- Element with name exists

### Action
Create element with same name in same namespace

### Expected
- Error or warning about duplicate
- Behavior may vary by implementation

### Cleanup
Discard if created

---

## Test 911: Invalid Attribute Value

### Purpose
Verify handling of wrong value type

### Precondition
- Server running

### Action
Set boolean field to non-boolean value

### Expected
- Type/validation error
- Non-zero exit code

---

## Test 912: Invalid FQN Format

### Purpose
Verify handling of malformed FQN

### Precondition
- Server running

### Action
Resolve FQN with invalid format

### Expected
- Returns not found or format error
- No crash

---

## Test 913: Empty Query

### Purpose
Verify handling of empty query string

### Precondition
- Server running

### Action
Run query with empty string

### Expected
- Error about empty query
- Non-zero exit code

---

## Test 914: Missing Required Argument

### Purpose
Verify handling of missing required args

### Precondition
- Server running

### Action
Run command missing required argument

### Expected
- Error about missing argument
- Shows usage/help
- Non-zero exit code

---

## Test 915: Unknown Command

### Purpose
Verify handling of non-existent command

### Precondition
- CLI available

### Action
Run unknown subcommand

### Expected
- Unknown command error
- May suggest similar commands
- Non-zero exit code

---

## Test 916: Network Error Simulation

### Purpose
Verify handling of connection issues

### Precondition
- Server port known but not responding

### Action
Run command against unresponsive server

### Expected
- Timeout or connection error
- Doesn't hang forever
- May attempt recovery

---

## Test 917: Disk Full Handling

### Purpose
Verify handling of disk space issues

### Note
Difficult to test automatically

### Expected
- Appropriate error on save
- No data corruption

---

## Test 918: Very Long Input

### Purpose
Verify handling of extremely long strings

### Precondition
- Server running

### Action
Create/update with very long name or description

### Expected
- Accepts or rejects with clear limit
- No crash or buffer overflow

---

## Test 919: Special Characters in Input

### Purpose
Verify handling of quotes, escapes, unicode

### Precondition
- Server running

### Action
Create with special characters in name

### Expected
- Handled correctly or rejected clearly
- No injection vulnerabilities

---

## Test 920: Interrupt Handling (Ctrl+C)

### Purpose
Verify graceful handling of interrupt

### Note
Manual test

### Action
Press Ctrl+C during operation

### Expected
- Graceful shutdown
- No orphan processes
- State consistent
