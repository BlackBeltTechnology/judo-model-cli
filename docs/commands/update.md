# update Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > update

Update existing ESM elements.

## Synopsis

```bash
judo-cli -m <model-path> update -f <FQN> [OPTIONS]
```

## Description

The `update` command modifies existing elements in the ESM model. Changes are made in memory and must be saved with the `save` command to persist.

## Required Options

| Option | Description |
|--------|-------------|
| `-f, --fqn <FQN>` | Fully Qualified Name of element to update |

## Optional Options

| Option | Description |
|--------|-------------|
| `-n, --name <NAME>` | New name for the element (rename) |
| `-d, --description <TEXT>` | New description |
| `-s, --set <KEY=VALUE>` | Attributes to update (can be repeated) |
| `-u, --unset <ATTR>` | Attributes to clear (can be repeated) |
| `--dry-run` | Validate without updating |
| `--brief` | Only output FQN or error (for scripting) |
| `-q, --quiet` | Suppress log output (WARN only) |
| `-v, --verbose` | Enable debug logging |
| `-h, --help` | Show help message |

## Examples

### Update Single Attribute

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=true
```

### Update Multiple Attributes

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=true \
  --set updateable=true \
  --set deleteable=false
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
  -d "Updated customer entity description"
```

### Unset Attributes

Clear attribute values:

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --unset description

# Unset multiple
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --unset description \
  --unset customField
```

### Combine Operations

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  -n Client \
  -d "Renamed from Customer" \
  --set createable=true
```

### Dry-Run Mode

Validate update without making changes:

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=false \
  --dry-run
```

Output:
```
Dry-run: Would update demo::entities::Customer
Changes:
  - createable: true -> false
Validation: PASSED
```

### Brief Mode

For scripting (only outputs FQN):

```bash
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=true \
  --brief
```

## Workflow

```bash
# Check current state
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn createable } }
}'

# Update
judo-cli -m model.model update \
  -f demo::entities::Customer \
  --set createable=true

# Verify
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn createable } }
}'

# Save
judo-cli -m model.model save
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Validation error |
| 2 | Element not found |

## See Also

- [create](create.md) - Create elements
- [delete](delete.md) - Delete elements
- [save](save.md) - Save changes
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [create](create.md) | **Next**: [delete](delete.md)
