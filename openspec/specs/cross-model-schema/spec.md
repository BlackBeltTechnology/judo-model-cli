# cross-model-schema Specification

## Purpose
The cross-model schema provides a unified GraphQL interface for querying across all JUDO model types (ESM, PSM, ASM, RDBMS, UI) and for EMF-to-GraphQL schema generation.

## Architecture
- `GenericModelSchema` — Generates a GraphQL schema from any EMF `EPackage` by introspecting `EClass`, `EAttribute`, and `EReference` metadata. Supports two discovery modes: namespace URI prefix (ESM, PSM, UI) or explicit packages (RDBMS, ASM). Each schema has an optional `FqnResolver` and `ModelValidator`.
- `CrossModelSchema` — Builds the unified top-level GraphQL schema with model-specific query roots (`esm {}`, `psm {}`, `asm {}`, `rdbms {}`, `ui {}`), a `_models` introspection field, and mutation support (ESM only). Executes queries via GraphQL Java.
- `ModelSchemaRegistry` — Thread-safe registry (ConcurrentHashMap) caching `GenericModelSchema` instances per model type. Supports parallel background loading, lazy initialization, and cross-model FQN resolution.
- `EsmMutations` — Builds GraphQL mutation types for ESM CRUD using the Input Container Pattern: `create(input: { entityType: { container, name, ... } })`, `update(fqn, input)`, `delete(fqn, force)`.

## Requirements

### Requirement: EMF-to-GraphQL schema generation
`GenericModelSchema` SHALL generate a GraphQL schema from any registered EMF EPackage, mapping EClasses to object types, EAttributes to scalar fields, and EReferences to nested object types.

#### Scenario: Schema for ESM model
- **GIVEN** the ESM EPackage is registered
- **WHEN** the schema is built
- **THEN** all ESM EClasses (EntityType, DataMember, EnumType, etc.) are available as GraphQL types with their attributes and references

### Requirement: Unified cross-model queries
`CrossModelSchema` SHALL allow querying multiple models in a single GraphQL request.

#### Scenario: Query ESM and PSM in one request
- **GIVEN** ESM and PSM models are loaded
- **WHEN** `{ esm { entitytypes { items { fqn } } } psm { types { items { fqn } } } }` is executed
- **THEN** results from both models are returned in a single response

### Requirement: Default ESM queries
Queries without a model prefix SHALL default to querying the ESM model.

#### Scenario: Implicit ESM query
- **GIVEN** an ESM model is loaded
- **WHEN** `{ entitytypes { items { fqn name } } }` is executed
- **THEN** ESM entity types are returned

### Requirement: Model introspection
The `_models` field SHALL list all registered models with their availability status.

#### Scenario: List models
- **WHEN** `{ _models { name loaded } }` is executed
- **THEN** all registered model types and their loaded status are returned

### Requirement: ESM mutations via GraphQL
`EsmMutations` SHALL support create, update, and delete operations on ESM elements through GraphQL mutations.

#### Scenario: Create via GraphQL
- **GIVEN** an ESM model is loaded
- **WHEN** `mutation { create(input: { entityType: { container: "demo::types", name: "Person" } }) { success fqn } }` is executed
- **THEN** a new EntityType named "Person" is created in the demo::types namespace

### Requirement: Parallel model loading
`ModelSchemaRegistry` SHALL support parallel background loading of models with lazy initialization on first access.

#### Scenario: Lazy load on query
- **GIVEN** PSM model loader is registered but not yet loaded
- **WHEN** a query targeting the PSM model is executed
- **THEN** the PSM model is loaded on-demand before executing the query

### Requirement: Schema export
The `graphql --schema` flag SHALL export the full GraphQL schema in SDL format.

#### Scenario: Export schema
- **GIVEN** ESM and PSM models are loaded
- **WHEN** `graphql --schema` is invoked
- **THEN** the complete SDL schema including all types, queries, and mutations is printed to stdout
