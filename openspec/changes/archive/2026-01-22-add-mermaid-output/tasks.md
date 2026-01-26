# Tasks: Add Mermaid Output Format

## 1. Core Infrastructure

- [x] 1.1 Add `--mermaid` hidden global flag to `JudoModelServer.java`
  - Use `@Option(hidden = true, scope = ScopeType.INHERIT)`
  - Add `isMermaid()` getter method

- [x] 1.2 Create `MermaidFormatter.java` utility class
  - Location: `src/main/java/hu/blackbelt/judo/cli/util/MermaidFormatter.java`
  - **Single method:** `public static String toMermaid(String jsonOutput)`
  - Always outputs `classDiagram` (unified approach for all models)

## 2. Mermaid Conversion Logic (inside toMermaid)

- [x] 2.1 Implement JSON parsing and class generation
  - Parse items from JSON `data` object
  - Extract `name` or `fqn` for class names
  - Generate `classDiagram` header

- [x] 2.2 Implement attribute extraction
  - For ESM/PSM: extract from `attributes.items` with `dataType.name`
  - For ASM: extract from `eStructuralFeatures.items` (keep names as-is)
  - For RDBMS: extract from `fields.items` with `sqlName` and `_type`
  - For UI: extract `actions.items` as methods (`+ActionName()`)
  - Format: `+Type fieldName` or `+MethodName()`

- [x] 2.3 Implement reference/relation arrows
  - Detect relations via `target`, `referenceKey`, `container`, etc.
  - Generate arrows with cardinality: `"1" --> "*"` format
  - Create stub classes for referenced types
  - If reference has queried attributes, populate stub class with them

## 3. Command Integration

- [x] 3.1 Update `QueryCommand.java` to use MermaidFormatter
  - Check `server.isMermaid()` before output
  - Apply formatter if flag is set

- [x] 3.2 Update `GraphqlCommand.java` to use MermaidFormatter
  - Apply to standard GraphQL queries
  - Apply to GraphQL mutations with `element` return field
  - Check `server.isMermaid()` before output
  - Apply formatter if flag is set

- [x] 3.3 Update `CreateCommand.java` to format element return
  - Only applies when `element` field is present in response
  - Coordinate with `add-mutation-element-return` change

- [x] 3.4 Update `UpdateCommand.java` to format element return
  - Same pattern as CreateCommand

## 4. Testing

- [x] 4.1 Verify `--mermaid` flag is hidden
  - Run `judo --help` and confirm flag not listed
  - Run `judo query --help` and confirm flag not listed
  - Run `judo graphql --help` and confirm flag not listed

- [x] 4.2 Test ESM EntityType Mermaid output (query command)
  - Query: `judo query esm EntityType --mermaid`
  - Verify valid classDiagram syntax
  - Check attributes and relations are included

- [x] 4.3 Test ESM EntityType Mermaid output (graphql command)
  - Query: `judo graphql '{ esm { entitytypes { items { fqn name attributes { items { name } } } } } }' --mermaid`
  - Verify valid classDiagram syntax
  - Check attributes are included

- [x] 4.4 Test RDBMS table Mermaid output
  - Query: `judo query rdbms RdbmsTable --mermaid`
  - Query: `judo graphql '{ rdbms { rdbmstables { items { sqlName fields { items { sqlName _type } } } } } }' --mermaid`
  - Verify valid classDiagram syntax (unified approach)
  - Check fields and foreign key arrows are included

- [x] 4.4b Test ASM EClass Mermaid output
  - Query: `judo query asm EClass --mermaid`
  - Verify valid classDiagram syntax
  - Verify element names are NOT simplified (kept as-is)

- [x] 4.4c Test UI PageDefinition Mermaid output
  - Query: `judo graphql '{ ui { pagedefinitions(limit: 2) { items { name actions { items { name } } } } } }' --mermaid`
  - Verify valid classDiagram syntax
  - Verify actions appear as methods (`+Back()`, `+Create()`)

- [x] 4.5 Test piping compatibility
  - Run: `judo query esm EntityType --mermaid -q >> test.md`
  - Run: `judo graphql '{ esm { entitytypes { items { fqn } } } }' --mermaid -q >> test.md`
  - Verify file contains only Mermaid output (no logs)

- [x] 4.6 Test mutation element formatting (graphql command)
  - Run GraphQL mutation with `element` field: `judo graphql 'mutation { create(...) { element { fqn _type } } }' --mermaid`
  - Verify element return is formatted as Mermaid
  - Note: Mutation element return depends on `add-mutation-element-return` change

- [x] 4.7 Test mutation element formatting (dedicated commands)
  - Create element with `--mermaid` flag using `create` command
  - Update element with `--mermaid` flag using `update` command
  - Verify element return is formatted as Mermaid
  - Note: Mutation element return depends on `add-mutation-element-return` change

- [x] 4.8 Test Mermaid marker in output
  - Run: `judo query esm EntityType --mermaid`
  - Verify output includes `[INFO] Mermaid diagram:` marker before Mermaid content
  - Verify marker appears on separate line from diagram

- [x] 4.9 Test Mermaid extraction with bash tools
  - Run: `judo query esm EntityType --mermaid 2>&1 | sed -n '/Mermaid diagram:/,$p' | tail -n +2`
  - Verify extracted content is valid Mermaid (no log prefix)
  - Test with `awk` as alternative extraction method

- [x] 4.10 Test quiet mode skips marker
  - Run: `judo query esm EntityType --mermaid -q`
  - Verify output is pure Mermaid diagram (no marker, no logs)

## 5. Documentation (Internal)

- [x] 5.1 Add code comments explaining hidden flag purpose
- [x] 5.2 Document MermaidFormatter API in Javadoc

## Dependencies

- Task 3.3 and 3.4 depend on `add-mutation-element-return` being implemented
- Tasks 4.x can run in parallel after code implementation

## Verification Checklist

After all tasks complete:
- [x] `judo --help` does NOT show `--mermaid`
- [x] `judo graphql --help` does NOT show `--mermaid`
- [x] `judo query esm EntityType --mermaid` produces valid classDiagram
- [x] `judo query psm EntityType --mermaid` produces valid classDiagram
- [x] `judo query asm EClass --mermaid` produces valid classDiagram (names as-is)
- [x] `judo query rdbms RdbmsTable --mermaid` produces valid classDiagram (unified)
- [x] `judo query ui PageDefinition --mermaid` produces classDiagram with methods
- [x] Relations use `"1" --> "*"` cardinality format
- [x] UI actions appear as methods (`+Back()`)
- [x] References create stub classes; queried ref attributes populate stub
- [x] `judo graphql 'mutation { ... element { ... } }' --mermaid` formats element as Mermaid
- [x] Output includes `[INFO] Mermaid diagram:` marker before Mermaid content
- [x] Mermaid extractable via `sed`/`awk` from output
- [x] `--quiet` mode outputs pure Mermaid (no marker)
- [x] Standard JSON output unchanged when `--mermaid` not specified
