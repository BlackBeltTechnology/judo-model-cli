# 0035 — Nested FQN without the model-name prefix does not resolve

**Status: closed (2026-10-27).** `GenericModelSchema.resolve` retries with the model name prefixed (`ApiMigrationRegressionTest.fqnWithoutModelPrefixResolves`).

Source: model-reconstruction (DebateTest, 3rd run), 2026-10-27. 115 failed commands.

## What happens

`create -t Unit --ns measures::Mass -n kilogram` failed with `error Container not found: measures::Mass` (no `valid`/`fix`), while top-level short names (`--ns measures`) resolve. `recon.sh describe` prints paths without the model prefix, so this is the form a user tries first.
