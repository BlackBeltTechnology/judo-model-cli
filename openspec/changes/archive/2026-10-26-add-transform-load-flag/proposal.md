## Why

Two issues with the current implementation:

1. **`discard --derived` loads from wrong location**: Currently prioritizes `cli-generated/` but should ONLY load from `generated-resources/model/` (the official Maven build output). The purpose of `discard --derived` is to reset to the official state, not load CLI experiments.

2. **No easy way to query after transform**: After `transform`, users must manually run `discard --derived --from <path>` to load the transformed models. A `--load` flag would simplify this.

## What Changes

### Fix `discard --derived`
- **Remove `--from` flag** - no longer needed
- **Always load from `generated-resources/model/`** - the official Maven build output
- Purpose: "Reset derived models to official Maven build state"

### Add `transform --load`
- **Add `--load` flag** to auto-reload after successful transform
- Load from output directory (`cli-generated/` by default, or `-o` path)
- Purpose: "Generate experimental models AND load them for querying"

## Conceptual Model

| Directory | Purpose | Who writes | Watched? |
|-----------|---------|------------|----------|
| `model/*.model` | ESM source (truth) | User/Designer | Yes |
| `generated-resources/model/` | Official derived (Maven) | Maven build | Yes |
| `cli-generated/` | Experimental derived (CLI) | CLI transform | No |

## Command Behavior

| Command | Loads from | Purpose |
|---------|------------|---------|
| `discard` | `model/*.model` | Reset ESM to saved state |
| `discard --derived` | `generated-resources/model/` | Reset to Maven build output |
| `transform` | Nothing | Generate models only |
| `transform --load` | `cli-generated/` or `-o` path | Generate AND load for querying |

## Impact

- Affected specs: `discard-command`, new `transform-command`
- Affected code:
  - `DiscardCommand.java` - Remove `--from`, fix load path
  - `JudoModelServer.java` - Separate official vs experimental model loading
  - `TransformCommand.java` - Add `--load` flag
  - Documentation updates
