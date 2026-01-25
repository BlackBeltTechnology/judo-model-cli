# JUDO Model CLI Documentation

Welcome to the comprehensive documentation for the JUDO Model CLI. This documentation will help you understand, install, and use the CLI for querying, modifying, and transforming JUDO models.

## Quick Navigation

### Getting Started
- **[Getting Started Guide](getting-started.md)** - Install and run your first CLI command

### User Guide
Learn the core concepts and features:
- [Core Concepts](user-guide/core-concepts.md) - Server architecture, model discovery, and session management
- [GraphQL Queries](user-guide/graphql-queries.md) - Query syntax, schema introspection, and variables
- [Model Mutations](user-guide/model-mutations.md) - Create, update, delete ESM elements
- [Transformations](user-guide/transformations.md) - Run the transformation pipeline
- [Cross-Model Tracing](user-guide/tracing.md) - Trace elements across model transformations

### Command Reference
Complete documentation for each command:
- [graphql](commands/graphql.md) - Execute GraphQL queries against JUDO models
- [query](commands/query.md) - Simple query syntax (query model Type --select --where)
- [create](commands/create.md) - Create new ESM elements
- [update](commands/update.md) - Update existing ESM elements
- [delete](commands/delete.md) - Delete ESM elements
- [save](commands/save.md) - Save in-memory changes to file
- [discard](commands/discard.md) - Discard unsaved changes
- [validate](commands/validate.md) - Validate models
- [transform](commands/transform.md) - Run model transformations
- [server](commands/server.md) - Server management (status, stop)

### Examples
Learn from practical examples:
- [Basic Queries](examples/basic-queries.md) - Common query patterns
- [Model Modifications](examples/model-modifications.md) - CRUD operation examples
- [Transformation Workflows](examples/transformation-workflows.md) - End-to-end transformation examples

### Architecture
Understand the internals:
- [Overview](architecture/overview.md) - System architecture and components
- [Server Architecture](architecture/overview.md) - Client/server communication
- [Model Discovery](architecture/model-discovery.md) - How models are located and loaded
- [GraphQL Schema](architecture/graphql-schema.md) - Schema generation from EMF

### Reference
Complete API documentation:
- [Installation](installation.md) - Detailed installation instructions
- [Troubleshooting](reference/troubleshooting.md) - Common issues and solutions
- [FAQ](reference/faq.md) - Frequently asked questions

## Quick Reference Card

| Task | Command |
|------|---------|
| List loaded models | `graphql '{ _models { name } }'` |
| Count entity types | `graphql '{ esm { count(type: "EntityType") } }'` |
| List entities | `query esm EntityType --select fqn,name` |
| Filter entities | `graphql '{ esm { entitytypes(where: {name: {eq: "Person"}}) { items { fqn } } } }'` |
| Create element | `create -t EntityType --ns demo::entities -n Customer` |
| Update element | `update -f demo::entities::Customer --set createable=true` |
| Delete element | `delete -f demo::entities::Customer --yes` |
| Transform and load | `transform --load` |
| Skip RDBMS | `transform --skip rdbms,keycloak,liquibase --load` |
| Validate model | `validate` |
| Save changes | `save` |
| Discard ESM changes | `discard --force` |
| Reset to official build | `discard --derived --force` |
| Check server status | `server status` |
| Stop server | `server stop --force` |

## Model Path Convention

Always use the **source ESM model** path with the `-m` flag:

```bash
# Correct
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'

# Incorrect (don't use generated ESM)
judo-cli -m ~/myproject/application/model/target/.../myproject-esm.model ...
```

The CLI auto-discovers derived models (PSM, ASM, RDBMS, UI) from the project root.

## Getting Help

- **Command Help**: `judo-cli --help` or `judo-cli <command> --help`
- **Troubleshooting**: [Troubleshooting Guide](reference/troubleshooting.md)
- **Bug Reports**: https://github.com/BlackBeltTechnology/judo-tatami/issues

## License

This documentation is part of the JUDO Model CLI, licensed under the Eclipse Public License 2.0 (EPL-2.0).

---

**Start Here**: [Getting Started Guide](getting-started.md)
