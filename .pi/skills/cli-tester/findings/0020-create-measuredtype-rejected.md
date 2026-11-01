# 0020 — `create -t MeasuredType` is handled as `CustomType`

**Status: closed (task 4.2).** `create -t MeasuredType --set storeUnit=<unit>` calls `EsmUtils.createMeasuredType` (`CreationRouteTest.measuredType`).

Source: reconstruction-test (northwind), northwind: 4 measured types missing, and every member, field and column typed by them (weight, totalWeight).

## What happens

Creating a MeasuredType fails although `--schema` lists its fields.

## Repro

- `create -t MeasuredType --ns northwind::types::measured -n MassStoredInKilograms --set storeUnit=... --set precision=15 --set scale=4` -> `error storeUnit: not a field of CustomType` / `valid appliedAnnotations · documentation · name` (same for precision, scale)
- `create -t MeasuredType --ns ... --schema` lists precision, scale, storeUnit with valid units

## Expected / fix direction

Create the MeasuredType with its own EClass (EsmUtils creator for measured types, or factory of the requested EClass), not the CustomType fallback.
