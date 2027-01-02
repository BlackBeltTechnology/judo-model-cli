# AGENTS.md — `src/test/java/hu/blackbelt/judo/cli/server`

Tests for the daemon's dirty-overlay bookkeeping in judo-model-cli.

| File | Purpose |
| --- | --- |
| `OverlayBaseTest.java` | Tests `PersistenceThread.checkOverlayBase`. An overlay whose `.base` hash differs from the model file is refused with `changed on disk`. An overlay without a `.base` record is accepted. |
