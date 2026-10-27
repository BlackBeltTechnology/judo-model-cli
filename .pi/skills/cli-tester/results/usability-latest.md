# CLI Usability Benchmark - 2026-10-27 - DebateTest G01..G02

- **CLI**: judo-model-cli 16dd6bc+ (esm-authoring-api-migration groups 3–6), judo-meta-esm 8ffad7f9 (CI build)
- **Goals**: G01 types, G02 entities (108 reference lines in scope)
- **Budgets**: 300 calls, 30 min per runner; repetitions 1
- **Roles**: @fast → anthropic/claude-haiku-5-5:low; @review → local/ocg/muse-spark-1.3-contributor; @free → ocg-free/ocg/longcat-2.5-preview-free

New baseline: the 2026-10-26 northwind numbers are not comparable (different model, northwind deprecated).

## Comparison

| Role | Provider/model | Status | Score (matched / of) | Missing | Extra | Changed | Calls | Failed: mistake / defect / env | Recovered | Main aid | Time | Tokens / cost |
|------|----------------|--------|----------------------|---------|-------|---------|-------|-------------------------------|-----------|----------|------|---------------|
| @fast | anthropic/claude-haiku-5-5:low | done | 108 / 108 (100%) | 0 | 0 | 0 | 76 | 19 / 3 / 0 | 16 (73%) | query | 31 s CLI | n/a |
| @review | local/ocg/muse-spark-1.3-contributor | done | 108 / 108 (100%) | 0 | 0 | 0 | 57 | 1 / 0 / 0 | 0 | schema | 26 s CLI | n/a |
| @free | ocg-free/ocg/longcat-2.5-preview-free | error | – | – | – | – | 0 | – | – | – | – | provider: model deprecated (410) |

Score = canonical lines of the goals' scopes reproduced exactly (`model-reconstruction/recon.sh compare`).

## Most Frequent Mistakes

- @fast: `create` without `-t` (5, recovered via `--help`); `create -t Generalization` (3, recovered via the printed `fix update <class> --add superTypes=`); root package without `--ns <model>` (1).
- @review: `create` without `-t` (1).
- No 0019/0020-kind defect call remains (decimal and digit-string values, MeasuredType).

## CLI Defects Found

- @fast `create --ns=types -n=Double -t=NumericType --set precision=15,scale=4` → `error Variable 'in' has an invalid value: Expected a value that can be converted to type 'Int' but it was a 'String'` (x3) → NEW → `findings/0039-comma-in-scalar-set.md`.

## Discoverability Suggestions

1. A comma in a scalar `--set` value: field-level `error precision: '15,scale=4' is not an int` + `fix --set precision=15 --set scale=4` (3 calls).
2. `create --help`: say that a root package needs `--ns <modelName>` (1 call).
3. `query … -s <ref>`: suggest the subselection syntax when a field needs one (runner note).

## Runner Notes

@fast — hardest: root FQN for a top-level package; comma in `--set` folds two fields; Generalization only via `update --add superTypes`. help-used: `create --schema`, `update --schema`, then `fix` lines.
@review — hardest: short names in reference fields; `composition=true` found via `--schema`; ref-field query subselection. cli-problems: none. help-used: `--schema`, create.md.
