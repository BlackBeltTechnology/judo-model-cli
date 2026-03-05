# Transformations

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Transformations

This guide covers how to run the JUDO model transformation pipeline using the CLI.

## Overview

The `transform` command runs the JUDO transformation pipeline:

```
ESM ──────► PSM ──────► ASM ──────► RDBMS ──────► Liquibase
             │           │
             │           ├──► Expression
             │           ├──► Script ──► Operation
             │           └──► Keycloak
             │
             └──► Measure
```

## Basic Usage

### Full Transformation

Run the complete transformation pipeline:

```bash
judo-cli -m ~/myproject/model/myproject.model transform
```

This generates all derived models and places them in:
```
~/myproject/application/model/target/cli-generated/
```

### Check Results

```bash
# List generated files
ls -la ~/myproject/application/model/target/cli-generated/

# Output:
myproject-esm.model
myproject-psm.model
myproject-asm.model
myproject-rdbms_postgresql.model
myproject-measure.model
myproject-expression.model
myproject-esm2psm.model      # Trace file
myproject-psm2asm.model      # Trace file
myproject-asm2rdbms_postgresql.model  # Trace file
```

## Skipping Transformations

### Available Skip Flags

| Flag | Description |
|------|-------------|
| `esm2psm` | Skip ESM to PSM transformation |
| `psm2asm` | Skip PSM to ASM transformation |
| `psm2measure` | Skip PSM to Measure transformation |
| `asm2expression` | Skip ASM to Expression transformation |
| `asm2script` | Skip ASM to Script transformation |
| `script2operation` | Skip Script to Operation transformation |
| `rdbms` | Skip ASM to RDBMS transformation |
| `keycloak` | Skip ASM to Keycloak transformation |
| `liquibase` | Skip RDBMS to Liquibase transformation |

### Skip Single Transformation

```bash
# Skip RDBMS generation
judo-cli -m model.model transform --skip rdbms
```

### Skip Multiple Transformations

```bash
# Comma-separated
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase

# Multiple flags
judo-cli -m model.model transform --skip rdbms --skip keycloak --skip liquibase
```

### Skip Database-Related Steps

Common pattern for frontend-only development:

```bash
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase
```

### Generate Only PSM

Stop after PSM generation:

```bash
judo-cli -m model.model transform --skip psm2asm
```

## Custom Output Directory

### Default Location

By default, transformed models go to:
```
~/myproject/application/model/target/cli-generated/
```

### Custom Directory

```bash
judo-cli -m model.model transform -o /tmp/my-generated-models
```

### Separate from Build Output

The CLI outputs to `cli-generated/` to avoid conflicts with Maven build output in `generated-resources/model/`.

## Database Dialect

### PostgreSQL (Default)

```bash
judo-cli -m model.model transform
# Generates: myproject-rdbms_postgresql.model
```

### HSQLDB

```bash
judo-cli -m model.model --db hsqldb transform
# Generates: myproject-rdbms_hsqldb.model
```

### Multiple Dialects

Run transform twice with different dialects:

```bash
# Generate PostgreSQL
judo-cli -m model.model --db postgresql transform

# Generate HSQLDB
judo-cli -m model.model --db hsqldb transform -o /tmp/hsqldb-models
```

## Execution Modes

### Parallel (Default)

Transformations run in parallel for faster execution:

```bash
judo-cli -m model.model transform
```

### Sequential

For debugging, run transformations one at a time:

```bash
judo-cli -m model.model transform --sequential
```

## Validation

### Validate After Transform

```bash
judo-cli -m model.model transform --validate
```

This runs model validation after transformation completes.

### Validate Separately

```bash
# Run transformation
judo-cli -m model.model transform

# Validate all models
judo-cli -m model.model validate --all
```

## Transformation Pipeline Details

### ESM to PSM (esm2psm)

Transforms source domain model to platform-specific model:
- Resolves inheritance hierarchies
- Applies platform-specific mappings
- Generates transfer objects

### PSM to ASM (psm2asm)

Transforms to EMF Ecore-based abstract syntax:
- Creates EClasses and EPackages
- Generates runtime structures

### PSM to Measure (psm2measure)

Extracts measurement units and types:
- Units of measurement
- Derived units

### ASM to Expression (asm2expression)

Generates expression metamodel:
- Query expressions
- Derived expressions

### ASM to Script (asm2script)

Generates scripting metamodel:
- Operation implementations
- Business logic

### Script to Operation (script2operation)

Transforms scripts to runtime operations:
- Executable operations
- Runtime bindings

### ASM to RDBMS (rdbms)

Generates database schema model:
- Tables and columns
- Foreign keys
- Indexes

### ASM to Keycloak (keycloak)

Generates Keycloak configuration:
- Realm settings
- Client configurations
- Role mappings

### RDBMS to Liquibase (liquibase)

Generates database migration scripts:
- Changesets
- Migration ordering

## Performance

### Timing

| Mode | Typical Time |
|------|--------------|
| Parallel | 8-12 seconds |
| Sequential | 15-25 seconds |

### Memory Usage

- **Baseline**: ~100MB
- **During Transform**: ~200-500MB peak

### Optimization Tips

1. Use `--skip` to avoid unnecessary transformations
2. Use parallel mode (default)
3. Ensure adequate heap size for large models

## Workflow Examples

### Development Workflow (Recommended)

The simplest workflow using `transform --load`:

```bash
# 1. Make ESM changes (creates dirty state)
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity

# 2. Transform and load in one step
judo-cli -m model.model transform --load

# 3. Now you have consistent state:
#    - ESM: dirty (has NewEntity in memory)
#    - PSM/ASM/RDBMS: transformed from dirty ESM (loaded from cli-generated/)

# 4. Query - both ESM and derived have the new entity
judo-cli -m model.model graphql '{ esm { entitytypes(where: {name: {eq: "NewEntity"}}) { totalCount } } }'
judo-cli -m model.model graphql '{ psm { entitytypes(where: {name: {eq: "NewEntity"}}) { totalCount } } }'

# 5. Tracing works correctly
judo-cli -m model.model graphql '{
  trace { forward(fqn: "demo::NewEntity", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn } } }
}'

# 6. If happy, save; otherwise discard
judo-cli -m model.model save      # Persist changes
# OR
judo-cli -m model.model discard --force  # Revert to clean state

# 7. Reset derived models to official build
judo-cli -m model.model discard --derived --force
```

### Development Workflow (with save first)

When you want to persist ESM changes before transforming:

```bash
# 1. Make ESM changes (via CLI or editor)
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity

# 2. Save changes to file
judo-cli -m model.model save

# 3. Transform and load
judo-cli -m model.model transform --load

# 4. Verify results
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'
```

### Custom Output Directory

Transform to a custom directory and load from there:

```bash
# Transform to custom directory and load
judo-cli -m model.model transform -o /tmp/cli-generated --load

# Query uses models from /tmp/cli-generated
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'

# Reset to official build when done
judo-cli -m model.model discard --derived --force
```

## Official vs Experimental Models

The CLI distinguishes between two types of derived models:

### Official Models (`generated-resources/model/`)

- Generated by Maven build
- Watched by file watcher (auto-invalidates on change)
- Used by `discard --derived --force`

### Experimental Models (`cli-generated/` or custom `-o` path)

- Generated by CLI `transform` command
- NOT watched by file watcher
- Loaded by `transform --load`
- Cleared by `discard --derived --force`

This separation allows you to experiment with transformations without affecting the official build state.

### CI/CD Workflow

```bash
#!/bin/bash
set -e

MODEL_PATH=~/myproject/model/myproject.model
OUTPUT_DIR=~/myproject/build/generated-models

# Run transformation with validation
judo-cli -m $MODEL_PATH transform \
  -o $OUTPUT_DIR \
  --validate

# Check for errors
if [ $? -eq 0 ]; then
  echo "Transformation successful"
else
  echo "Transformation failed"
  exit 1
fi
```

### Quick Iteration

For fast feedback during development:

```bash
# Skip database transformations for faster iteration
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase
```

## Troubleshooting

### Transformation Fails

**Problem**: Transformation exits with error

**Solution**:
```bash
# Run with verbose logging
judo-cli -m model.model -v transform

# Run sequential for clearer error messages
judo-cli -m model.model transform --sequential
```

### Out of Memory

**Problem**: `OutOfMemoryError` during transformation

**Solution**:
```bash
# Increase heap size
java -Xmx2g -jar judo-cli.jar -m model.model transform
```

### Generated Models Not Loading

**Problem**: Queries return null after transformation

**Solution**:
```bash
# Use --load to automatically load after transform
judo-cli -m model.model transform --load

# Re-run query
judo-cli -m model.model graphql '{ _models { name loaded } }'
```

If using a custom output directory:
```bash
# Transform to custom directory and load
judo-cli -m model.model transform -o /tmp/cli-generated --load
```

To reset to official Maven build:
```bash
judo-cli -m model.model discard --derived --force
```

---

**Previous**: [Model Mutations](model-mutations.md) | **Next**: [Cross-Model Tracing](tracing.md)
