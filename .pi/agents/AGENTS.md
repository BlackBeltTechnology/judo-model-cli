# .pi/agents — project subagent definitions (spawn via `Agent` `subagent_type: <name>`)

| File | Purpose |
|------|---------|
| `cli-test-runner.md` | Model `@fast`; tools read/bash/write. Runs named cli-tester spec files (or one merge-scenario goal) on its own demo copy (MODEL_PATH from task / `clone-demo.sh`); resolves merge conflicts via CLI `fix` lines only; never `save`, `discard --force` after mutations, writes group report (Test/Name/Status/Notes + Failures + Totals) naming model `demo` only. See change: cli-tester-subagents, add-merge-command. |
