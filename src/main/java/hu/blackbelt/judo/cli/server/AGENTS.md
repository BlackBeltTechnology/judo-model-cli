# AGENTS.md — `src/main/java/hu/blackbelt/judo/cli/server`

Daemon-side classes of judo-model-cli: file watchers, the dirty-overlay persistence thread, and the session and PING/SHUTDOWN client in `ServerManager`.

| File | Purpose |
| --- | --- |
| `DerivedModelWatcher.java` | Watches the derived models directory for ENTRY_MODIFY and ENTRY_CREATE. Calls `registry.invalidate(modelType)` for `-psm.model`, `-asm.model`, `-rdbms_*.model` and `-ui.model` files. ENTRY_DELETE is not registered. `start()` returns silently when the directory is missing. |
| `FileWatcher.java` | Watches the parent directory of one model file and calls `FileChangeCallback.onFileChanged(Path)` on modify or create events. `start()` creates the WatchService before the null-parent check and `register`, so a throw from either leaves it open. |
| `PersistenceThread.java` | Writes dirty model state to the `.<name>.dirty` overlay every `intervalMs`, with `markDirty()`, `forcePersist()`, `deleteDirtyFile()` and `checkOverlayBase(Path)`. The `.dirty` file is truncated and written in place, not atomically. The javadoc of `computeDirtyFilePath` sits above `computeIntentPath`. |
| `ServerManager.java` | Static helpers for `~/.judo/sessions/<hash>/session.json`: `writeSession`, `readSession`, `cleanupSessionIfOwned`, `isDaemonRunning`, `sendShutdown`, `isServerAlive`. `sendShutdown` returns true once SHUTDOWN is written and never reads the reply. |
