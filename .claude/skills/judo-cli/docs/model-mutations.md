# Model Mutations

This guide covers how to create, update, and delete ESM model elements using the CLI.

## Overview

The CLI supports CRUD operations on ESM (Entity Structure Model) elements:

| Command | Description |
|---------|-------------|
| `create` | Create new ESM elements |
| `update` | Update existing ESM elements |
| `delete` | Delete ESM elements |
| `save` | Persist in-memory changes to file |
| `discard` | Revert in-memory changes |

## Creating Elements

### Basic Create

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer
```

### Create with Attributes

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --set createable=true \
  --set updateable=true \
  --set deleteable=false
```

### Create with Description

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  -d "Represents a customer in the system"
```

### Dry-Run Mode

Validate creation without making changes:

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --dry-run
```

### Quiet Mode (Brief Output)

Only output the FQN (useful for scripting):

```bash
FQN=$(judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --quiet)

echo "Created: $FQN"
```

## Updating Elements

### Update by FQN

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=false
```

### Update Multiple Attributes

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=true \
  --set updateable=true \
  --set deleteable=true
```

### Rename Element

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  -n Client
```

After renaming, the element's FQN becomes `demo::entities::Client`.

### Update Description

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  -d "Updated description for customer entity"
```

### Unset Attributes

Clear attribute values:

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --unset description
```

## Deleting Elements

### Delete by FQN

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer
```

This prompts for confirmation.

### Skip Confirmation

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --yes
```

### Force Delete

Delete even if element is referenced:

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --force
```

## Saving Changes

### Save to Original File

```bash
judo-cli -m model.model save
```

This:
1. Writes the in-memory model to the original file
2. Clears the dirty state
3. Removes the `.model.dirty` file

## Discarding Changes

### Discard with Confirmation

```bash
judo-cli -m model.model discard
```

### Force Discard

```bash
judo-cli -m model.model discard --force
```

This:
1. Reloads the model from the original file
2. Clears all in-memory modifications
3. Removes the `.model.dirty` file

## Dirty State Management

### Check Dirty State

```bash
judo-cli -m model.model server status --json
```

### Dirty File Location

When modifications are made, a dirty file is created:

```
myproject/model/
├── myproject.model           # Original model
└── .myproject.model.dirty    # Dirty state indicator
```

### Dirty State Persistence

The dirty state survives server restarts and system reboots.
The only ways to clear dirty state:
1. `save` - Persist changes
2. `discard --force` - Revert changes

## Element Types

### Supported Types for Create

| Type | Description |
|------|-------------|
| `EntityType` | Domain entity |
| `DataMember` | Entity attribute |
| `EnumType` | Enumeration type |
| `EnumMember` | Enumeration value |
| `UnmappedTransferObjectType` | DTO type |
| `MappedTransferObjectType` | Mapped DTO |

### Create Examples

```bash
# Create entity type
judo-cli -m model.model create -t EntityType --ns demo -n Person

# Create enum type
judo-cli -m model.model create -t EnumType --ns demo -n Status

# Create enum member
judo-cli -m model.model create -t EnumMember --ns demo::Status -n ACTIVE
```

## Attribute Types for Mutations

### String Attributes

```bash
judo-cli -m model.model update -f demo::Person --set name="John Doe"
judo-cli -m model.model update -f demo::Person --set documentation="A person entity"
```

### Boolean Attributes

```bash
judo-cli -m model.model update -f demo::Person --set createable=true
judo-cli -m model.model update -f demo::Person --set abstract=false
```

**Common boolean attributes:**
- `createable`, `updateable`, `deleteable` - CRUD permissions
- `abstract` - Whether the type is abstract
- `queryable` - Whether the type is queryable
- `required` - Whether an attribute is required

### Integer Attributes

```bash
judo-cli -m model.model update -f demo::types::String50 --set maxLength=50
judo-cli -m model.model update -f demo::Person::age --set lowerBound=0
```

**Common integer attributes:**
- `lowerBound`, `upperBound` - Cardinality
- `maxLength` - Maximum string length
- `precision`, `scale` - Numeric precision and scale

### Enum Attributes

```bash
judo-cli -m model.model update -f demo::Person::status --set memberType=STORED
judo-cli -m model.model update -f demo::Person::orders --set relationKind=AGGREGATION
```

**Common enum attributes:**

| Attribute | Valid Values | Description |
|-----------|--------------|-------------|
| `memberType` | `STORED`, `DERIVED`, `MAPPED`, `TRANSIENT` | How the attribute is stored |
| `relationKind` | `ASSOCIATION`, `AGGREGATION`, `COMPOSITION` | Relationship semantics |
| `operationType` | `INSTANCE`, `STATIC` | Operation binding type |

## Using GraphQL Mutations Directly

### Create Mutation (Input Container Pattern)

```bash
# Create an EntityType
judo-cli -m model.model graphql 'mutation {
  create(input: {
    entityType: {
      container: "demo::entities",
      name: "Customer",
      createable: true,
      updateable: true
    }
  }) { success fqn type message }
}'

# Create a DataMember
judo-cli -m model.model graphql 'mutation {
  create(input: {
    dataMember: {
      container: "demo::entities::Customer",
      name: "email",
      lowerBound: 0,
      upperBound: 1
    }
  }) { success fqn type message }
}'
```

**Key points:**
- Use camelCase slot names: `entityType`, `dataMember`, `enumType`, etc.
- The `container` field specifies the parent namespace FQN
- Provide exactly ONE type slot per mutation

### Update Mutation

```bash
judo-cli -m model.model graphql 'mutation {
  update(fqn: "demo::entities::Customer", input: {
    createable: false,
    description: "Updated customer entity"
  }) { success fqn type message }
}'
```

### Delete Mutation

```bash
# Delete (fails if referenced)
judo-cli -m model.model graphql 'mutation {
  delete(fqn: "demo::entities::Customer") {
    success deletedFqn message
  }
}'

# Force delete (ignores references)
judo-cli -m model.model graphql 'mutation {
  delete(fqn: "demo::entities::Customer", force: true) {
    success deletedFqn message
  }
}'
```

## Workflow Examples

### Create and Save Workflow

```bash
# 1. Create element
judo-cli -m model.model create -t EntityType --ns demo -n Customer

# 2. Verify creation
judo-cli -m model.model graphql '{
  esm { resolve(fqn: "demo::Customer") { fqn } }
}'

# 3. Save changes
judo-cli -m model.model save
```

### Scripted Batch Operations

```bash
#!/bin/bash

MODEL_PATH=~/myproject/model/myproject.model
CLI="judo-cli -m $MODEL_PATH"

# Create multiple entities
for entity in Customer Order Product; do
  $CLI create -t EntityType --ns demo::entities -n $entity --quiet
done

# Verify
$CLI graphql '{ esm { entitytypes { totalCount } } }'

# Save all changes
$CLI save
```

## Best Practices

### Always Use Dry-Run First

```bash
# Test the operation
judo-cli -m model.model create -t EntityType --ns demo -n Test --dry-run

# If successful, run for real
judo-cli -m model.model create -t EntityType --ns demo -n Test
```

### Check Dirty State Before Operations

```bash
judo-cli -m model.model server status
```

## Troubleshooting

### Namespace Not Found

**Problem**: `Namespace 'demo::entities' not found`

**Solution**: Create the namespace hierarchy first or use existing namespace.

### Element Already Exists

**Problem**: `Element 'demo::Customer' already exists`

**Solution**: Use `update` instead of `create`, or delete first.

### Cannot Delete Referenced Element

**Problem**: `Cannot delete: element is referenced by X elements`

**Solution**: Use `--force` or remove references first.
