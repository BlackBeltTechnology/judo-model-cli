# status Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > status

Show the session state. Read-only.

## Synopsis

```bash
judo-cli -m <model> status [--json]
```

## Output

```
$ judo-cli -m model/demo.model status
model /work/demo/model/demo.model
state unsaved edits (overlay on disk)
base match
intent
  create container=demo::entities name=Pending
unsaved changes
  created EntityType demo::entities::Pending (+2 contained)
fix save   # or: discard --force
```

| Line | Meaning |
|------|---------|
| `state` | `clean`, or `unsaved edits`; the overlay is the `.<model>.dirty` file that survives a daemon restart |
| `base` | `match` when the overlay was made on the current model file; `mismatch` means the file changed on disk — commands are then refused until `discard --force` |
| `intent` | The commands that made the unsaved edits (kept across a daemon restart) |
| `unsaved changes` | EMF Compare summary of the in-memory model against the saved model file (what `save` will write) |

`--json` gives `{model, cli, dirty, overlay, base, intent[], unsavedChanges[]}`. Read-only; never runs git.

---

**Previous**: [split](split.md) | **Next**: [save](save.md)
