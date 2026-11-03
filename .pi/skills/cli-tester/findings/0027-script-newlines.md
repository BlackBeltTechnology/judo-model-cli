# 0027 — `--set` / `--vars` cannot carry newlines in values

**Status: closed (2026-10-27).** The client/daemon protocol flattened newlines and consumed escapes; `encodeArgs` / `parseArgs` now keep every argument verbatim (`ArgsProtocolTest`).

Source: reconstruction-test (northwind), northwind: 2 values.

## What happens

The one-invocation-per-line script format cannot express a `--set` value containing newlines (operation `body`, trailing newline in `defaultExpression`). **Update (DebateTest reconstruction, 2026-10-27): this is a CLI defect.** `update DebateTest::Debate.createArgument -s $'body=a\nb'` succeeds and stores `a b`: newlines in a `-s` value become spaces, and backslash escapes are dropped (`\n` becomes `n`; only `\\` and `\"` survive). `--vars` behaves the same. Workaround: a `graphql` mutation with `--variables-file`. 4 operation bodies were affected.

## Repro

- AdminAP.createJudoTechnologyKeycloakUsers body joined into one line; OrderInfo.shipper defaultExpression trailing newline dropped

## Expected / fix direction

Keep `-s` / `--vars` values verbatim: no whitespace folding and no escape processing.
