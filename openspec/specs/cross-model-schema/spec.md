# cross-model-schema Specification

## Purpose
TBD - created by archiving change fix-derived-name-fqn-resolution. Update Purpose after archive.
## Requirements
### Requirement: Derived-getter-aware attribute fetchers

The data fetcher registered by `CrossModelSchema` for an EAttribute SHALL invoke the EClass's no-arg, non-void `getX` EOperation when one exists with a return type compatible with the attribute's type ("genmodel override pattern"), falling back to `eGet(attribute)` only when no such EOperation is present, and this logic SHALL apply uniformly to every metamodel registered with `ModelSchemaRegistry`, not only ESM.

#### Scenario: ESM DataColumn name field uses derived getter

- **GIVEN** an ESM `DataColumn` whose stored `name` is blank and whose
  `dataFeature.member.name` is `"code"`
- **WHEN** a GraphQL query selects the `name` field on this DataColumn
- **THEN** the response contains `"name": "code"` (the derived value),
  not an empty string

#### Scenario: Plain EAttribute without override falls back to eGet

- **GIVEN** an EClass with an EAttribute `description` and no matching
  `getDescription` EOperation override
- **WHEN** a GraphQL query selects `description`
- **THEN** the fetcher returns `eGet(description)` unchanged

#### Scenario: Detector matches genmodel override pattern only

- **GIVEN** an EClass declares an EOperation `verify()` that takes
  arguments and an EAttribute `verify` of type Boolean
- **WHEN** the schema is built for that EClass
- **THEN** the EOperation is NOT treated as a getter override (because
  it has parameters), and `eGet(verify)` is used

### Requirement: Element record uses derived getters consistently

`CrossModelSchema.createElementRecord` SHALL compute the `name` field of
its `ElementRecord` output via the same derived-getter-aware lookup used
by per-attribute fetchers, so the legacy generic record path agrees with
the per-EClass connection types.

#### Scenario: Generic element record returns derived name

- **GIVEN** an ESM `DataFilter` whose stored `name` is blank
- **WHEN** an internal call site obtains an `ElementRecord` for that
  element
- **THEN** the record's `name` field equals the value of
  `dataFilter.getName()` (e.g. `"codeFilter"`), not the stored attribute

### Requirement: A derived model counts as loaded only when it is bound

`ModelSchemaRegistry` SHALL treat a derived model (PSM, ASM, RDBMS, UI) as loaded only after its schema was
bound to a model. A missing model SHALL be looked for again on the next access. A file that could not be read
SHALL be read again only after it has changed. `server status` SHALL show `missing` or `failed` with the reason
for a model that cannot be loaded.

#### Scenario: Missing model appears later

- **GIVEN** a PSM query was answered while there was no PSM file
- **WHEN** `transform` writes the PSM file and the query is run again
- **THEN** the PSM model is loaded without a restart or `discard`

#### Scenario: Broken model file

- **GIVEN** the PSM file cannot be read
- **WHEN** PSM is queried and `server status` is run
- **THEN** the status of PSM is `failed` with the error, and `_models` has `loaded: false`
- **AND** the file is not read again until it changes
