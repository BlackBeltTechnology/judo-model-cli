# mermaid-output Spec Delta

## MODIFIED Requirements

### Requirement: Mermaid Output Appends to JSON
When `--mermaid` is specified, the CLI SHALL output JSON first, then append the Mermaid diagram after the `[INFO] Mermaid diagram:` marker. This changes the previous behavior where Mermaid replaced JSON entirely.

#### Scenario: Query with mermaid flag outputs both
- **WHEN** user executes `judo query esm EntityType --mermaid`
- **THEN** the output contains JSON structure first (e.g., `{"data":`)
- **AND** the output contains `[INFO] Mermaid diagram:` marker
- **AND** the output contains Mermaid diagram syntax after the marker

#### Scenario: GraphQL with mermaid flag outputs both
- **WHEN** user executes `judo graphql '{ esm { entitytypes { items { fqn name } } } }' --mermaid`
- **THEN** the output contains JSON first, then marker, then Mermaid diagram

#### Scenario: Quiet mode outputs only Mermaid
- **WHEN** user executes `judo query esm EntityType --mermaid --quiet`
- **THEN** the output contains ONLY the Mermaid diagram
- **AND** the output does NOT contain JSON structure
- **AND** the output does NOT contain `[INFO] Mermaid diagram:` marker

## ADDED Requirements

### Requirement: Type Stereotype Display
When an element has a `_type` field in the queried data, the Mermaid class SHALL display the type as a stereotype annotation using `<<type>>` format.

#### Scenario: EntityType shows stereotype
- **WHEN** user queries an EntityType that includes `_type` field
- **AND** uses `--mermaid` flag
- **THEN** the class shows `<<EntityType>>` annotation below the class name

#### Scenario: RelationMember shows stereotype
- **WHEN** user queries a OneWayRelationMember or TwoWayRelationMember that includes `_type` field
- **AND** uses `--mermaid` flag
- **THEN** the class shows `<<OneWayRelationMember>>` or `<<TwoWayRelationMember>>` annotation

#### Scenario: No stereotype without _type field
- **WHEN** user queries an element WITHOUT the `_type` field
- **AND** uses `--mermaid` flag
- **THEN** the class does NOT show any stereotype annotation

### Requirement: Relation Classes with Full Fields
When a relation element (OneWayRelationMember, TwoWayRelationMember) is queried, it SHALL be represented as a full class with all queried scalar fields, not reduced to a simple arrow.

#### Scenario: OneWayRelation as class
- **WHEN** user queries `esm { onewayrelationmembers { items { fqn name lower upper target { name } } } }` with `--mermaid`
- **THEN** the output includes a class for the relation with attributes `fqn`, `name`, `lower`, `upper`
- **AND** the output includes an arrow from source entity to the relation class
- **AND** the output includes an arrow from relation class to target entity labeled `: target`

#### Scenario: TwoWayRelation with partner field
- **WHEN** user queries a TwoWayRelationMember with `partner { name lower upper }` fields
- **AND** uses `--mermaid` flag
- **THEN** the relation class shows `partner` as a nested reference or additional arrows

#### Scenario: Relation without full fields falls back to arrow
- **WHEN** user queries relations with only `target { name }` and cardinality (no other fields)
- **AND** uses `--mermaid` flag
- **THEN** the output MAY use simple arrow notation with cardinality (backward compatible)
