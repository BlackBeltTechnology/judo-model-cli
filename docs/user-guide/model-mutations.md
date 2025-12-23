# Model Mutations

**Navigation**: [Documentation Hub](../index.md) > [User Guide](index.md) > Model Mutations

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

Output:
```
Dry-run: Would create demo::entities::Customer (EntityType)
Validation: PASSED
```

### Quiet Mode

Only output the FQN (useful for scripting):

```bash
FQN=$(judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --quiet)

echo "Created: $FQN"
# Output: Created: demo::entities::Customer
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

### Dry-Run Update

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=false \
  --dry-run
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

### Dry-Run Delete

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --dry-run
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

### Verify Before Save

```bash
# Check dirty state
judo-cli -m model.model server status

# Output:
{
  "dirty": true,
  "pendingChanges": 3
}

# Save changes
judo-cli -m model.model save
```

## Discarding Changes

### Discard with Confirmation

```bash
judo-cli -m model.model discard
```

This prompts for confirmation before discarding.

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

Output:
```json
{
  "server": "running",
  "dirty": true,
  "pendingChanges": 5
}
```

### Dirty File Location

When modifications are made, a dirty file is created:

```
myproject/model/
├── myproject.model           # Original model
└── .myproject.model.dirty    # Dirty state indicator
```

### Dirty State Persistence

The dirty state survives:
- Server restarts
- Client disconnections
- System reboots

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

## Workflow Examples

### Create and Save Workflow

```bash
# 1. Create element
judo-cli -m model.model create -t EntityType --ns demo -n Customer

# 2. Verify creation
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn } }
}'

# 3. Save changes
judo-cli -m model.model save
```

### Update and Verify Workflow

```bash
# 1. Check current state
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn createable } }
}'

# 2. Update element
judo-cli -m model.model update -f demo::Customer --set createable=true

# 3. Verify update
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn createable } }
}'

# 4. Save or discard
judo-cli -m model.model save
# or
judo-cli -m model.model discard --force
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
$CLI graphql '{ esm { count(type: "EntityType") } }'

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

### Save Frequently

```bash
# After each logical unit of work
judo-cli -m model.model save
```

### Check Dirty State Before Operations

```bash
# Before making changes, check current state
judo-cli -m model.model server status
```

### Use Quiet Mode for Scripts

```bash
FQN=$(judo-cli -m model.model create ... --quiet)
if [ -n "$FQN" ]; then
  echo "Created: $FQN"
else
  echo "Creation failed"
  exit 1
fi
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

---

**Previous**: [GraphQL Queries](graphql-queries.md) | **Next**: [Transformations](transformations.md)
