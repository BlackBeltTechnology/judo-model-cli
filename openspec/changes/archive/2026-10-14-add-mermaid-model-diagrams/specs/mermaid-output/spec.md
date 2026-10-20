## ADDED Requirements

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

## MODIFIED Requirements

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

## REMOVED Requirements

### Requirement: Hidden Mermaid Output Flag
**Reason**: The flag is useful and should be discoverable; replaced by "Mermaid output flag is
listed in help".
**Migration**: None. `--mermaid` keeps working in the same positions.
