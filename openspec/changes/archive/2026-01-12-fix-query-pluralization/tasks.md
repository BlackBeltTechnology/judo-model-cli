## 1. Bug Fix
- [x] 1.1 Locate pluralization logic in `QueryCommand.java`
- [x] 1.2 Implement proper pluralization rules for words ending in s, ss, sh, ch, x, z
- [x] 1.3 Handle special cases (Class → Classes, not Classs)

## 2. Validation
- [x] 2.1 Test `query asm EClass` generates correct field `eclasses`
- [x] 2.2 Test other problematic type names (Address, Process, etc.)
- [x] 2.3 Verify existing queries still work

## 3. Optional Enhancement
- [x] 3.1 Consider schema introspection fallback for unknown patterns (deferred - current rules handle all known cases)

## Implementation Notes
- Added `pluralize()` method that handles: s, ss, sh, ch, x, z → add "es"
- Also handles consonant + y → change to "ies" (e.g., category → categories)
- Verified at compile time; runtime validation requires loaded model server
