# Tasks: Add Mutation Element Return

## Prerequisites
- [x] Ensure CLI builds successfully
- [x] Ensure test model is available at `~/rackinspect/model/rackinspect.model`

## Implementation Tasks

### Task 1: Add EsmElement Type to EsmMutations
**File:** `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`

1. Create a new GraphQL object type `EsmElement` with fields:
   - `fqn: String` - Fully qualified name
   - `_type: String` - EClass name
   - `name: String` - Element name (if exists)
   - `attributes: JSON` - All other attributes as JSON map

2. Add the type definition in `buildMutationType()` before building `mutationResultType`

**Verification:** Code compiles, no schema errors

**Status:** [x] COMPLETED

---

### Task 2: Add Element Field to EsmMutationResult
**File:** `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`

1. Add `element` field to `mutationResultType`:
   ```java
   .field(
       newFieldDefinition()
           .name("element")
           .type(esmElementType)
           .description("The created or updated element")
           .build()
   )
   ```

**Verification:** GraphQL schema introspection shows `element` field on `EsmMutationResult`

**Status:** [x] COMPLETED

---

### Task 3: Create Element Data Builder Helper
**File:** `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`

1. Add private method `buildElementData(EObject obj)`:
   - Extract `fqn` using `esmSchema.getFqn()`
   - Extract `_type` from `eClass().getName()`
   - Extract `name` from "name" attribute
   - Build `attributes` map from all non-derived, non-transient EAttributes
   - Handle enum values by converting to String

**Verification:** Method is called and returns correct structure

**Status:** [x] COMPLETED

---

### Task 4: Update handleCreate to Return Element
**File:** `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`

1. In `handleCreate()`, after successful creation, call `buildElementData(newElement)`
2. Include `"element"` key in the returned Map
3. On failure, element should be null (not included or explicitly null)

**Verification:** Create mutation returns element data

**Status:** [x] COMPLETED

---

### Task 5: Update handleUpdate to Return Element
**File:** `src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`

1. In `handleUpdate()`, after successful update, call `buildElementData(element)`
2. Include `"element"` key in the returned Map

**Verification:** Update mutation returns element data

**Status:** [x] COMPLETED

---

### Task 6: Rebuild CLI and Restart Server
1. Run `mvn install -DskipTests`
2. Stop existing server: `java -jar $CLI_JAR -m $MODEL_PATH server stop --force`

**Verification:** CLI JAR updated, server restarted

**Status:** [x] COMPLETED

---

### Task 7: Test with CLI - Basic Element Return
**Test Goal:** Verify `element { name _type }` returns data

```bash
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    entityType: {
      container: "rackinspect::entities",
      name: "TestElementReturn"
    }
  }) {
    success
    fqn
    element {
      fqn
      name
      _type
    }
  }
}'
```

**Expected:**
- `success: true`
- `element.name: "TestElementReturn"`
- `element._type: "EntityType"`

**Cleanup:** `java -jar $CLI_JAR -m $MODEL_PATH discard --force`

**Status:** [x] COMPLETED - PASS

---

### Task 8: Test with CLI - RelationKind in Attributes
**Test Goal:** Verify `relationKind` is returned in attributes

```bash
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    oneWayRelationMember: {
      container: "rackinspect::entities::Partner",
      name: "testRelationKindReturn",
      target: "rackinspect::entities::Address",
      relationKind: "ASSOCIATION"
    }
  }) {
    success
    element {
      name
      _type
      attributes
    }
  }
}'
```

**Expected:**
- `element.name: "testRelationKindReturn"`
- `element._type: "OneWayRelationMember"`
- `element.attributes` contains `"relationKind": "ASSOCIATION"`

**Cleanup:** `java -jar $CLI_JAR -m $MODEL_PATH discard --force`

**Status:** [x] COMPLETED - PASS

---

### Task 9: Test Update Mutation Returns Element
**Test Goal:** Verify update mutation returns updated element

```bash
# First create
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  create(input: {
    entityType: {
      container: "rackinspect::entities",
      name: "TestUpdateReturn"
    }
  }) { success fqn }
}'

# Then update and verify element return
java -jar $CLI_JAR -m $MODEL_PATH graphql 'mutation {
  update(
    fqn: "rackinspect::entities::TestUpdateReturn",
    input: { documentation: "Updated documentation" }
  ) {
    success
    element {
      name
      _type
      attributes
    }
  }
}'
```

**Expected:**
- `element.attributes` contains `"documentation": "Updated documentation"`

**Cleanup:** `java -jar $CLI_JAR -m $MODEL_PATH discard --force`

**Status:** [x] COMPLETED - PASS

---

### Task 10: Document Test Results
**File:** `.claude/skills/cli-tester/results/2026-01-22-mutation-element-return.md`

Document:
- Test commands executed
- Actual output received
- PASS/FAIL status for each test
- Any unexpected behaviors

**Status:** [x] COMPLETED

---

## Completion Criteria
- [x] All tasks completed
- [x] Tests 7-9 pass
- [x] Results documented
- [x] No regressions in existing mutation functionality
