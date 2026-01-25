# create Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > create

Create new ESM elements.

## Synopsis

```bash
judo-cli -m <model-path> create -t <TYPE> --ns <NAMESPACE> -n <NAME> [OPTIONS]
```

## Description

The `create` command creates new elements in the ESM (Entity Structure Model). Elements are created in memory and must be saved with the `save` command to persist.

## Required Options

| Option | Description |
|--------|-------------|
| `-t, --type <TYPE>` | Type of element to create |
| `--ns, --namespace <FQN>` | Namespace where element will be created |
| `-n, --name <NAME>` | Name of the new element |

## Optional Options

| Option | Description |
|--------|-------------|
| `-d, --description <TEXT>` | Description for the new element |
| `-s, --set <KEY=VALUE>` | Additional attributes to set (format: key=value). Can be specified multiple times |
| `--dry-run` | Validate the operation without actually creating the element |
| `--brief` | Only output the FQN of the created element (or error) |
| `-q, --quiet` | Suppress log output (for piping) |
| `-v, --verbose` | Enable verbose (DEBUG) logging |
| `-V, --version` | Print version information and exit |
| `-h, --help` | Show help message |

## Supported Types

| Type | Description |
|------|-------------|
| `EntityType` | Domain entity |
| `DataMember` | Entity attribute |
| `EnumType` | Enumeration type |
| `EnumMember` | Enumeration value |
| `UnmappedTransferObjectType` | DTO type |
| `MappedTransferObjectType` | Mapped DTO |

## Examples

### Create Entity Type

```bash
# Basic entity
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer

# Entity with description
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  -d "Represents a customer in the system"

# Entity with attributes
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --set createable=true \
  --set updateable=true \
  --set deleteable=false
```

### Create Enum Type

```bash
# Create enum
judo-cli -m model.model create \
  -t EnumType \
  --ns demo::types \
  -n OrderStatus

# Create enum member
judo-cli -m model.model create \
  -t EnumMember \
  --ns demo::types::OrderStatus \
  -n PENDING
```

### Dry-Run Mode

Validate creation without making changes:

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n TestEntity \
  --dry-run
```

Output:
```
Dry-run: Would create demo::entities::TestEntity (EntityType)
Validation: PASSED
```

### Brief Mode

For scripting, only output the FQN:

```bash
FQN=$(judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Customer \
  --brief)

echo "Created: $FQN"
```

### Multiple Attributes

```bash
judo-cli -m model.model create \
  -t EntityType \
  --ns demo::entities \
  -n Order \
  --set createable=true \
  --set updateable=true \
  --set deleteable=true \
  -d "Represents a customer order"
```

## Workflow

1. Create element (in memory)
2. Verify with query
3. Save or discard

```bash
# Create
judo-cli -m model.model create -t EntityType --ns demo -n Customer

# Verify
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn } }
}'

# Save
judo-cli -m model.model save

# Or discard
judo-cli -m model.model discard --force
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Validation error or namespace not found |
| 2 | Element already exists |

## See Also

- [update](update.md) - Update elements
- [delete](delete.md) - Delete elements
- [save](save.md) - Save changes
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [query](query.md) | **Next**: [update](update.md)
