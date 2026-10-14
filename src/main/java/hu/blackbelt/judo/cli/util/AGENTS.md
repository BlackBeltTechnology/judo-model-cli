# util — shared helpers

| File | Purpose |
|------|---------|
| `EsmClassDiagram.java` | ESM → Mermaid classDiagram straight from EMF. `collect(scope,kinds)`, `neighbourhood(root,center,depth,kinds)`, `split(elements, AGGREGATE|PACKAGE|NONE, ...)`, `draw(title, only, kinds, members)`, `kindOf`, `card`. Spec mermaid-output "ESM class mapping". See change: add-mermaid-model-diagrams. |
| `MermaidFormatter.java` | JSON (query/graphql) → classDiagram. `errors(json)` (callers print `error`, exit 2), `toMermaid(json)`. Abstract → stereotype, stub upgrade, relation-item cardinality (target end), `relationKind` arrows, two-way once, ESM generalizations. See change: add-mermaid-model-diagrams. |
