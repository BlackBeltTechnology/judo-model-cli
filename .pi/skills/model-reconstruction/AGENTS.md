# model-reconstruction — rebuild any ESM .model through the CLI and validate it

| File | Purpose |
|------|---------|
| `SKILL.md` | Path-free agent procedure: ask the user for the reference .model (file or path) → seed → describe → build part by part via CLI jar → scoped compare → full compare → `report.md` (diffs grouped by cause, verdict cli-defect / not-expressible). See change: reconstruction-as-skill. |
| `java/Canonical.java` | xmi:id-free canonical form `<path>\|<feature>`→value; paths from names, `[name~k]`, `[#i]`; refs as paths; `<feature>.order`; `parseVolatile`. Package `recon`. See change: reconstruction-test, reconstruction-as-skill. |
| `java/CanonicalDiff.java` | `diff(ref, rebuilt)` → `Diff(MISSING\|EXTRA\|CHANGED, key, reference, rebuilt)`, `line()`. See change: reconstruction-as-skill. |
| `java/CompareMain.java` | `compare <ref> <rebuilt> [--volatile f] [--scope p]... [--limit N (0 = all)] [--dump-reference f]` → `score matched= missing= extra= changed= of=` + diffs; exit 0 = identical. See change: reconstruction-as-skill. |
| `java/DescribeMain.java` | `describe <ref> <scope>...` → readable element tree from the canonical form. See change: reconstruction-as-skill. |
| `java/Load.java` | `load(Path)` → ESM resource, no validation. See change: reconstruction-as-skill. |
| `java/SeedMain.java` | `seed <ref> <out>` → root element with the reference root's attributes only. See change: reconstruction-as-skill. |
| `recon.sh` | Tool entry `seed\|describe\|compare`; compiles `java/*.java` against the standalone jar into `target/recon-tools` when stale. Not part of the Maven build. See change: reconstruction-as-skill. |
