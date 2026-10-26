# 0023 — No ColumnReference for a supertype feature column

Source: reconstruction-test (northwind), northwind: 3 columns.

## What happens

Placing a supertype feature (orderDate, shipperName, totalPrice) on a TransferObjectTable creates the column without its `columnReference` child; `create -t ColumnReference` reports created then removed.

## Repro

- `update ...InternationalOrderInfoTable --add feature --feature orderDate` -> no `/columnReference`

## Expected / fix direction

Placement must create the ColumnReference like the Designer (EsmUtils addDataColumn for inherited features).
