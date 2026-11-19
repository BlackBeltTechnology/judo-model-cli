# Spec Delta

## ADDED Requirements

### Requirement: create, rename and relocate refuse a name already taken in the container
`create`, `update --set name=`, `relocate` and their GraphQL equivalents SHALL refuse a name that
another named element in the target container already has, as decided by judo-meta-esm's
`EsmUtils.isUniqueName` (case-insensitive). The step SHALL write nothing, exit 2, and name the
name and the container it is already used in.

#### Scenario: Second create with the same name
- **GIVEN** a member `code` exists in entity `Scratch`
- **WHEN** the agent creates another member `code` in `Scratch`
- **THEN** the exit is 2, the error names `code` and `Scratch`, and the model is unchanged

#### Scenario: Case-insensitive clash
- **GIVEN** a member `code` exists in `Scratch`
- **WHEN** the agent creates `Code` in `Scratch`
- **THEN** the create is refused

#### Scenario: Rename onto an existing name
- **GIVEN** members `code` and `label` exist in `Scratch`
- **WHEN** the agent renames `label` to `code`
- **THEN** the exit is 2 and nothing changes

#### Scenario: Relocate into a container that has the name
- **GIVEN** `Scratch` and `Other` each have a member `code`
- **WHEN** the agent relocates `Other`'s `code` into `Scratch`
- **THEN** the exit is 2 and both members stay where they were

#### Scenario: Mapped member created twice
- **GIVEN** a mapped transfer object that `create` filled with mapped member `title`
- **WHEN** the agent creates mapped member `title` in it again
- **THEN** the create is refused

### Requirement: An exact FQN that matches several elements is ambiguous
When an exact FQN given to a write command (`update`, `delete`, `move`, `relocate`, `fill`,
`split`, a GraphQL mutation) matches more than one element, the command SHALL NOT pick one. It
SHALL exit 2 with an `ambiguous` error that lists each candidate's `id:<xmi:id>`. The `id:` form
SHALL select exactly one element.

#### Scenario: Write on a duplicated FQN
- **GIVEN** a model loaded from disk with two members `code` in `Scratch`
- **WHEN** the agent runs `update`, `delete`, `move` or `relocate` on `Scratch.code`
- **THEN** each exits 2, lists both `id:` values, and neither member changes

#### Scenario: id selector picks one
- **GIVEN** the same model
- **WHEN** the agent runs `update id:<second xmi:id> --set required=true`
- **THEN** only the second member changes

### Requirement: move reports the moved element and its new position
`move` SHALL report the element given on the command line with its index before and after the
move. It SHALL NOT report siblings whose index changed only as a side effect. The GraphQL move
result SHALL carry the previous index as a field.

#### Scenario: Move to the end
- **GIVEN** a containment list `[c1, c2, c3]`
- **WHEN** the agent runs `move <parent>::c1 --index 2`
- **THEN** the output names `c1` with index 0 -> 2, and does not name `c2` or `c3`

#### Scenario: No-op move
- **WHEN** the agent moves an element to its current index
- **THEN** the output says the element is unchanged at that index

### Requirement: Deprecated options warn
A deprecated option that is still accepted SHALL print `warn <option> is deprecated: <reason>`
on stderr and keep the current behavior.

#### Scenario: validate --strict
- **WHEN** the agent runs `validate --strict`
- **THEN** stderr contains `warn --strict is deprecated` and the exit code is the same as `validate` without it
