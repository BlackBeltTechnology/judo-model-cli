# CLI Usability Benchmark - 2026-10-26 - northwind G01..G02

- **CLI**: judo-model-cli 1.1.0-SNAPSHOT @ 2fed47b + reconstruction-test working tree (standalone jar)
- **Goals**: G01 Measures, G02 Types (581 reference lines in scope)
- **Budgets**: 300 calls, 30 min per runner; repetitions 1. The call budget was NOT enforced in this run (the runner exceeded it); `cli-logged.sh` enforces it since (`CLI_CALL_BUDGET`).
- **Roles**:
  - `@fast` → local/ocg/deepseek-v4.1-flash:low
  - `@free` → ocg-free/ocg/longcat-2.5-preview-free (no duplicate refs among the two)

## Comparison

| Role | Provider/model | Status | Score (matched / of) | Missing | Extra | Changed | Calls | Failed: mistake / defect / env | Recovered | Main aid | Time | Tokens / cost |
|------|----------------|--------|----------------------|---------|-------|---------|-------|-------------------------------|-----------|----------|------|---------------|
| @fast | local/ocg/deepseek-v4.1-flash:low | partial (over budget) | 557 / 581 (95.9%) | 23 | 0 | 1 | 710 | 153 / 66 / 0 | 105 of 219 (48%) | query (87), retry (11), valid-fix (4) | CLI time 275 s | n/a |
| @free | ocg-free/ocg/longcat-2.5-preview-free | error: model unavailable (HTTP 410 `ModelDeprecated`) | 0 / 581 (0%) | 581 | 0 | 0 | 0 | – | – | – | – | – |

Score = canonical lines of the goals' scopes reproduced exactly (`reconstruction-compare.sh`).
@fast's remaining 23 missing + 1 changed lines: the 4 measured types (finding 0020, not creatable)
and two empty `symbol` values on `Time` units (`day`, `week`).

## Most Frequent Mistakes

@fast (overall = @fast; @free made no calls):
1. ×51 `graphql --variables-file` with malformed JSON (`Failed to parse variables JSON: Unexpected character ('}'`). Self-inflicted while working around finding 0019 through the GraphQL route; recovered by fixing its own generator.
2. ×36 `create -t MeasureDefinitionTerm -n terms#0 ...` → `field name 'name' that is not defined for input object type 'MeasureDefinitionTermCreateInput'`. The goal tree shows unnamed terms as `terms#0`; the runner read that as a name.
3. ×36 `create -t MeasureDefinitionTerm ... -s terms#0` → `expected key=value, got 'terms#0'` (same confusion, second attempt).
4. ×5 `graphql` with a document that did not parse.
5. 1 × `create -t DurationUnit --ns northwind::measures::Time` before the `Time` measure existed (`Container not found`); recovered by ordering.

Recovery: 105 of 219 failed calls were recovered; the runner mostly re-queried the model (87) rather than following `valid`/`fix` lines (4) or help (2) / schema (1).

## CLI Defects Found

| Role | Command | Message | Finding |
|------|---------|---------|---------|
| @fast | `create -t Unit ... -s rateDividend=0.001` (and 50 more Unit/DurationUnit creates, 1 update) | `Variable 'in' has an invalid value: Expected a Number input, but it was a 'String'` | 0019 (flat `--set` typing). The runner proved the GraphQL route accepts the same decimals via `--variables-file`. |
| @fast | `create -t MeasuredType ... -s precision=15` (×6, also via graphql) | `precision: not a field of CustomType` | 0020 |
| @fast | `create -t Unit -s rateDividend=1000` on a unit without a rate | value stored as `1.0` (runner note, not a failed call) | NEW candidate, unverified: check default rates in a follow-up |
| @fast | `create -t BinaryType -s mimeTypes=mimeTypes#0` | `does not resolve to a MimeType` (works with `image/*`) | not a defect: MimeType FQN is its value; the goal tree's `mimeTypes#0` path form misled (goal-format note below) |

## Discoverability Suggestions

1. **Fix 0019** (flat `--set` typing): it caused the GraphQL detour that produced the 51 + 5 GraphQL mistakes and most re-runs (≈ 100+ calls saved).
2. **Fix 0020** (`MeasuredType` create): 6 defect calls plus the only missing content.
3. **Goal format:** render unnamed elements (`terms#0`, `mimeTypes#0`) without a `#` index that reads like a name, e.g. `(term 1 of Area)`, and give a MimeType its value. That removes ≈ 72 calls of mistakes 2–3 (benchmark-side fix, `DescribeMain`).
4. **`create -t MeasureDefinitionTerm` error**: when `-n` is given for a type without `name`, say `MeasureDefinitionTerm has no name; drop -n` instead of the GraphQL input-object message.
5. **Budget enforcement**: done (`CLI_CALL_BUDGET` in `cli-logged.sh`).
6. **Role `@free`** resolves to a deprecated model: reassign it before the next benchmark.

## Runner Notes

@fast:
- hardest: (1) decimal `rateDividend`/`rateDivisor` rejected by `create -s`/`update -s`, worked around via `graphql --variables-file`, several full re-runs; (2) `MeasuredType` not creatable (`not a field of CustomType`); (3) enum ordinals auto-assigned (EVL conflicts), MimeType FQN is `image/*` not `mimeTypes#0`.
- cli-problems: decimal rates via `create`/`update -s`; `MeasuredType` precision/scale/storeUnit; `rateDividend=1000` stored as `1.0`; `mimeTypes=mimeTypes#0` does not resolve.
- help-used: `create --help`, `create --schema`, `graphql --schema` for input shapes; docs had nothing on numbers; did not read `src/`.

@free: did not start (`410 ModelDeprecated: longcat-2.5-preview-free`).
