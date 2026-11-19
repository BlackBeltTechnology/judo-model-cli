# validate Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > validate

Validate JUDO models.

## Synopsis

```bash
judo-cli -m <model-path> validate [OPTIONS]
```

## Description

`validate` checks the **in-memory model, including unsaved edits** — never only the file on
disk. Without `--model` it runs three steps:

| Step | What | Cost (2.8 MB model) | Skip with |
|------|------|------|-----------|
| ESM | ESM EVL constraints | seconds | — |
| UI | esm2ui on the in-memory model, then UI EVL | ~5 min | `--skip esm2ui` |
| transform | ESM → PSM → ASM → RDBMS dry-run (nothing saved) | ~3 min | `--skip transform` |

esm2ui runs tatami's `Esm2UiWork`, the same step as the Maven build, so it uses the same
engine: the `judo.transformation.mode` system property (`ZETA` or `ETL`), or Zeta when it is
not set. To validate with ETL, start the daemon with `-Djudo.transformation.mode=ETL` and put
`judo-tatami-esm2ui-etl` on the classpath, as the build would need. `--strict` is deprecated:
it prints a warning, and validation errors always give a non-zero exit.

UI findings name the constraint and element (`error ui <constraint> <element>: <message>`);
a failing transform names the stage (`error transform esm2psm: <message>`). Edit commands
never run the expensive steps — they run only the quick ESM EVL and print its findings as
`warn` lines.

## Options

| Option | Description |
|--------|-------------|
| `--model <MODEL>` | Model(s) to validate (esm, psm, asm, rdbms, ui). `ui` = esm2ui + UI EVL on the in-memory model. Default: esm + ui + transform dry-run |
| `-a, --all` | Validate all loaded models (plus the transform dry-run) |
| `--skip <steps>` | `esm2ui`, `transform` |
| `--strict` | Deprecated: any error already gives a non-zero exit |
| `-q, --quiet` | Only warnings and errors in the log (logs go to stderr) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help message |

## Examples

### Validate ESM (Default)

```bash
judo-cli -m model.model validate
```

Output (stdout; progress such as `Validating ESM model...` goes to stderr):
```
passed esm
warn ui TabularReferenceFieldDefault demo::...::Person_Table::address: ...
passed ui (1 warning(s))
passed transform
```

On a failure each finding is an `error <stage> ...` line, the last line is the summary and the
exit code is 1:
```
error esm Mapping.target is required on demo::services::PersonView
passed ui
passed transform
failed 1 error(s): esm
```

### Validate Specific Model

```bash
# Validate PSM
judo-cli -m model.model validate --model psm

# Validate RDBMS
judo-cli -m model.model validate --model rdbms

# Validate multiple models
judo-cli -m model.model validate --model esm,psm
```

### Validate All Models

```bash
judo-cli -m model.model validate --all
```

Output:
```
passed asm
passed esm
passed psm
passed rdbms
passed ui
passed transform
```

A model that is not available prints `warn <model> skipped: <where it was looked for>`; an unknown
`--model` name prints `error unknown model '<name>'` and the `valid` names.

### Quick check while editing

```bash
judo-cli -m model.model validate --skip esm2ui,transform
```

### Quiet Mode

Suppress log output:

```bash
judo-cli -m model.model validate --quiet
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

# Full validation of the model as it will be built
judo-cli -m model.model validate

echo "Validation passed"
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | No errors (warnings may be printed) |
| 1 | Errors found in any step — with or without `--strict` |

## See Also

- [transform](transform.md) - Run transformations
- [Transformations](../user-guide/transformations.md) - User guide

---

**Previous**: [discard](discard.md) | **Next**: [transform](transform.md)
