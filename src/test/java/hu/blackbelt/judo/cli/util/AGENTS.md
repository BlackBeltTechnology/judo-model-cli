# AGENTS.md — `src/test/java/hu/blackbelt/judo/cli/util`

Unit tests for judo-model-cli utilities: GraphQL string escaping, derived-attribute overrides, ESM class diagrams, Mermaid output, and per-request logging and options.

| File | Purpose |
| --- | --- |
| `CommandUtilsTest.java` | Round-trips values through `CommandUtils.escapeGraphQL` and the graphql parser. Covers newline, CRLF, backslash, quote, tab and the empty string. Compares the parsed `StringValue` with the input (JNG-6545). |
| `DerivedAttributesTest.java` | Tests `DerivedAttributes.findGetterOverride` and `readEffective` on synthetic EClasses. Covers bare-name and `getXxx` operations, parametrised and type-mismatched ones, supertypes and caching. No generated class exists, so `readEffective` falls back to `eGet`. `ignoresParametrisedOperation` declares an `EAttribute` it never uses. |
| `EsmClassDiagramTest.java` | Tests `EsmClassDiagram` on a hand-built ESM model through `draw`, `collect`, `neighbourhood` and `split`. Checks abstract stereotype, cardinalities, two-way relation drawn once, FQN ids for duplicate names, and transfer and actor arrows. |
| `MermaidFormatterTest.java` | Tests `MermaidFormatter.toMermaid` and `errors` on ESM JSON. Errors are listed, not drawn; null data gives `no data`. `abstract` becomes `<<Abstract EntityType>>`. Two-way relations are drawn once. Composition, aggregation and plain arrows are checked. |
| `RequestLoggingTest.java` | Tests `RequestLogging`: `levelFor`, `applyProcessLevel`, `verbose`, `quiet`, `conflict`, and per-request routing with the `LOG:` prefix. Threads named `persistence-thread` are not routed to a request. One concurrency test uses fixed 150 ms sleeps to overlap two requests. |
| `RequestOptionsTest.java` | Tests `RequestOptions.open` and its `quiet()` and `mermaid()` values. Flags are read from any position in the request args. Outside a request both are empty. The concurrency test overlaps two threads with 50 ms and 150 ms sleeps; its assertions also hold without the overlap. |
