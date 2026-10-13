# commands — picocli commands run inside the daemon

Edits: positional `<fqn>` (FQN | `id:<xmi:id>` | unique short name); hidden `-f/--fqn` kept as deprecated alias. Edits run quick ESM EVL only; esm2ui/transform only in `validate`/`transform`.

| File | Purpose |
|---|---|
| `CreateCommand.java` | `create -t <Type> --ns <parent> [-n] [--set f=v]...` → GraphQL create with variables. See change: add-model-authoring-wizards. |
| `DeleteCommand.java` | `delete <fqn> [--cascade] [--dry-run]`; refuses when referenced, lists referrers + fix. See change: add-model-authoring-wizards. |
| `DiscardCommand.java` | Drops unsaved edits; `--force` also recovers a stale overlay (`recoverFromStaleOverlay`). See change: add-model-authoring-wizards. |
| `FillCommand.java` | `fill <toFqn> [--pages view,form,table]` = addAllPages + addFeaturesToRepresentations; idempotent. See change: add-model-authoring-wizards. |
| `FlatMutation.java` | Shared runner: GraphQL document + variables → created/changed/removed lines, `error`/`fix`/`valid`, `warn` validation lines; exit 0/2. See change: add-model-authoring-wizards. |
| `GraphqlCommand.java` | Raw GraphQL; mutations are one atomic `EsmEditingSession` step per document. |
| `MergeDriverCommand.java` | Git merge driver `%O %A %B` via `EsmModelCompare.merge`; runs without daemon; exit 1 on REAL conflicts. See change: add-model-authoring-wizards. |
| `MoveCommand.java` | `move <fqn> --index|--before|--after` — reorder within parent. See change: add-model-authoring-wizards. |
| `QueryCommand.java` | `query <model> <Type> --select --where --limit --offset`. |
| `RelocateCommand.java` | `relocate <fqn> --to <parent> [position]` — change parent, keeps xmi:id. See change: add-model-authoring-wizards. |
| `SaveCommand.java` | Phased save + git commit (Intent + Changes from EMF Compare); phase-specific error + exit. See change: add-model-authoring-wizards. |
| `SchemaOption.java` | `--schema [field]` for `create -t T [--ns]` and `update <fqn>`; text or `--json`; rejects auto types / unknown types with `valid`. See change: add-model-authoring-wizards. |
| `ServerCommand.java` | Daemon status/stop. |
| `SplitCommand.java` | `split <container> --layout VERTICAL|HORIZONTAL` → `EsmUtils.splitContainer`. See change: add-model-authoring-wizards. |
| `TransformCommand.java` | Pipeline on in-memory ESM snapshot (`runPipeline`, shared with validate) + esm2ui (`--skip esm2ui`); `stageMessage` names failing tatami Work. See change: add-model-authoring-wizards. |
| `UpdateCommand.java` | `update <fqn> --set/--unset/--add/--remove/--clear`; `--set f=null` rejected. See change: add-model-authoring-wizards. |
| `ValidateCommand.java` | ESM EVL + esm2ui/UI EVL (`UiCheck`) + transform dry-run on in-memory model; `--skip esm2ui,transform`; non-zero exit on any error. See change: add-model-authoring-wizards. |
