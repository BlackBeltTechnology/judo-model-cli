# graphql-mutations spec delta

## MODIFIED Requirements

### Requirement: Create mutation succeeds for derived-name elements

A `create` mutation targeting a derived-name element type SHALL succeed
without requiring a `name` input field, computing the resulting element's
name from its bound feature reference. The response `fqn` SHALL follow
the judo-ng `<parentFqn>::<effectiveName>` recursive convention so that
the element is addressable by the same form used elsewhere in the
project (UI metamodel `getFQName()`, ETL `fqName()`).

The CLI's pre-write validator (`EsmMutations.validateRequiredAttributes`)
SHALL apply the same derived-getter carve-out that the schema-builder
(`buildTypeSpecificInput`) and the write-applier (`setAttributes`)
already apply: a required EAttribute whose EClass declares a no-arg
getter EOperation override SHALL NOT be reported as missing when the
`create` input omits it. This guarantees the schema contract and the
runtime contract agree, so an input that the schema accepts is also
accepted by the validator.

#### Scenario: Create DataColumn by binding to a DataMember

- **GIVEN** the ESM model contains `Tabular` whose recursive FQN is
  `demo::services::OrderInfo::OrderTable` and a `DataMember`
  `demo::entities::Order#code`
- **WHEN** the client executes
  `mutation { create(input: { dataColumn: { container: "demo::services::OrderInfo::OrderTable", dataFeature: "demo::entities::Order#code", label: "Code" } }) { success fqn type element { name } } }`
- **THEN** the response has `success: true`,
  `fqn: "demo::services::OrderInfo::OrderTable::code"`,
  `type: "DataColumn"`, and `element.name: "code"`

#### Scenario: Create DataFilter without explicit name

- **GIVEN** the ESM model contains the same Tabular and DataMember
- **WHEN** the client executes
  `mutation { create(input: { dataFilter: { container: "demo::services::OrderInfo::OrderTable", dataFeature: "demo::entities::Order#code" } }) { fqn element { name } } }`
- **THEN** the response has
  `fqn: "demo::services::OrderInfo::OrderTable::codeFilter"` and
  `element.name: "codeFilter"`

#### Scenario: Pre-validation does not require name for derived-name elements

- **GIVEN** an ESM EClass `DataField` with `getName()` EOperation override
  and an input map containing only `container` and `dataFeature`
- **WHEN** `EsmMutations.validateRequiredAttributes(DataField, input)` is
  invoked internally before the element is constructed
- **THEN** the method returns `null` (no validation error), and the
  subsequent `create` flow proceeds to construct and bind the element
- **AND GIVEN** the same input applied to an EClass without a `getName`
  override (e.g. `EntityType`) that omits `name`
- **WHEN** the validator runs
- **THEN** the method returns `"Required field 'name' is missing"` so the
  carve-out remains scoped to derived-getter classes only
