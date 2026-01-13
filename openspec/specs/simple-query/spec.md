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

