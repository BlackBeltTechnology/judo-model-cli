# Tasks

## Implementation

1. [x] **Update MermaidFormatter to include type stereotypes**
   - Modified `ClassDefinition` to store and render `<<type>>` annotation
   - Added stereotype line after class name in generated output
   - Only shows stereotype when `_type` field is present in queried data

2. [x] **Update MermaidFormatter to show relations as full classes**
   - Modified `processRelationMember()` to create a class for the relation itself
   - Includes all queried scalar fields as class attributes
   - Creates two arrows: source → relation, relation → target
   - Added `addScalarFieldsToRelation()` helper method
   - Handles partner field for TwoWayRelationMember

3. [x] **Update command output to append Mermaid after JSON**
   - Modified `QueryCommand.java` to output JSON first, then Mermaid
   - Modified `GraphqlCommand.java` to output JSON first, then Mermaid
   - Modified `CreateCommand.java` and `UpdateCommand.java` similarly
   - Quiet mode outputs only Mermaid (no JSON, no marker)

4. [x] **Update spec with new requirements**
   - Spec deltas already defined in `specs/mermaid-output/spec.md`

## Validation

5. [x] **Test new output format**
   - Verified JSON + Mermaid output with marker
   - Verified quiet mode outputs only Mermaid
   - Verified relation classes show all fields
   - Verified type stereotypes appear correctly
   - Verified TwoWayRelation with partner field shows nested attributes
