# util — shared helpers

| File | Purpose |
|------|---------|
| `EsmClassDiagram.java` | ESM → Mermaid classDiagram straight from EMF. `collect(scope,kinds)`, `neighbourhood(root,center,depth,kinds)`, `split(elements, AGGREGATE|PACKAGE|NONE, ...)`, `draw(title, only, kinds, members)`, `kindOf`, `card`. Spec mermaid-output "ESM class mapping". See change: add-mermaid-model-diagrams. |
| `MermaidFormatter.java` | JSON (query/graphql) → classDiagram. `errors(json)` (callers print `error`, exit 2), `toMermaid(json)`. Abstract → stereotype, stub upgrade, relation-item cardinality (target end), `relationKind` arrows, two-way once, ESM generalizations. See change: add-mermaid-model-diagrams. |
| `RequestLogging.java` | Per-request daemon logging. `open(writer, level)` tags thread (MDC `judoRequest`), TurboFilter applies request level (CLI loggers `hu.blackbelt.judo.cli` at level, libraries floor INFO), appender writes `LOG:[LEVEL] msg` per line; client prints `LOG:` lines to stderr. Untagged worker lines go to every open request at that request's level; daemon threads (persistence, watchers) never. `applyProcessLevel`, `levelFor`, `verbose/quiet/conflict(args)`. Never mutates root level per request. |
| `RequestOptions.java` | Per-request `-q`/`--mermaid` (ThreadLocal, from the request args anywhere). `open(args)` in `JudoModelServer.executeCommand`; `quiet()`/`mermaid()` return empty outside a request. `JudoModelServer.isQuiet/isMermaid` read it first: the shared picocli fields race across concurrent requests. |
