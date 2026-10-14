# 0006 — a query argument containing an escaped double quote is split into several unmatched arguments

- **Date:** 2026-09-20
- **Outcome:** `unsupported`
- **Severity:** medium — a whole class of legitimate queries cannot be passed positionally, and the
  error message points at the wrong thing
- **Status:** open

## What was tried

Authoring the `ai_service` transfer objects for `reserve-ai-processing-operations`. Three of the
values are ordinary GraphQL strings that themselves contain a double quote:

```
documentation: "Lean AI-facing view of Rack: ..."
getterExpression: "self.name + (self.rackType!isDefined() ? \" - \" + self.rackType.name : \"\")"
```

(the second is the landed `rack_service::RackElement.nameWithRackType` getter, copied verbatim, and
JQL string literals are double-quoted). A minimal reproduction, passed as **one** argv element via
`subprocess.run([...], shell=False)` so shell quoting cannot be blamed:

```bash
.pi/bin/judo-cli -q graphql 'mutation { t: create(input: { transferObjectType: { container: "rackinspect::services::ai_service", name: "ZZProbe", documentation: "a \" - \" b" } }) { success fqn message } }'
```

## What was expected

The document parses and the mutation runs, as it does for any other query. `graphql` declares a
single optional positional `<query>`.

## What happened

picocli reported the query as several **unmatched arguments**, splitting it at the escaped quotes:

```
Unmatched arguments from index 3: '-', '\ b" } }) { success fqn message } }'
Usage: judo graphql [-hqvV] [--schema] [--db=<dbProvider>] [-f=<queryFile>] ...
```

Exit code `2`, no GraphQL error. The same happens through `--vars` when the variables JSON contains
an escaped quote:

```bash
.pi/bin/judo-cli -q graphql 'mutation($d: String!) { … documentation: $d … }' --vars '{"d": "a \" - \" b"}'
# → Unmatched arguments from index 5: '-', '\ b"}'
```

## Root cause

Not confirmed, but the split happens exactly at each `\"`: the argument appears to go through
picocli's quote/escape processing as though it were a *command line* to be tokenised, so an escaped
quote becomes a delimiter. A plain `"` (no backslash) and any number of unescaped spaces are fine —
`{ esm { … } }` queries have always worked — so the trigger is specifically the backslash-escaped
quote inside a value, which is precisely what a GraphQL string literal requires and what JQL
`getterExpression`s contain.

## Workaround used

Pass the document through a file instead of argv. `-f/--file` bypasses argument parsing entirely and
works for every document, including the `\"` cases:

```bash
.pi/bin/judo-cli -q graphql -f .pi/tmp/judo-queries/<label>.graphql
```

A `--file` fallback in the mutation driver was enough to land all 108 mutations of the change. It
costs one thing, though: `calls.jsonl` records `-q graphql -f <path>`, so the query text is no longer
inline in the audit trail and the finding cannot be reproduced from the log alone.

## Suggested fix

Either drop the quote/escape processing for the `<query>` positional (it is one opaque string, not a
command line), or accept `--vars`/`--file` semantics for it. Failing that, reject the argument with a
message that names the cause — *"the query contains an escaped double quote; use -f"* — instead of
`Unmatched arguments from index 3`, which reads as a syntax error in the query.
