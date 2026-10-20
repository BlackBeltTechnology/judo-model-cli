# Cross-Model Tracing

Trace an element through the transformation pipeline:

```
esm → psm → asm → rdbms
esm → ui
```

Tracing reads the **composite xmi:ids** the transformations write into every derived element, e.g.
`(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/Table`. No trace files
(`*-esm2psm.model`, …) are needed.

## Trace API

| Operation | Direction | Answers |
|-----------|-----------|---------|
| `forward(fqn, sourceModel, targetModel, includeInternal)` | downstream (esm → psm → asm → rdbms, esm → ui) | "what did this element generate?" |
| `backward(fqn, sourceModel, targetModel)` | upstream (rdbms → asm → psm → esm, ui → esm) | "where does this generated element come from?" |

- Model names are `esm`, `psm`, `asm`, `rdbms`, `ui` (case-insensitive).
- Every model a trace needs is loaded on demand — no priming query.
- `fqn` takes the full FQN in the **source model's style**, or a short name that is unique in that model.

## Forward Tracing

```bash
judo-cli -m model/demo.model graphql '{
  trace {
    forward(fqn: "demo::entities::Address", sourceModel: "esm", targetModel: "rdbms") {
      sourceFqn
      derivedElements { fqn type rule }
    }
  }
}'
```

```json
{ "data": { "trace": { "forward": {
  "sourceFqn": "demo::entities::Address",
  "derivedElements": [
    { "fqn": "demo.entities.Address", "type": "RdbmsTable", "rule": "Table" },
    { "fqn": "demo.entities.Address#demo.entities.Address#_id", "type": "RdbmsIdentifierField", "rule": "..." },
    { "fqn": "demo.entities.Address#demo.entities.Address#city", "type": "RdbmsValueField", "rule": "..." }
  ] } } } }
```

`derivedElements` is empty when nothing was derived in that model (for example an enumeration has no
RDBMS table).

### ForwardTraceResult

| Field | Description |
|-------|-------------|
| `sourceFqn` | FQN of the source element (the full FQN when a short name was given) |
| `sourceXmiId` | xmi:id of the source element |
| `sourceModelType` / `targetModelType` | The two models |
| `derivedElements` | `fqn`, `xmiId` (composite), `type` (EClass), `rule` (last transformation rule), `element { fqn _type modelType }` |

### `includeInternal`

By default bookkeeping elements are left out: `EAnnotation`, `EStringToStringMapEntry`,
`EGenericType` and PSM `Cardinality` holders (in ASM they are about 70% of the matches).
Pass `includeInternal: true` to get them.

## Backward Tracing

```bash
judo-cli -m model/demo.model graphql '{
  trace {
    backward(fqn: "demo.entities.Address#country", sourceModel: "rdbms", targetModel: "esm") {
      sourceFqn
      targetFqn
      hops { modelType fqn rule }
    }
  }
}'
```

```json
{ "data": { "trace": { "backward": {
  "sourceFqn": "demo.entities.Address#country",
  "targetFqn": "demo::entities::Address.country",
  "hops": [
    { "modelType": "esm",   "fqn": "demo::entities::Address.country" },
    { "modelType": "psm",   "fqn": "demo::entities::Address.country" },
    { "modelType": "asm",   "fqn": "demo.entities.Address#country" },
    { "modelType": "rdbms", "fqn": "demo.entities.Address#country" }
  ] } } } }
```

The chain stops at `targetModel`: with `targetModel: "psm"` the hops are psm → asm → rdbms.

### ChainResult

| Field | Description |
|-------|-------------|
| `sourceFqn` / `sourceModelType` / `sourceXmiId` | The queried (derived) element |
| `targetFqn` / `targetModelType` / `targetXmiId` | Its origin in `targetModel` |
| `hops` | `modelType`, `fqn`, `xmiId`, `rule`, `element { fqn _type modelType }` — from `targetModel` (first) to the queried element (last) |

## FQN Style per Model

| Model | Example |
|-------|---------|
| ESM, PSM | `demo::entities::Address.city` |
| ASM | `demo.entities.Address#city` |
| RDBMS | table `demo.entities.Address`, column `demo.entities.Address#demo.entities.Address#city`, foreign key `demo.entities.Address#country` |

## Where Derived Models Come From

Each derived model is taken from the first directory that has a matching file
(`*-psm.model`, `*-asm.model`, `*-rdbms_<db>.model`, `*-ui.model`):

1. the directory given by `transform --load` or `discard --derived --force --from <dir>`
2. `application/model/target/generated-resources/model/` (Maven build)
3. `application/model/target/cli-generated/` (`transform` output)

UI is looked for in `application/frontend-react/model/` first.

## Errors

Every problem is a GraphQL error and exit code 2; the message says what to do.

| Situation | Message |
|-----------|---------|
| Unknown FQN | `'demo::entities::Nope' not found in esm (esm FQN style: demo::entities::Customer.email)` |
| Short name matches several | `'city' is ambiguous in esm; use one of: demo::entities::Address.city, …` |
| Unknown model | `unknown model 'foo' (valid: esm, psm, asm, rdbms, ui)` |
| Wrong direction | `forward goes from a model to one derived from it (…); for psm → esm use backward(…)` |
| Model missing | `model 'ui' is not available: no *-ui.model in <dirs>; run transform, or discard --derived --force --from <dir>` |
| Model fails to load | `model 'rdbms' is not available: failed to load <file>: <reason>` |
| Element created by a transformation | `'…' in psm has no esm origin (…); it was created by the transformation itself` |

## Use Cases

```bash
# Database columns of one attribute
judo-cli -m model/demo.model graphql '{ trace { forward(fqn: "demo::entities::Address.city", sourceModel: "esm", targetModel: "rdbms") { derivedElements { fqn type } } } }'

# PSM operations generated for an entity
judo-cli -m model/demo.model graphql '{ trace { forward(fqn: "demo::entities::Address", sourceModel: "esm", targetModel: "psm") { derivedElements { fqn type } } } }'

# Which ESM attribute a column comes from
judo-cli -m model/demo.model graphql '{ trace { backward(fqn: "demo.entities.Address#demo.entities.Address#city", sourceModel: "rdbms", targetModel: "esm") { targetFqn } } }'

# Trace the CLI's own transform output
judo-cli -m model/demo.model transform
judo-cli -m model/demo.model discard --derived --force --from application/model/target/cli-generated
```

---

**Previous**: [Transformations](transformations.md) | **Next**: [Command Reference](../commands/graphql.md)
