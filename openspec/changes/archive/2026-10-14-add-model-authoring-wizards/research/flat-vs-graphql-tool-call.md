# Flat vs GraphQL when the model calls the CLI through a tool's JSON input

Follow-up to `flat-vs-graphql-ab-mock.md`. In real use the agent never writes a shell
line: it emits **native tool-call arguments (JSON)**, and the wrapping tool turns them into a
CLI call. This test measures how the *shape of that tool input* affects the models.

Research only. It does not change the spec or tasks.

## Setup

- Same mock (`/tmp/abmock`: `mockcli`, `seed.json`, `tasks.json`, `check.py`) and the
  same 16 tasks, with the same independent checker and hidden expected states.
- Real function calling through the local OpenAI-compatible endpoint (`/chat/completions`
  with `tools`, temperature 0.2). One fresh conversation per (model, arm, task, repetition),
  up to 14 turns. The harness runs `mockcli` without a shell (argv list) and returns
  `exit N` plus stdout/stderr as the tool result.
- 5 models: deepseek-v4.1-flash, glm-5.3, kimi-k2.6, qwen3.8-flash, qwen3.8-max.
  (gpt-5.6-luna was dropped because the endpoint returns 400 for chat-completions.)
- 2 repetitions, so **480 conversations** (160 per arm).
- Each arm gets only its own tool and doc. The docs have the same structure and the same 3
  examples, written in that arm's tool-input form (`ab-tool-call/docs-T*.md`).

| Arm | Tool input the model writes |
|---|---|
| **T1** structured flat | `{"op":"update","fqn":"…","set":{"k":"v"},"unset":["k"],"add":{…},"remove":{…},"cascade":true,"index":N}` |
| **T2** flat command string | `{"args":"update <fqn> --set k=v"}` (the wrapper splits it like a POSIX shell) |
| **T3** GraphQL string | `{"document":"mutation { update(fqn: \"…\", set: {k: \"v\"}) }"}` |

## Results

| Arm | Pass | 1st mutation ok | Clean runs | Calls/run | Rejected (reads / mutations) | **Tool-input encoding errors** | Output tok/run | Arg chars/call |
|---|---|---|---|---|---|---|---|---|
| T1 structured | **160/160** | 151/160 | 88 | 5.79 | 76 / 27 | **0 runs** (1 wrong key) | 693 | 68 |
| T2 cmd string | 158/160 | 147/159 | 88 | 6.22 | 78 / 26 | **0 runs** | 593 | 54 |
| T3 GraphQL | **160/160** | 149/160 | 89 | 5.73 | 80 / 21 | **14 runs (9%)** | 698 | 83 |

Per-model tables, per-task pass rates and all failures are in `ab-tool-call/analysis.md`.
The raw transcripts of every tool call are in `ab-tool-call/full.jsonl`.

## What it shows

1. **Final correctness does not depend on the tool-input shape.** Every arm passes 99–100%
   and every model passes 31–32 of 32 per arm. The 2 T2 failures are semantic (a wrong
   EClass, and giving up on a TableOperation), not syntax.
2. **GraphQL inside a JSON string has a failure class the other arms don't have.**
   14 of the 160 T3 runs (9%) sent a broken document. All of them recovered, but each one
   cost an extra call. Two kinds:
   - **Double envelope** (deepseek-v4.1-flash, qwen3.8-flash): the model put the whole tool
     input inside the string: `{"document": "{\"document\": \"mutation {…}\"}"}`.
   - **Over-escaping** (glm-5.3): `type: \\\"DataColumn\\\"`, which reaches the parser as
     `\"` and is rejected.

   In GraphQL every value carries its own quotes, and those quotes must be escaped again
   inside JSON. Flat tool inputs have almost no inner quotes, so this doesn't happen.
3. **Structured JSON (T1) is the most robust input.** It had zero encoding problems. Even
   the `quoted_value` task is just a JSON string (`"He said \"hi\" - ok"`). The only bad
   input was a wrong key (`fqn` instead of `target` for `schema`), which the tool's JSON
   schema could have caught or which could be accepted as an alias.
4. **A command string (T2) works, but it relies on shell quoting inside JSON**
   (`--set description='He said \"hi\" - ok'`). It passed here, but it is the same
   nesting-of-escapes risk as T3, one level shallower. It used the fewest output tokens.
5. **Most rejections are exploration, not syntax, in every arm.** About 75% of rejections
   are reads where the model guessed a type name (`TransferObject`, `Entity`, `Table`,
   `View`, `Relation`, `Enumeration`) or hit an ambiguous short name (`name`). The arms
   don't differ here (76/78/80). The tool's schema and the CLI's `--schema`/`valid` lines
   address this, not the syntax.
6. **GraphQL packs slightly fewer rejected mutations** (21 vs 26–27) and slightly fewer
   calls, but each argument is about 20–50% longer. The total effort is about the same.

## Implications for the wrapping tool (not this change's scope)

- Prefer a **structured tool input** (T1-like: `op`, `fqn`, `type`, `ns`, `name`, `set{}`,
  `unset[]`, `add{}`, `remove{}`, `cascade`, `index`) and let the tool build argv. That
  removes every encoding failure seen here.
- If GraphQL is exposed as a tool, give it a `variables` object so the values travel as
  JSON rather than as quoted GraphQL literals. Not tested here, because the mock has no
  variables support.
- What the CLI must guarantee for any of these shapes: values pass through argv verbatim,
  the `error`/`valid` lines are machine-readable, and `--schema` lists the exact type
  names. Those are already in the spec (field-report fixes and `--schema`).

## Limits

- 16 tasks on a 13-type mock, not the full ESM. Short tasks of 1–9 calls.
- One endpoint, temperature 0.2, 2 repetitions. Differences of 1–3 runs between arms are
  noise. The 14-vs-0 encoding difference is not.
- The docs show the full tool-input JSON in the examples. That probably triggered some of
  the T3 double envelopes. Showing only the inner value could lower the rate; in real
  use, though, the tool schema usually shows exactly that envelope.

Timing, trials, complex edits and complex queries (gpt-5.6-luna): see `flat-vs-graphql-tool-call-timing.md`.
