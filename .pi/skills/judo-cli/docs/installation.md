# Installation Guide

**Navigation**: [Documentation Hub](index.md) > Installation

This guide covers all installation methods for the JUDO Model CLI.

## Prerequisites

### Required Software

| Software | Version | Purpose |
|----------|---------|---------|
| Java JDK | 21+ | Runtime environment |
| Maven | 3.8+ | Building from source |

### Verify Java Installation

```bash
java -version
# Expected: openjdk version "21.x.x" or higher

javac -version
# Expected: javac 21.x.x or higher
```

### Environment Variables

Ensure `JAVA_HOME` is set correctly:

```bash
# Check JAVA_HOME
echo $JAVA_HOME

# Set if not configured (adjust path for your system)
export JAVA_HOME=/path/to/jdk-21

# Add to ~/.bashrc or ~/.zshrc for persistence
echo 'export JAVA_HOME=/path/to/jdk-21' >> ~/.bashrc
```

## Installation Methods

### Method 1: Build from Source (Recommended)

This is the recommended method for development environments.

#### Step 1: Clone the Repository

```bash
git clone https://github.com/BlackBeltTechnology/judo-tatami.git
cd judo-tatami
```

#### Step 2: Build Dependencies

The CLI depends on JUDO metamodels with CLI support. Build them first:

```bash
# Build metamodels (if using SNAPSHOT versions)
cd ../judo-meta-esm && mvn clean install -DskipTests
cd ../judo-meta-psm && mvn clean install -DskipTests
cd ../judo-meta-asm && mvn clean install -DskipTests
cd ../judo-meta-rdbms && mvn clean install -DskipTests
cd ../judo-meta-ui && mvn clean install -DskipTests

# Build CLI API
cd ../judo-model-cli/api && mvn clean install -DskipTests
```

#### Step 3: Build the CLI

```bash
cd judo-tatami/judo-cli
mvn clean install
```

#### Step 4: Verify Installation

```bash
java -jar target/judo-cli-1.1.0-SNAPSHOT-standalone.jar --version
# Expected: 1.0.0
```

### Method 2: Download Pre-built JAR

If a release is available:

```bash
# Download from releases (URL may vary)
curl -L -o judo-cli.jar https://github.com/BlackBeltTechnology/judo-tatami/releases/download/v1.1.0/judo-cli-1.1.0-standalone.jar

# Verify
java -jar judo-cli.jar --version
```

### Method 3: Maven Dependency

For integration into Maven projects:

```xml
<dependency>
    <groupId>hu.blackbelt.judo.tatami</groupId>
    <artifactId>judo-cli</artifactId>
    <version>1.1.0-SNAPSHOT</version>
    <classifier>standalone</classifier>
</dependency>
```

## Configuration

### Setting Up an Alias

For convenience, create a shell alias:

```bash
# Add to ~/.bashrc or ~/.zshrc
alias judo-cli='java -jar /path/to/judo-cli-1.1.0-SNAPSHOT-standalone.jar'

# Reload shell configuration
source ~/.bashrc
```

### Creating a Wrapper Script

For more complex setups, create a wrapper script:

```bash
#!/bin/bash
# File: /usr/local/bin/judo-cli

JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21}
CLI_JAR=/opt/judo/judo-cli-1.1.0-SNAPSHOT-standalone.jar

exec "$JAVA_HOME/bin/java" -jar "$CLI_JAR" "$@"
```

Make it executable:

```bash
chmod +x /usr/local/bin/judo-cli
```

## Project Setup

### Standard Project Layout

The CLI expects a standard JUDO project layout:

```
myproject/
├── model/
│   └── myproject.model          # Source ESM model
├── application/
│   └── model/
│       └── target/
│           └── generated-resources/
│               └── model/
│                   ├── myproject-esm.model
│                   ├── myproject-psm.model
│                   ├── myproject-asm.model
│                   ├── myproject-rdbms_postgresql.model
│                   └── myproject-ui.model
```

### Model Path Configuration

The CLI uses the **source ESM model** path to discover the project:

```bash
# Correct: Use source model
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'

# Incorrect: Don't use generated ESM
# judo-cli -m ~/myproject/application/model/target/.../myproject-esm.model
```

**Why use the source model?**
- The source model is the authoritative version
- Generated models may be overwritten during builds
- Project root is derived from source model path
- Dirty state is tracked relative to source model

### Derived Model Discovery

From the source model path (`model/myproject.model`), each derived model (`*-psm.model`,
`*-asm.model`, `*-rdbms_<dialect>.model`, `*-ui.model`) is loaded on first use from the first
directory that has one:

1. the directory given by `transform --load` or `discard --derived --force --from <dir>`
2. `application/model/target/generated-resources/model/` (Maven build)
3. `application/model/target/cli-generated/` (`transform` output)

UI is looked for in `application/frontend-react/model/` first. A missing model is an error that
lists the directories searched.

### Database Dialect

Specify the database dialect for RDBMS model loading:

```bash
# PostgreSQL (default)
judo-cli -m model.model --db postgresql graphql '{ rdbms { count(type: "RdbmsTable") } }'

# HSQLDB
judo-cli -m model.model --db hsqldb graphql '{ rdbms { count(type: "RdbmsTable") } }'
```

## Verification

### Test Basic Functionality

```bash
# 1. Check version
judo-cli --version

# 2. View help
judo-cli --help

# 3. Query a model (replace with your model path)
judo-cli -m ~/myproject/model/myproject.model graphql '{ _models { name } }'

# Expected output:
# {
#   "data" : {
#     "_models" : [{"name": "asm"}, {"name": "esm"}, {"name": "psm"}, {"name": "rdbms"}, {"name": "ui"}]
#   }
# }
```

### Verify All Models Load

```bash
judo-cli -m ~/myproject/model/myproject.model graphql '{
  esm { count(type: "EntityType") }
  psm { count(type: "EntityType") }
  asm { count(type: "EClass") }
  rdbms { count(type: "RdbmsTable") }
  ui { count(type: "PageDefinition") }
}'
```

## Upgrading

### From Previous Versions

1. Stop any running servers:
   ```bash
   judo-cli -m model.model server stop --force
   ```

2. Clear session data:
   ```bash
   rm -rf ~/.judo/sessions/*
   ```

3. Replace the JAR file with the new version

4. Rebuild if using SNAPSHOT versions:
   ```bash
   mvn clean install
   ```

## Uninstallation

```bash
# Remove JAR file
rm /path/to/judo-cli-*.jar

# Remove session data
rm -rf ~/.judo/

# Remove alias (edit ~/.bashrc or ~/.zshrc)
# Remove the line: alias judo-cli='...'
```

## Next Steps

- [Usage Guide](usage.md) - Learn how to use the CLI
- [Command Reference](commands.md) - Detailed command documentation
- [Troubleshooting](troubleshooting.md) - Solve common issues
