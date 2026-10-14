# transform Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > transform

Run model transformations.

## Synopsis

```bash
judo-cli -m <model-path> transform [OPTIONS]
```

## Description

The `transform` command runs the JUDO model transformation pipeline, converting ESM through PSM, ASM, RDBMS, and other derived models, plus esm2ui for the UI model.

It transforms the **in-memory model, including unsaved edits** (a snapshot, so the editing
session is untouched). A failure names the stage: `error transform esm2psm: <message>`.
Transforms are expensive (minutes on large models); edit commands never run them.

## Options

| Option | Description |
|--------|-------------|
| `-o, --output-dir <DIR>` | Output directory for generated models (default: projectRoot/application/model/target/cli-generated/) |
| `--model-dir <DIR>` | Output directory for generated derived models |
| `-l, --load` | Load transformed models into memory after successful transformation (recommended) |
| `--skip <STEPS>` | Skip transformation step(s), comma-separated or multiple flags |
| `--sequential` | Run transformations sequentially (default: parallel) |
| `--validate` | Validate models after transformation |
| `-q, --quiet` | Only warnings and errors in the log (logs go to stderr) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |

## Skip Flags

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
| `esm2ui` | Skip ESM to UI transformation (`<name>-ui.model`; with `--validate` also UI EVL) |

## Examples

### Full Transformation

```bash
judo-cli -m model.model transform
```

Output (stdout; pipeline progress goes to stderr, `-q` hides it):
```
wrote /home/user/myproject/application/model/target/cli-generated/myproject-asm.model (26276 KB)
wrote /home/user/myproject/application/model/target/cli-generated/myproject-esm2psm.model (1781 KB)
...
transformed /home/user/myproject/model/myproject.model -> /home/user/myproject/application/model/target/cli-generated in 41870 ms
```

A failure prints `error transform <stage>: <message>` and exits 1. Relative `-o`/`--output-dir`/
`--model-dir` paths are relative to your working directory.

### Skip Single Step

```bash
# Skip RDBMS generation
judo-cli -m model.model transform --skip rdbms
```

### Skip Multiple Steps

```bash
# Comma-separated
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase

# Multiple flags
judo-cli -m model.model transform --skip rdbms --skip keycloak --skip liquibase
```

### Custom Output Directory

```bash
judo-cli -m model.model transform -o /tmp/my-generated-models
```

### Sequential Execution

For debugging:

```bash
judo-cli -m model.model transform --sequential
```

### Validate After Transform

```bash
judo-cli -m model.model transform --validate
```

### Transform and Load (Recommended)

Transform and automatically load the new models into memory:

```bash
judo-cli -m model.model transform --load
```

This is equivalent to running `transform` followed by reloading derived models, but in one step.

### Transform to Custom Directory and Load

```bash
judo-cli -m model.model transform -o /tmp/my-generated-models --load
```

After this, queries will use models from `/tmp/my-generated-models`.

### Database Dialect

```bash
# PostgreSQL (default)
judo-cli -m model.model transform

# HSQLDB
judo-cli -m model.model --db hsqldb transform
```

## Transformation Pipeline

```
ESM ──────► PSM ──────► ASM ──────► RDBMS ──────► Liquibase
             │           │
             │           ├──► Expression
             │           ├──► Script ──► Operation
             │           └──► Keycloak
             │
             └──► Measure
```

## Output Location

### Default

```
~/myproject/application/model/target/cli-generated/
├── myproject-esm.model
├── myproject-psm.model
├── myproject-asm.model
├── myproject-rdbms_postgresql.model
├── myproject-measure.model
├── myproject-expression.model
├── myproject-esm2psm.model      # Trace file
├── myproject-psm2asm.model      # Trace file
└── myproject-asm2rdbms_postgresql.model  # Trace file
```

### Custom

```bash
judo-cli -m model.model transform -o /custom/path/
```

## Workflow

### Development (Recommended)

```bash
# Make ESM changes
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity

# Transform and load in one step
judo-cli -m model.model transform --load

# Verify - queries use the newly transformed models
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'

# When done experimenting, reset to official build
judo-cli -m model.model discard --derived --force
```

### Development (with save)

```bash
# Make ESM changes
judo-cli -m model.model create -t EntityType --ns demo -n NewEntity
judo-cli -m model.model save

# Transform and load
judo-cli -m model.model transform --load

# Verify
judo-cli -m model.model graphql '{ psm { entitytypes { totalCount } } }'
```

### CI/CD

```bash
#!/bin/bash
set -e

# Validate first
judo-cli -m model.model validate --strict

# Transform with validation
judo-cli -m model.model transform --validate

echo "Build complete"
```

### Quick Iteration

```bash
# Skip database steps for faster feedback
judo-cli -m model.model transform --skip rdbms,keycloak,liquibase
```

## Performance

| Mode | Time |
|------|------|
| Parallel (default) | 8-12s |
| Sequential | 15-25s |

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Transformation failed |
| 2 | Validation failed (with --validate) |

## See Also

- [validate](validate.md) - Validate models
- [Transformations](../user-guide/transformations.md) - User guide

---

**Previous**: [validate](validate.md) | **Next**: [server](server.md)
