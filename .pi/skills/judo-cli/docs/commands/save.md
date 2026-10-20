# save Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > save

Merge the unsaved in-memory edits into the model file.

## Synopsis

```bash
judo-cli -m <model> save
```

## Description

`save` compares the model file on disk with the in-memory model (`EsmModelCompare`), prints
what changes, and writes the file:

```
$ judo-cli -m model/demo.model save
saved /work/demo/model/demo.model
  created EntityType demo::entities::Pending (+2 contained)
```

Change lines: `created` / `deleted` subtrees folded into one line, `changed <fqn>.<feature>`,
`reordered`, `moved`. If nothing changed: `unchanged the file already had this state`.

**The CLI never runs git.** `save` only writes the model file; committing, branching and
merging are up to you.

`save` runs in phases. A failure names the phase and exits with a matching code:

| Phase | On failure | Exit |
|-------|-----------|------|
| serialize | nothing written | 2 |
| write (temp file + atomic move) | model file unchanged, edits kept in memory (session stays dirty) | 3 |

The session is marked clean and the `.dirty` overlay removed **only after the write succeeds**.

## Exit Codes

`0` written; `2`/`3` see the phase table.

## See Also

- [status](status.md), [discard](discard.md)

---

**Previous**: [status](status.md) | **Next**: [discard](discard.md)
