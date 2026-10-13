# status Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > status

Show the session state. Read-only.

## Synopsis

```bash
judo-cli -m <model> status [--json]
```

## Output

```
$ judo-cli -m model/rackinspect.model status
model /work/rackinspect/model/rackinspect.model
state unsaved edits (overlay on disk)
base match
intent
  create container=rackinspect::entities name=Pending
changes since last commit
  created EntityType rackinspect::entities::Pending (+2 contained)
fix save   # or: discard --force
```

| Line | Meaning |
|------|---------|
| `state` | `clean`, or `unsaved edits`; the overlay is the `.<model>.dirty` file that survives a daemon restart |
| `base` | `match` when the overlay was made on the current model file; `mismatch` means the file changed on disk — commands are then refused until `discard --force` |
| `intent` | The commands that made the unsaved edits; they become the commit message's Intent section |
| `changes since last commit` | EMF Compare summary against the last git commit of the model file |

`--json` gives `{model, cli, dirty, overlay, base, git, intent[], changesSinceCommit[]}`.

---

**Previous**: [split](split.md) | **Next**: [save](save.md)
