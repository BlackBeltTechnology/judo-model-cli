# 0022 — Columns placed in an embedded table bind the member, not its inherited reference

**Status: closed — equivalent binding, history-dependent (rackinspect run, R24).** Both forms come from today's Designer: `addDataColumn`/`addDataFilter` bind the member; `EsmUtils.purifyAttribute` (run by the Designer on many member/TO edits, e.g. mapping, data type, supertype changes) rebinds every embedded-table column/filter to the member's `InheritedDataFeatureReference`. Rackinspect holds both, even within one TO (864 member vs 387 inherited columns). The UI generator reads both through `getMember()` (judo-tatami-esm2ui `column.etl`, `dataColumn.eol`), so the app is the same. The reconstruction compare reports them as `equiv … (same member)`.

Source: reconstruction-test (northwind), northwind: 55 columns.

## What happens

Placing a related TO's feature into a `TabularReferenceField` creates a DataColumn whose `dataFeature` is the member itself; the Designer binds the member's `inherited` (InheritedDataFeatureReference). `update --schema dataFeature` only offers plain member names.

## Repro

- `update ...CategoryInfoForm::Content::products --add feature --feature productName` -> column dataFeature = `ProductInfo/attributes[productName]`, reference = `.../attributes[productName]/inherited`

## Expected / fix direction

Placement/valid set for embedded tables must come from the Designer source (`Tabular.getColumnsOwner()` features incl. inherited references), see the EsmUtils handoff (valid sets, placement).
