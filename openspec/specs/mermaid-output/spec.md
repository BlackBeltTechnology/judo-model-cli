# mermaid-output Specification

## Purpose
TBD - created by archiving change add-mermaid-output. Update Purpose after archive.
## Requirements
### Requirement: Hidden Mermaid Output Flag
The CLI SHALL support a `--mermaid` global flag that is hidden from help output.

#### Scenario: Flag not visible in help
- **WHEN** user executes `judo --help`
- **THEN** the `--mermaid` option is NOT listed in the output

#### Scenario: Flag not visible in query subcommand help
- **WHEN** user executes `judo query --help`
- **THEN** the `--mermaid` option is NOT listed in the output

#### Scenario: Flag not visible in graphql subcommand help
- **WHEN** user executes `judo graphql --help`
- **THEN** the `--mermaid` option is NOT listed in the output

#### Scenario: Flag accepted on query command
- **WHEN** user executes `judo query esm EntityType --mermaid`
- **THEN** the command executes successfully without "unknown option" error

#### Scenario: Flag accepted on graphql command
- **WHEN** user executes `judo graphql '{ esm { entitytypes { items { fqn } } } }' --mermaid`
- **THEN** the command executes successfully without "unknown option" error

### Requirement: Mermaid Output Appends to JSON
When `--mermaid` is specified, the CLI SHALL output JSON first, then append the Mermaid diagram after the `[INFO] Mermaid diagram:` marker.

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

### Requirement: Entity Type to Class Diagram
ESM EntityType elements SHALL be converted to Mermaid classDiagram format.

#### Scenario: Single entity with attributes
- **WHEN** user queries an EntityType with DataMember attributes using `--mermaid`
- **THEN** the output includes a `classDiagram` with a class block containing attribute definitions

#### Scenario: Entity with relations
- **WHEN** user queries an EntityType with relation members using `--mermaid`
- **THEN** the output includes relationship arrows (`-->`) between classes

#### Scenario: Entity with generalization
- **WHEN** user queries an EntityType that extends another entity using `--mermaid`
- **THEN** the output includes inheritance arrows (`<|--`) for generalizations

### Requirement: Unified classDiagram for All Models
ALL model types (ESM, PSM, ASM, RDBMS, UI) SHALL use `classDiagram` format for simplicity and consistency.

#### Scenario: ESM query produces classDiagram
- **WHEN** user queries ESM model elements with `--mermaid`
- **THEN** the output uses `classDiagram` format

#### Scenario: PSM query produces classDiagram
- **WHEN** user queries PSM model elements with `--mermaid`
- **THEN** the output uses `classDiagram` format

#### Scenario: ASM query produces classDiagram
- **WHEN** user queries ASM EClass elements with `--mermaid`
- **THEN** the output uses `classDiagram` format
- **AND** element names are kept as-is (no simplification)

#### Scenario: RDBMS query produces classDiagram
- **WHEN** user queries RDBMS RdbmsTable elements with `--mermaid`
- **THEN** the output uses `classDiagram` format (not erDiagram)
- **AND** foreign keys produce relationship arrows

#### Scenario: UI query produces classDiagram
- **WHEN** user queries UI PageDefinition elements with `--mermaid`
- **THEN** the output uses `classDiagram` format
- **AND** actions are shown as methods (`+Back()`, `+Create()`)

### Requirement: Cardinality Format
Relationship arrows SHALL use Mermaid's standard cardinality format.

#### Scenario: One-to-many relation
- **WHEN** a relation has `lower: 1, upper: -1` cardinality
- **THEN** the arrow uses `"1" --> "*"` format

#### Scenario: Optional relation
- **WHEN** a relation has `lower: 0, upper: 1` cardinality
- **THEN** the arrow uses `"0..1" --> "1"` or similar format

### Requirement: Reference Stub Classes
When a reference is present, the CLI SHALL create a stub class for the referenced type.

#### Scenario: Simple reference creates stub
- **WHEN** user queries an element with a reference (e.g., `target { fqn name }`)
- **THEN** the output includes a stub class with the referenced type's name
- **AND** an arrow connects the source to the stub class

#### Scenario: Reference with queried attributes populates stub
- **WHEN** user queries a reference with nested attributes (e.g., `target { fqn name attributes { items { name } } }`)
- **THEN** the stub class is populated with the queried attributes
- **AND** only queried attributes appear (not the full model)

### Requirement: Mermaid Output Piping Compatibility
Mermaid output SHALL be compatible with file piping and the `--quiet` flag for all commands.

#### Scenario: Pipe query command to file
- **WHEN** user executes `judo query esm EntityType --mermaid -q >> diagrams.md`
- **THEN** the file contains only Mermaid diagram syntax (no log messages)

#### Scenario: Pipe graphql command to file
- **WHEN** user executes `judo graphql '{ esm { entitytypes { items { fqn } } } }' --mermaid -q >> diagrams.md`
- **THEN** the file contains only Mermaid diagram syntax (no log messages)

#### Scenario: Quiet mode with mermaid on query command
- **WHEN** user executes `judo query esm EntityType --mermaid --quiet`
- **THEN** only the Mermaid diagram is output (no INFO/DEBUG messages)

#### Scenario: Quiet mode with mermaid on graphql command
- **WHEN** user executes `judo graphql '{ esm { entitytypes { items { fqn } } } }' --mermaid --quiet`
- **THEN** only the Mermaid diagram is output (no INFO/DEBUG messages)

### Requirement: Mutation Element Mermaid Output
Mutation commands with `element` return field SHALL respect the `--mermaid` flag, whether invoked via dedicated commands or graphql command.

#### Scenario: GraphQL create mutation with mermaid
- **WHEN** user executes `judo graphql 'mutation { create(input: {...}) { element { fqn name _type } } }' --mermaid`
- **THEN** the element portion of the response is formatted as Mermaid diagram

#### Scenario: GraphQL update mutation with mermaid
- **WHEN** user executes `judo graphql 'mutation { update(input: {...}) { element { fqn name _type } } }' --mermaid`
- **THEN** the element portion of the response is formatted as Mermaid diagram

#### Scenario: Create command with mermaid
- **WHEN** user executes a create command with `--mermaid` flag requesting `element` return
- **THEN** the element portion of the response is formatted as Mermaid diagram

#### Scenario: Update command with mermaid
- **WHEN** user executes an update command with `--mermaid` flag requesting `element` return
- **THEN** the element portion of the response is formatted as Mermaid diagram

### Requirement: Mermaid Output Marker
The CLI SHALL output a clear marker before Mermaid diagram content to enable extraction via bash tools.

#### Scenario: Marker before Mermaid content
- **WHEN** user executes any command with `--mermaid` flag
- **THEN** the output includes `[INFO] Mermaid diagram:` on a line before the Mermaid content

#### Scenario: Extract Mermaid with sed
- **WHEN** user pipes output through `sed -n '/Mermaid diagram:/,$p' | tail -n +2`
- **THEN** the result is pure Mermaid diagram syntax (no log prefixes)

#### Scenario: Extract Mermaid with awk
- **WHEN** user pipes output through `awk '/Mermaid diagram:/{found=1; next} found'`
- **THEN** the result is pure Mermaid diagram syntax (no log prefixes)

#### Scenario: Quiet mode skips marker
- **WHEN** user executes a command with `--mermaid --quiet`
- **THEN** the output is pure Mermaid diagram (no marker, no log messages)

#### Scenario: Hook captures Mermaid from output
- **WHEN** a hook captures command output and extracts content after the marker
- **THEN** the hook obtains valid Mermaid diagram without re-running the command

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

