# graphql-mutations spec delta

## ADDED Requirements

### Requirement: Reference inputs fail loudly when they cannot be applied

The `create` and `update` mutations SHALL reject input that includes a
reference field (an `EReference` named on the EClass's input slot) whose
value cannot be applied to the corresponding `EReference` slot of the
target EObject, with `success: false` and a verbatim diagnostic in the
response `message` field. The mutation SHALL NOT apply any partial
writes when this occurs \u2014 no other attributes from the same input map
are persisted, the EObject is not added to its container (for
`create`), and the model is not marked dirty.

Two failure modes are covered by this requirement:

1. **Unresolved FQN.** The provided FQN string is not resolvable by
   `esmSchema.resolve(...)`. The diagnostic message MUST name the
   offending FQN, the attribute (input slot) name, and the host EClass,
   and SHOULD include the accepted FQN forms (`::`, `.`, `.inherited`)
   plus a pointer to the cross-model `resolve` query for verifying an
   FQN before retrying.
2. **Incompatible target type.** The FQN resolves but the target's
   `EClass` is not an instance of the declared reference type
   (`!ref.getEReferenceType().isInstance(target)`). The diagnostic
   message MUST name both the resolved `EClass` and the declared
   reference type, and SHOULD point the caller at the supertype the
   target must conform to.

The previous behaviour, in which both failure modes were silently
logged at WARN level while the mutation reported `success: true` and
the reference stayed `null` in memory, is removed. The visible signature
of the old bug \u2014 a saved DataColumn with no `dataFeature=` attribute
and an empty `name=""` that fails Maven validate downstream \u2014 no
longer reaches save in agent-driven mutation flows.

#### Scenario: Unresolved reference FQN on create

- **GIVEN** the ESM model contains
  `rackinspect::services::partner_service::Currency::Currency_Table`
- **WHEN** the client executes
  `mutation { create(input: { dataColumn: { container: "rackinspect::services::partner_service::Currency::Currency_Table", containment: "columns", dataFeature: "rackinspect::nonexistent#oops", label: "X" } }) { success message } }`
- **THEN** the response is `success: false` and `message` contains
  `"Could not resolve reference target 'rackinspect::nonexistent#oops'"`,
  the attribute name `dataFeature`, and the host EClass `DataColumn`
- **AND** no `DataColumn` is created in the model

#### Scenario: Incompatible reference target type on create

- **GIVEN** the same ESM model and container
- **WHEN** the client supplies a `dataFeature` FQN that resolves to a
  `TransferObjectType` (not a `DataFeatureReference`), e.g.
  `dataFeature: "rackinspect::services::partner_service::Currency"`
- **THEN** the response is `success: false` and `message` contains
  the resolved type `TransferObjectType`, the declared reference type
  `DataFeatureReference`, and the recommendation to provide a subtype
  of `DataFeatureReference`
- **AND** no `DataColumn` is created in the model

#### Scenario: Valid reference target is accepted

- **GIVEN** the same ESM model and a `DataMember` at
  `rackinspect::services::partner_service::Currency.formattedString`
- **WHEN** the client passes that FQN as `dataFeature` on a
  `DataColumn` create
- **THEN** the response is `success: true`, the response `fqn` follows
  the recursive `parent::name` form, and a subsequent `save` writes
  both `name="formattedString"` and `dataFeature="<idref>"` to the
  XMI for the new column

#### Scenario: Symmetric behaviour on update

- **GIVEN** an existing `DataColumn` at
  `rackinspect::services::partner_service::Currency::Currency_Table::code`
- **WHEN** the client executes
  `mutation { update(fqn: "...::Currency_Table::code", input: { dataFeature: "rackinspect::nonexistent#oops" }) { success message } }`
- **THEN** the response is `success: false` with the same diagnostic
  shape as for `create`, and the existing `dataFeature` reference on
  the `DataColumn` is left unchanged
