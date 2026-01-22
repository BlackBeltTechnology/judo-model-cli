# CLI Test Results: Model Reload (750)

**Date**: 2026-01-22
**Tester**: Claude
**CLI Version**: 1.1.0-SNAPSHOT

## Summary

| Test | Description | Result |
|------|-------------|--------|
| 750.1 | Discard --all flag | PASS |
| 750.2 | Transform + discard --from | PASS |
| 750.3 | --from requires --all validation | PASS |

## Test Details

### Test 750.1: Discard --all flag

**Purpose**: Verify `discard --force --all` invalidates all derived models

**Steps**:
1. Query PSM to load it
2. Run `discard --force --all`
3. Check server status - PSM should be "pending"
4. Query PSM again - should reload

**Results**:
```
Step 2: Check server status (PSM should be 'loaded')
  ✓ ESM (loaded)
  ✓ PSM (loaded)

Step 3: Run discard --force --all
Reloading all models...
All models invalidated. Derived models will reload on next query.

Step 4: Check server status (PSM should be 'pending')
  ✓ ESM (loaded)
  ○ PSM (pending)

Step 6: Check server status (PSM should be 'loaded' again)
  ✓ ESM (loaded)
  ✓ PSM (loaded)
```

**Result**: PASS

---

### Test 750.2: Transform + discard --from workflow

**Purpose**: Verify full workflow: transform → discard --all --from → query

**Steps**:
1. Transform to custom directory `/tmp/cli-test-750`
2. Run `discard --force --all --from /tmp/cli-test-750`
3. Query PSM

**Results**:
```
Step 1: Transform to custom directory
Transformation completed successfully in 124618 ms
Generated models saved to: /tmp/cli-test-750

Step 3: Run discard --force --all --from /tmp/cli-test-750
Derived models path set to: /tmp/cli-test-750
Reloading all models...
Using custom derived model directory: /tmp/cli-test-750
All models invalidated. Derived models will reload on next query.

Step 4: Query PSM (should load from /tmp/cli-test-750)
{
  "data" : {
    "psm" : {
      "entitytypes" : {
        "items" : [ { "fqn" : "rackinspect::entities::Address" }, ... ],
        "totalCount" : 72
      }
    }
  }
}
```

**Result**: PASS

---

### Test 750.3: --from requires --all validation

**Purpose**: Verify `--from` flag requires `--all`

**Steps**:
1. Try `discard --force --from /path` (should fail)
2. Try `discard --all --from /path` without `--force` (should prompt)

**Results**:
```
Step 1: Try discard --from without --all (should fail)
[ERROR] --from requires --all flag

Step 2: Try discard --all --from without --force (should prompt)
[WARN] This will reload all models (ESM + derived). Use --force to confirm.
```

**Result**: PASS

---

## Commands Tested

```bash
# Discard all models
judo-cli -m model.model discard --force --all

# Transform + reload from custom directory
judo-cli -m model.model transform -o /tmp/cli-test-750 --skip keycloak,liquibase
judo-cli -m model.model discard --force --all --from /tmp/cli-test-750

# Query to verify
judo-cli -m model.model query psm EntityType --select fqn --limit 2
```

## Notes

- `--from` flag allows changing derived model load path at runtime
- No server restart needed when changing load path
- Old `--load-from` startup option has been removed
