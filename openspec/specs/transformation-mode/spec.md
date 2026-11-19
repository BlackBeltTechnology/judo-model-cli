# transformation-mode Specification

## Purpose
Keeps the CLI's `validate` and `transform` verdict equal to the Maven build's by running esm2ui
with the same transformation engine (ETL or Zeta) that the build selects.

## Requirements

### Requirement: esm2ui runs with the build's engine selection
`validate` and `transform` SHALL run esm2ui through the same tatami work as the build, so the
engine is chosen as in the build: the `judo.transformation.mode` system property when valid,
otherwise Zeta. The CLI SHALL NOT hard-code an esm2ui engine.

#### Scenario: Default mode is Zeta
- **GIVEN** no `judo.transformation.mode` property
- **WHEN** `validate` runs esm2ui on a valid model
- **THEN** the Zeta esm2ui runs and produces the UI model

#### Scenario: Property selects ETL
- **GIVEN** `judo.transformation.mode=ETL` and no `judo-tatami-esm2ui-etl` engine on the classpath
- **WHEN** `validate` runs esm2ui
- **THEN** the esm2ui stage fails asking for `judo-tatami-esm2ui-etl`, as the build would
