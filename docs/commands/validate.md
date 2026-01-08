# validate Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > validate

Validate JUDO models.

## Synopsis

```bash
judo-cli -m <model-path> validate [OPTIONS]
```

## Description

The `validate` command runs validation rules against JUDO models to check for errors and warnings.

## Options

| Option | Description |
|--------|-------------|
| `--model <MODEL>` | Model(s) to validate (esm, psm, asm, rdbms, ui). Default: esm |
| `-a, --all` | Validate all loaded models |
| `-t, --type <TYPE>` | Validation type: `epsilon`, `zeta`, or `both`. Default: epsilon |
| `--strict` | Fail on any validation issues |
| `-q, --quiet` | Only show summary |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Validation Types

| Type | Description |
|------|-------------|
| `epsilon` | Run Epsilon EVL validation rules (default) |
| `zeta` | Run Zeta validation framework |
| `both` | Run both Epsilon and Zeta validations |

## Examples

### Validate ESM (Default)

```bash
judo-cli -m model.model validate
```

Output:
```
Validating ESM model...

Errors: 0
Warnings: 2

WARNING: demo::entities::Person - Entity should have description
WARNING: demo::entities::Address - No primary key defined
```

### Validate Specific Model

```bash
# Validate PSM
judo-cli -m model.model validate --model psm

# Validate RDBMS
judo-cli -m model.model validate --model rdbms
```

### Validate All Models

```bash
judo-cli -m model.model validate --all
```

Output:
```
Validating ESM...
  Errors: 0, Warnings: 2

Validating PSM...
  Errors: 0, Warnings: 0

Validating ASM...
  Errors: 0, Warnings: 0

Validating RDBMS...
  Errors: 0, Warnings: 1

Total: 0 errors, 3 warnings
```

### Strict Mode

Fail on warnings:

```bash
judo-cli -m model.model validate --strict
```

Exit code is non-zero if any warnings exist.

### Quiet Mode

Only show summary:

```bash
judo-cli -m model.model validate --quiet
```

Output:
```
ESM: 0 errors, 2 warnings
```

## Workflow

### Pre-Transformation Validation

```bash
# Validate before transforming
judo-cli -m model.model validate

# If valid, transform
if [ $? -eq 0 ]; then
  judo-cli -m model.model transform
fi
```

### CI/CD Integration

```bash
#!/bin/bash
set -e

# Strict validation - fail on warnings
judo-cli -m model.model validate --all --strict

echo "Validation passed"
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Validation passed (no errors) |
| 1 | Validation failed (errors found) |
| 2 | Validation failed with warnings (--strict mode) |

## See Also

- [transform](transform.md) - Run transformations
- [Transformations](../user-guide/transformations.md) - User guide

---

**Previous**: [discard](discard.md) | **Next**: [transform](transform.md)
