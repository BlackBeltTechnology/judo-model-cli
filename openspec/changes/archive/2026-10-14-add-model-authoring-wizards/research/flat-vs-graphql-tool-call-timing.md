# Tool-call A/B: time, trials, complex edits and complex queries (gpt-5.6-luna)

Follow-up to `flat-vs-graphql-tool-call.md`. Research only; no spec change.

## Setup

- Model: `openai-codex/gpt-5.6-luna` (thinking off), native tool calls through pi-ai's
  Codex adapter (`ab-tool-call/luna/codex_call.mjs`). Haiku was not used (user request).
  `gpt-6-luna` is a classifier-only model and cannot do tool use.
- A first attempt on 5 opencode-go models was abandoned when the shared quota ran out
  (461 of 557 runs returned HTTP 503). Those partial numbers are not used.
- One fresh conversation per run, up to 40 turns. Each run gets its own model copy and
  its own independent checker. Jobs are shuffled so endpoint load hits every arm equally.
- Time = wall-clock per run (LLM + tool). Trials = LLM turns, tool calls, and rejected calls.

Edit arms (tool input the model writes):

| Arm | Tool input |
|---|---|
| T1 | structured JSON, one op per call |
| T2 | `{"args": "<flat command line>"}` |
| T3 | `{"document": "<GraphQL mutation>"}` (several aliased fields per call allowed) |
| T4 | structured JSON batch `{"ops":[…]}`, atomic |

Query arms: Q1 structured JSON query, Q2 flat `query …` string, Q3 GraphQL `nodes(...)`.

## 1. Complex edits (8 tasks × 3 trials = 24 runs per arm)

The tasks need 4–12 reference steps and are checked with 15–70 assertions each: an order
domain, a full invoice page (entity, TO, columns, fields, operation, table op, access), a
VAT refactor with reorder, a priority enum across 3 layers, view groups, cleanup with
quoted values, an admin portal, and archive operation wiring.

| Arm | Pass | Clean (no rejection) | Wall s median / p90 | Turns/run | Tool calls/run | Rejected/run | Encoding errors (runs) | Out tok/run |
|---|---|---|---|---|---|---|---|---|
| T1 structured 1-op | 20/24 (83%) | 3 | 15 / 30 | 6.2 | 13.2 | 2.04 | 0 | 476 |
| T2 command string | **24/24 (100%)** | 6 | 23 / 36 | 8.9 | 15.8 | 2.38 | 3 | 511 |
| T3 GraphQL string | 22/24 (92%) | 4 | **10 / 29** | 5.4 | 4.9 | 1.38 | 3 | 601 |
| T4 structured batch | 16/24 (67%) | 5 | **8 / 35** | **4.8** | **4.3** | 1.42 | 0 | 634 |

Per task (pass / 3):

| Task | Steps | T1 | T2 | T3 | T4 |
|---|---|---|---|---|---|
| admin_portal | 4 | 3 | 3 | 3 | 3 |
| archive_operation | 6 | 3 | 3 | 3 | 3 |
| cleanup | 4 | 3 | 3 | 3 | 3 |
| invoice_page | 12 | 2 | 3 | 2 | 1 |
| order_domain | 6 | 3 | 3 | 3 | 3 |
| priority_enum | 7 | 3 | 3 | 3 | 3 |
| refactor_vat | 4 | 3 | 3 | 2 | 0 |
| view_groups | 4 | 0 | 3 | 3 | 0 |

Why runs failed:

- **view_groups (T1 0/3, T4 0/3).** These are failures of the structured tool's design,
  not of the model. Its `set` object takes a string or a string array, and the mock
  treats an array as several separate `--set` values, so the last one wins. A
  multi-value reference list therefore lost members. The string arms passed because the
  model wrote the documented `members=a,b`. Lesson: a structured tool must model list
  fields explicitly (array → one list value), or it creates a new failure class.
- **refactor_vat (T4 0/3, T3 1 fail).** In a batch the model created `taxId` as a
  `DataMember` inside the view instead of a `DataField`. Writing everything up front
  without looking at results leads to wrong-type guesses.
- **invoice_page (12 steps).** All arms failed sometimes, mostly by giving up on the
  TableOperation or Access after rejections. Batches were all-or-nothing, so one bad op
  in 12 rolled everything back and the model lost track.

## 2. Simple edits (16 tasks × 1 trial = 16 runs per arm)

| Arm | Pass | Wall s median / p90 | Turns/run | Tool calls/run | Rejected/run |
|---|---|---|---|---|---|
| T1 | 16/16 | 9 / 16 | 4.2 | 3.7 | 0.50 |
| T2 | 16/16 | 8 / 20 | 4.6 | 3.9 | 0.50 |
| T3 | 16/16 | 7 / 15 | 3.5 | 2.5 | 0.44 |
| T4 | 14/16 | 6 / 17 | 3.6 | 2.6 | 0.62 |

## 3. Complex read queries (8 queries × 3 trials = 24 runs per arm)

These run on a richer 75-node model. The queries cover: filtering by type, namespace and
field; reverse references; group-by counts; resolving the ambiguous short name `name`;
filtering on "not NONE"; operation I/O with nulls; and column projection.

**Run 1, with under-specified docs** (the docs did not say that `where` is equality-only,
that `*` is not a wildcard, or that `ns` is recursive):

| Arm | Pass |
|---|---|
| Q1 structured | 22/24 |
| Q2 flat string | 18/24 |
| Q3 GraphQL | 13/24 |

The models invented operators: `type:"*"`, `where update!=NONE`,
`where {fqn:{startsWith:…}}`, and `where parent=` used for "below". GraphQL's look
invited the most invention.

**Run 2, with the same exact semantics stated in all three docs:**

| Arm | Pass | Wall s median / p90 | Turns/run | Tool calls/run | Out tok/run |
|---|---|---|---|---|---|
| Q1 structured | 24/24 | 3.3 / 6.5 | 2.0 | 1.0 | 112 |
| Q2 flat string | 24/24 | 3.2 / 8.3 | 2.0 | 1.04 | 115 |
| Q3 GraphQL | 24/24* | 3.4 / 7.1 | 2.0 | 1.0 | 124 |

\* The one Q3 failure was a harness race: concurrent runs shared one model file. It was
fixed with a model copy per run, and the rerun passed (`luna-query-rerun.json`).

## Conclusions

1. **Time:** GraphQL and batching were **2–3× faster** for complex edits (median 8–10 s vs
   15–23 s), because they need fewer round trips (4–5 turns vs 6–9). For queries every
   format took about 3 s.
2. **Trials:** the flat command string used the most attempts (15.8 calls/run) but was
   the **only arm at 100%** on complex edits. Doing one step at a time with feedback is
   slower but robust.
3. **Atomic batches are fast and fragile.** T4 had the fewest calls and the lowest
   success (67%). Planning everything up front leads to type guesses and whole-batch
   rollbacks. GraphQL multi-mutation sits in between (92%).
4. **Encoding:** string arms (T2, T3) had a few escaping slips (3 runs each). The
   structured arms had none, but a structured schema that models list fields wrong
   costs more than escaping does.
5. **Complex queries:** once the semantics are documented exactly, the format makes no
   difference (24/24 each). Before that, the **unstated semantics, not the syntax**,
   decided the outcome, and GraphQL suffered most because it looks as if it supports
   filters it doesn't.

## Implications for the pi tool (not this change's scope)

- Edits: one op per call, or small batches with **per-op results** (not all-or-nothing
  without feedback). Model list fields as arrays.
- Queries: any shape works. State the operators exactly and reject unknown ones
  (`!=`, `*`, `startsWith`) with a `valid` line instead of returning `[]`.

## Limits

One model, temperature default, 13-type mock, 3 trials per complex task. Differences of
1–2 runs per arm are noise. The T1/T4 `view_groups` failures come from the tool's design,
not from the format.
