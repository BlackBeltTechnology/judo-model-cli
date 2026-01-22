# Design: Mermaid Output Format

## Context

The JUDO Model CLI currently outputs all query results as JSON. This change adds an alternative Mermaid diagram output format as a hidden feature for power users and CI/CD pipelines.

### Stakeholders
- Developers wanting visual model documentation
- CI/CD pipelines generating model diagrams
- AI agents that benefit from visual representations

### Constraints
- Must not affect standard JSON output when `--mermaid` is not specified
- Must not appear in `--help` (hidden feature)
- Must work with piping (`--quiet` mode compatibility)
- Must handle all model types (ESM, PSM, ASM, RDBMS, UI)

## Goals / Non-Goals

### Goals
- Add hidden `--mermaid` global flag
- Convert model element JSON to Mermaid syntax
- **Unified `classDiagram` for ALL models** (ESM, PSM, ASM, RDBMS, UI) for simplicity
- **Single method approach** - one `toMermaid()` call appended to output
- Output clear marker (`[INFO] Mermaid diagram:`) before Mermaid content
- Enable hooks to extract Mermaid from command output via `sed`/`awk`
- Maintain backward compatibility (no changes to default behavior)

### Non-Goals
- Full Mermaid specification coverage
- Interactive diagram rendering
- Diagram customization options (colors, themes)
- Complex relationship visualization (bidirectional mappings)
- Multiple diagram types (erDiagram, flowchart, etc.) - all use classDiagram

## Decisions

### Decision 1: Post-Processing JSON Approach
**What:** Parse JSON output from GraphQL, detect element types via `_type`, generate Mermaid.

**Why:**
- Minimal changes to existing architecture
- Reuses existing GraphQL data fetching
- `_type` field already provides element classification
- Easy to extend incrementally

**Alternatives:**
1. Direct EMF-to-Mermaid: More powerful but requires duplicating data access logic
2. GraphQL directive: Would modify schema, adds complexity

### Decision 2: Hidden Flag Using Picocli
**What:** Use `@Option(hidden = true)` annotation for `--mermaid` flag.

**Why:**
- Picocli native feature, zero implementation cost
- Flag still works when specified, just not advertised
- Consistent with other CLI tools' "secret" features

### Decision 3: MermaidFormatter - Single Method Approach
**What:** Create standalone `MermaidFormatter` class with ONE public method: `toMermaid(String jsonOutput)`.

**Why:**
- Maximum simplicity - one method to call and append
- Single responsibility: JSON to classDiagram conversion
- Testable in isolation
- Reusable across all commands
- Does not pollute command classes

**API:**
```java
public class MermaidFormatter {
    public static String toMermaid(String jsonOutput);
}
```

### Decision 4: Unified classDiagram for ALL Models
**What:** Use `classDiagram` for all model types (ESM, PSM, ASM, RDBMS, UI).

| Model | Representation |
|-------|----------------|
| ESM | Classes with `+Type field` attributes, `"1" --> "*"` relations |
| PSM | Classes with attributes, association arrows with cardinality |
| ASM | Classes with attributes (names kept as-is, no simplification), reference arrows |
| RDBMS | Classes with `+sqlType sqlName` fields, FK arrows to referenced tables |
| UI | Classes with actions as methods (`+Back()`, `+Create()`), container arrows |

**Why:**
- Simplicity - one diagram type, one code path
- Consistent output across all models
- No diagram type detection logic needed
- Easier to maintain and extend

### Decision 5: Replacement Output (Not Dual Output)
**What:** `--mermaid` replaces JSON output entirely.

**Why:**
- Matches user request ("replaces standard output")
- Simpler implementation
- Users can run twice if they need both formats
- Avoids output parsing ambiguity

### Decision 6: Marker-Based Output for Extraction
**What:** Output `[INFO] Mermaid diagram:` marker before Mermaid content (except in quiet mode).

**Why:**
- Enables hooks to extract Mermaid from command output without re-running
- Standard log format integrates naturally with existing output
- `sed`/`awk` can easily extract content after marker
- Quiet mode (`-q`) outputs pure Mermaid for direct piping

**Output Format:**
```
[INFO] Loading model...
[INFO] Executing query...
[INFO] Mermaid diagram:
classDiagram
    class Customer {
        +String name
    }
```

**Extraction Examples:**
```bash
# With sed
command --mermaid 2>&1 | sed -n '/Mermaid diagram:/,$p' | tail -n +2

# With awk
command --mermaid 2>&1 | awk '/Mermaid diagram:/{found=1; next} found'

# Or just use quiet mode for pure output
command --mermaid -q
```

## Architecture

### Component Interaction

```
┌─────────────────┐     ┌──────────────────┐     ┌─────────────────┐
│ QueryCommand    │────▶│ CrossModelSchema │────▶│ JSON Output     │
│ GraphqlCommand  │     │ execute()        │     │                 │
│ CreateCommand   │     └──────────────────┘     └────────┬────────┘
│ UpdateCommand   │                                       │
└────────┬────────┘                                       ▼
         │                               ┌──────────────────────────┐
         │ if --mermaid                  │ MermaidFormatter         │
         └──────────────────────────────▶│ .toMermaid(jsonString)   │
                                         │                          │
                                         │ (single method, always   │
                                         │  outputs classDiagram)   │
                                         └────────────┬─────────────┘
                                                      │
                                                      ▼
                                         ┌──────────────────────────┐
                                         │ Mermaid Output           │
                                         │ (classDiagram only)      │
                                         └──────────────────────────┘
```

### MermaidFormatter API

```java
public class MermaidFormatter {

    /**
     * Convert JSON output to Mermaid classDiagram.
     * Single entry point - parses JSON, generates classDiagram for all model types.
     *
     * @param jsonOutput the JSON string from GraphQL execution
     * @return Mermaid classDiagram syntax
     */
    public static String toMermaid(String jsonOutput);
}
```

**That's it.** One method. Call it, append the result to output.

### Flag Propagation

```java
// JudoModelServer.java
@Option(
    names = { "--mermaid" },
    scope = ScopeType.INHERIT,  // Available to all subcommands
    hidden = true,
    description = "Output as Mermaid diagram syntax"
)
boolean mermaid;

public boolean isMermaid() {
    return mermaid;
}
```

```java
// QueryCommand.java (example)
public Integer call() {
    String result = schema.execute(graphqlQuery);

    JudoModelServer server = JudoModelServer.getInstance();
    if (server.isMermaid()) {
        result = MermaidFormatter.toMermaid(result);  // Single method call
    }

    spec.commandLine().getOut().println(result);
    return 0;
}
```

## Mermaid Output Format

### ESM EntityType → classDiagram

Input JSON:
```json
{
  "data": {
    "esm": {
      "entitytypes": {
        "items": [
          {
            "fqn": "demo::entities::Customer",
            "name": "Customer",
            "_type": "EntityType",
            "attributes": {
              "items": [
                {"name": "name", "dataType": {"name": "String"}},
                {"name": "email", "dataType": {"name": "String"}}
              ]
            },
            "relations": {
              "items": [
                {"name": "orders", "target": {"fqn": "demo::entities::Order"}}
              ]
            }
          }
        ]
      }
    }
  }
}
```

Output Mermaid:
```mermaid
classDiagram
    class Customer {
        +String name
        +String email
    }
    Customer --> Order : orders
```

### RDBMS RdbmsTable → classDiagram

Input JSON:
```json
{
  "data": {
    "rdbms": {
      "rdbmstables": {
        "items": [
          {
            "fqn": "T_CUSTOMER",
            "sqlName": "T_CUSTOMER",
            "_type": "RdbmsTable",
            "fields": {
              "items": [
                {"sqlName": "C_NAME", "_type": "RdbmsValueField"},
                {"sqlName": "C_EMAIL", "_type": "RdbmsValueField"},
                {"sqlName": "C_ADDRESS_ID", "_type": "RdbmsForeignKey", "referenceKey": {"fqn": "T_ADDRESS"}}
              ]
            }
          }
        ]
      }
    }
  }
}
```

Output Mermaid:
```mermaid
classDiagram
    class T_CUSTOMER {
        +RdbmsValueField C_NAME
        +RdbmsValueField C_EMAIL
        +RdbmsForeignKey C_ADDRESS_ID
    }
    T_CUSTOMER --> T_ADDRESS : C_ADDRESS_ID
```

### UI PageDefinition → classDiagram

Input JSON:
```json
{
  "data": {
    "ui": {
      "pagedefinitions": {
        "items": [
          {
            "fqn": "brands::AccessTablePage",
            "name": "AccessTablePage",
            "_type": "PageDefinition",
            "container": {"fqn": "Brand_Table", "name": "Brand_Table"},
            "actions": {
              "items": [
                {"name": "Back", "_type": "Action"},
                {"name": "Create", "_type": "Action"}
              ]
            }
          }
        ]
      }
    }
  }
}
```

Output Mermaid:
```mermaid
classDiagram
    class AccessTablePage {
        +Back()
        +Create()
    }
    AccessTablePage --> Brand_Table : container
```

## Risks / Trade-offs

### Risk: Incomplete Mermaid Representation
Some EMF model structures may not map cleanly to Mermaid.

**Mitigation:**
- Start with common cases (entities, tables)
- Document unsupported scenarios
- Provide graceful fallback (show element name only)

### Risk: Large Output for Complex Models
Querying many entities could produce very large Mermaid output.

**Mitigation:**
- Recommend using `--limit` with `--mermaid`
- Consider adding `--mermaid-max-elements` in future

### Trade-off: Single Diagram Type (classDiagram Only)
Using classDiagram for all models, including RDBMS which could use erDiagram.

**Accepted:** Simplicity over semantic precision. One code path, consistent output.

## Migration Plan

Not applicable - new feature, no migration needed.

## Resolved Questions

1. **Should RDBMS use erDiagram?**
   - **Decision:** No. Use classDiagram for ALL models for simplicity.

2. **Should ASM element names be simplified?**
   - **Decision:** No. Keep names as-is (e.g., `_email_rackinspect_services_partner_service_User`).

3. **What cardinality format?**
   - **Decision:** Use Mermaid's `"1" --> "*"` format.

4. **How to represent UI actions?**
   - **Decision:** Show as methods in class (`+Back()`, `+Create()`).

5. **What if query returns mixed types (Entity + Primitive)?**
   - **Decision:** Represent all as classes in classDiagram.

## Open Questions

1. **Should we support Mermaid flowchart for transformation traces?**
   - Deferred: Start with classDiagram only, add flowchart later if requested

2. **Should `--mermaid` work with `--verbose`?**
   - Yes, log messages go to stderr, Mermaid to stdout
