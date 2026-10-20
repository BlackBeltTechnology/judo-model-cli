# mermaid-output Specification

## Purpose
Mermaid classDiagram output of the model: `--mermaid` on `query`/`graphql` results, `mermaid model` for the in-memory ESM (per aggregate, package or around one element), and `mermaid from` for saved JSON.

## Requirements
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
Relationship arrows SHALL show the target-end cardinality in Mermaid's quoted format next to the
target, read from the relation's `lower`/`upper`: `1` for 1..1, `0..1`, `*` for 0..-1, `1..*`,
otherwise `l..u` with `*` for -1. When the queried data lacks `lower`/`upper` the arrow has no
cardinality.

#### Scenario: One-to-many relation
- **WHEN** a relation has `lower: 1, upper: -1` cardinality
- **THEN** the arrow uses `--> "1..*"` format

#### Scenario: Optional relation
- **WHEN** a relation has `lower: 0, upper: 1` cardinality
- **THEN** the arrow uses `--> "0..1"` format

#### Scenario: Cardinality inside a relations connection
- **WHEN** the queried data has `relations { items { name lower upper target { name } } }`
- **THEN** each arrow carries the cardinality from its item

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
When an element has a `_type` field in the queried data, the Mermaid class SHALL display the type
as a stereotype annotation using `<<type>>` format, also when the class was first created as a
reference stub. A boolean `abstract` field that is true SHALL add `Abstract` to the stereotype
and SHALL NOT be drawn as an attribute.

#### Scenario: EntityType shows stereotype
- **WHEN** user queries an EntityType that includes `_type` field
- **AND** uses `--mermaid` flag
- **THEN** the class shows `<<EntityType>>` annotation below the class name

#### Scenario: Stub upgraded when defined
- **GIVEN** entity `A` references `B`, and `B` is also in the result with `_type`
- **WHEN** the result is drawn
- **THEN** class `B` shows `<<EntityType>>` and its queried fields

#### Scenario: Abstract is a stereotype, not an attribute
- **WHEN** an EntityType with `abstract: true` is drawn from queried data
- **THEN** the class shows `<<Abstract EntityType>>` and has no `abstract` attribute row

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

### Requirement: Mermaid output flag is listed in help
The CLI SHALL support a `--mermaid` flag that is listed in `--help` with a description, and
accepted on `query` and `graphql` (before or after the subcommand).

#### Scenario: Flag visible in query help
- **WHEN** user executes `judo query --help`
- **THEN** the output lists `--mermaid` with a description

#### Scenario: Flag visible in graphql help
- **WHEN** user executes `judo graphql --help`
- **THEN** the output lists `--mermaid` with a description

#### Scenario: Flag accepted after the subcommand
- **WHEN** user executes `judo query esm EntityType --mermaid`
- **THEN** the command executes successfully without "unknown option" error

### Requirement: Errors are never rendered as a diagram
When the result being converted contains GraphQL `errors` or no data, the CLI SHALL print each
error as an `error ...` line on stderr, print no diagram, and exit with code 2.

#### Scenario: GraphQL validation error with --mermaid
- **WHEN** user executes `judo graphql '{ esm { entitytypes { items { nope } } } }' --mermaid`
- **THEN** stderr contains an `error` line naming `nope`
- **AND** stdout contains no `classDiagram`
- **AND** the exit code is 2

### Requirement: query --mermaid draws full ESM classes
For `query esm <Type> --mermaid` without `--select`, where `<Type>` is `EntityType`,
`TransferObjectType` (or a subtype), `EnumerationType` or `ActorType`, the CLI SHALL draw each
result element with the ESM class mapping (members, relations, generalizations, enums used) and
SHALL draw targets outside the result as `<<external>>` classes. With `--select`, or for other
types and models, the queried fields SHALL be drawn as before.

#### Scenario: Query without --select draws members and relations
- **WHEN** user executes `judo query esm EntityType --where fqn.startsWith=app::entities --mermaid -q`
- **THEN** each matching entity is a class with its typed attributes
- **AND** its relations are drawn with cardinality to their targets

#### Scenario: Query with --select keeps the queried fields
- **WHEN** user executes `judo query esm EntityType --select fqn,name --mermaid -q`
- **THEN** classes show only the queried scalar fields, as before this change

### Requirement: ESM class mapping
The ESM class mapping SHALL draw:
- an EntityType as a class with stereotype `<<Entity>>`, or `<<Abstract Entity>>` when abstract;
- a DataMember as `+<Type> <name>`, with ` [1]` appended when required and `/` before the name
  when derived;
- a OneWayRelationMember as an arrow to its target labelled with the relation name and the
  target-end cardinality (`1`, `0..1`, `*`, `1..*`, or `l..u`): `-->` for ASSOCIATION, `*--` for
  COMPOSITION, `o--` for AGGREGATION;
- a TwoWayRelationMember pair as one `--` line with both cardinalities and both names;
- a generalization as `<|--`;
- an EnumerationType as a `<<Enumeration>>` class listing its members, drawn when an attribute
  of a drawn class uses it, with a dashed `..>` arrow labelled with the attribute name;
- a TransferObjectType as `<<Transfer>>` with its attributes and a dashed `..>` arrow to its
  mapped entity labelled `maps`; an ActorType as `<<Actor>>` with a dashed arrow to its
  principal; an Operation as a method row `+name(Input) Output` when operations are included;
- a referenced element outside the drawn set as an empty class with stereotype `<<external>>`.
Class ids SHALL be unique within a diagram; when two drawn elements share a name, the id is
derived from the FQN and the class label shows the simple name.

#### Scenario: Required, derived and abstract
- **GIVEN** an abstract entity `Person` with required `String name` and derived `Integer age`
- **WHEN** it is drawn
- **THEN** the class shows `<<Abstract Entity>>`, `+String name [1]` and `+Integer /age`

#### Scenario: Composition and cardinality
- **GIVEN** `Order` has a COMPOSITION relation `lines` to `OrderLine` with lower 0 and upper -1
- **WHEN** it is drawn
- **THEN** the output contains `Order *-- "*" OrderLine : lines`

#### Scenario: Two-way relation drawn once
- **GIVEN** `Customer.orders` (0..*) and `Order.customer` (1) are partners
- **WHEN** both entities are drawn
- **THEN** exactly one line connects them, labelled `orders / customer`, with both cardinalities

### Requirement: mermaid model draws the in-memory model
`judo mermaid model` SHALL draw the in-memory ESM model, including unsaved edits, as Mermaid
classDiagrams on stdout, without changing the model. Options:
- `--scope <fqn>`: a model, package or element (FQN, `id:<xmi:id>` or unique short name);
  default the whole model;
- `--depth <n>`: with an element scope, also draw elements up to `n` relations away (incoming
  and outgoing), default 0;
- `--split aggregate|package|none`, default `aggregate`;
- `--kinds` any of `entity,enum,transfer,actor,operation`, default `entity,enum`;
- `--members types|names|none`, default `types`;
- `--md`: markdown, one `## <title>` heading and one fenced `mermaid` block per diagram.
When more than one diagram is produced, the output SHALL be markdown even without `--md`.
Unknown option values SHALL be rejected with `error` and `valid` lines and exit 2.

#### Scenario: Unsaved edits are drawn
- **GIVEN** `create -t EntityType --ns app::entities -n Draft` ran and was not saved
- **WHEN** user executes `judo mermaid model --scope app::entities::Draft`
- **THEN** the output contains a class `Draft`

#### Scenario: Neighbourhood of one element
- **WHEN** user executes `judo mermaid model --scope app::entities::Order --depth 1`
- **THEN** the diagram contains `Order` and every entity one relation away in either direction

#### Scenario: Bad option value
- **WHEN** user executes `judo mermaid model --split diagonal`
- **THEN** stderr shows `error` and `valid aggregate · package · none`, and the exit code is 2

### Requirement: Aggregate split
With `--split aggregate`, the CLI SHALL produce one diagram per aggregate: a root entity (not
the target of a COMPOSITION relation from another entity in scope) together with every entity it
contains through COMPOSITION, transitively. Roots that contain nothing SHALL be drawn together in
one diagram titled `standalone`. Transfer objects SHALL go into the diagram of their mapped
entity, and unmapped ones into a diagram titled `transfer objects`; actors into `actors`.
Diagrams SHALL be ordered by size, largest first.

#### Scenario: One diagram per aggregate
- **GIVEN** `Order` contains `OrderLine` by COMPOSITION, and `Country` contains nothing
- **WHEN** user executes `judo mermaid model --split aggregate`
- **THEN** one diagram titled `Order` contains `Order` and `OrderLine`
- **AND** `Country` appears in the diagram titled `standalone`

### Requirement: Size warning
When a produced diagram exceeds 500 edges or 50000 characters, the CLI SHALL print, on stderr,
`warn diagram <title> has <c> classes / <e> edges` and a `fix` line suggesting `--scope`,
`--split` or `--members none`, and SHALL still print the diagram.

#### Scenario: Oversized diagram
- **WHEN** user executes `judo mermaid model --split none` on a model with more than 500 edges
- **THEN** stderr contains a `warn diagram` line and a `fix` line

### Requirement: mermaid from converts saved output
`judo mermaid from <file|->` SHALL read `query` or `graphql` JSON output from a file or stdin
(`-`) and print the Mermaid classDiagram using the queried fields. It SHALL run without
starting the daemon or loading a model.

#### Scenario: Convert piped output
- **WHEN** user executes `judo query esm EntityType --select fqn,name -q | judo mermaid from -`
- **THEN** stdout is a Mermaid classDiagram of the queried entities

#### Scenario: Input with errors
- **WHEN** the input JSON contains `errors`
- **THEN** the errors are printed as `error` lines, no diagram is printed, and the exit code is 2
