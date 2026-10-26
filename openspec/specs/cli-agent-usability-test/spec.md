# cli-agent-usability-test Specification

## Purpose
Measures how well LLM agents on different provider + model combinations discover and use the CLI, scoring every run against a reference model so that different models can be compared on the same tasks.

## Requirements

### Requirement: User chooses the roles under test

Before a benchmark run, the orchestrator SHALL list the currently configured roles with the model each one resolves to, and SHALL ask the user which roles to test, along with the goals and the number of repetitions. Only the chosen roles SHALL be run.

#### Scenario: Role selection
- **WHEN** the user starts the usability benchmark
- **THEN** the orchestrator shows each configured role and its model and runs only the roles the user selected

#### Scenario: No role selected
- **WHEN** the user selects no role
- **THEN** no runner is started and the orchestrator says so

### Requirement: One isolated runner per role and repetition, run in parallel

For each selected role and repetition, the orchestrator SHALL start one runner subagent on that role. Each runner SHALL have its own copy of the seed model and its own daemon. All runners SHALL start concurrently, and no two runners SHALL share a model file.

#### Scenario: Three roles, one repetition
- **WHEN** three roles are selected with one repetition
- **THEN** three runners start concurrently, each on its own model copy and each on its own role's model

### Requirement: Runners get goals, not commands

A runner SHALL receive natural-language goals that describe the target model content, the path to its model copy, and the CLI entry point. It SHALL NOT receive a command script, CLI source code or the reference model file. It SHALL work out how to use the CLI from the CLI's own help, schema output and error messages.

#### Scenario: Runner instructions
- **WHEN** a runner starts
- **THEN** its task names goals, its model copy and the CLI entry point, and contains no CLI commands for the goals

### Requirement: Same goals for every role

All runners in one benchmark run SHALL receive identical goals and an identical seed. Goals SHALL be taken from a reconstruction target, so that each goal has a reference.

#### Scenario: Comparable runs
- **WHEN** two roles are benchmarked in the same run
- **THEN** both receive the same goal text and the same seed

### Requirement: Every run is scored against the reference

After a runner finishes, the orchestrator SHALL compare the runner's resulting model with the goal's part of the reference model using the reconstruction test's canonical comparison. It SHALL record the number of reference lines matched, missing, extra and wrong.

#### Scenario: Score recorded
- **WHEN** a runner finishes
- **THEN** its run has a goal-completion score derived from the canonical diff

### Requirement: Every CLI call is captured and classified

Every CLI invocation a runner makes SHALL be captured with its arguments, exit status, output and duration. Each failed call SHALL be classified as one of:
- agent mistake: bad syntax, wrong name, wrong type, or wrong value;
- CLI defect: a valid intent rejected or a crash;
- environment.

The orchestrator SHALL record whether the runner's next call recovered, and which aid it used: an error `valid` / `fix` line, `--help`, `--schema`, or a query.

#### Scenario: Recovered mistake
- **WHEN** a call fails with a `valid` list and the next call succeeds using a listed value
- **THEN** the report counts one agent mistake recovered by the `valid` hint

#### Scenario: CLI defect
- **WHEN** a call expressing a value present in the reference is rejected
- **THEN** it is classified as a CLI defect and listed for a finding

### Requirement: Comparison report

The orchestrator SHALL write one report per benchmark run. It SHALL contain:
- a table per role: provider/model, goal-completion score, total calls, failed calls by class, recoveries, time to completion, and token/cost figures when they are available;
- the most frequent mistakes, per role and overall;
- CLI defects found;
- discoverability suggestions grounded in the observed mistakes.

The report SHALL be anonymized like other cli-tester reports.

#### Scenario: Report written
- **WHEN** all runners of a benchmark run have finished
- **THEN** a single report with the per-role table and the mistake analysis is published to the cli-tester results

### Requirement: Runner failure does not abort the run

A runner that crashes, times out or exhausts its quota SHALL be reported with its partial score and its reason. The other runners and the report SHALL complete.

#### Scenario: One runner times out
- **WHEN** one of four runners times out
- **THEN** the report shows that role as timed out with its partial score, and the other three roles in full
