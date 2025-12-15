# JUDO Model CLI

Unified CLI for JUDO model operations with cross-model querying.

## Overview

The JUDO Model CLI provides a unified interface for:

- **CRUD operations on ESM** (Entity Schema Model) - create, read, update, delete
- **Read-only queries across all models** - ESM, PSM, ASM, RDBMS, UI
- **Dual interface** - Simple query syntax and GraphQL
- **FQN-only addressing** - Human-readable Fully Qualified Names, no xmi:id or XML internals

## Installation

### Maven Dependency

```xml
<dependency>
    <groupId>hu.blackbelt.judo</groupId>
    <artifactId>judo-model-cli</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

### Standalone JAR

Build the standalone JAR:

```bash
cd models/model-cli
mvn clean package
```

The shaded JAR will be at `target/judo-model-cli-*-standalone.jar`

## Usage

### Command Overview

```bash
judo-model-cli --help

# Available commands:
#   query    - Query models using simple syntax
#   graphql  - Execute GraphQL queries
#   create   - Create a new ESM element
#   update   - Update an existing ESM element
#   delete   - Delete an ESM element
#   help     - Display help information
```

### Simple Query Syntax

Query models using the format: `model:package:Type --select fields --where filters`

```bash
# Query ESM entities
judo-model-cli query esm:structure:EntityType --select fqn,name,createable

# Query with filter
judo-model-cli query esm:structure:EntityType --select fqn,name --where name=Address

# Query PSM (if built)
judo-model-cli query psm:structure:EntityType --select fqn,name

# Query RDBMS tables (if built)
judo-model-cli query rdbms:rdbms:RdbmsTable --select fqn,sqlName

# Count results only
judo-model-cli query esm:structure:EntityType --count
```

### GraphQL Interface

Execute GraphQL queries against all loaded models:

```bash
# Query ESM entities (default model)
judo-model-cli graphql "{ entities { fqn name createable } }"

# Query specific model with nested selection
judo-model-cli graphql "{ psm { entities { fqn name } } }"
judo-model-cli graphql "{ rdbms { tables { fqn sqlName } } }"
judo-model-cli graphql "{ ui { pages { fqn name } } }"

# Resolve by FQN
judo-model-cli graphql "{ resolve(fqn: \"demo::types::Person\") { fqn type attributes } }"

# List available models
judo-model-cli graphql "{ _models }"

# Introspection
judo-model-cli graphql --introspect

# From file
judo-model-cli graphql --file query.graphql

# With variables
judo-model-cli graphql --file query.graphql --variables '{"name": "Person"}'
```

#### GraphQL Mutations (ESM only)

```bash
# Create
judo-model-cli graphql "mutation { create(type: \"EntityType\", input: {name: \"Person\", namespace: \"demo::types\"}) { fqn } }"

# Update
judo-model-cli graphql "mutation { update(fqn: \"demo::types::Person\", input: {name: \"User\"}) { fqn } }"

# Delete
judo-model-cli graphql "mutation { delete(fqn: \"demo::types::Person\") { success message } }"
```

### ESM CRUD Commands

Convenience commands for common ESM operations:

```bash
# Create entity
judo-model-cli create --type EntityType --name Person --namespace demo::types
judo-model-cli create --type EntityType --name Address --namespace demo::types --set createable=true

# Update by FQN
judo-model-cli update --fqn "demo::types::Person" --set name=User
judo-model-cli update --fqn "demo::types::Person" --set createable=true,updateable=true

# Delete by FQN
judo-model-cli delete --fqn "demo::types::Person"
judo-model-cli delete --fqn "demo::types::Person" --force  # Delete even if referenced
```

### Common Options

```bash
# Enable verbose logging
judo-model-cli -v query esm:structure:EntityType

# Specify model path
judo-model-cli --model-path ./custom/model/path query ...

# Dry run (don't actually modify)
judo-model-cli create --type EntityType --name Test --namespace demo --dry-run

# Quiet mode (minimal output)
judo-model-cli delete --fqn "demo::Test" --quiet
```

## Model Loading

### Default Paths

- **Generated models**: `./application/model/target/generated-resources/model`
- **ESM source**: Auto-discovered from `./model/*.model`

### Model Availability

| Model | When Available |
|-------|----------------|
| ESM | Always (source model) |
| PSM | After `./judo.sh build-model` |
| ASM | After `./judo.sh build-model` |
| RDBMS | After `./judo.sh build-model` |
| UI | After `./judo.sh build-model` |

When querying a non-ESM model that's not available:

```
Error: PSM model not found. Please save your ESM model and run './judo.sh build-model' to generate derived models.
```

## Architecture

### Module Structure

```
judo-model-cli/
├── pom.xml
└── src/main/java/hu/blackbelt/judo/cli/
    ├── JudoModelCommand.java        # Main Picocli entry point
    ├── commands/
    │   ├── QueryCommand.java        # Simple query syntax
    │   ├── GraphqlCommand.java      # GraphQL interface
    │   ├── CreateCommand.java       # ESM create
    │   ├── UpdateCommand.java       # ESM update
    │   └── DeleteCommand.java       # ESM delete
    ├── mixins/
    │   └── LoggingMixin.java        # Verbose logging support
    ├── util/
    │   └── SessionMetadata.java     # Session file POJO
    ├── resolver/
    │   ├── FqnResolver.java         # FQN resolution interface
    │   └── FqnResolverRegistry.java # Registry for model resolvers
    ├── validation/
    │   ├── Validator.java           # Validation interface
    │   ├── ValidatorRegistry.java   # Registry for validators
    │   └── ModelValidationException.java
    ├── query/
    │   ├── SimpleQueryParser.java   # Parse query syntax
    │   └── QueryExecutor.java       # Execute queries
    └── graphql/
        ├── CrossModelSchema.java    # GraphQL schema builder
        └── EsmMutations.java        # ESM CRUD mutations
```

### Key Design Decisions

1. **ESM-Centric**: Only ESM supports CRUD; other models are read-only
2. **FQN-Only Interface**: Users never see xmi:id or XML internals
3. **Dual Interface**: Simple queries for quick lookups, GraphQL for complex operations
4. **JSON Output**: All output is JSON for easy parsing by tools and AI agents

## Implementing FqnResolvers

Each model type needs a manually implemented `FqnResolver`:

```java
public class EsmFqnResolver implements FqnResolver {
    private ResourceSet resourceSet;
    
    @Override
    public void bind(ResourceSet resourceSet) {
        this.resourceSet = resourceSet;
    }
    
    @Override
    public Optional<EObject> resolve(String fqn) {
        // Use EsmUtils.getNamespaceElementFQName() and similar
        // to resolve FQNs to EObjects
    }
    
    @Override
    public Optional<String> getFqn(EObject eObject) {
        // Use generated runtime code to compute FQN
    }
    
    @Override
    public Stream<String> getFqnCollection() {
        // Return stream of all FQNs in the model
    }
    
    @Override
    public String getModelType() {
        return "esm";
    }
    
    @Override
    public boolean isBound() {
        return resourceSet != null;
    }
    
    @Override
    public void unbind() {
        resourceSet = null;
    }
}
```

## Implementing Validator Adapters

Wrap existing validators with the common `Validator` interface:

```java
public class EsmValidatorAdapter implements Validator {
    private final EsmValidator delegate = new EsmValidator();
    
    @Override
    public void validate(Logger logger, Object model) throws ModelValidationException {
        try {
            delegate.validateEsm(logger, (EsmModel) model);
        } catch (Exception e) {
            throw new ModelValidationException("esm", e.getMessage(), e);
        }
    }
    
    @Override
    public String getModelType() {
        return "esm";
    }
}
```

## Dependencies

- Picocli 4.7.5 - CLI framework
- Jackson 2.15.3 - JSON processing
- GraphQL Java 21.3 - GraphQL execution
- SLF4J 2.0.9 + Logback 1.4.11 - Logging
- EMF 2.35.0 - Eclipse Modeling Framework

## License

See LICENSE.txt in the project root.