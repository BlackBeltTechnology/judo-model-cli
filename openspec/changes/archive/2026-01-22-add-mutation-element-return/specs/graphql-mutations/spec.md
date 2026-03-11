# graphql-mutations Specification

## Purpose
Define requirements for GraphQL mutation operations on ESM models, including the ability to return the created or updated element's full structure in the mutation response.

## ADDED Requirements

### Requirement: Mutation Element Return
The GraphQL mutation response SHALL include an optional `element` field that returns the created or updated object's properties.

#### Scenario: Create mutation returns element with name
- **GIVEN** the CLI is connected to a model server
- **WHEN** user executes a create mutation requesting `element { name _type }`
- **THEN** the response includes the created element's `name` and `_type` values

#### Scenario: Create mutation returns element with relationKind
- **GIVEN** the CLI is connected to a model server
- **WHEN** user creates a `OneWayRelationMember` with `relationKind: "ASSOCIATION"` and requests `element { attributes }`
- **THEN** the response includes `attributes` containing `"relationKind": "ASSOCIATION"`

#### Scenario: Update mutation returns modified element
- **GIVEN** an existing element in the model
- **WHEN** user updates the element and requests `element { name attributes }`
- **THEN** the response includes the element with its updated values

#### Scenario: Failed mutation returns null element
- **GIVEN** the CLI is connected to a model server
- **WHEN** a mutation fails (e.g., container not found)
- **THEN** the response has `success: false` and `element` is null

### Requirement: EsmElement Type Structure
The `EsmElement` type returned by mutations SHALL include core identification fields and an attributes map.

#### Scenario: Element type has fqn field
- **WHEN** user requests `element { fqn }` from a mutation
- **THEN** the response includes the element's fully qualified name

#### Scenario: Element type has _type field
- **WHEN** user requests `element { _type }` from a mutation
- **THEN** the response includes the element's EClass name (e.g., "EntityType", "DataMember")

#### Scenario: Element type has name field
- **WHEN** user requests `element { name }` from a mutation on an element with a name attribute
- **THEN** the response includes the element's name value

#### Scenario: Element type has attributes field
- **WHEN** user requests `element { attributes }` from a mutation
- **THEN** the response includes a JSON object containing all non-derived, non-transient attributes of the element

### Requirement: Backward Compatibility
The `element` field SHALL be optional, ensuring backward compatibility with existing clients.

#### Scenario: Mutation without element field works
- **WHEN** user executes a mutation without requesting the `element` field
- **THEN** the response includes only the existing fields (`success`, `fqn`, `type`, `message`)
- **AND** no errors occur

#### Scenario: Existing clients unaffected
- **GIVEN** an existing client that only requests `{ success fqn message }`
- **WHEN** the client executes a create mutation
- **THEN** the response matches the previous format exactly
