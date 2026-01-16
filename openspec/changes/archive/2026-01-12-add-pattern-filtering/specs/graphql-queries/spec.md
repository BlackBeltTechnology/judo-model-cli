## ADDED Requirements

### Requirement: GraphQL endsWith Filtering
The GraphQL `where` clause SHALL support suffix matching for string fields.

#### Scenario: Filter by suffix
- **WHEN** user executes `{ esm { entitytypes(where: {name: {endsWith: "Type"}}) { items { fqn } } } }`
- **THEN** the response includes all EntityTypes with names ending in "Type"

#### Scenario: Filter FQN by namespace suffix
- **WHEN** user executes `{ esm { datamembers(where: {fqn: {endsWith: "::name"}}) { items { fqn } } } }`
- **THEN** the response includes all DataMembers named "name"

### Requirement: GraphQL Regex Pattern Filtering
The GraphQL `where` clause SHALL support regular expression pattern matching for string fields.

#### Scenario: Regex pattern match
- **WHEN** user executes `{ esm { entitytypes(where: {name: {regex: "^(User|Admin).*"}}) { items { fqn } } } }`
- **THEN** the response includes all EntityTypes matching the regex pattern

#### Scenario: Regex with character classes
- **WHEN** user executes `{ esm { entitytypes(where: {name: {regex: ".*[0-9]+.*"}}) { items { fqn } } } }`
- **THEN** the response includes EntityTypes with numbers in their name

#### Scenario: Invalid regex handling
- **WHEN** user provides an invalid regex pattern like `{regex: "[invalid"}`
- **THEN** the API returns a clear error message indicating the regex syntax error

### Requirement: Case-Insensitive Pattern Matching
The GraphQL `where` clause SHALL provide case-insensitive variants of string operators.

#### Scenario: Case-insensitive contains (icontains)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {icontains: "address"}}) { items { fqn } } } }`
- **THEN** the response includes elements matching "Address", "ADDRESS", "address", etc.

#### Scenario: Case-insensitive startsWith (istartsWith)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {istartsWith: "user"}}) { items { fqn } } } }`
- **THEN** the response includes elements starting with "User", "USER", "user", etc.

#### Scenario: Case-insensitive endsWith (iendsWith)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {iendsWith: "type"}}) { items { fqn } } } }`
- **THEN** the response includes elements ending with "Type", "TYPE", "type", etc.

#### Scenario: Case-insensitive regex (iregex)
- **WHEN** user executes `{ esm { entitytypes(where: {name: {iregex: "address"}}) { items { fqn } } } }`
- **THEN** the response includes elements matching regardless of case

### Requirement: Combine Pattern with Other Filters
Pattern operators SHALL be combinable with other filter operators.

#### Scenario: Regex with boolean filter
- **WHEN** user executes `{ esm { datamembers(where: {name: {regex: ".*[Ii]d$"}, required: {eq: true}}) { items { fqn } } } }`
- **THEN** the response includes only required DataMembers with names ending in "id" or "Id"

## EXISTING (Already Implemented)

The following operators already exist and work:
- `eq` - exact match
- `contains` - substring match (case-sensitive)
- `startsWith` - prefix match (case-sensitive)
