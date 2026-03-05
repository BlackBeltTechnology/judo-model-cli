## Why

The `discard --all` flag is fundamentally broken for the dirty ESM + transform workflow. When transforming from a dirty (in-memory) ESM, the derived models are generated from that dirty state. Running `discard --all` afterwards reloads ESM from the clean source file while loading derived models from the transform output, creating an inconsistent state where:
- ESM is clean (no NewEntity)
- Derived models reference NewEntity (from dirty transform)
- Tracing breaks because ESM elements no longer exist

The root issue: `--all` conflates two independent operations:
1. Reload ESM (undo CLI changes)
2. Reload derived models (pick up new transforms)

These are rarely wanted together. A `--derived` flag that reloads only derived models while keeping ESM in-memory state solves this.

## What Changes

- **BREAKING**: Remove `--all` flag from `discard` command
- **BREAKING**: Remove `--from` flag dependency on `--all`
- Add `--derived` flag to reload only derived models (keep ESM state)
- `--from` now works with `--derived` (or standalone for setting path)
- Update all documentation and workflows

## Impact

- Affected specs: New `discard-command` capability (or modify existing if present)
- Affected code:
  - `DiscardCommand.java` - Replace `--all` with `--derived`
  - `JudoModelServer.java` - Add `reloadDerivedModels()` method (no ESM reload)
  - `docs/commands/discard.md` - Update flags and examples
  - `docs/user-guide/transformations.md` - Update workflow examples
  - `docs/user-guide/core-concepts.md` - Update dirty state section
  - `.claude/skills/cli-tester/tests/750-model-reload.md` - Update test specs
