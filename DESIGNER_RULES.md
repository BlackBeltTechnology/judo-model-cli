# JUDO Designer Constraints

This document lists all constraints enforced by the JUDO Designer that are **not validated** by the model build process. Violating these constraints via CLI or direct model editing will create models that build successfully but may behave incorrectly at runtime.

## Summary Table

| Constraint | EntityType | TransferObjectType |
|------------|------------|-------------------|
| RelationKind: AGGREGATION | **Not allowed** | Allowed |
| RelationKind: COMPOSITION | Allowed | **Not allowed** |
| MemberType: STORED | Allowed | **Not allowed** |
| MemberType: MAPPED | **Not allowed** | Allowed (if mapped) |
| MemberType: TRANSIENT | **Not allowed** | Allowed |
| TwoWayRelationMember | Allowed | **Not allowed** |
| OperationType: ABSTRACT | Allowed | **Not allowed** |
| OperationType: MAPPED | **Not allowed** | Allowed (if mapped) |

---

## 1. Relation Kind Constraints

### EntityType Relations

**Constraint**: EntityType relations can only use `ASSOCIATION` or `COMPOSITION` - never `AGGREGATION`.

| Relation Kind | EntityType | TransferObjectType |
|---------------|------------|-------------------|
| `ASSOCIATION` | Yes | Yes |
| `COMPOSITION` | Yes | **No** |
| `AGGREGATION` | **No** | Yes |

**Designer Behavior**:
- Shows a "Composition" checkbox (Yes/No) instead of RelationKind dropdown
- Composition = Yes → `COMPOSITION`
- Composition = No → `ASSOCIATION`

**CLI Implications**:
```bash
# CORRECT - EntityType with ASSOCIATION
judo-model-cli create -t OneWayRelationMember \
  -n country \
  --ns demo::entities::Address \
  -s target=demo::entities::Country \
  -s relationKind=ASSOCIATION \
  -s memberType=STORED

# CORRECT - EntityType with COMPOSITION (owned children)
judo-model-cli create -t OneWayRelationMember \
  -n items \
  --ns demo::entities::Order \
  -s target=demo::entities::OrderItem \
  -s relationKind=COMPOSITION \
  -s memberType=STORED

# WRONG - AGGREGATION on EntityType
judo-model-cli create -t OneWayRelationMember \
  -n items \
  --ns demo::entities::Order \
  -s relationKind=AGGREGATION   # <-- DON'T DO THIS
```

### TransferObjectType Relations

**Constraint**: TransferObjectType relations can only use `ASSOCIATION` or `AGGREGATION` - never `COMPOSITION`.

**Designer Behavior**:
- Shows an "Aggregation" checkbox (Yes/No) instead of RelationKind dropdown
- Aggregation = Yes → `AGGREGATION`
- Aggregation = No → `ASSOCIATION`
- When MemberType is TRANSIENT → always `AGGREGATION`

**CLI Implications**:
```bash
# CORRECT - TransferObjectType with AGGREGATION
judo-model-cli create -t OneWayRelationMember \
  -n orders \
  --ns demo::services::CustomerTO \
  -s target=demo::services::OrderTO \
  -s relationKind=AGGREGATION \
  -s memberType=MAPPED

# WRONG - COMPOSITION on TransferObjectType
judo-model-cli create -t OneWayRelationMember \
  -n orders \
  --ns demo::services::CustomerTO \
  -s relationKind=COMPOSITION   # <-- DON'T DO THIS
```

---

## 2. Member Type Constraints

### EntityType Members

**Constraint**: EntityType attributes and relations can only use `STORED` or `DERIVED` - never `TRANSIENT` or `MAPPED`.

| MemberType | EntityType | TransferObjectType |
|------------|------------|-------------------|
| `STORED` | Yes | **No** |
| `DERIVED` | Yes | Yes |
| `TRANSIENT` | **No** | Yes |
| `MAPPED` | **No** | Yes (if mapped) |

**Auto-set values when DERIVED**:
- `required` → `false`
- `lower` → `0`
- `relationKind` → `ASSOCIATION` (for relations)
- `reverseCascadeDelete` → `false` (for relations)

**CLI Implications**:
```bash
# CORRECT - EntityType STORED attribute
judo-model-cli create -t DataMember \
  -n email \
  --ns demo::entities::Customer \
  -s dataType=demo::types::String \
  -s memberType=STORED

# CORRECT - EntityType DERIVED attribute
judo-model-cli create -t DataMember \
  -n fullName \
  --ns demo::entities::Customer \
  -s dataType=demo::types::String \
  -s memberType=DERIVED \
  -s getterExpression="self.firstName + ' ' + self.lastName"

# WRONG - TRANSIENT on EntityType
judo-model-cli create -t DataMember \
  -n tempValue \
  --ns demo::entities::Customer \
  -s memberType=TRANSIENT   # <-- DON'T DO THIS
```

### TransferObjectType Members

**Constraint**: TransferObjectType attributes and relations can use `MAPPED`, `DERIVED`, or `TRANSIENT` - never `STORED`.

| TO Mapped? | Allowed MemberTypes |
|------------|---------------------|
| Yes | `MAPPED`, `DERIVED`, `TRANSIENT` |
| No | `DERIVED`, `TRANSIENT` |

**Auto-set values**:
- TRANSIENT relations → `relationKind=AGGREGATION`

---

## 3. Two-Way Relation Constraints

**Constraint**: TwoWayRelationMember can only be created on EntityType - never on TransferObjectType.

**CLI Implications**:
```bash
# CORRECT - TwoWayRelation on EntityType
judo-model-cli create -t TwoWayRelationMember \
  -n warehouse \
  --ns demo::entities::Product \
  -s target=demo::entities::Warehouse \
  -s partner=products \
  -s memberType=STORED

# WRONG - TwoWayRelation on TransferObjectType
judo-model-cli create -t TwoWayRelationMember \
  -n warehouse \
  --ns demo::services::ProductTO   # <-- DON'T DO THIS
```

---

## 4. Operation Type Constraints

### EntityType Operations

**Constraint**: EntityType operations can use `INSTANCE`, `STATIC`, `ABSTRACT`, or `INITIALIZER` - never `MAPPED`.

| OperationType | EntityType | TransferObjectType |
|---------------|------------|-------------------|
| `INSTANCE` | Yes | Yes (if mapped) |
| `STATIC` | Yes | Yes |
| `INITIALIZER` | Yes | Yes |
| `ABSTRACT` | Yes | **No** |
| `MAPPED` | **No** | Yes (if mapped) |

**Notes**:
- `INITIALIZER` internally sets `initializer=true` and `operationType=STATIC`
- `ABSTRACT` operations can only exist on abstract entities

### TransferObjectType Operations

| TO Mapped? | Allowed OperationTypes |
|------------|------------------------|
| Yes | `INSTANCE`, `MAPPED`, `STATIC`, `INITIALIZER` |
| No | `STATIC`, `INITIALIZER` |

---

## 5. Relation Target Constraints

| Source Type | Can Target |
|-------------|------------|
| EntityType | EntityType, TransferObjectType |
| TransferObjectType | TransferObjectType only |

---

## 6. Inheritance Constraints

| Type | Can Inherit From |
|------|------------------|
| EntityType | EntityType only |
| TransferObjectType | TransferObjectType only (mixins) |

---

## 7. Auto-Set Value Rules

When certain values are set, the Designer automatically sets related values:

| Trigger | Auto-Set Values |
|---------|-----------------|
| `memberType=DERIVED` | `required=false`, `lower=0` |
| `memberType=DERIVED` (relation) | `relationKind=ASSOCIATION`, `reverseCascadeDelete=false` |
| `relationKind=COMPOSITION` | `memberType=STORED`, `reverseCascadeDelete=false` |
| `memberType=TRANSIENT` (TO relation) | `relationKind=AGGREGATION` |

---

## Validation Checklist for CLI

When creating/updating elements via CLI, verify:

1. **EntityType relations**: `relationKind` ∈ {ASSOCIATION, COMPOSITION}
2. **EntityType members**: `memberType` ∈ {STORED, DERIVED}
3. **EntityType operations**: `operationType` ∈ {INSTANCE, STATIC, ABSTRACT, INITIALIZER}
4. **TransferObjectType relations**: `relationKind` ∈ {ASSOCIATION, AGGREGATION}
5. **TransferObjectType members**: `memberType` ∈ {MAPPED, DERIVED, TRANSIENT}
6. **TransferObjectType operations**: `operationType` ∈ {INSTANCE, MAPPED, STATIC, INITIALIZER}
7. **TwoWayRelationMember**: only on EntityType
8. **Unmapped TO**: no MAPPED or INSTANCE operations

---

## References

- Designer source: `judo-meta-esm/designer/description/esm.odesign`
- Services: `judo-meta-esm/designer/src/main/java/.../Services.java`
