# A/B test — flat CLI vs GraphQL mutations (mock tool, equal capability)

Harness: `/tmp/abmock` (mockcli: one core, two surfaces; 63-line docs per arm, identical
structure; 16 tasks; checker; self-test 32/32 PASS with reference solutions).
Subjects: 4 fresh `@coding` subagents (local/ocg/deepseek-v4.1-flash:high), 2 per arm,
8 tasks each, each seeing only its own arm's docs. Results verified by `check.py`
against assertions the subjects never saw.

## Results (excluding arm A's scratch-file probing)

| Metric | A flat | B GraphQL |
|---|---|---|
| Tasks passed (checker) | **16/16** | **16/16** |
| Errors during real tasks | **0** | **7** |
| Schema lookups | 37 | 47 |
| Mutating calls | 37 | 23 |
| Chars per mutating call | 123 | 232 |
| Total chars of mutations | ~3.8k | ~3.7k |

B errors: 5 guessed schema type names (`Literal`, `Attribute`, `AccessPoint`,
`AccessType`, `ActorAccess`), 1 ambiguous short reference, 1 reference to a not-yet-created
node. Both arms hit the same ambiguous-short-name issue (A only in scratch).

## Reading
- With equal capability and equal docs, **both syntaxes reach 100 % final success**.
  The syntax is not the deciding factor; the earlier 65 % vs 90 % was caused by gaps in
  today's flat CLI (no derived-name elements, no containment choice, `--unset` no-op).
- Flat had **fewer errors** (0 vs 7) and **fewer schema probes** (37 vs 47); GraphQL
  agents guessed type names when exploring the schema.
- GraphQL batches more per call (23 vs 37 mutating calls) at ~1.9× the characters per
  call; total characters are about equal.
- The quoted-value task passed in both arms (the mock parser is quote-safe; the real
  CLI's 0006 quoting bug is not reproduced here).

## Threats to validity
- n = 16 tasks, one model (deepseek-v4.1-flash), one run per task/arm.
- One arm-A subject probed `graphql` on its scratch file (contamination; no effect on
  its real tasks, which were all flat and error-free).
- Mock is simpler than ESM (13 EClasses); errors from real-model scale are not covered.
- Same subject handled 8 tasks in sequence, so later tasks benefit from learning.

## Conclusion for DECISIONS [34]–[37]
Neither surface is clearly better for reliability when both are equally capable and
schema-described. Flat is slightly cleaner (no failed calls); GraphQL needs fewer calls.
Recommendation: keep flat as the primary write surface and GraphQL as an equal path on
the same recipe runner; correct the source citations (see `flat-vs-graphql-sources.md`).
Repeat with a second model and 3 repetitions before treating this as settled.

## Follow-up

The tool-call variant (model writes native tool-call JSON, 5 models, 480 runs) is in `flat-vs-graphql-tool-call.md`.
