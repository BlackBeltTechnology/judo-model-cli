## 1. ESM generator (EMF)

- [x] 1.1 `util/EsmClassDiagram`: build classes/edges for a set of ESM elements per the "ESM class mapping" (stereotypes, typed members with `[1]` and `/`, cardinality, `-->`/`*--`/`o--`, two-way once, `<|--`, enums with `..>`, transfer `maps`, actor principal, operation methods, `<<external>>` stubs, unique ids). Verify: `EsmClassDiagramTest` on a fixture model asserts each mapping line.
- [x] 1.2 Scope selection: `--scope` (model/package/element via FQN, `id:`, short name), `--depth n` neighbourhood (in + out), `--kinds`, `--members`. Verify: unit tests for depth 0/1 and kinds filter.
- [x] 1.3 Splits: `aggregate` (composition closure, `standalone`, `transfer objects`, `actors`, ordered by size), `package`, `none`. Verify: unit test with Order/OrderLine/Country fixture.
- [x] 1.4 Size guard: >500 edges or >50000 chars → `warn diagram ...` + `fix ...` on stderr. Verify: unit test with a synthetic large diagram.

## 2. Commands

- [x] 2.1 `commands/MermaidCommand` with subcommand `model` (options above, `--md`, auto-markdown for >1 diagram, `error`+`valid`+exit 2 on bad values); register on `JudoModelServer`. Verify: picocli unit test for bad `--split`, `--kinds`; smoke on the real model.
- [x] 2.2 `mermaid from <file|->` run locally in `JudoModelClient` (no daemon), using `MermaidFormatter`; errors in input → `error` lines, exit 2. Verify: unit test on saved JSON; smoke with a pipe from `query`.
- [x] 2.3 Unhide `--mermaid` with a description. Verify: `query --help` and `graphql --help` list it.
- [x] 2.4 `QueryCommand`: `esm` + drawable type + no `--select` + `--mermaid` → resolve result FQNs and draw with `EsmClassDiagram`. Verify: smoke shows typed attributes and cardinality.
- [x] 2.5 `QueryCommand`/`GraphqlCommand`: result with `errors` → `error` lines, no diagram, exit 2. Verify: smoke with an unknown field.

## 3. JSON formatter fixes

- [x] 3.1 `MermaidFormatter`: cardinality from relation items, `abstract` as stereotype (not attribute), stub upgraded with `_type`, `relationKind` arrows, two-way drawn once, quoted target-end cardinality format. Verify: `MermaidFormatterTest` cases per bug; existing tests adjusted only where the spec changed.

## 4. Docs and verification

- [x] 4.1 `docs/commands/mermaid.md` (new), update `query.md`, `graphql.md`, `index.md`; sync `.pi/skills/judo-cli/docs`, SKILL.md command table; `AGENTS.md` rows. Verify: links resolve; no stale "hidden" wording.
- [x] 4.2 Real-model check: `mermaid model --md` on a copy of a large model; render every diagram with Mermaid in a browser; no parse errors; screenshots reviewed. Verify: render script reports 0 errors.
- [x] 4.3 `mvn package` green, `openspec validate add-mermaid-model-diagrams --strict` passes.
