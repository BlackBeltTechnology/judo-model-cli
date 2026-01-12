## Why

The simple query command incorrectly pluralizes type names ending in "s". For example, `query asm EClass` generates the GraphQL field name `eclasss` (triple-s) instead of the correct `eclasses`. This causes query failures and forces users to use raw GraphQL with manually-specified field names.

## What Changes

- Fix pluralization logic in `QueryCommand.java` to handle words ending in "s"
- Add proper English pluralization rules (s → ses for words ending in s, ss, sh, ch, x, z)
- Add fallback to GraphQL schema introspection to find the correct field name

## Impact

- Affected specs: simple-query (new capability)
- Affected code:
  - `QueryCommand.java` - Fix pluralization method
