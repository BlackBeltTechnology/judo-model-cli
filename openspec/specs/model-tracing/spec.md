# model-tracing Specification

## Purpose
TBD - created by archiving change fix-derived-name-fqn-resolution. Update Purpose after archive.
## Requirements
### Requirement: Trace links resolve to unique derived-name FQNs

The cross-model tracer SHALL carry the unique `<parentFqn>::<effectiveName>` recursive FQN form (rather than the previous `<EClass>::` collision-prone fallback) for every trace endpoint that resolves to a contained ESM element with a name, including those whose name is genmodel-derived (`DataColumn`, `RelationColumn`, `DataFilter`, `DataField`, `ReferenceField`, `OperationForm`, `TableOperation`) and contained named elements with locally-unique stored names (`Tabular`, `Group`, `Container`, etc.). This MUST match the recursive convention used by `judo-meta-ui`'s `NamedElement.getFQName()` and the ETL `fqName()` operation.

#### Scenario: Backward trace from UI element resolves uniquely

- **GIVEN** a UI model element derived from an ESM `DataColumn` whose
  derived name is `code` and whose Tabular container's recursive FQN is
  `demo::services::OrderInfo::OrderTable`
- **WHEN** the client executes a backward trace targeting that element
  with `targetModel: "esm"`
- **THEN** the resulting hop's `fqn` is
  `demo::services::OrderInfo::OrderTable::code` (recursive
  `parent::name`, never `DataColumn::`)
- **AND** that fqn round-trips through `resolve(fqn: ...)` to the same
  ESM element

