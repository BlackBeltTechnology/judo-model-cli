## Why

The CLI can print a query result as Mermaid (`--mermaid`), but the flag is hidden from `--help`,
`query --mermaid` draws empty boxes (it only fetches `fqn _type name`), and the JSON-based
formatter mis-draws `graphql` results (the `abstract` flag shown as an attribute, no
cardinality, composition as a plain arrow, lost stereotypes, two-way relations drawn twice,
GraphQL errors rendered as a diagram with exit 0). There is no way to draw the whole model:
the only whole-model generator is a template Python script that parses the `.model` XML and the
Sirius `.aird`, so it cannot see unsaved CLI edits. On the real model a single per-package
diagram is unreadable (81 entities and 21 enums sit in one package), so a usable split is needed.

## What Changes

- `--mermaid` is listed in `--help` (no longer hidden).
- `query esm <EntityType|TransferObjectType|EnumerationType|ActorType> --mermaid` without
  `--select` draws full classes: it resolves the result FQNs to model elements and uses the
  same EMF-based generator as `mermaid model`. With `--select`, and for other types/models,
  the existing JSON formatter is used.
- JSON formatter fixes: `abstract` becomes a stereotype, relation cardinality is read from the
  relation items, a class first seen as a reference stub gets its stereotype when it is defined,
  `relationKind` COMPOSITION/AGGREGATION draw `*--`/`o--`, a two-way relation is drawn once.
- A result with GraphQL `errors` prints `error` lines and exits 2; no diagram.
- New command `mermaid model`: the in-memory ESM (unsaved edits included) as Mermaid
  classDiagrams. Options `--scope <fqn>`, `--depth <n>`, `--split aggregate|package|none`
  (default `aggregate`), `--kinds entity,enum,transfer,actor,operation` (default `entity,enum`),
  `--members types|names|none`, `--md`. Output on stdout; a size warning when a diagram exceeds
  Mermaid's render limits.
- New command `mermaid from <file|->`: turns saved `query`/`graphql` JSON output into Mermaid,
  locally (no daemon, reads stdin with `-`).

## Capabilities

### New Capabilities

### Modified Capabilities
- `mermaid-output`: the flag becomes visible; ESM class mapping is specified (stereotypes,
  required/derived members, cardinality, relation kinds, enums, external stubs); errors are not
  rendered; new requirements for `query --mermaid` auto-selection, `mermaid model` with splits
  and size guard, and `mermaid from`.

## Impact

- Code: `JudoModelServer` (option visibility, subcommand), `JudoModelClient` (local
  `mermaid from`), `QueryCommand`, `GraphqlCommand`, `util/MermaidFormatter`, new
  `commands/MermaidCommand` and `util/EsmClassDiagram`.
- Docs: `docs/commands/mermaid.md` (new), `query.md`, `graphql.md`, command index, skill docs.
- No new dependencies. Read-only: no model changes.
- The template's `agent-docs/domain/diagram_generator.py` can later call
  `judo-cli mermaid model --md` instead of parsing XML (outside this repo).
