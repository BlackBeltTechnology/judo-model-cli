# graphql — GraphQL schema, model registry, cross-model trace

| File | Purpose |
|------|---------|
| `ModelTransformationTracer.java` | `trace { forward backward }` from composite xmi:ids (no trace files). Loads every model it touches (`ModelSchemaRegistry.ensureLoaded`); FQN or unique short name; errors via `DataFetcherResult` → exit 2 (`traced`). `forward(..., includeInternal)` skips EAnnotation/map entries/Cardinality by default. `backward` stops at `targetModel`; `ChainResult` = `source*` (queried) + `target*` (origin) + hops target→source. Ctor takes `unavailableReason` (server `derivedModelProblem`). |
| `TraceRules.java` | Pure trace arg rules: `model` (case-insensitive, valid list), `pipeline`, `checkForward`/`checkBackward` (direction + fix hint), `hopModels`, `internal`, `simpleName`. `TraceException` = user error. |
