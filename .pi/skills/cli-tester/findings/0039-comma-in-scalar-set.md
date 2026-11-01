# 0039 — Comma in a scalar `--set` value gives a raw GraphQL coercion error

**Status: open (not hit in the rackinspect run).**

Source: usability benchmark 2026-10-27 (@fast, DebateTest G01). 3 calls.

## What happens

`create -t NumericType --ns types -n Double --set precision=15,scale=4` → `error Variable 'in' has an invalid value: Expected a value that can be converted to type 'Int' but it was a 'String'`. The comma does not split fields; the whole text goes to the Int field and GraphQL rejects it without naming the field.

## Expected / fix direction

Field-level error before GraphQL: `error precision: '15,scale=4' is not an int` + `fix --set precision=15 --set scale=4`.
