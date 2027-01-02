# AGENTS.md — `src/test/java/hu/blackbelt/judo/cli/commands`

Unit tests for command-level message helpers of judo-model-cli: graphql read-error hints and transform stage names.

| File | Purpose |
| --- | --- |
| `ReadPathErrorsTest.java` | Tests `GraphqlCommand.validHint(GraphQLSchema, String)` on graphql read errors. FieldUndefined gives `valid datamembers · entitytypes`. Unknown where field gives `valid abstract · name`. Other messages expect null. Schema is hand-built. |
| `TransformStageMessageTest.java` | Tests `TransformCommand.stageMessage`. Picks the tatami work class nearest the failure in the stack and returns `transform esm2psm:` with the first line of the error. Without such a frame it returns `transform pipeline:`. Stack trace is set by hand. |
