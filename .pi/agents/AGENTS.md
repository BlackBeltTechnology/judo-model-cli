# .pi/agents — project subagent definitions (spawn via `Agent` `subagent_type: <name>`)

| File | Purpose |
|------|---------|
| `cli-test-runner.md` | Model `@fast`; tools read/bash/write. Runs named cli-tester spec files (or one merge-scenario goal) on its own demo copy (MODEL_PATH from task / `clone-demo.sh`); resolves merge conflicts via CLI `fix` lines only; never `save`, `discard --force` after mutations, writes group report (Test/Name/Status/Notes + Failures + Totals) naming model `demo` only. See change: cli-tester-subagents, add-merge-command. |
| `cli-usability-runner.md` | No fixed model (spawn with `model: "@<role>"`); tools read/bash. Mode C runner: reaches natural-language goals on its own copy via the CLI only (`cli-logged.sh`, CALLS log), learns from --help/--schema/errors/docs; forbidden: src/, openspec/, .pi/, target/, *.model (except own copy); call + time budget; `save` then `server stop`; fixed final-answer structure. See change: reconstruction-test, reconstruction-as-skill. |
