# model-reconstruction — rebuild any ESM .model through the CLI and validate it

| File | Purpose |
|------|---------|
| `SKILL.md` | Path-free agent procedure: ask the user for the reference .model (file or path) → seed → describe → build part by part via CLI jar → scoped compare → full compare → `report.md` (diffs grouped by cause, verdict cli-defect / not-expressible). See change: reconstruction-as-skill. |
| `java/Canonical.java` | xmi:id-free canonical form `<path>\|<feature>`→value; paths from names, `[name~k]`, `[#i]`; refs as paths; `<feature>.order`; `parseVolatile`. Package `recon`. See change: reconstruction-test, reconstruction-as-skill. |
| `java/CanonicalDiff.java` | `diff(ref, rebuilt[, defaults])` → `Diff(MISSING\|EXTRA\|CHANGED\|EQUIVALENT, key, reference, rebuilt)`, `line()`; one-sided attribute equal to its default or `""` = EQUIVALENT (R21). See change: reconstruction-as-skill; rackinspect run. |
| `java/CompareMain.java` | `compare <ref> <rebuilt> [--volatile f] [--scope p]... [--limit N (0 = all)] [--dump-reference f]` → `score matched= missing= extra= changed= of= equivalent=` + real diffs first, then `equiv` lines; exit 0 = no real difference. See change: reconstruction-as-skill; rackinspect run. |
| `java/Canonical.java#defaults` | `defaults(resource)` / `defaultValue(o, attr)`: effective value of an unset attribute (EMF default, `""`; relation table `representationComponent` from `isNavigation`). |
| `java/DescribeMain.java` | `describe <ref> <scope>...` → readable element tree from the canonical form. See change: reconstruction-as-skill. |
| `java/Load.java` | `load(Path)` → ESM resource, no validation. See change: reconstruction-as-skill. |
| `java/PlanMain.java` | `plan <ref> <current> [--scope p]...` → next wave of CLI commands as JSON lines (`kind`: rename, create, connector, place, fill, update, leftover, recreate, move, delete, skip) + summary. Creation by `EsmUtils.getCreationRoute`; connectors first and inside the parent's create; placement roles by slot; renames paired by shown feature/access; leftovers via same-element enabler round trip (`ENABLERS`); duplicates by `id:`; not-expressible cases as `skip`. Planning the reference against itself is empty. See: rackinspect run (`cli-tester/results/rackinspect-reconstruction.md`). |
| `java/SeedMain.java` | `seed <ref> <out>` → root element with the reference root's attributes only. See change: reconstruction-as-skill. |
| `rebuild.py` | Wave runner: `rebuild.py <ref> <work.model> <outdir> [--waves N] [--scope p]...` → plan → every command through the CLI (`--no-check` on edits) → save → compare, until nothing is left or a wave repeats; splits a failed multi-field update per field; logs `calls.jsonl`, `waves.log`, `plan-<n>.jsonl`, `diff.txt`. |
| `recon.sh` | Tool entry `seed\|describe\|compare\|plan`; compiles `java/*.java` against the standalone jar into `target/recon-tools` when stale. Not part of the Maven build. See change: reconstruction-as-skill. |
