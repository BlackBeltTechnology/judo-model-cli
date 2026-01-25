# Troubleshooting Guide

**Navigation**: [Documentation Hub](../index.md) > [Reference](index.md) > Troubleshooting

This guide covers common issues and their solutions.

## Common Issues

### Models Not Loading

**Problem:** Query returns null or empty results

**Symptoms:**
```bash
judo-cli -m model.model graphql '{ psm { count(type: "EntityType") } }'
# Returns: {"data":{"psm":null}}
```

**Causes:**
1. Derived models not built
2. Wrong model path
3. Model file corrupted

**Solutions:**

```bash
# Check if derived models exist
ls -la ~/myproject/application/model/target/generated-resources/model/

# Build if missing
cd ~/myproject && mvn clean install

# Verify source model path
ls -la ~/myproject/model/*.model
```

### Server Not Starting

**Problem:** Commands hang or timeout

**Symptoms:**
```
Waiting for server... (timeout after 30s)
```

**Causes:**
1. Port conflict
2. Stale session
3. Java not found

**Solutions:**

```bash
# Stop any running server and clear sessions
judo-cli -m model.model server stop --force
rm -rf ~/.judo/sessions/*
judo-cli -m model.model graphql '{ _models { name } }'

# Check for stale processes
ps aux | grep JudoModelServer
pkill -f JudoModelServer

# Verify Java
java -version
```

### Server Not Responding

**Problem:** Server starts but commands fail

**Symptoms:**
```
Error: Connection refused
```

**Solutions:**

```bash
# Force stop and restart
judo-cli -m model.model server stop --force
judo-cli -m model.model graphql '{ _models { name } }'
```

### Wrong Model Path

**Problem:** Only ESM loads, derived models missing

**Symptoms:**
```bash
judo-cli -m ~/myproject/application/model/target/.../myproject-esm.model graphql '{ _models { name } }'
# Returns: {"data":{"_models":[{"name": "esm"}]}}
# Missing: psm, asm, rdbms, ui
```

**Cause:** Using generated ESM instead of source ESM

**Solution:**
```bash
# Use source model path
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'
# Returns: {"data":{"_models":[{"name":"asm"},{"name":"esm"},{"name":"psm"},{"name":"rdbms"},{"name":"ui"}]}}
```

### Unsaved Changes Blocking Operations

**Problem:** Cannot stop server or perform operations

**Symptoms:**
```
Cannot stop: 3 unsaved changes.
```

**Solutions:**

```bash
# Option 1: Save changes
judo-cli -m model.model save

# Option 2: Discard changes
judo-cli -m model.model discard --force

# Option 3: Force stop
judo-cli -m model.model server stop --force
```

### Out of Memory

**Problem:** Transformation fails with OOM

**Symptoms:**
```
java.lang.OutOfMemoryError: Java heap space
```

**Solution:**

```bash
# Increase heap size
java -Xmx2g -jar judo-cli.jar -m model.model transform

# Or set in alias
alias judo-cli='java -Xmx2g -jar /path/to/judo-cli.jar'
```

### Permission Denied

**Problem:** Cannot read model or write to session directory

**Symptoms:**
```
Permission denied: ~/.judo/sessions/
```

**Solutions:**

```bash
# Fix permissions
chmod 755 ~/.judo
chmod 755 ~/.judo/sessions

# Or clean and recreate
rm -rf ~/.judo
judo-cli -m model.model graphql '{ _models { name } }'
```

### GraphQL Syntax Errors

**Problem:** Query fails with syntax error

**Symptoms:**
```json
{
  "errors": [{
    "message": "Invalid syntax",
    "locations": [{"line": 1, "column": 15}]
  }]
}
```

**Common Causes:**
1. Missing quotes around strings
2. Shell quoting issues
3. Missing braces

**Solutions:**

```bash
# Use single quotes for query
judo-cli -m model.model graphql '{ esm { count(type: "EntityType") } }'

# For complex queries, use file
echo '{ esm { count(type: "EntityType") } }' > query.graphql
judo-cli -m model.model graphql -f query.graphql
```

### Unknown Type Error

**Problem:** Query references unknown type

**Symptoms:**
```
Unknown type: InvalidType
```

**Solution:**

```bash
# Export schema to see available types
judo-cli -m model.model graphql --schema > schema.graphql
grep "type.*Query" schema.graphql
```

### Transformation Fails

**Problem:** Transform command exits with error

**Symptoms:**
```
Transformation failed: NullPointerException at ...
```

**Solutions:**

```bash
# Run with verbose logging
judo-cli -m model.model -v transform

# Run sequential for clearer errors
judo-cli -m model.model transform --sequential

# Validate first
judo-cli -m model.model validate
```

### Cannot Find Element

**Problem:** Update/delete fails with "element not found"

**Symptoms:**
```
Element 'demo::entities::Customer' not found
```

**Causes:**
1. Wrong FQN format
2. Element doesn't exist
3. Typo in namespace

**Solutions:**

```bash
# List all entities to find correct FQN
judo-cli -m model.model query esm EntityType --select fqn

# Use GraphQL for more details
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType") { __fqn name } }
}'
```

### Dirty File Persists

**Problem:** Dirty state remains after save/discard

**Symptoms:**
```bash
judo-cli -m model.model server status
# Shows: dirty: true (even after save)
```

**Solution:**

```bash
# Manually remove dirty file
rm ~/myproject/model/.myproject.model.dirty

# Restart server
judo-cli -m model.model server stop --force
```

## Debug Logging

Enable verbose output for detailed diagnostics:

```bash
judo-cli -m model.model -v graphql '{ _models { name } }'
```

Log output includes:
- Server startup/shutdown events
- Model loading
- Query execution
- Transformation steps
- Error details

## Getting Help

### Command Help

```bash
judo-cli --help
judo-cli graphql --help
judo-cli transform --help
```

### Check Version

```bash
judo-cli --version
```

### Report Issues

If problems persist:

1. Gather information:
   ```bash
   judo-cli --version
   java -version
   judo-cli -m model.model -v graphql '{ _models { name } }' 2>&1 | tee debug.log
   ```

2. Report at: https://github.com/BlackBeltTechnology/judo-tatami/issues

## Quick Reference

| Problem | Solution |
|---------|----------|
| Models not loading | Check path, build project |
| Server hangs | `server stop --force`, then restart |
| Dirty state blocks | `save` or `discard --force` |
| OOM during transform | Use `-Xmx2g` |
| Syntax errors | Use single quotes, check escaping |
| Unknown type | Export schema with `--schema` |

---

**Previous**: [Architecture](../architecture/overview.md) | **Next**: [Documentation Hub](../index.md)
