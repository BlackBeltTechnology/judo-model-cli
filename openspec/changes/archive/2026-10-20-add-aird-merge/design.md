# Design

## Context

- The model merge is `ModelMerge.run` (core) + `MergeCommand` (picocli, output, exit codes) on the
  daemon's `EsmTransaction`; the result is an unsaved session step. The client absolutizes
  `<theirs>` and `--base` (`JudoModelClient.absoluteDirArgs`).
- judo-meta-esm `add-esm-aird-merge` provides `EsmRepresentationMerge` (static, file to file):
  `merge(Path base, Path mine, Path theirs, Options(preferTheirs, take, dryRun), ModelFiles)`
  returns `RepresentationMergeReport(merged, mergedByOrigin, conflicts, refreshRequired,
  danglingLinks, saved)` with plain values only; it writes only the mine `.aird`. It needs the 5
  Sirius/GMF model bundles on the classpath, else `IllegalStateException`.
- An `.aird` links to its model with project-relative hrefs, e.g. `model/<name>.model#<xmi:id>`;
  in designer projects it sits at the project root and the model in `model/`.

## Goals / Non-Goals

**Goals:** one command for model + aird; same options, key style and exit codes as the model merge.

**Non-Goals:** aird edits through the session, undo of the aird write, git integration, headless
Sirius refresh.

## Decisions

### D1. `--aird` flag on `merge`, not a new command
- The aird merge needs the model merge's result (model cause, dangling links) and the same base and
  theirs, so it runs in the same command after the model merge.
- *Alternative:* `merge-aird`. Rejected: two commands to keep in sync, and the paired model link
  would need the model paths again.

### D2. Finding the `.aird` of each copy
- Explicit `--mine-aird/--theirs-aird/--base-aird` win.
- Otherwise search the model file's directory and up to two parent directories for `*.aird`
  files, and pick the one whose model hrefs, resolved against the `.aird`'s directory, point to the
  model file (a cheap streaming scan of the first `href="...\.model#` occurrence). None or more than
  one → exit 2 naming the option.
- *Alternative:* fixed `../representations.aird`. Rejected: projects differ.

### D3. Keys: `aird:` prefix in the CLI only
- The helper's keys are `<uid|xmi:id>[.<feature>]`; the CLI prints and accepts them as
  `aird:<key>` and passes the stripped set to `Options.take`. Model keys are unchanged.
- This keeps one `--take` option and makes a key's target unambiguous.

### D4. Order and writes
1. Resolve the three `.aird` paths (D2) before anything changes: failure is exit 2, nothing changed.
2. Mine's in-memory model is saved to a temp file (`ModelFiles.mine`), so the helper sees mine's
   state including unsaved edits; base and theirs model files are passed as given.
3. Model merge as today with the model keys only (unsaved session step; with `--dry-run` undone).
4. `EsmRepresentationMerge.merge(...)` with `Options(preferTheirs, take(aird keys), dryRun)`;
   it writes mine's `.aird` atomically unless dry run. If it throws (unreadable or pre-Sirius-7
   file), the model step is undone, so exit 2 still means nothing changed.
5. Temp file deleted. The output notes that `discard` does not revert the `.aird`.
6. Dangling links: the helper reports every link missing from the merged model; the CLI lists only
   those whose `xmi:id` was in mine's pre-merge model (caused by this merge) and counts the rest
   (`already dangling <n>`). Real files carry many stale links (northwind: 14), which would bury
   the new ones.
- *Alternative:* keep the aird in the session and write it on `save`. Rejected: the helper
  deliberately exposes no editable representation, and the daemon holds only the model.

### D5. Thin wrapper `AirdMerge` in `cli/mutation`
- Resolves paths (D2), maps options (D3), calls the helper, converts the report into the CLI's
  conflict block rendering and the JSON `aird` object. `MergeCommand` only adds options and
  combines exit codes. Unit-testable without the daemon, like `ModelMerge`.

### D6. Dependencies
- `judo-meta-esm-version` → the Nexus branch build of `add-esm-aird-merge`
  (`1.2.0.<timestamp>_<sha>_feature_JNG_6380_cli_guidance`).
- Add `p2.osgi.bundle` `org.eclipse.sirius.model`, `.diagram.model`, `.tree.model`,
  `.table.model` (`7.4.10.202505160804`) and `org.eclipse.gmf.runtime.notation`
  (`1.10.0.202211151334`) — the versions of the judo-epp-common p2 site the ESM build uses.
- Each ships a root `plugin.properties`; the existing shade `AppendingTransformer` merges them.

## Risks / Trade-offs

- [The `.aird` is written immediately while the model is unsaved] → atomic write, clear output
  line, `--dry-run` first in docs; mine's `.aird` is the user's worktree file and git still has
  the previous version.
- [`p2.osgi.bundle` coordinates resolve only from a Tycho-populated `~/.m2` (404 on Nexus)] →
  existing caveat for `emf.compare`; CI runs on the `judong` runner.
- [Sirius version drift between designer and CLI] → versions pinned to the judo-epp-common site;
  bump together with `judo-epp-common`.
- [Large `.aird` (38 MB) memory] → the helper reads in ~1.4 s per file; the daemon's `-Xmx` is
  documented in `merge.md`.

## Migration Plan

Additive; without `--aird` nothing changes. Rollback: drop `--aird`, git merges the `.aird` as text.
