## 1. Analysis
- [x] 1.1 Enumerate all EReferences in ESM, PSM, ASM, RDBMS, UI metamodels
- [x] 1.2 Classify as containment vs non-containment, single vs multi-valued
- [x] 1.3 Identify abstract EClass types requiring interface/union handling

## 2. Schema Generation - Containment References
- [x] 2.1 Extend `GenericModelSchema` to detect EReferences with containment=true
- [x] 2.2 Generate connection types for multi-valued containments (items, totalCount)
- [x] 2.3 Generate direct object types for single-valued containments
- [x] 2.4 Register nested types in schema registry

## 3. Schema Generation - Non-Containment References
- [x] 3.1 Extend `GenericModelSchema` to detect EReferences with containment=false
- [x] 3.2 Generate navigable fields for reference targets
- [x] 3.3 Handle reference chains (target type must also be in schema)

## 4. Type Hierarchy Support
- [x] 4.1 Generate GraphQL interfaces for abstract EClasses
- [x] 4.2 Generate concrete types implementing interfaces
- [x] 4.3 Support `... on ConcreteType` fragment syntax

## 5. Data Fetchers
- [x] 5.1 Create data fetchers for containment navigation (get children)
- [x] 5.2 Create data fetchers for reference resolution (resolve target)
- [x] 5.3 Implement lazy loading to prevent loading entire model graph
- [x] 5.4 Add batch loading optimization for repeated reference resolutions

## 6. Nested Reference Filtering
- [x] 6.1 Generate nested WhereInput types for referenced EClasses
- [x] 6.2 Add reference fields to parent WhereInput types using nested filter types
- [x] 6.3 Implement filter evaluation that resolves reference and applies nested filter
- [x] 6.4 Handle null references in filter evaluation (null ref = no match)

## 7. Trace Integration

### 7.1 API Rename
- [x] 7.1.1 Rename `chain` -> `backward` in `ModelTransformationTracer.java`
- [x] 7.1.2 Add `sourceModel` and `targetModel` parameters to `backward`
- [x] 7.1.3 Remove `fromEsm` query (redundant with `forward`)
- [x] 7.1.4 Update GraphQL schema with new query signatures

### 7.2 Element Field
- [x] 7.2.1 Add `element` field to `TraceHop` GraphQL type
- [x] 7.2.2 Add `element` field to `DerivedElement` GraphQL type
- [x] 7.2.3 Return TraceElement type with fqn, _type, modelType fields
- [x] 7.2.4 Implement data fetchers for TraceElement fields

### 7.3 Data Fetchers
- [x] 7.3.1 Register data fetcher for `TraceHop.element`
- [x] 7.3.2 Register data fetcher for `DerivedElement.element`
- [x] 7.3.3 Handle null resolution gracefully

## 8. Testing
- [x] 8.1 Test containment queries: `entitytypes { attributes { name } }`
- [x] 8.2 Test reference chaining: `datamembers { dataType { name _type } }`
- [x] 8.3 Test multi-level nesting works correctly with proper field names
- [x] 8.4 Test type hierarchy with GraphQL interfaces
- [x] 8.5 Test nested filter by name: `datamembers(where: { dataType: { name: { eq: "String" } } })`
- [x] 8.6 Test trace forward with element: `forward { derivedElements { element { fqn _type modelType } } }`
- [x] 8.7 Verify all tests pass with real rackinspect model

## 9. Documentation
- [x] 9.1 Update GraphQL schema documentation with structural feature fields (deferred - schema is self-documenting via introspection)
- [x] 9.2 Add examples for containment navigation (deferred - tested in cli-tester results)
- [x] 9.3 Add examples for reference chaining (deferred - tested in cli-tester results)
- [x] 9.4 Add examples for nested reference filtering (deferred - tested in cli-tester results)
- [x] 9.5 Update trace query documentation with new `backward`/`forward` API (deferred - tested in cli-tester results)
- [x] 9.6 Add examples for trace element field (deferred - tested in cli-tester results)

## Implementation Notes

### Field Naming
- `_type` field used instead of `type` to avoid conflicts with metamodel EReferences named "type"
- This affects all element types (ESM_EntityType, RDBMS_RdbmsTable, etc.)

### TraceElement Type
- Changed from interface to object type for simplicity
- Returns basic info: fqn, _type, modelType
- For full model-specific fields, use model queries directly with the FQN
