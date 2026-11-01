# Reconstruction differences caused by the test models

Date: 2026-10-27. CLI `0c481e3`, judo-meta-esm `1.2.0.20261027_080318_8ffad7f9` (CI build).

| Model | Reference file | Last saved |
|---|---|---|
| DebateTest | `src/test/resources/models/DebateTest/model/DebateTest.model` (copy of judo-tatami-tests) | 2024-07-10 (`81cb6c78`) |
| SimpleOrderManagement | `judo-tatami-tests/models/SimpleOrderManagement/model/SimpleOrderManagement.model` | 2024-07-10 (`81cb6c78`) |

| # | Issue | Model | Count |
|---|---|---|---|
| 1 | `representationComponent` not set | DebateTest | 10 |
| 1 | `representationComponent` not set | SimpleOrderManagement | 29 |
| 2 | `rangeExpression=""` on operation input parameters | DebateTest | 6 |

## 1. `representationComponent` not set

- **Where:**
  - **DebateTest (10):** the pros/cons table components on the `ConTO` / `ProTO` / `DebateTO` forms (4) and views (6).
  - **SimpleOrderManagement (29):**
    - `Address` (country)
    - `AddressDTO` (group/country)
    - `CreateOrderDTO` (billingAddress, shippingAddress)
    - `Home` (addresses)
    - `NewUser` (address/country)
    - `Order` (billingAddress, shippingAddress, customer)
    - `OrderDTO` (items, billingAddress, shippingAddress, customer)
    - `User` (addresses, orders)
- **Why:**
  - Both models were saved on 2024-07-10. The Designer has set `representationComponent` (`button` for associations, otherwise `table`) on every `TabularReferenceField` it creates since judo-meta-esm `f32ee076`, 2026-02-23 (JNG-6266), in `EsmUtils.java:4344`.
  - The other judo-tatami-tests models show the same split by save date:

    | Model | Last saved | `representationComponent` values |
    |---|---|---|
    | DebateTest | 2024-07-10 | 0 |
    | SimpleOrderManagement | 2024-07-10 | 0 |
    | CRUDActionsTest | 2024-07-12 | 6 |
    | RelationTest | 2025-05-15 | 29 |
    | ActionGroupTest | 2025-07-04 | 36 |

- **Fix:** re-save both models with the current Designer.

## 2. `rangeExpression=""` on operation input parameters

- **Where:** DebateTest, `<TO>/operations[*]/input[input]` × 6. SimpleOrderManagement has 16 such values, but none of them came up as a difference.
- **Why:** the Designer never writes `""` here. Its input-parameter creator (`setInputType`) leaves `rangeExpression` unset. `""` only appears after someone types in and clears the Range expression box. judo-meta-esm confirmed this (finding 0031).
- **Fix:** remove the empty values from the test model, or re-save it with the current Designer.
