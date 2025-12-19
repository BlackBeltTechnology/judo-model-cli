# JUDO Model CLI - Agent Workflow Guide

This guide describes how AI agents should work with the JUDO Model CLI for model querying and modification.

## Critical Rules

1. **NEVER read model files directly** - Always use CLI commands to query models
2. **NEVER edit models in `application/`** - Those are generated and will be overwritten
3. **Always refer to `agent-docs/`** for understanding JUDO framework and proper modeling patterns

## Core Principles

### 1. Model Location

- **The only editable model** is `projectroot/model/projectname.model`
- Models in `application/model/target/` are **generated artifacts** - never edit them
- Generated models are rebuilt when you run the project build

### 2. Model Persistence

- **Models stay in memory** until explicitly saved with `save` command
- Changes are automatically persisted to a `.dirty` file for crash recovery
- **User truth wins**: If the original model file is modified externally while server has dirty state, the file changes overwrite the in-memory model
- Use `save` to commit changes to the original file
- Use `discard --force` to abandon changes and reload from file

### 3. Server Management

- **Servers are bound to model files** - one server per model path
- **Always start CLI from project root** - it will auto-discover the model in `./model/`
- If not in project root, use `-m projectroot/model/projectname.model`
- Server auto-starts when CLI is invoked
- Server auto-stops after 15 minutes of idle time (configurable)
- Check server state: `server status --json`

### 4. ESM-Only Mutations

- **Only ESM models are mutable** via CLI
- PSM, ASM, RDBMS, UI are read-only derived artifacts
- To change derived models, modify ESM and rebuild the project
- Use transformation tracing to find ESM source of derived elements

## Recommended Workflow

### Starting a Session

```bash
# PREFERRED: Run from project root - CLI auto-discovers model in ./model/
cd ~/myproject
judo-model-cli server status
judo-model-cli graphql '{ _models }'

# ALTERNATIVE: Run from anywhere with explicit model path
judo-model-cli -m ~/myproject/model/myproject.model server status
```

### Understanding the Project

Before making changes, always consult the agent documentation:

```bash
# Read agent-docs for JUDO modeling patterns
# Located at: projectroot/agent-docs/
```

Key documentation to review:
- `agent-docs/README.md` - Overview and quick start
- `agent-docs/esm-modeling.md` - Entity modeling patterns
- `agent-docs/types.md` - Data types and enumerations

### Query Before Modify Pattern

Always query to understand the current state before making changes:

```bash
# From project root (auto-discovery)
cd ~/myproject

# 1. Find the element you want to modify
judo-model-cli graphql '{
  esm { get(fqn: "demo::entities::Customer") { __fqn __type name } }
}'

# 2. Check for references before deletion
judo-model-cli graphql '{
  esm { list(type: "DataMember") { __fqn dataType } }
}' | jq '.data.esm.list[] | select(.dataType == "demo::types::Address")'

# 3. Then perform the mutation
judo-model-cli update -f "demo::entities::Customer" -n "Client"
```

### Mutation Safety Pattern

For critical operations, use dry-run first:

```bash
cd ~/myproject

# Dry run to validate
judo-model-cli delete -f "demo::entities::Customer" --dry-run

# Then execute with confirmation
judo-model-cli delete -f "demo::entities::Customer" --yes
```

### Batch Operations

For multiple related changes, perform all mutations then save once:

```bash
cd ~/myproject

# Create multiple elements
judo-model-cli create -t EntityType -n Order --ns demo::entities
judo-model-cli create -t EntityType -n OrderLine --ns demo::entities
judo-model-cli create -t DataMember -n quantity --ns demo::entities::OrderLine -s dataType=demo::types::Integer

# Validate before saving
judo-model-cli validate --model esm

# Save all changes atomically
judo-model-cli save
```

### Error Recovery Pattern

If something goes wrong:

```bash
cd ~/myproject

# Check dirty state
judo-model-cli server status --json | jq '.isDirty'

# Option 1: Discard changes (reload from file)
judo-model-cli discard --force

# Option 2: Stop server (saves .dirty file for recovery)
judo-model-cli server stop --force

# On next start, server auto-recovers from .dirty file
judo-model-cli server status
```

### When User Edits the Model File

If the user modifies `projectroot/model/projectname.model` directly:

1. The file watcher detects the change
2. Server reloads from the file automatically
3. Any in-memory dirty state is discarded
4. **User's file is the source of truth**

This ensures agents never overwrite user's intentional changes.

## Command Selection Guide

| Goal | Command | When to Use |
|------|---------|-------------|
| Query any model | `graphql` | Complex queries, cross-model queries, introspection |
| Simple typed query | `query` | Quick element listing with filters |
| Create ESM element | `create` | Adding new entities, types, members |
| Modify ESM element | `update` | Renaming, changing attributes |
| Remove ESM element | `delete` | Removing elements (check references first) |
| Persist changes | `save` | Commit in-memory changes to file |
| Abandon changes | `discard` | Revert to last saved state |
| Validate model | `validate` | Check model consistency |
| Check server | `server status` | Verify server state and dirty status |

## GraphQL Query Patterns

### List Elements by Type

```bash
# Count elements
judo-model-cli graphql '{ esm { count(type: "EntityType") } }'

# List with pagination
judo-model-cli graphql '{ esm { list(type: "EntityType", limit: 10, offset: 0) { __fqn name } } }'

# Get specific element
judo-model-cli graphql '{ esm { get(fqn: "demo::entities::Customer") { __fqn name abstract } } }'
```

### Cross-Model Queries

```bash
# Query multiple models in one request
judo-model-cli graphql '{
  esm { count(type: "EntityType") }
  psm { count(type: "EntityType") }
  rdbms { count(type: "RdbmsTable") }
}'
```

### Transformation Tracing

```bash
# Trace backward: find ESM source of RDBMS table
judo-model-cli graphql '{
  trace {
    chain(fqn: "app.entities.Customer", modelType: "rdbms") {
      hops { modelType fqn rule }
    }
  }
}'

# Trace forward: find all RDBMS elements from ESM entity
judo-model-cli graphql '{
  trace {
    fromEsm(fqn: "app::entities::Customer", targetModel: "rdbms") {
      derivedElements { fqn type rule }
    }
  }
}'
```

## Output Handling

### Clean JSON Output

GraphQL results go to stdout as clean JSON (no timestamps):

```bash
# Pipe to jq for processing
judo-model-cli graphql '{ esm { list(type: "EntityType") { __fqn } } }' | jq '.data.esm.list[].__fqn'

# Redirect to file
judo-model-cli graphql '{ esm { list(type: "EntityType") { __fqn name } } }' > entities.json
```

### Quiet Mode for Scripting

Use `-q` for minimal output:

```bash
# Get only the FQN of created element
FQN=$(judo-model-cli create -t EntityType -n Foo --ns demo::entities -q)
echo "Created: $FQN"

# Check deletion success
judo-model-cli delete -f "demo::entities::Foo" --yes -q && echo "Deleted"
```

### Error Detection

Check exit codes and JSON errors:

```bash
# Exit code check
if judo-model-cli create -t EntityType -n Test --ns demo::entities; then
  echo "Success"
else
  echo "Failed"
fi

# JSON error check
RESULT=$(judo-model-cli graphql '{ invalid }')
if echo "$RESULT" | jq -e '.errors' > /dev/null; then
  echo "GraphQL error: $(echo $RESULT | jq '.errors[0].message')"
fi
```

## Best Practices for Agents

1. **Run from project root** - Let CLI auto-discover the model
2. **Read agent-docs first** - Understand JUDO modeling patterns before changes
3. **Never read model files directly** - Always use CLI queries
4. **Query before mutating** - Understand current state first
5. **Use dry-run for destructive operations** - Especially delete
6. **Validate after batch changes** - Before saving
7. **Save explicitly** - Don't assume auto-save
8. **Respect user edits** - User's file changes override in-memory state
9. **Use quiet mode for scripting** - Easier to parse
10. **Handle errors gracefully** - Check exit codes and JSON errors

## FQN Reference

| Model | Namespace Separator | Feature Separator | Example |
|-------|---------------------|-------------------|---------|
| ESM | `::` | `.` | `demo::entities::Customer.name` |
| PSM | `::` | `.` | `demo::entities::Customer.name` |
| ASM | `.` | `#` | `demo.entities.Customer#name` |
| RDBMS | `.` | `#` | `demo.entities.Customer#name` |
| UI | `.` | `#` | `demo.Customer.CustomerListPage` |

## Project Structure Reference

```
projectroot/
├── model/
│   └── projectname.model      # <-- THE ONLY EDITABLE MODEL
├── agent-docs/                 # <-- READ THIS FOR JUDO PATTERNS
│   ├── README.md
│   ├── esm-modeling.md
│   └── types.md
├── application/
│   └── model/
│       └── target/
│           └── generated-resources/
│               └── model/
│                   ├── projectname-psm.model    # GENERATED - DO NOT EDIT
│                   ├── projectname-asm.model    # GENERATED - DO NOT EDIT
│                   ├── projectname-rdbms_*.model # GENERATED - DO NOT EDIT
│                   └── projectname-ui.model     # GENERATED - DO NOT EDIT
└── ...
```
