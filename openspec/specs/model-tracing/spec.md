# model-tracing Specification

## Purpose
Cross-model transformation tracing allows users to trace elements across the ESM → PSM → ASM → RDBMS pipeline, finding how source elements map to derived elements and vice versa.

## Architecture
- `ModelTransformationTracer` — Provides forward and backward tracing by parsing composite xmi:id strings. Builds a `trace` query type in the GraphQL schema with `forward` and `backward` sub-fields.
- `XmiIdTracer` — Static utility that parses composite xmi:id strings to extract transformation chains. Composite IDs have a nested format like `(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table` where each layer represents a transformation hop.
- Key data types (records): `ChainResult`, `TraceHop`, `ForwardTraceResult`, `DerivedElement`, `TraceElementContext`.

## Requirements

### Requirement: Forward tracing
The `trace { forward }` query SHALL find all derived elements in a target model that originate from a given source element.

#### Scenario: Trace ESM entity to ASM
- **GIVEN** ESM entity `demo::types::Person` has been transformed to ASM
- **WHEN** `{ trace { forward(fqn: "demo::types::Person", sourceModel: "esm", targetModel: "asm") { derivedElements { fqn type rule } } } }` is executed
- **THEN** all ASM elements derived from the Person entity are returned with their FQNs and transformation rules

### Requirement: Backward tracing
The `trace { backward }` query SHALL trace a derived element back through the transformation chain to its source.

#### Scenario: Trace RDBMS table back to ESM
- **GIVEN** an RDBMS table exists that was derived from an ESM entity
- **WHEN** `{ trace { backward(fqn: "...", sourceModel: "rdbms", targetModel: "esm") { hops { modelType fqn rule } } } }` is executed
- **THEN** the full transformation chain (RDBMS → ASM → PSM → ESM) is returned with each hop

### Requirement: Composite xmi:id parsing
`XmiIdTracer` SHALL parse nested composite xmi:id strings to extract the transformation chain.

#### Scenario: Parse standard composite ID
- **GIVEN** xmi:id `(asm/(psm/(esm/_8PafIHHSEe)/EntityType)/EntityClass)/Table`
- **WHEN** `parseCompositeId()` is called
- **THEN** three `TraceHop` entries are returned: esm → psm → asm with their respective IDs and rules

#### Scenario: Extract ESM base ID
- **GIVEN** a composite xmi:id containing an ESM ID
- **WHEN** `extractEsmId()` is called
- **THEN** the innermost ESM ID (e.g., `_8PafIHHSEe`) is returned

### Requirement: Cross-model element resolution
`ModelTransformationTracer` SHALL resolve elements by FQN or xmi:id across registered models.

#### Scenario: Resolve by FQN
- **GIVEN** ESM model is loaded with entity `demo::types::Person`
- **WHEN** `resolveTraceElement("esm", "demo::types::Person")` is called
- **THEN** the corresponding EObject is returned with its model context
