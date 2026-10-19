## Context

`--mermaid` is a global, hidden, inherited option on `JudoModelServer`; `QueryCommand` and
`GraphqlCommand` pass the JSON result to `util/MermaidFormatter` (JSON → classDiagram). Commands
run inside the daemon, whose working directory is not the client's; the client
(`JudoModelClient`) forwards argv. A prototype of the mapping on the real model (81 entities,
21 enums, 218 relations in one package) showed that a single per-package diagram renders as an
unreadable strip, while 38 aggregate roots (largest 15 entities) give readable diagrams.

## Goals / Non-Goals

**Goals:**
- One EMF-based ESM generator shared by `mermaid model` and `query esm <Type> --mermaid`, so
  the same element draws identically on both paths.
- Correct the JSON formatter for `graphql`/`mermaid from`, which cannot use EMF.

**Non-Goals:**
- PSM/ASM/RDBMS/UI whole-model drawing (they keep `query ... --mermaid` / `mermaid from`).
- erDiagram, PlantUML, image rendering, Sirius `.aird` layouts.
- Writing files from the daemon (`-o`): output is stdout; redirect with `>`.

## Decisions

1. **Two generators, one per input.** `EsmClassDiagram` walks EMF objects (types, required,
   derived, relation kind, partners, mapping, principal all available exactly);
   `MermaidFormatter` stays the JSON path and only gets bug fixes. Alternative — build
   `mermaid model` by running GraphQL and feeding JSON to the formatter — rejected: the JSON
   loses partner/kind detail unless every query is hand-tuned, and it is slower.
2. **`query --mermaid` resolves FQNs, not JSON.** When `--select` is absent and the type is
   drawable, the query result's `fqn`s are resolved with the ESM schema resolver and passed to
   `EsmClassDiagram` with `only = results`. With `--select` the user controls fields, so the JSON
   formatter keeps drawing exactly what was queried (backward compatible).
3. **`mermaid` is a daemon subcommand; `mermaid from` is intercepted in the client.** `from`
   needs no model and must read the client's stdin and resolve paths against the client's cwd;
   the client runs it locally before any daemon start (as `--help` is answered locally).
4. **Default split = aggregate.** Roots = in-scope entities not targeted by a COMPOSITION from
   another in-scope entity; each root's composition closure is one diagram; single-entity roots
   are pooled into `standalone`. Package split stays available (`--split package`) for models
   that are organised by package.
5. **Ids.** Simple name when unique among the diagram's classes; otherwise
   `<pkg>_<name>` with a `["Name"]` label. Ids are sanitized to `[A-Za-z0-9_]`.
6. **Size guard on stderr.** Mermaid's defaults are `maxEdges` 500 and `maxTextSize` 50000;
   exceeding them prints `warn` + `fix`, the diagram is still printed (the user may raise the
   limits in their renderer).
7. **Flag visibility.** Unhide the global `--mermaid` with a description; it stays inherited so
   both `--mermaid query ...` and `query ... --mermaid` keep working. It therefore also shows in
   other subcommands' help; the description says it applies to `query` and `graphql`.

## Risks / Trade-offs

- [Two generators can drift] → the ESM mapping is specified once (spec "ESM class mapping"); unit
  tests cover both paths on the same fixture for stereotype, cardinality and relation kind.
- [Large models still produce big aggregates] → `--scope`/`--depth` and `--members none`; the
  size warning names the diagram.
- [Mermaid label syntax `id["Label"]` needs Mermaid ≥ 10] → only used on name collisions;
  verified by rendering in the smoke test.
