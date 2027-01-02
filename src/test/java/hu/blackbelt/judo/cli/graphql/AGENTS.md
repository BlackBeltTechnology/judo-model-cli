# AGENTS.md — `src/test/java/hu/blackbelt/judo/cli/graphql`

Unit and in-process tests for the graphql command and `EsmMutations` of judo-model-cli: mutation validation, positional resolution, error texts, count and trace rules.

| File | Purpose |
| --- | --- |
| `EsmMutationsReferenceErrorTest.java` | Tests `EsmMutations.setAttributes` with reference inputs. Unresolved FQN and incompatible target throw `MutationInputException` with a `valid` line. A valid target is wired. `buildSchema` tries to set a `resourceSet` field that `GenericModelSchema` does not declare, and swallows the `NoSuchFieldException`. |
| `EsmMutationsValidationTest.java` | Tests `EsmMutations.missingRequired` on an Unsafe-allocated instance. Attributes shadowed by a derived getter such as `getName` are never missing. An unset required attribute gives `error required field(s) missing on ...` and a `fix --set` line. |
| `GraphqlCountTest.java` | Tests the graphql `count` field on esm (before `transform`) and on psm, asm, rdbms and ui (after `transform`). A typed count must equal the `totalCount` of its list; an untyped esm count equals all elements of the resource. Runs on a copy of the DebateTest reference model. Unknown type gives `Unknown type ... in the esm model`. |
| `PositionErrorMessagesTest.java` | Reads the four `ERR_*` constants of `EsmMutations` by reflection and compares them with literal strings. Fails on any change of text or format placeholder. Does not test the formatted output. |
| `ResolvePositionTest.java` | Tests `EsmMutations.resolvePosition` for index, before, after and self exclusion. Ambiguous combinations and unknown siblings throw `EsmMutationException`. Blank before or after counts as absent. Uses an Unsafe-allocated `EsmMutations`. |
| `TraceRulesTest.java` | Tests `TraceRules` helpers: `model`, `pipeline`, `checkForward`, `checkBackward`, `hopModels`, `internal`, `simpleName`. Error messages name the opposite command, such as `backward(fqn: ...)`. |
