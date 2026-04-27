# Model Mutation Tests (500-599)

Tests for model modifications. Use `--help` to discover exact command syntax.

**Important**: Always discard changes after mutation tests to avoid modifying the test model.

> **IMPORTANT - ILLUSTRATIVE EXAMPLES**
>
> GraphQL mutation examples in this file are **illustrative only**. The schema evolves.
> Always use `--introspect` to discover current mutation syntax.
>
> **Core pattern** (stable):
> - Mutations return `{ success message errors { code message } }`
> - Use `discard --force` to revert changes
>
> **Mutation syntax** (may change):
> - Examples like `setReference(...)`, `create(...)` are illustrative
> - Field names and arguments may differ from examples
> - Use introspection to discover available mutations

---

## Test 501: Create Element - Required Fields Only

### Purpose
Verify creating element with minimum required fields

### Precondition
- Server running
- Know required fields for type

### Action
Create element with only required fields

### Expected
- Element created successfully
- Returns identifier (FQN)

### Cleanup
Discard changes

---

## Test 502: Create Element - All Fields

### Purpose
Verify creating element with optional fields

### Precondition
- Server running

### Action
Create element with required and optional fields

### Expected
- Element created
- All fields set correctly

### Cleanup
Discard changes

---

## Test 503: Create Element - Missing Required Field

### Purpose
Verify validation of required fields

### Precondition
- Server running

### Action
Attempt create without required field

### Expected
- Creation rejected
- Error mentions missing field

---

## Test 504: Create Element - Invalid Type

### Purpose
Verify handling of unknown element type

### Precondition
- Server running

### Action
Attempt create with non-existent type

### Expected
- Creation rejected
- Error about unknown type

---

## Test 505: Create Element - Invalid Namespace

### Purpose
Verify handling of non-existent namespace

### Precondition
- Server running

### Action
Create element in non-existent namespace

### Expected
- Creation rejected
- Error about namespace

---

## Test 506: Create Element - Verify Exists

### Purpose
Verify created element is queryable

### Precondition
- Server running

### Action
1. Create element
2. Query for it by FQN

### Expected
- Query returns created element
- Fields match input

### Cleanup
Discard changes

---

## Test 507: Update Element - Change Attribute

### Purpose
Verify updating single attribute

### Precondition
- Server running
- Element exists

### Action
Update one attribute

### Expected
- Update succeeds
- Attribute changed
- Other attributes unchanged

### Cleanup
Discard changes

---

## Test 508: Update Element - Change Multiple Attributes

### Purpose
Verify updating several attributes at once

### Precondition
- Server running

### Action
Update multiple attributes

### Expected
- All updates applied
- Element reflects changes

### Cleanup
Discard changes

---

## Test 509: Update Element - Rename

### Purpose
Verify renaming element (changing name/FQN)

### Precondition
- Server running
- Element exists

### Action
Update element name

### Expected
- Name changed
- FQN updated
- Old FQN no longer resolves

### Cleanup
Discard changes

---

## Test 510: Update Element - Non-Existent

### Purpose
Verify handling update of missing element

### Precondition
- Server running

### Action
Update non-existent FQN

### Expected
- Update rejected
- Error about element not found

---

## Test 511: Delete Element - Simple

### Purpose
Verify deleting unreferenced element

### Precondition
- Server running
- Element exists (create one if needed)

### Action
Delete element

### Expected
- Deletion succeeds
- Element no longer exists

### Cleanup
Discard changes

---

## Test 512: Delete Element - With Force

### Purpose
Verify force delete overrides protections

### Precondition
- Server running
- Element exists

### Action
Force delete element

### Expected
- Deletion succeeds
- Element removed

### Cleanup
Discard changes

---

## Test 513: Delete Element - Non-Existent

### Purpose
Verify handling delete of missing element

### Precondition
- Server running

### Action
Delete non-existent FQN

### Expected
- Deletion rejected
- Error about element not found

---

## Test 514: Delete Element - Verify Removed

### Purpose
Verify deleted element no longer queryable

### Precondition
- Server running

### Action
1. Create element
2. Delete element
3. Query for element

### Expected
- Query returns null/empty
- Count decreased

### Cleanup
Discard changes

---

## Test 515: Mutation Returns Success Status

### Purpose
Verify mutations return success/failure indicator

### Precondition
- Server running

### Action
Run mutation

### Expected
- Response includes success boolean
- May include message

### Cleanup
Discard changes

---

## Test 516: Multiple Mutations Accumulate

### Purpose
Verify multiple changes combine

### Precondition
- Server running

### Action
1. Create element A
2. Create element B
3. Query count

### Expected
- Count increased by 2
- Both elements exist

### Cleanup
Discard changes

---

## Test 517: Create Then Update Same Element

### Purpose
Verify chained create and update

### Precondition
- Server running

### Action
1. Create element
2. Update element
3. Query element

### Expected
- Element has updated values

### Cleanup
Discard changes

---

## Test 518: Create Then Delete Same Element

### Purpose
Verify element can be deleted after creation

### Precondition
- Server running

### Action
1. Create element
2. Delete element
3. Query element

### Expected
- Element not found
- Net change is zero

### Cleanup
Discard changes

---

# Reference Mutation Tests (519-560)

Tests for EReference mutation operations. These mutations allow setting relationships between model elements.

---

## Test 519: setReference - Set Single-Valued Reference

### Purpose
Verify setting a single-valued reference (e.g., dataType on DataMember)

### Precondition
- Server running
- DataMember exists without dataType set
- Target type (e.g., Primitive) exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: "Namespace::types::String"
  ) { success message fqn updatedCount }
}
```

### Expected
- success: true
- updatedCount: 1
- Query shows reference now set

### Cleanup
Discard changes

---

## Test 520: setReference - Clear Single-Valued Reference

### Purpose
Verify clearing a single-valued reference by passing null

### Precondition
- Server running
- Element has reference set

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: null
  ) { success message updatedCount }
}
```

### Expected
- success: true
- message: "Reference cleared"
- Query shows reference is now null/unset

### Cleanup
Discard changes

---

## Test 521: addToReference - Add to Multi-Valued Reference

### Purpose
Verify adding element to a multi-valued reference

### Precondition
- Server running
- Element with multi-valued reference exists
- Target element exists

### Action
```graphql
mutation {
  addToReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqn: "Namespace::annotations::Audited"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 1
- Query shows target in reference list

### Cleanup
Discard changes

---

## Test 522: removeFromReference - Remove from Multi-Valued Reference

### Purpose
Verify removing element from a multi-valued reference

### Precondition
- Server running
- Element has items in multi-valued reference

### Action
```graphql
mutation {
  removeFromReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqn: "Namespace::annotations::Audited"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 1
- Query shows target removed from list

### Cleanup
Discard changes

---

## Test 523: replaceReference - Replace Entire Multi-Valued List

### Purpose
Verify replacing all elements in a multi-valued reference

### Precondition
- Server running
- Element has existing items in multi-valued reference

### Action
```graphql
mutation {
  replaceReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqns: ["Namespace::annotations::A", "Namespace::annotations::B"]
  ) { success message updatedCount }
}
```

### Expected
- success: true
- message contains old and new counts
- Query shows exactly the new targets

### Cleanup
Discard changes

---

## Test 524: clearReference - Clear Multi-Valued Reference

### Purpose
Verify clearing all elements from a multi-valued reference

### Precondition
- Server running
- Element has items in multi-valued reference

### Action
```graphql
mutation {
  clearReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount equals previous list size
- Query shows empty list

### Cleanup
Discard changes

---

## Test 525: setReference - Invalid Source FQN

### Purpose
Verify error when source element doesn't exist

### Precondition
- Server running

### Action
```graphql
mutation {
  setReference(
    fqn: "NonExistent::Element"
    reference: "dataType"
    targetFqn: "Namespace::types::String"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: NOT_FOUND
- message: "Element not found: NonExistent::Element"

---

## Test 526: setReference - Invalid Reference Name

### Purpose
Verify error when reference name doesn't exist on element

### Precondition
- Server running
- Element exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity"
    reference: "nonExistentRef"
    targetFqn: "Namespace::Target"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message contains "not found on"

---

## Test 527: setReference - Invalid Target FQN

### Purpose
Verify error when target element doesn't exist

### Precondition
- Server running
- Source element exists
- Reference exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: "NonExistent::Type"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message: "Target not found: NonExistent::Type"

---

## Test 528: setReference - Type Mismatch

### Purpose
Verify error when target type doesn't match reference type

### Precondition
- Server running
- Source element exists
- Target element exists but is wrong type

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: "Namespace::entities::SomeEntity"  # Entity, not Primitive
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message contains "Type mismatch: expected"

---

## Test 529: setReference - Wrong Cardinality (Multi-Valued)

### Purpose
Verify error when using setReference on a multi-valued reference

### Precondition
- Server running
- Element with multi-valued reference exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"  # This is multi-valued
    targetFqn: "Namespace::annotations::Audited"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message: "Reference 'appliedAnnotations' is multi-valued, use addToReference/replaceReference instead"

---

## Test 530: addToReference - Wrong Cardinality (Single-Valued)

### Purpose
Verify error when using addToReference on a single-valued reference

### Precondition
- Server running
- Element with single-valued reference exists

### Action
```graphql
mutation {
  addToReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"  # This is single-valued
    targetFqn: "Namespace::types::String"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message: "Reference 'dataType' is single-valued, use setReference instead"

---

## Test 531: addToReference - Target Already Exists (Idempotency)

### Purpose
Verify adding duplicate target returns success but updatedCount=0

### Precondition
- Server running
- Target already in reference list

### Action
```graphql
mutation {
  addToReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqn: "Namespace::annotations::AlreadyPresent"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 0
- message: "Target already in reference list"

### Cleanup
Discard changes

---

## Test 532: removeFromReference - Target Not Present

### Purpose
Verify removing non-existent target returns success but updatedCount=0

### Precondition
- Server running
- Target NOT in reference list

### Action
```graphql
mutation {
  removeFromReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqn: "Namespace::annotations::NotPresent"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 0
- message: "Target was not in reference list"

---

## Test 533: clearReference - Already Empty List

### Purpose
Verify clearing an already empty list returns success but updatedCount=0

### Precondition
- Server running
- Reference list is empty

### Action
```graphql
mutation {
  clearReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 0
- message: "Reference was already empty"

---

## Test 534: replaceReference - With Empty List (Clear via Replace)

### Purpose
Verify replacing with empty list effectively clears the reference

### Precondition
- Server running
- Reference has existing items

### Action
```graphql
mutation {
  replaceReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqns: []
  ) { success message updatedCount }
}
```

### Expected
- success: true
- updatedCount: 0
- message mentions replacement
- Query shows empty list

### Cleanup
Discard changes

---

## Test 535: setReference - Containment Reference (Should Fail)

### Purpose
Verify that containment references cannot be mutated via setReference

### Precondition
- Server running
- Element exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Package"
    reference: "elements"  # Containment reference
    targetFqn: "Namespace::SomeElement"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message: "Cannot mutate containment reference 'elements'"

---

## Test 536: setReference - Derived Reference (Should Fail)

### Purpose
Verify that derived (computed) references cannot be mutated

### Precondition
- Server running
- Element with derived reference exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity"
    reference: "derivedRef"  # A derived reference
    targetFqn: "Namespace::Target"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message indicates reference is not writable

---

## Test 537: Reference Query After Set

### Purpose
Verify reference is visible in GraphQL query after mutation

### Precondition
- Server running

### Action
1. Query element, verify reference is null
2. Set reference
3. Query element again

### Expected
- First query shows null/empty
- After mutation, query shows target FQN

### Cleanup
Discard changes

---

## Test 538: Multiple Reference Operations in Sequence

### Purpose
Verify multiple reference mutations accumulate correctly

### Precondition
- Server running
- Element with multi-valued reference

### Action
1. addToReference(targetA)
2. addToReference(targetB)
3. addToReference(targetC)
4. removeFromReference(targetB)
5. Query reference

### Expected
- Final list contains [targetA, targetC]
- All operations succeed

### Cleanup
Discard changes

---

## Test 539: setReference - Same Value Again (No-Op)

### Purpose
Verify setting same value returns success

### Precondition
- Server running
- Reference already set to target

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: "Namespace::types::String"  # Same as current
  ) { success updatedCount }
}
```

### Expected
- success: true
- updatedCount: 1 (EMF still sets it)

### Cleanup
Discard changes

---

## Test 540: Reference Mutation Marks Model Dirty

### Purpose
Verify reference mutations mark model as dirty

### Precondition
- Server running
- Model is clean (not dirty)

### Action
1. Check server status (not dirty)
2. Execute setReference mutation
3. Check server status

### Expected
- Status shows dirty after mutation
- Dirty file created

### Cleanup
Discard changes

---

## Test 541: Reference Mutation After Element Deletion

### Purpose
Verify error when setting reference on deleted element

### Precondition
- Server running
- Element exists

### Action
1. Delete element
2. Try to set reference on deleted FQN

### Expected
- success: false
- error code: NOT_FOUND

### Cleanup
Discard changes

---

## Test 542: replaceReference - Partial Invalid FQN

### Purpose
Verify atomic behavior - no changes if any target is invalid

### Precondition
- Server running
- Some targets valid, one invalid

### Action
```graphql
mutation {
  replaceReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqns: ["Namespace::Valid1", "Namespace::INVALID", "Namespace::Valid2"]
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- Original list unchanged (atomic)
- Error mentions invalid target

### Cleanup
Discard changes

---

## Test 543: removeFromReference - Single-Valued (Wrong Cardinality)

### Purpose
Verify error when using removeFromReference on single-valued reference

### Precondition
- Server running

### Action
```graphql
mutation {
  removeFromReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: "Namespace::types::String"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message: "Reference 'dataType' is single-valued, use setReference with null instead"

---

## Test 544: clearReference - Single-Valued (Wrong Cardinality)

### Purpose
Verify error when using clearReference on single-valued reference

### Precondition
- Server running

### Action
```graphql
mutation {
  clearReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
  ) { success message errors { code message } }
}
```

### Expected
- success: false
- error code: INVALID_INPUT
- message indicates single-valued, use setReference

---

## Test 545: Reference to Self (If Allowed by Metamodel)

### Purpose
Verify element can reference itself if metamodel allows

### Precondition
- Server running
- Self-reference is valid for this reference type

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity"
    reference: "superType"
    targetFqn: "Namespace::Entity"  # Self
  ) { success message }
}
```

### Expected
- Depends on metamodel constraints
- Either succeeds or validation error

### Cleanup
Discard changes

---

## Test 546: FQN Cache Invalidation After Reference Set

### Purpose
Verify FQN resolver cache updates after reference mutation

### Precondition
- Server running

### Action
1. Create new element
2. Set reference to new element
3. Query by FQN

### Expected
- New element resolvable
- Reference properly set

### Cleanup
Discard changes

---

## Test 547: setReference - Blank String Same as Null

### Purpose
Verify blank/empty targetFqn clears reference like null

### Precondition
- Server running
- Reference is set

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity.attribute"
    reference: "dataType"
    targetFqn: ""
  ) { success message }
}
```

### Expected
- success: true
- message: "Reference cleared"
- Reference is unset

### Cleanup
Discard changes

---

## Test 548: replaceReference - Duplicate FQNs in List

### Purpose
Verify handling of duplicate FQNs in replacement list

### Precondition
- Server running

### Action
```graphql
mutation {
  replaceReference(
    fqn: "Namespace::Entity"
    reference: "appliedAnnotations"
    targetFqns: ["Namespace::A", "Namespace::A", "Namespace::B"]
  ) { success updatedCount }
}
```

### Expected
- success: true
- Final list may contain duplicates (EMF behavior)
- Or deduplicated (implementation choice)

### Cleanup
Discard changes

---

## Test 549: Reference Mutation Returns Updated FQN

### Purpose
Verify mutation response includes correct FQN after operation

### Precondition
- Server running

### Action
Run any reference mutation

### Expected
- Response includes fqn field
- FQN matches source element

---

## Test 550: Reference Mutation with Special Characters in FQN

### Purpose
Verify FQN with special characters works correctly

### Precondition
- Server running
- Element with underscore/number in name exists

### Action
```graphql
mutation {
  setReference(
    fqn: "Namespace::Entity_V2.attribute_1"
    reference: "dataType"
    targetFqn: "Namespace::types::String"
  ) { success }
}
```

### Expected
- Mutation succeeds
- FQN parsing handles special characters

### Cleanup
Discard changes

---

## Test 560: DataColumn CRUD Round-Trip (JNG-6396)

### Purpose
Verify the generic `create`/`update`/`delete` mutations work end-to-end on
ESM `ui::DataColumn`. Exercises the derived-name plumbing introduced by
`fix-derived-name-fqn-resolution`: `DataColumnCreateInput` has no `name`
input, the response `fqn` follows the recursive `parent::name` convention,
and updating the binding (`dataFeature`) re-derives the FQN.

### Precondition
- Server running on the rackinspect ESM
- A `Tabular` (e.g. `Currency_Table`) exists with derived FQN
  `rackinspect::entities::Currency::Currency_Table`
- Two `DataMember`s on `Currency` exist — one new (`code`'s neighbour) that
  is not yet projected onto the table

### Action
1. Introspect `__type(name: "DataColumnCreateInput") { inputFields { name } }`.
2. `mutation { create(input: { dataColumn: {
     container: "rackinspect::entities::Currency::Currency_Table",
     dataFeature: "rackinspect::entities::Currency#someFeature",
     label: "Some Feature" } }) { success fqn type element { name label } } }`
3. Query back: `{ esm { resolve(fqn: "<response.fqn>") { fqn name attributes } } }`
4. Update label: `mutation { update(fqn: "<response.fqn>", input: {
     label: "Updated Label" }) { success fqn element { label } } }`
5. Rebind: `mutation { update(fqn: "<response.fqn>", input: {
     dataFeature: "rackinspect::entities::Currency#anotherFeature" })
     { success fqn element { name } } }`
6. Delete: `mutation { delete(fqn: "<new fqn from rebind>") { success
     deletedFqn } }`

### Expected
- Step 1: input fields contain `dataFeature`, `label`, `container`,
  `containment`, etc. — but **no `name`**.
- Step 2: `success: true`, `type: "DataColumn"`,
  `fqn: "rackinspect::entities::Currency::Currency_Table::someFeature"`,
  `element.name: "someFeature"`, `element.label: "Some Feature"`.
- Step 3: `resolve` returns the same `fqn`; `attributes.label: "Some Feature"`.
- Step 4: `success: true`, `element.label: "Updated Label"`, `fqn` unchanged.
- Step 5: `success: true`, response `fqn` ends in `::anotherFeature`,
  `element.name: "anotherFeature"`.
- Step 6: `success: true`, `deletedFqn` matches the rebound fqn; subsequent
  `resolve` of either old or new fqn returns null.

### Cleanup
Discard changes.

---

## Test 561: DataFilter CRUD Round-Trip (JNG-6396)

### Purpose
Same as Test 560 but for `DataFilter`, which uses a different derived-name
formula (`<feature>Filter`) and lives in the `filters` containment of
Tabular.

### Precondition
- Server running on the rackinspect ESM
- A Tabular containing one or more `DataFilter`s

### Action
1. `{ esm { datafilters(limit: 5) { items { fqn name } } } }` to find an
   existing filter.
2. Pick a Tabular FQN and bind a new filter:
   `mutation { create(input: { dataFilter: {
     container: "<tabularFqn>",
     dataFeature: "<dataMemberFqn>",
     defaultOperation: "EQUALS" } }) { success fqn element { name } } }`
3. Resolve: `{ esm { resolve(fqn: "<response.fqn>") { fqn name } } }`
4. Delete: `mutation { delete(fqn: "<response.fqn>") { success } }`

### Expected
- Step 2: `fqn` ends in `::<memberName>Filter` (e.g.
  `…::codeFilter`), `element.name: "<memberName>Filter"`.
- Step 3: same fqn round-trips; `name` matches.
- Step 4: deletion succeeds; subsequent query returns no item with that
  fqn.

### Cleanup
Discard changes.

---

## Test 562: OperationForm CRUD Round-Trip (JNG-6396)

### Purpose
Verify the same plumbing works for `OperationForm`, whose `getName()`
override returns the bound `operation`'s name when the stored name is
blank.

### Precondition
- Server running on the rackinspect ESM
- A `TableOperation` exists with no `OperationForm` yet (or pick one to
  inspect rather than create-from-scratch)

### Action
1. `{ esm { operationforms(limit: 3) { items { fqn name } } } }`.
2. For each item, verify `fqn` follows `<TableOperationFqn>::<operationName>`
   when stored name is blank (introspect via the `name` derived getter).

### Expected
- Items whose stored `name` is blank still produce a non-blank `name`
  field (operation's name, possibly suffixed) and a unique `fqn` that does
  NOT collapse to `OperationForm::`.

### Cleanup
None (read-only test).

---

## Test 563: DataColumn FQN Uniqueness Regression (JNG-6396)

### Purpose
Regression test for the recursive `parent::name` resolver branch: every
`DataColumn` in a representative model produces a distinct FQN.

### Precondition
- Server running on the rackinspect ESM (or an equivalent model with at
  least 1000 `DataColumn`s)

### Action
1. `{ esm { datacolumns(limit: 2000) { totalCount items { fqn } } } }`.
2. Count distinct fqns vs total.

### Expected
- `len(set(fqns)) == len(fqns) == totalCount`.
- Specifically: zero duplicate fqns (rackinspect baseline:
  1196/1196 unique).

### Cleanup
None (read-only test).
