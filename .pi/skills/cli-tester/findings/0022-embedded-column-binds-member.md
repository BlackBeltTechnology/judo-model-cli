# 0022 — Columns placed in an embedded table bind the member, not its inherited reference

Source: reconstruction-test (northwind), northwind: 55 columns.

## What happens

Placing a related TO's feature into a `TabularReferenceField` creates a DataColumn whose `dataFeature` is the member itself; the Designer binds the member's `inherited` (InheritedDataFeatureReference). `update --schema dataFeature` only offers plain member names.

## Repro

- `update ...CategoryInfoForm::Content::products --add feature --feature productName` -> column dataFeature = `ProductInfo/attributes[productName]`, reference = `.../attributes[productName]/inherited`

## Expected / fix direction

Placement/valid set for embedded tables must come from the Designer source (`Tabular.getColumnsOwner()` features incl. inherited references), see the EsmUtils handoff (valid sets, placement).
