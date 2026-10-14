# 0010 — the documented `trace { forward(...) }` root query does not exist

- **Date:** 2026-09-23
- **Outcome:** `misleading-docs`
- **Severity:** low — the verification step fails loudly, and the RDBMS model file can be read instead
- **Status:** open

## What was tried

Verifying that the new `SubcontractorBid` / `CoordinationForm` entities (change
`add-subcontractor-bids`, tasks 1.3–1.4) reach the RDBMS after `save` → `transform --skip liquibase --load`,
using the recipe in `.pi/skills/judo-model-cli-mutations/mutations.md` ("Complete Entity Creation
Workflow", step 7):

```bash
.pi/bin/judo-cli -q graphql '{ trace { forward(fqn: "rackinspect::entities::SubcontractorBid", sourceModel: "esm", targetModel: "rdbms") { derivedElements { fqn element { _type } } } } }'
```

## What was expected

A list of derived RDBMS elements (table, columns, foreign keys).

## What happened

```
Validation error (FieldUndefined@[trace]) : Field 'trace' in type 'Query' is undefined
```

## Workaround

Grep the derived model the transform just wrote:
`application/model/target/cli-generated/rackinspect-rdbms_postgresql.model` — `RdbmsValueField` /
`RdbmsForeignKey` elements carry `name="rackinspect.entities.<Entity>#<attr>"` and `sqlName`.

## Fix direction

Either drop step 7 (and the `trace` examples in "Safe Development Workflow") from `mutations.md`,
or point them at the `tracing.md` form that the current CLI actually supports.
