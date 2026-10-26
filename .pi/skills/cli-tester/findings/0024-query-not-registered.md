# 0024 — Query members are not registered in the owner's `queries`

Source: reconstruction-test (northwind), northwind: OrderInfo, Stats, AuthInternalAP.

## What happens

Creating a DataMember/OneWayRelationMember with `--set isQuery=true` does not add it to the owner's `queries` list; the Designer's query creators (EsmUtils.createQuery / createComplexQuery) do. Setting `queries` by hand is not a Designer action (review rule B).

## Repro

- `create -t DataMember --ns ...OrderInfo -n hasMoreProductsThan --set isQuery=true ...` -> OrderInfo|queries missing

## Expected / fix direction

Route `isQuery=true` creation through EsmUtils.createQuery / createComplexQuery, or expose a query creator.
