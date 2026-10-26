# CLI Usability Benchmark - <date> - <target> G01..G<N>

- **CLI**: <jar version / commit>
- **Goals**: G01..G<N> (<total scored reference lines> reference lines in scope)
- **Budgets**: <calls> calls, <minutes> min per runner; repetitions <r>
- **Roles**: <role -> provider/model, one per line; duplicates flagged>

## Comparison

| Role | Provider/model | Status | Score (matched / of) | Missing | Extra | Changed | Calls | Failed: mistake / defect / env | Recovered | Main aid | Time | Tokens / cost |
|------|----------------|--------|----------------------|---------|-------|---------|-------|-------------------------------|-----------|----------|------|---------------|
| @<role> | <ref> | done/partial/budget/blocked/error/invalid | <m> / <of> (<pct>%) | | | | | a / d / e | <n> (<pct>%) | valid-fix/help/schema/query/retry | <min> | <if available> |

Score = canonical lines of the goals' scopes reproduced exactly (`model-reconstruction/recon.sh compare`).

## Most Frequent Mistakes

Per role (top 3) and overall (top 5): command, error message, count, whether and how it was recovered.

## CLI Defects Found

One line per defect call: role, command, message, existing finding id or `NEW -> findings/<id>-<slug>.md`.

## Discoverability Suggestions

Ranked by how many calls they would have saved across all runs (count the mistakes each one
removes). Each suggestion cites the mistakes it addresses (e.g. "did you mean" for a case-only
mismatch, an alias for a Designer/Ecore type name, a missing `--schema` hint).

## Runner Notes

The `hardest` / `cli-problems` / `help-used` lines from each runner's final answer, verbatim.
