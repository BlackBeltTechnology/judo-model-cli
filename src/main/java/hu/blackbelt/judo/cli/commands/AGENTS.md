# commands — picocli commands run inside the daemon

Edits: positional `<fqn>` (FQN | `id:<xmi:id>` | unique short name); hidden `-f/--fqn` kept as deprecated alias. Edits run quick ESM EVL only; esm2ui/transform only in `validate`/`transform`.

| File | Purpose |
|---|---|
| `CreateCommand.java` | `create -t <Type> --ns <parent> [-n] [--set f=v]...` → GraphQL create with variables. See change: add-model-authoring-wizards. |
| `DeleteCommand.java` | `delete <fqn> [--cascade] [--dry-run]`; refuses when referenced, lists referrers + fix. See change: add-model-authoring-wizards. |
| `DiscardCommand.java` | Drops unsaved edits; `--force` also recovers a stale overlay (`recoverFromStaleOverlay`). `--derived`/`--all` reset derived loaders; `--from <dir>` honoured by both (client makes it absolute). stdout: `discarded …`/`derived reset…`; refusals `error`+`fix` (exit 1). See change: add-model-authoring-wizards. |
| `FillCommand.java` | `fill <toFqn> [--pages view,form,table]` = addAllPages + addFeaturesToRepresentations; idempotent. See change: add-model-authoring-wizards. |
| `FlatMutation.java` | Shared runner: GraphQL document + variables → created/changed/removed lines, `error`/`fix`/`valid`, `warn` validation lines; exit 0/2. See change: add-model-authoring-wizards. |
| `GraphqlCommand.java` | Raw GraphQL; mutations are one atomic `EsmEditingSession` step per document. |
| `MergeCommand.java` | `merge <theirs> --base <base> [--take k,..] [--prefer mine|theirs] [--dry-run] [--json]` under modelLock → `ModelMerge.run`; `execute(...)` testable without daemon. Inputs: absolute paths (client), file exists, ESM root, same root xmi:id (else exit 2 `error`+`fix`). Text report: change lines, `merged N changes from`, `conflict` blocks (base/mine/theirs/key/fix), `resolved theirs`, `conflicts N`. Exit 0/4 (open conflicts)/2. markDirty when a step was added. No git (DECISIONS [53]). See change: add-merge-command. `--aird` (+`--mine/theirs/base-aird`): resolves airds first (exit 2, nothing changed), snapshots mine model to temp for model causes, model merge with model keys, then `AirdMerge.run`; aird failure undoes the model step (exit 2); exit 4 if model OR aird open; JSON `aird` object. See change: add-aird-merge |
| `MermaidCommand.java` | `mermaid model` (EsmClassDiagram on in-memory ESM: `--scope --depth --split aggregate|package|none --kinds --members --md`, size warn >500 edges/50000 chars) and `mermaid from <file|->` (MermaidFormatter; run locally by JudoModelClient, no daemon). Bad values → `error`+`valid`, exit 2. See change: add-mermaid-model-diagrams. |
| `MoveCommand.java` | `move <fqn> --index|--before|--after` — reorder within parent. See change: add-model-authoring-wizards. |
| `QueryCommand.java` | `query <model> <Type> --select --where --limit --offset`. `--mermaid` without `--select` on drawable ESM types → EsmClassDiagram; errors → exit 2. See change: add-mermaid-model-diagrams. |
| `RelocateCommand.java` | `relocate <fqn> --to <parent> [position]` — change parent, keeps xmi:id. See change: add-model-authoring-wizards. |
| `SaveCommand.java` | Phased save: serialize (exit 2) → write temp + atomic move (exit 3); prints `ModelChanges.sinceSaved` summary; flush only after write. Never runs git (DECISIONS [52]). See change: add-model-authoring-wizards. |
| `SchemaOption.java` | `--schema [field]` for `create -t T [--ns]` and `update <fqn>`; text or `--json`; rejects auto types / unknown types with `valid`. See change: add-model-authoring-wizards. |
| `ServerCommand.java` | Daemon status/stop; result on stdout (`--json` status). Client `ServerStatusCommand`/`ServerStopCommand` handle not-running locally and forward `--json`. |
| `SplitCommand.java` | `split <container> --layout VERTICAL|HORIZONTAL` → `EsmUtils.splitContainer`. See change: add-model-authoring-wizards. |
| `StatusCommand.java` | Read-only session state: dirty, overlay, base-hash match, intent, `unsavedChanges` (EMF Compare vs. saved file). No git. See change: add-model-authoring-wizards. |
| `TransformCommand.java` | Pipeline on in-memory ESM snapshot (`runPipeline`, shared with validate) + esm2ui (`--skip esm2ui`); `stageMessage` names failing tatami Work. stdout: `wrote <file>` lines + `transformed … in N ms`, `error …`, UI findings; progress = logs (stderr). `-l/--load` → `server.loadExperimentalDerivedModels(dest)` + `loaded derived models from <dir>` (only on success). See change: add-model-authoring-wizards, add-transform-load-flag. |
| `UpdateCommand.java` | `update <fqn> --set/--unset/--add/--remove/--clear`; `--set f=null` rejected. See change: add-model-authoring-wizards. |
| `ValidateCommand.java` | ESM EVL + esm2ui/UI EVL (`UiCheck`) + transform dry-run on in-memory model; `--skip esm2ui,transform`; non-zero exit on any error. stdout: `error|warn <stage> …` per finding, `passed <stage>`, `failed N error(s): …`; progress = logs; EVL engine logger `judo.engine.evl`. See change: add-model-authoring-wizards. |
