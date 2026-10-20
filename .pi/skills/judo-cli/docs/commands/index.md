# Command Reference

**Navigation**: [Documentation Hub](../index.md) > Command Reference

Complete documentation for all JUDO Model CLI commands. See also the
[migration note](migration-authoring.md) for what changed with the model-authoring commands.

## Available Commands

### Read Commands

| Command | Description |
|---------|-------------|
| [query](query.md) | Simple query syntax (`query <model> <Type> --select --where`) on esm/psm/asm/rdbms/ui |
| [graphql](graphql.md) | GraphQL queries (cross-model, `trace`, Mermaid) and mutations |
| [status](status.md) | Unsaved edits, their intent, unsaved changes, overlay/base match |
| [mermaid](mermaid.md) | `mermaid model`: the in-memory model as Mermaid classDiagrams (per aggregate, package, or around one element); `mermaid from`: saved JSON to Mermaid |

### Edit Commands (ESM)

Every edit runs as **one EMF transaction** on the in-memory model: a failure or `--dry-run`
leaves the model unchanged. Each command reports `created` / `changed` / `removed` lines.

| Command | Description |
|---------|-------------|
| [create](create.md) | `create -t <Type> --ns <parent>` — any element type, via the Designer's EsmUtils creators |
| [update](update.md) | `update <fqn> --set/--unset/--add/--remove/--clear`; `--add feature` places widgets |
| [delete](delete.md) | `delete <fqn> [--cascade]`; `--empty-pages` |
| [move](move.md) | `move <fqn> --index/--before/--after` — reorder within the parent |
| [relocate](relocate.md) | `relocate <fqn> --to <parent>` — change parent, keeps the xmi:id |
| [fill](fill.md) | `fill <toFqn> [--pages view,form,table]` — create and populate a TO's pages |
| [split](split.md) | `split <container> --layout VERTICAL\|HORIZONTAL` — Designer "Split" |

### Session Commands

| Command | Description |
|---------|-------------|
| [save](save.md) | Merge the unsaved edits into the model file (prints the EMF Compare summary; never runs git) |
| [merge](merge.md) | `merge <theirs> --base <base>`: three-way merge of a model copy (worktree) into the loaded model; conflicts with `fix` commands, `--take`/`--prefer theirs`; exit 4 on open conflicts; `--aird` also merges the designer `.aird` files |
| [discard](discard.md) | Drop unsaved edits; reload derived models |

### Transformation Commands

| Command | Description |
|---------|-------------|
| [validate](validate.md) | ESM EVL + esm2ui/UI EVL + transform dry-run, all on the in-memory model |
| [transform](transform.md) | ESM → PSM → ASM → RDBMS (+ esm2ui) on the in-memory model |

### Server Commands

| Command | Description |
|---------|-------------|
| [server](server.md) | Server management (status, stop) |

## Element references

Wherever an element is expected (`<fqn>`, `--ns`, reference values) you can give:

| Form | Example |
|------|---------|
| Full FQN | `demo::entities::Customer`, `demo::entities::Customer.email` |
| xmi:id | `id:_0pY0oAq9Ee6tvPbknJiimg` |
| Unique short name | `Customer`, `Customer.email` |

An ambiguous short name is rejected with every matching FQN as `valid`.

## Output contract

| Line | Meaning |
|------|---------|
| `created <EClass> <fqn> (+N contained)` | New element; auto-created children are folded |
| `changed <fqn>.<feature>` | Changed feature |
| `removed`/`deleted <EClass> <fqn>` | Removed element |
| `dry-run ...` | Same lines for `--dry-run`; nothing is kept |
| `error ...` | What is wrong (exit 2, nothing written) |
| `valid ...` | The accepted values, capped with `+N more` |
| `fix ...` | A command that resolves the error |
| `warn ...` | Validation finding after a successful edit |

Exit codes: `0` success, `2` rejected (nothing written), `1` other failure.

## Global Options

| Option | Description |
|--------|-------------|
| `-m, --model-path` | Path to source ESM model file (auto-discovers `./model/*.model`). A wrong path lists the candidates |
| `--json` | JSON output (every command accepts it) |
| `--dry-run` | Edit commands: run, report, undo |
| `--schema [field]` | `create` / `update`: describe fields and valid values; changes nothing |
| `--db` | Database provider (postgresql, hsqldb) |
| `-q, --quiet` | Only warnings and errors in the log (logs go to stderr) |
| `-v, --verbose` | DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command) |
| `-h, --help` | Show help (answered locally, never starts the daemon) |
| `-V, --version` | Show version (from the jar manifest) |
| `--idle-timeout` | Server idle timeout in minutes (0 = disabled, default: 15) |

**Streams.** stdout carries the result of every command: JSON, Mermaid, `created`/`changed`/`error`/`valid`/`fix`/`warn` lines, `validate` findings and `passed`/`failed` lines, `transform` `wrote` lines, `discard` and `server` status. Progress and log lines (`[INFO] …`, `[DEBUG] …`) go to stderr, so `judo-cli -v query … | jq` works and `-q` silences progress without hiding results. `-v` and `-q` together exit 2. Each request gets its own level: one `-v` call does not change another call's output.

## Quick Examples

```bash
# Discover a type's fields and valid values
judo-cli -m model.model create -t DataMember --ns demo::entities::Customer --schema

# Create, update, place widgets
judo-cli -m model.model create -t EntityType --ns demo::entities -n Customer
judo-cli -m model.model update Customer --set createable=true
judo-cli -m model.model fill demo::services::CustomerView
judo-cli -m model.model update demo::services::CustomerView::CustomerView_Table --add feature --feature email --as filter

# Review and persist
judo-cli -m model.model status
judo-cli -m model.model save -m "Add customers"

# Validate (expensive steps can be skipped)
judo-cli -m model.model validate --skip esm2ui,transform
```

---

**Start Here**: [create](create.md)
