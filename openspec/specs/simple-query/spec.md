# simple-query Specification

## Purpose
TBD - created by archiving change fix-query-pluralization. Update Purpose after archive.
## Requirements
### Requirement: Correct Type Name Pluralization
The simple query command SHALL correctly pluralize type names according to English language rules when generating GraphQL field names.

#### Scenario: Pluralize words ending in s
- **WHEN** user executes `query asm EClass`
- **THEN** the CLI generates GraphQL query with field name `eclasses` (not `eclasss`)

#### Scenario: Pluralize words ending in ss
- **WHEN** user executes `query esm Address` (if such type existed ending in ss)
- **THEN** the CLI generates GraphQL query with field name ending in `sses`

#### Scenario: Standard pluralization
- **WHEN** user executes `query esm EntityType`
- **THEN** the CLI generates GraphQL query with field name `entitytypes`

### Requirement: Pluralization Rules
The pluralization logic SHALL handle common English pluralization patterns:
- Words ending in s, ss, sh, ch, x, z → add "es"
- Words ending in consonant + y → change y to "ies"
- Most other words → add "s"

#### Scenario: Words ending in ch
- **WHEN** type name ends in "ch" (e.g., "Match")
- **THEN** plural form ends in "ches" (e.g., "matches")

#### Scenario: Words ending in y after consonant
- **WHEN** type name ends in consonant + "y" (e.g., "Entity")
- **THEN** plural form ends in "ies" (e.g., "entities")

### Requirement: Derived `name` returned for ESM ui elements

The per-EClass GraphQL query connection SHALL return the derived `name` value for ESM ui element types whose `name` is a genmodel-derived getter (`DataColumn`, `RelationColumn`, `DataFilter`, `DataField`, `ReferenceField`, `OperationForm`, `TableOperation`), computed by invoking the EClass's no-arg `getName` EOperation rather than reading the stored `NamedElement.name` EAttribute.

#### Scenario: Query DataColumn name returns derived value

- **GIVEN** the ESM model contains a `Tabular` `OrderTable` with a
  `DataColumn` whose `dataFeature` binds to the `DataMember` `code` and
  whose stored `name` attribute is blank
- **WHEN** the client executes
  `{ datacolumns { items { name } } }`
- **THEN** the response contains an item with `name: "code"`

#### Scenario: Query DataFilter name returns derived "<feature>Filter"

- **GIVEN** the ESM model contains a `Tabular` with a `DataFilter` whose
  `dataFeature` binds to the `DataMember` `code`
- **WHEN** the client executes `{ datafilters { items { name } } }`
- **THEN** the response contains an item with `name: "codeFilter"`

#### Scenario: Query DataField with stored name uses the stored value

- **GIVEN** the ESM model contains a `DataField` with stored `name = "displayCode"`
  and `dataFeature` binding to `DataMember` `code`
- **WHEN** the client executes `{ datafields { items { name } } }`
- **THEN** the response contains `name: "displayCode"` (stored value wins
  when non-blank, matching the genmodel-generated getter logic)

### Requirement: Unique resolvable `fqn` for contained ESM elements

The per-EClass query connection SHALL return a unique, resolvable `fqn`
for every contained element with a name (whether stored or derived via a
`getName` EOperation override), computed as `<parentFqn>::<effectiveName>`
recursively until the chain bottoms out at a `NamespaceElement`. The same
FQN SHALL be accepted by `resolve(fqn: ...)` and SHALL round-trip through
`update`/`delete` mutations. This convention SHALL match the existing
recursive `parent::name` form used by `judo-meta-ui`'s `NamedElement.
getFQName()` and by the ETL `fqName()` operation in
`judo-tatami-esm2ui/operations/esm/ui/visualElement.eol`.

#### Scenario: Query DataColumn fqn is unique and resolvable

- **GIVEN** the ESM model contains two distinct `DataColumn` instances
  bound to different `DataMember`s on the same `Tabular`
- **WHEN** the client executes `{ esm { datacolumns { items { fqn } } } }`
- **THEN** the two items have distinct `fqn` values
- **AND** each `fqn` has the form
  `<namespaceFqn>::<TabularName>::<memberName>`, e.g.
  `demo::entities::Currency::Currency_Table::code`
- **AND** `{ resolve(fqn: "<one of those fqns>") { fqn _type } }` returns
  exactly the same item

#### Scenario: FQN segment uses derived name even when stored name is blank

- **GIVEN** a `DataFilter` whose stored `name` is blank and whose
  `dataFeature` binds to `DataMember` `active`
- **WHEN** the client queries the filter via the `datafilters` connection
- **THEN** its `fqn` ends in `::activeFilter` (the derived getter result)

#### Scenario: No FQN collisions across the rackinspect ESM

- **GIVEN** a representative ESM model (rackinspect) with 1196
  DataColumns spread across many Tabulars
- **WHEN** the client queries `{ esm { datacolumns(limit: 2000)
  { items { fqn } } } }`
- **THEN** every returned `fqn` is distinct (zero duplicates)

