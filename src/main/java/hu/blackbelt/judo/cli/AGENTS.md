# cli — client entry point and daemon (rows for files changed since the DOX tree was introduced)

| File | Purpose |
|---|---|
| `JudoModelClient.java` | Thin client: parses args, starts/finds daemon, forwards. `absoluteDirArgs`: makes path args absolute before forwarding (daemon cwd differs): `--from`; transform `-o/--output-dir/--model-dir`; merge `<theirs>` (first positional) + `--base`. See change: add-merge-command. merge also absolutizes `--mine-aird/--theirs-aird/--base-aird`; `--aird` is a flag (never takes a value). See change: add-aird-merge |
| `JudoModelServer.java` | Daemon: holds ESM + derived models, `EsmTransaction`, `PersistenceThread`, `modelLock`; registers daemon picocli subcommands (incl. `MergeCommand`); `getEsmSchema()` (FQN resolver + quick validation) for commands. See change: add-merge-command. `openInProcess(path)` / `executeInProcess(line[, trailingArg], out)` / `closeInProcess()`: socket-less session over the same load + `executeCommand` path (in-process tests). See change: reconstruction-test. |
