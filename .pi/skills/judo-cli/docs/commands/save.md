# save Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > save

Write the in-memory model to its file and record it as a git version.

## Synopsis

```bash
judo-cli -m <model> save [-m <message>] [--no-commit]
```

## Description

`save` runs in phases. A failure names the phase and exits with a matching code, so you
always know what reached disk:

| Phase | On failure | Exit |
|-------|-----------|------|
| serialize | nothing written | 2 |
| write (temp file + atomic move) | model file unchanged, edits kept in memory | 3 |
| commit (when the model is in a git work tree) | file written, **session stays dirty** — rerun `save` | 4 |

The session is marked clean and the `.dirty` overlay removed **only after both write and
commit succeed**.

The commit contains only the model file. Its message is generated:

```
create container=rackinspect::entities name=Pending

Intent:
- create container=rackinspect::entities name=Pending

Changes:
- created EntityType rackinspect::entities::Pending (+2 contained)
```

- **Intent** — the edit commands since the last save (they survive a daemon restart); `-m`
  adds a line on top.
- **Changes** — `EsmModelCompare` summary of the model against its last committed version:
  `created` / `deleted` subtrees folded into one line, `changed <fqn>.<feature>`,
  `reordered`, `moved`.

Outside a git work tree, or with `--no-commit`, only the file is written.

## Options

| Option | Description |
|--------|-------------|
| `-m, --message <text>` | Extra intent line (becomes the commit subject) |
| `--no-commit` | Write the file, skip the commit |

## Git merge driver

Two branches that edited the same model can be merged semantically (by xmi:id) instead of
as XML text. Register the driver once per repository:

```bash
git config merge.judo-esm.name "JUDO ESM model merge"
git config merge.judo-esm.driver "judo-cli merge-driver %O %A %B"
echo '*.model merge=judo-esm' >> .gitattributes
```

`merge-driver <base> <ours> <theirs>` runs without the daemon. It applies every
non-conflicting change, writes the result to `<ours>`, and when two sides changed the same
thing it keeps *ours*, prints each `conflict ...` line and exits 1 so git stops the merge.

## Exit Codes

See the phase table above; `0` means written and (if applicable) committed.

## See Also

- [status](status.md), [discard](discard.md)

---

**Previous**: [status](status.md) | **Next**: [discard](discard.md)
