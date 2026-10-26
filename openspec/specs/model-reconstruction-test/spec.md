# model-reconstruction-test Specification

## Purpose
Proves the CLI is a faithful ESM authoring tool by rebuilding finished reference models from an empty seed with CLI commands alone and requiring the result to equal the reference.

## Requirements

### Requirement: Reference targets

Each reconstruction target SHALL consist of a reference ESM model built outside the CLI (Designer-made), a seed derived from it, a committed command script and a known-differences ledger. Northwind SHALL be the first target.

#### Scenario: Northwind target is present
- **WHEN** the reconstruction test suite runs
- **THEN** it runs the northwind target: the northwind reference model, its seed, its script and its ledger

### Requirement: Seed holds only the model root

The seed of a target SHALL contain only the root `Model` element with the reference's name and meta version. Everything else SHALL be created by the script.

#### Scenario: Seed content
- **WHEN** the seed of a target is loaded
- **THEN** it contains exactly one element, the root `Model`, and no children

### Requirement: Scripts use only the public CLI surface

A script SHALL consist only of CLI commands and GraphQL documents a user can issue, written from the reference model and the CLI's `--help` / `--schema` output. A script SHALL NOT depend on knowledge of the CLI's implementation.

#### Scenario: Script lines are CLI invocations
- **WHEN** a script is replayed
- **THEN** every step is executed through the CLI's command entry point, exactly as a user would type it

### Requirement: Derived and automatic elements are not created explicitly

A script SHALL NOT explicitly create an element that the Designer creates automatically as part of another action: mappings, self-bindings, reverse relation members, parameters, inherited references, pages created by fill, or widgets created by feature placement. Such elements SHALL come from the CLI action that the Designer would use.

#### Scenario: Mapped transfer object
- **WHEN** the reference has a transfer object mapped to an entity
- **THEN** the script sets the transfer object's mapping and does not create the `Mapping` element itself

#### Scenario: Feature-bound widget
- **WHEN** the reference has a data field bound to a member
- **THEN** the script places the feature into its container instead of creating the widget type directly

### Requirement: No workarounds for CLI defects

A command the CLI rejects or fails on SHALL NOT be replaced by a workaround, such as a different element type, an edited reference, a hand edit of the model file, or a different action than the Designer would use. Instead, the failure SHALL appear as a test failure or as a ledger entry.

#### Scenario: Rejected valid value
- **WHEN** a script step sets a value that the reference model contains and the CLI rejects it
- **THEN** the test reports the rejected step with the CLI's message and fails unless the ledger lists it

### Requirement: Replay is deterministic

Replaying a target SHALL give the same rebuilt model and the same result on every run for the same script and CLI build. Replay SHALL NOT depend on prior daemon or session state.

#### Scenario: Two runs agree
- **WHEN** a target is replayed twice with the same build
- **THEN** the canonical forms of both rebuilt models are identical

### Requirement: Canonical comparison

The rebuilt model SHALL be compared with the reference in a canonical form. Elements are matched by fully qualified path, every feature value is compared, references are expressed by their targets' paths, and containment order counts. Only `xmi:id`s and an explicit list of volatile features SHALL be ignored. Every item on that list SHALL carry a reason.

#### Scenario: Identical model passes
- **WHEN** the rebuilt model equals the reference apart from `xmi:id`s and listed volatile features
- **THEN** the comparison reports no difference

#### Scenario: Difference is reported precisely
- **WHEN** a feature value, an element or an element's position differs
- **THEN** the report names the element path, the feature, the reference value and the rebuilt value

### Requirement: Known-differences ledger

Each target SHALL have a ledger of accepted differences and failed steps. Each entry cites a finding id. The test SHALL fail on a difference or failed step the ledger does not list. It SHALL also fail on a ledger entry that no longer occurs, so that the entry is removed.

#### Scenario: Unlisted difference
- **WHEN** a difference appears that no ledger entry matches
- **THEN** the test fails and prints the difference

#### Scenario: Fixed entry must be removed
- **WHEN** a ledger entry's difference no longer occurs
- **THEN** the test fails, naming the entry to delete

### Requirement: Coverage report

Each run SHALL report, per target, the ESM element types and features present in the reference, and which of them the rebuilt model reproduced exactly.

#### Scenario: Coverage printed
- **WHEN** a target run completes
- **THEN** the report lists element-type and feature coverage for that target

### Requirement: Run entry points

The reconstruction test SHALL run in the project's standard test build and SHALL also be runnable as a cli-tester test against a built CLI jar, using the same scripts and ledgers.

#### Scenario: Build run
- **WHEN** the project's tests run
- **THEN** every reconstruction target runs and the build fails on any test failure

#### Scenario: Jar run
- **WHEN** the cli-tester reconstruction test runs against a jar
- **THEN** it replays the same scripts through the jar and reports the same comparison result
