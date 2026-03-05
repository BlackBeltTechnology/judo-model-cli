# delete Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > delete

Delete ESM elements.

## Synopsis

```bash
judo-cli -m <model-path> delete -f <FQN> [OPTIONS]
```

## Description

The `delete` command removes elements from the ESM model. Deletion is in memory and must be saved with the `save` command to persist.

## Required Options

| Option | Description |
|--------|-------------|
| `-f, --fqn <FQN>` | Fully Qualified Name of the element to delete (e.g., demo::types::Person) |

## Optional Options

| Option | Description |
|--------|-------------|
| `-y, --yes` | Skip confirmation prompt |
| `--force` | Force deletion even if the element is referenced by other elements |
| `--dry-run` | Validate the operation without actually deleting the element |
| `--brief` | Only output success/failure (no details) |
| `-q, --quiet` | Suppress log output (for piping) |
| `-v, --verbose` | Enable verbose (DEBUG) logging |
| `-V, --version` | Print version information and exit |
| `-h, --help` | Show help message |

## Examples

### Basic Delete

```bash
judo-cli -m model.model delete -f demo::entities::Customer
```

This prompts for confirmation:
```
Delete demo::entities::Customer (EntityType)? [y/N]
```

### Skip Confirmation

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --yes
```

### Force Delete

Delete even if element is referenced by other elements:

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --force
```

### Dry-Run Mode

Check what would be deleted:

```bash
judo-cli -m model.model delete \
  -f demo::entities::Customer \
  --dry-run
```

Output:
```
Dry-run: Would delete demo::entities::Customer (EntityType)
References: 3 elements reference this element
Validation: PASSED (use --force to delete with references)
```

### Quiet Mode

For scripting:

```bash
if judo-cli -m model.model delete -f demo::entities::Customer --yes --quiet; then
  echo "Deleted successfully"
else
  echo "Deletion failed"
fi
```

## Reference Handling

When an element is referenced by other elements:

### Without --force

```bash
judo-cli -m model.model delete -f demo::entities::Customer
```

Output:
```
Cannot delete: demo::entities::Customer is referenced by:
  - demo::entities::Order::customer (Relation)
  - demo::services::CustomerService::target (Reference)

Use --force to delete anyway, or remove references first.
```

### With --force

```bash
judo-cli -m model.model delete -f demo::entities::Customer --force
```

References are also removed or set to null.

## Workflow

```bash
# Check references first
judo-cli -m model.model delete -f demo::entities::Customer --dry-run

# Delete (if no references, or use --force)
judo-cli -m model.model delete -f demo::entities::Customer --yes

# Verify deletion
judo-cli -m model.model graphql '{
  esm { list(type: "EntityType", filter: "name=Customer") { fqn } }
}'

# Save
judo-cli -m model.model save
```

## Exit Codes

| Code | Description |
|------|-------------|
| 0 | Success |
| 1 | Element not found or has references |
| 2 | User cancelled |

## See Also

- [create](create.md) - Create elements
- [update](update.md) - Update elements
- [save](save.md) - Save changes
- [Model Mutations](../user-guide/model-mutations.md) - User guide

---

**Previous**: [update](update.md) | **Next**: [save](save.md)
