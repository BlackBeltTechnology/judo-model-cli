# Proposal: Add Mermaid Diagram Output Format

## Change ID
`add-mermaid-output`

## Summary
Add a hidden `--mermaid` flag to the CLI that transforms model element output into Mermaid diagram syntax, enabling visual representation of model structures without modifying the documented API.

## Problem Statement

Currently, the CLI outputs all model queries as JSON (for GraphQL formatting). While JSON is excellent for programmatic consumption, it lacks visual clarity for understanding model relationships at a glance. Users who want to:

1. Generate visual documentation of their models
2. Pipe diagram output to log files for CI/CD visualization
3. Quickly understand entity relationships, inheritance hierarchies, or data flows

...must manually convert JSON output to diagram formats.

## Proposed Solution

Add a hidden `--mermaid` global flag that:

1. **Replaces** standard JSON output with Mermaid diagram syntax
2. **Does not appear** in `--help` output (hidden option)
3. **Applies to any command** that returns model elements (queries, mutations with `element` return)
4. **Uses a pluggable `toMermaid()` method** to convert model elements to Mermaid format

### Example Usage

```bash
# Standard query command (JSON output)
judo query esm EntityType --select fqn,name

# Query command with Mermaid output
judo query esm EntityType --select fqn,name --mermaid

# GraphQL query with Mermaid output
judo graphql '{ esm { entitytypes { items { fqn name attributes { items { name dataType { name } } } } } } }' --mermaid

# GraphQL mutation with element return as Mermaid
judo graphql 'mutation { create(input: { entityType: { namespace: "demo::entities", name: "NewEntity" } }) { success element { fqn name _type } } }' --mermaid

# Piping to log file
judo query esm EntityType --mermaid >> model-diagrams.log
judo graphql '{ esm { entitytypes { items { fqn } } } }' --mermaid >> model-diagrams.log
```

### Output Format with Marker

When `--mermaid` is enabled, output includes a clear marker before the Mermaid diagram:

```
[INFO] Loading model...
[INFO] Executing query...
[INFO] Mermaid diagram:
classDiagram
    class Customer {
        +String name
        +String email
    }
```

### Extracting Mermaid with Bash

Use `sed` or `awk` to extract only the Mermaid portion:

```bash
# Extract Mermaid diagram using sed (everything after marker)
judo query esm EntityType --mermaid 2>&1 | sed -n '/Mermaid diagram:/,$p' | tail -n +2 >> diagrams.md

# Or use awk
judo query esm EntityType --mermaid 2>&1 | awk '/Mermaid diagram:/{found=1; next} found' >> diagrams.md

# With --quiet flag, only the Mermaid output (no logs to filter)
judo query esm EntityType --mermaid -q >> diagrams.md
```

This enables hooks and CI/CD pipelines to capture Mermaid diagrams from any command output without re-running commands.

### Example Output

For a query returning EntityType elements:

```mermaid
classDiagram
    class Customer {
        +String name
        +String email
        +Integer age
    }
    class Order {
        +DateTime createdAt
        +Decimal total
    }
    Customer "1" --> "*" Order : orders
```

## Scope

**In Scope:**
- Add hidden `--mermaid` global flag to `JudoModelServer`
- Create `MermaidFormatter` utility class with single `toMermaid(String jsonOutput)` method
- **Unified classDiagram for ALL models** (ESM, PSM, ASM, RDBMS, UI) for simplicity
- Support `--mermaid` flag on all output-producing commands:
  - `query` command - simple query syntax
  - `graphql` command - raw GraphQL queries
  - `graphql` command - GraphQL mutations with `element` return
  - `create` command - mutation with `element` return
  - `update` command - mutation with `element` return
- Output clear marker (`[INFO] Mermaid diagram:`) before Mermaid content:
  - Enables extraction via `sed`/`awk` without re-running commands
  - Hooks can parse command output to capture diagrams
- Single method approach - one `toMermaid()` call appended to output
- Reference handling:
  - Simple reference → connection arrow to stub class
  - Reference with queried attributes → stub class populated with those attributes
  - Only show fields that were in the query (not the full model)
- Apply to mutation `element` field returns (via both `graphql` and dedicated mutation commands)

**Out of Scope:**
- Interactive diagram rendering (CLI outputs text only)
- Mermaid sequence diagrams (complex behavioral modeling)
- Mermaid flowcharts (transformation pipelines - future enhancement)
- Full JUDO model-to-Mermaid specification (initial version covers common use cases)

## Files Affected

1. `src/main/java/hu/blackbelt/judo/cli/JudoModelServer.java` - Add `--mermaid` hidden flag
2. `src/main/java/hu/blackbelt/judo/cli/util/MermaidFormatter.java` - **NEW** - Mermaid conversion logic
3. `src/main/java/hu/blackbelt/judo/cli/commands/QueryCommand.java` - Format output if `--mermaid` active
4. `src/main/java/hu/blackbelt/judo/cli/commands/GraphqlCommand.java` - Format output if `--mermaid` active
5. `src/main/java/hu/blackbelt/judo/cli/commands/CreateCommand.java` - Format `element` output if `--mermaid` active
6. `src/main/java/hu/blackbelt/judo/cli/commands/UpdateCommand.java` - Format `element` output if `--mermaid` active

## Design Considerations

### Option A: Post-Processing JSON (Recommended)
Parse JSON output from GraphQL execution, detect element types via `_type` field, and generate appropriate Mermaid syntax.

**Pros:**
- Minimal schema changes
- Works with existing query infrastructure
- Easy to extend for new element types

**Cons:**
- Requires JSON → Mermaid mapping logic
- Some structural information may be lost in JSON

### Option B: Direct EMF-to-Mermaid Conversion
Access EObjects directly and generate Mermaid from EMF structure.

**Pros:**
- Full access to EMF metadata
- More precise type information

**Cons:**
- Requires significant refactoring of output path
- Duplicates GraphQL data fetching logic

### Recommendation
Start with **Option A** (post-processing JSON) for simplicity. The JSON output already contains `_type` for element classification and all fields needed for basic Mermaid diagrams.

## Mermaid Diagram Type Mapping

**All models use `classDiagram` for simplicity and consistency.**

| Model | Elements | Representation |
|-------|----------|----------------|
| ESM | EntityType, DataMember, Relations | Classes with `+Type field` attributes, `"1" --> "*"` relations |
| PSM | EntityType, Attribute, AssociationEnd | Classes with attributes, association arrows with cardinality |
| ASM | EClass, EAttribute, EReference | Classes with attributes (names kept as-is), reference arrows |
| RDBMS | RdbmsTable, fields, ForeignKey | Classes with `+sqlType sqlName` fields, FK arrows to referenced tables |
| UI | PageDefinition, PageContainer, Action | Classes with actions as methods (`+Back()`, `+Create()`), container arrows |

### Cardinality Format
Use Mermaid's standard format: `"1" --> "*"` or `"0..1" --> "0..*"`

### Reference Handling
- **Simple reference** (no nested attributes): Arrow to stub class with just name
- **Reference with queried fields**: Stub class populated with queried attributes only

## Hidden Flag Implementation

Using Picocli's `hidden = true`:

```java
@Option(
    names = { "--mermaid" },
    scope = ScopeType.INHERIT,
    hidden = true,  // Does not show in --help
    description = "Output as Mermaid diagram syntax"
)
boolean mermaid;
```

## Validation Goal

After implementation, verify:
1. `judo query esm EntityType --mermaid` produces valid Mermaid classDiagram
2. `judo graphql '{ esm { entitytypes { items { fqn name } } } }' --mermaid` produces valid Mermaid classDiagram
3. `judo --help` does NOT show `--mermaid` option
4. `judo query rdbms RdbmsTable --mermaid` produces valid Mermaid classDiagram (unified approach)
5. `judo query asm EClass --mermaid` produces classDiagram with element names as-is
6. `judo query ui PageDefinition --mermaid` produces classDiagram with actions as methods
7. `judo graphql 'mutation { create(...) { element { ... } } }' --mermaid` formats element as Mermaid
8. Dedicated mutation commands (`create`, `update`) with `element` field respect `--mermaid`
9. Output includes `[INFO] Mermaid diagram:` marker before Mermaid content
10. Mermaid can be extracted with `sed`/`awk` from command output
11. With `--quiet`, only Mermaid diagram is output (no marker needed)
12. References create stub classes; queried reference attributes populate the stub

## Related

- Current output pattern: `spec.commandLine().getOut().println(result)` in commands
- Depends on: `add-mutation-element-return` (for mutation element formatting)
- Global flag pattern: `JudoModelServer.java:144-156` (verbose/quiet flags)
