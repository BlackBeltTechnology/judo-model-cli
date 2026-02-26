# Project Context

## Purpose

JUDO Model CLI is a command-line interface for querying, modifying, and transforming JUDO models. It provides:

- **GraphQL Queries** - Query any JUDO model (ESM, PSM, ASM, RDBMS, UI) using a unified GraphQL API
- **Model Mutations** - Create, update, and delete ESM elements with validation and dry-run support
- **Model Transformations** - Run the full transformation pipeline (ESM → PSM → ASM → RDBMS → Liquibase)
- **Cross-Model Tracing** - Trace elements across model transformation stages
- **Server Architecture** - Eager socket startup with lazy model loading for fast response times
- **Pattern Filtering** - Rich string filtering with regex, endsWith, case-insensitive variants
- **Nested Queries** - Navigate containment hierarchies and filter by referenced object fields

The CLI enables developers and AI agents to programmatically interact with JUDO metamodels for code generation, model validation, and automated transformations.

## Tech Stack

### Core Technologies
- **Java 21** - Primary language (LTS release, required)
- **Maven 3.9+** - Build system with CI-friendly versioning (`${revision}`)
- **Picocli 4.7** - CLI framework with annotation-based command definitions
- **GraphQL Java 22** - GraphQL execution engine for model queries

### Model Framework
- **Eclipse EMF 2.36** - Eclipse Modeling Framework for metamodel handling
- **EMF Ecore** - Core metamodel representation
- **EMF XMI** - XML Metadata Interchange for model serialization

### Processing & Utilities
- **Jackson 2.17** - JSON processing for command I/O
- **SLF4J 2.0 / Logback 1.5** - Logging abstraction and implementation
- **Guava** - Google core libraries (caching, utilities)

### Build & Quality
- **Maven Shade Plugin** - Creates standalone fat JAR
- **JaCoCo** - Code coverage
- **SonarQube** - Code quality analysis

## Project Conventions

### Code Style
- **Package structure**: `hu.blackbelt.judo.cli` as root
  - `commands/` - Picocli command implementations
  - `server/` - Server process management
  - `graphql/` - GraphQL schema and execution
  - `util/` - Shared utilities
- **Naming**: Standard Java conventions (camelCase methods, PascalCase classes)
- **Commands**: Each command is a separate class annotated with `@Command`
- **Encoding**: UTF-8 for all source files
- **Line endings**: Unix-style (LF)

### Architecture Patterns
- **Client-Server Pattern**: Thin CLI client (`JudoModelClient`) forwards commands to persistent server (`JudoModelServer`)
- **Eager Socket, Lazy Models**: Server opens socket immediately, loads models in background; commands wait on `CountDownLatch`
- **Connection Retry**: Client retries on connection failure (handles server restart race conditions)
- **GraphQL Schema Generation**: EMF metamodels are dynamically converted to GraphQL schemas (`GenericModelSchema`)
- **Cross-Model Registry**: `ModelSchemaRegistry` manages per-model GraphQL schemas with lazy loading
- **Session Management**: `ServerManager` handles model sessions with PID-aware cleanup
- **File Watching**: `FileWatcher` monitors model files for external changes

### Testing Strategy
- Tests should use Maven Surefire plugin (configured)
- Test directory: `src/test/java/`
- JVM args for tests include EMF module access flags
- Coverage tracked via JaCoCo

### Git Workflow
- **Branch naming**: `feature/JNG-<ticket>_<description>` (e.g., `feature/JNG-6354_CliUpdates`)
- **Commit format**: Conventional commits with ticket prefix
  - `JNG-<ticket> <type>: <description>`
  - Types: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`
- **Main branches**: `develop` (integration), `master` (releases)
- **PR targets**: Feature branches merge to `develop`

## Domain Context

### JUDO Model Types
JUDO uses a multi-layer metamodel architecture:

| Model | Purpose | File Extension |
|-------|---------|----------------|
| **ESM** | Editor Specific Model - source domain model | `.model` |
| **PSM** | Platform Specific Model - platform-agnostic | `-psm.model` |
| **ASM** | Architecture Specific Model - Java-ready | `-asm.model` |
| **RDBMS** | Relational Database Model - SQL schema | `-rdbms_<dialect>.model` |
| **UI** | User Interface Model - frontend screens | `-ui.model` |

### Transformation Pipeline
```
ESM → PSM → ASM → RDBMS → Liquibase (SQL migrations)
              ↓
             UI
```

### Model Discovery
The CLI uses **source ESM path** (`-m`) to auto-discover derived models:
```
project/
├── model/project.model              ← ESM (source, pass to -m)
└── application/model/target/generated-resources/model/
    ├── project-psm.model            ← Auto-discovered
    ├── project-asm.model
    ├── project-rdbms_postgresql.model
    └── project-ui.model
```

### Key Concepts
- **FQN (Fully Qualified Name)**: Element identifier like `demo::entities::Customer`
- **Namespace**: Hierarchical organization (e.g., `demo::entities`)
- **XMI ID**: Internal EMF identifier for cross-model tracing
- **Dirty State**: In-memory modifications not yet saved to file

### GraphQL Query Features
- **String Filters**: `eq`, `contains`, `startsWith`, `endsWith`, `regex` + case-insensitive variants (`icontains`, etc.)
- **Containment Navigation**: Query nested elements via containment references (e.g., `entitytypes { attributes { name } }`)
- **Reference Chaining**: Navigate non-containment references (e.g., `datamembers { dataType { name } }`)
- **Nested Filtering**: Filter by referenced object fields (e.g., `where: { dataType: { name: { eq: "String" } } }`)
- **Transformation Tracing**: `trace { forward(...) { derivedElements { element { fqn _type modelType } } } }`

## Important Constraints

### Technical Constraints
- **Java 21 required**: Uses modern Java features and APIs
- **EMF Runtime**: Depends on Eclipse EMF for all model operations
- **Single-model sessions**: One model path per CLI invocation
- **Server process**: Long-running server holds model state; cold starts ~2s (ESM), derived models load on-demand

### Build Constraints
- **SNAPSHOT versions**: JUDO dependencies use timestamped snapshots
- **Module access**: Requires JVM `--add-opens` flags for EMF reflection
- **Fat JAR**: Standalone JAR (`-standalone` classifier) bundles all dependencies

### Operational Constraints
- **Session state**: Changes are held in memory until `save` command
- **File watching**: External model changes trigger reload (may lose unsaved changes)
- **Server lifecycle**: Must explicitly stop server or changes may be lost

## External Dependencies

### JUDO Ecosystem - Critical Dependencies

#### judo-cli-api (../../models/judo-cli-api)
**The bridge module that connects CLI to metamodels.** This is a critical dependency that defines:
- **FqnResolver** - Interface for resolving elements by Fully Qualified Name
- **ModelValidator** - Interface for invoking Epsilon (EVL) or Zeta (Java) validators
- **ValidationType** - Enum for selecting validation engine (EPSILON, ZETA, BOTH)

Without judo-cli-api, the CLI cannot interact with metamodels. It breaks circular dependencies:
```
judo-model-cli → judo-cli-api ← judo-meta-* (implements interfaces)
```

#### JUDO Metamodels (../../models/judo-meta-*)
Each metamodel implements judo-cli-api interfaces:

| Module | Path | Implements |
|--------|------|------------|
| **judo-meta-esm** | `../../models/judo-meta-esm` | `EsmFqnResolverImpl`, `EsmValidatorImpl` |
| **judo-meta-psm** | `../../models/judo-meta-psm` | `PsmFqnResolverImpl`, `PsmValidatorImpl` |
| **judo-meta-asm** | `../../models/judo-meta-asm` | `AsmFqnResolverImpl`, `AsmValidatorImpl` |
| **judo-meta-rdbms** | `../../models/judo-meta-rdbms` | `RdbmsFqnResolverImpl`, `RdbmsValidatorImpl` |
| **judo-meta-ui** | `../../models/judo-meta-ui` | `UiFqnResolverImpl`, `UiValidatorImpl` |

#### judo-tatami-workflow
Model transformation pipeline execution (ESM → PSM → ASM → RDBMS → Liquibase).

### Distribution
- **Nexus Repository**: https://nexus.judo.technology/repository/maven-judong-snapshots/
- **Maven Central**: Release artifacts via Sonatype OSSRH

### CI/CD
- **GitHub Actions**: Build, test, deploy workflows
- **SonarQube**: Code quality analysis (configured but optional)

### Related Projects (Local Paths)
- `../../models/judo-cli-api` - CLI API interfaces (critical)
- `../../models/judo-meta-esm` - ESM metamodel
- `../../models/judo-meta-psm` - PSM metamodel
- `../../models/judo-meta-asm` - ASM metamodel
- `../../models/judo-meta-rdbms` - RDBMS metamodel
- `../../models/judo-meta-ui` - UI metamodel
- `../` - judo-tatami parent project with transformations
