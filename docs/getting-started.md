# Getting Started with JUDO Model CLI

**Navigation**: [Documentation Hub](index.md) > Getting Started

This guide will help you install the JUDO Model CLI and run your first commands in under 10 minutes.

## Prerequisites

- Java 21 JDK (Zulu, Temurin, or Oracle)
- Maven 3.8+ (for building from source)
- A JUDO project with built models

### Verify Java Installation

```bash
java -version
# Expected: openjdk version "21.x.x" or higher

javac -version
# Expected: javac 21.x.x or higher
```

## Installation

### Option 1: Build from Source (Recommended)

```bash
# Clone repository
git clone https://github.com/BlackBeltTechnology/judo-tatami.git
cd judo-tatami/judo-cli

# Build with Maven
mvn clean install

# The standalone JAR is created at:
# target/judo-cli-1.1.0-SNAPSHOT-standalone.jar
```

### Option 2: Maven Dependency

If integrating into a Maven project:

```xml
<dependency>
    <groupId>hu.blackbelt.judo.tatami</groupId>
    <artifactId>judo-cli</artifactId>
    <version>1.1.0-SNAPSHOT</version>
    <classifier>standalone</classifier>
</dependency>
```

### Setting Up an Alias

For convenience, create a shell alias:

```bash
# Add to ~/.bashrc or ~/.zshrc
alias judo-cli='java -jar /path/to/judo-cli-1.1.0-SNAPSHOT-standalone.jar'

# Reload shell
source ~/.bashrc
```

## Your First Commands

Let's run through the basic CLI operations using a sample JUDO project.

### Step 1: Verify Installation

```bash
judo-cli --version
# Expected: judo-model-cli version 1.1.0-SNAPSHOT
```

### Step 2: Get Help

```bash
judo-cli --help
```

Output:
```
Usage: judo-model-cli [-hqvV] [--db=<dbProvider>]
                      [--idle-timeout=<idleTimeoutMinutes>] [-m=<modelPath>]
                      [COMMAND]
JUDO Model CLI - query and modify JUDO models
      --db=<dbProvider>   Database provider for RDBMS model (e.g., postgresql,
                            hsqldb)
  -h, --help              Show this help message and exit.
      --idle-timeout=<idleTimeoutMinutes>
                          Server idle timeout in minutes (0 = disabled,
                            default: 15)
  -m, --model-path=<modelPath>
                          Path to model file or directory (auto-discovers if
                            not specified)
  -q, --quiet             Only warnings and errors in the log (logs go to stderr)
  -v, --verbose           DEBUG log lines from the CLI, libraries stay at INFO (logs go to stderr; may follow the command)
  -V, --version           Print version information and exit.
```

### Step 3: Query Your Model

**Important**: Use the **source ESM model** path, not the generated ESM path:

```bash
# Correct: Use source model
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'

# Output:
{
  "data" : {
    "_models" : [
      {"name": "asm"},
      {"name": "esm"},
      {"name": "psm"},
      {"name": "rdbms"},
      {"name": "ui"}
    ]
  }
}
```

### Step 4: Explore Available Types

```bash
# Count entity types in ESM
judo-cli -m ~/myproject/model/myproject.model graphql '{ esm { count(type: "EntityType") } }'

# Output:
{
  "data" : {
    "esm" : {
      "count" : 72
    }
  }
}
```

### Step 5: List Entity Types

```bash
# List first 5 entity types with details
judo-cli -m ~/myproject/model/myproject.model graphql '{
  esm {
    entitytypes(limit: 5) {
      items { fqn name createable updateable }
      totalCount
    }
  }
}'
```

### Step 6: Use Simple Query Syntax

For quick queries, use the `query` command:

```bash
# List all entity types
judo-cli -m ~/myproject/model/myproject.model query esm EntityType --select fqn,name

# Filter by name
judo-cli -m ~/myproject/model/myproject.model query esm EntityType --where name=Person

# Limit results
judo-cli -m ~/myproject/model/myproject.model query esm EntityType --limit 10
```

## Creating Your First Element

Let's create a new entity type:

### Step 1: Create Element (Dry-Run)

First, validate the operation without making changes:

```bash
judo-cli -m ~/myproject/model/myproject.model create \
  -t EntityType \
  --ns demo::entities \
  -n TestCustomer \
  --dry-run
```

### Step 2: Create Element (For Real)

If validation passes, create the element:

```bash
judo-cli -m ~/myproject/model/myproject.model create \
  -t EntityType \
  --ns demo::entities \
  -n TestCustomer \
  --set createable=true
```

### Step 3: Verify Creation

```bash
judo-cli -m ~/myproject/model/myproject.model graphql '{
  esm {
    list(type: "EntityType", filter: "name=TestCustomer") {
      fqn name createable
    }
  }
}'
```

### Step 4: Discard Changes

Since this was a test, discard the changes:

```bash
judo-cli -m ~/myproject/model/myproject.model discard --force
```

## Running Transformations

Transform your ESM model through the full pipeline:

### Full Transformation

```bash
judo-cli -m ~/myproject/model/myproject.model transform
```

### Skip Specific Steps

```bash
# Skip database-related transformations
judo-cli -m ~/myproject/model/myproject.model transform --skip rdbms,keycloak,liquibase
```

### Custom Output Directory

```bash
judo-cli -m ~/myproject/model/myproject.model transform -o /tmp/generated-models
```

## Understanding the Server Architecture

The CLI uses a **client-server architecture** for fast response times:

1. **First command**: Starts the server process (~0.5 seconds for ESM)
2. **Subsequent commands**: Instant response (~0.1 seconds)

The server automatically shuts down after 15 minutes of inactivity.

### Check Server Status

```bash
judo-cli -m ~/myproject/model/myproject.model server status
```

### Stop Server Manually

```bash
judo-cli -m ~/myproject/model/myproject.model server stop --force
```

## Quick Reference

| Task | Command |
|------|---------|
| List models | `graphql '{ _models { name } }'` |
| Count entities | `graphql '{ esm { count(type: "EntityType") } }'` |
| Simple query | `query esm EntityType --select fqn,name` |
| Create element | `create -t EntityType --ns demo -n MyEntity` |
| Update element | `update demo::MyEntity --set createable=true` |
| Delete element | `delete demo::MyEntity` |
| Save changes | `save` |
| Discard changes | `discard --force` |
| Reload all models | `discard --force --all` |
| Transform | `transform` |
| Server status | `server status` |
| Stop server | `server stop --force` |

## Next Steps

Now that you have the basics working, explore:

- **[Core Concepts](user-guide/core-concepts.md)** - Deep dive into architecture and model discovery
- **[GraphQL Queries](user-guide/graphql-queries.md)** - Advanced query patterns
- **[Command Reference](commands/graphql.md)** - Complete command documentation
- **[Examples](examples/basic-queries.md)** - More practical examples

## Troubleshooting

**Problem**: No models found

**Solution**: Ensure derived models are built:
```bash
# Build your JUDO project first
cd ~/myproject && mvn clean install
```

**Problem**: Commands hang

**Solution**: Force restart the server:
```bash
judo-cli -m ~/myproject/model/myproject.model server stop --force
rm -rf ~/.judo/sessions/*
```

**Problem**: Permission denied

**Solution**: Ensure the JAR is readable:
```bash
chmod +r /path/to/judo-cli-*.jar
```

---

**Previous**: [Documentation Hub](index.md) | **Next**: [Core Concepts](user-guide/core-concepts.md)
