# 0013 — every `graphql` mutation is audited as `kind: query`

- **Date:** 2026-09-26
- **Outcome:** `misleading`
- **Severity:** low — the calls are all logged; only their classification is wrong
- **Status:** open

## What was tried

`ticketing-gates-from-model` §3: nine `create(input: { dataMember: … })` mutations through
`.pi/bin/judo-cli -q graphql -f /tmp/m.graphql --variables-file /tmp/vars.json` (the `-f` form
`mutations.md` prescribes for getters containing `"`), then `save`.

## What was expected

Nine `calls.jsonl` records with `"kind":"mutation"` — `AGENTS.md` documents `kind` as
`query · mutation · pipeline · server · other`, and the audit digest counts by kind.

## What happened

All nine were recorded as `"kind":"query"`. Only `save` was recorded as a mutation.

## Root cause

`.pi/bin/judo-cli` classifies on the first non-flag argument alone: `graphql` → `query`. Every model
mutation in this project goes through `graphql` (`mutation { create/update/delete … }`), inline or
via `-f`, so **no** GraphQL mutation is ever classified `mutation`; with `-f` the mutation text is
not even among the arguments. The by-kind counts therefore under-report mutations to near zero.

## Workaround

Read mutations off the `cmd` field (inline `mutation {` text) or off the neighbouring `save` record;
for `-f` calls, the file is not retained, so note the mutation in the change's own records.

## Suggestion

For `graphql`, classify `mutation` when the query text (inline, or the `-f` file's first token)
starts with `mutation`; otherwise `query`.
