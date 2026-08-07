# Decision log — add-model-authoring-wizards

Chronological, deduplicated record of the key design decisions, mined from the
session transcript (`[N]` = the Nth user steering prompt in the session). Kept
here because this is a **living/exploratory** change — the *why* matters as much
as the *what*, and several decisions superseded earlier ones.

---

## Process / scope
- **Explore mode, no code, no commit, living spec.** Investigate caveats vs. the
  Sirius Designer by reading real Designer / `EsmUtils` / agent-docs (static, not
  runtime); findings flagged as claims-to-verify. Keep files untracked on
  `develop`. *Status: current.*

## Caveats that motivated the change `[0]–[6]`
- Duplicate FQNs exist in real models; V/F/T are **not** auto-created on TO
  creation; many `EsmUtils` pipeline helpers are unreachable from the CLI;
  **operation self-binding is impossible** via the reflective path `[2]`; enum
  ordinals need auto-assignment `[6]`. *Status: current (drove the seam + wizards).*

## Architecture — the seam `[3][4][5]`
- **DECISION:** wire `EsmUtils` into the CLI via a `ModelMutator` interface in
  `judo-cli-api` (anti-cycle; mirrors the existing `FqnResolver`), implemented in
  `judo-meta-esm` where typed casts are legal. — *because the CLI resolves EMF
  reflectively and can't reach typed `EsmUtils`.* *Status: current.*
- **DECISION:** keep FQN resolvers. — *the CLI is stateless (FQN-addressed); the
  Designer never resolves FQNs because it holds live object pointers `[5]`.*
  *Status: current.*

## Wizard model & granularity `[7][8]`
- **DECISION:** replace raw GraphQL mutations with **intent-shaped "wizard" JSON**
  (fillable intent fields, not exact metamodel fields) `[7]`. *Status: current.*
- **DECISION:** wizards exist **only for standalone Designer model elements**;
  nested elements (e.g. an attribute) are created **inline** within their parent
  or via `update` — never as orphan creates `[8]`. — *"too granular; why create an
  attribute that belongs to nothing."* *Status: current (supersedes "a wizard per
  object").*

## `generate*` booleans → the `next` indicator  ⭐ (the headline supersession) `[7][11][12]`
- Initially the create wizard carried `ui { generateView, generateForm,
  generateTable }` booleans `[7]`.
- **DROPPED.** — *"`generateView` just generates an **empty** UI element; a wizard
  should **fill** it" `[11]`.* Instead, the mutation **return / `next` message**
  offers creating a view/table/form via a **UI wizard that creates AND fills**
  `[12]`. *Status: current.* **Rationale: the `next` indicator guides contextual,
  filled UI creation far better than rigid boolean toggles that only scaffold
  empties.* This is the canonical example of "let the guidance drive creation."

## Verb family & naming discipline `[13][14]`
- **DECISION:** granular edits stay **co-equal** with bulk wizards for nuanced UI;
  `update` is itself a wizard whose body includes a `move` operation mirroring the
  Designer `[13]`. *Status: current.*
- **DECISION:** design `update` + `delete` fully; `create` = wizard. Drop
  irrelevant Designer verbs (**copy/duplicate**); keep `move` `[14]`.
- **NAMING DISCIPLINE:** never mingle **`move`** (reorder within the same parent)
  with **`relocate`** (cut+paste, change parent). *Status: current.*
- Later refinement: drop only `moveUp`/`moveDown` *sugar*; keep general `move`.

## Widgets `[15][16]`
- **DECISION:** catalog the default widgets (textWidget INPUT/TEXT, tabular
  reference, enumWidget COMBO/RADIO/TOGGLE_BUTTONBAR, booleanWidget
  CHECKBOX/COMBO/SWITCH) and **numeric formatting** (NumericType precision/scale,
  DataField formatValue/textMask) `[15][16]`. *Status: current.*

## Principal `[9]`
- **DECISION:** the actor wizard wires the **principal bidirectionally**
  (actor ↔ TO eOpposite). *Status: current.*

## The `next` system `[17][19][20][21][22]`
- **DECISION:** every mutation guides the next step — a **self-guiding CLI** `[17]`.
- **DECISION:** **domain/semantic next-rules are PRIMARY** over structural ones —
  this is how the agent never misses something `[20]`. *Status: current.*
- **DECISION:** non-structural rule example — an operation without an input TO
  should suggest creating an **input-only TO that must have a Form** (so the op,
  as a widget, runs and shows its dialog) `[19]`. *Status: current.*
- **DECISION:** classify next-steps by **cardinality**: MUST mandatory · OPT optional ·
  PICK path (choose 1-of-N or k-of-N) `[20]`. *Status: current.*
- **DECISION → REFINED:** add a "spine" to stop goal-drift after deep branching
  `[21]` → **"don't overbloat; merge the functionalities so they don't over-guide"**
  `[22]` → the 4 guidance sections were merged into one `next` object with three
  facets (source / cardinality / spine).

## Spine — demoted (research-backed supersession) `[24]`
- **DECISION:** the spine is **NOT** always-on in full. After web research
  (goal-drift is real → some re-grounding needed; but instruction-density degrades
  performance → don't over-steer), the spine became **minimal always-on**
  (north-star goal + open-MUST count + `judo-cli status` pointer) **+ full on-demand**
  via `judo-cli status`. *Status: current. **Supersedes** the always-on full spine
  from `[21]`.* — *"isn't the `next` enough? maybe this is oversteering."*

## Auto-apply / EsmUtils delegation `[26]`
- **DECISION:** create/update **delegate to the real `EsmUtils` pipelines** so the
  agent inherits the **identical** Designer cascade — verified: `createEntity`
  (self-Mapping), `createTwoWayRelation` (reverse member + partner),
  `createOperation` (output param), `createOperationBinding` (copy I/O/fault,
  MAPPED, binding=name), `addAllPages`, **`addFeaturesToRepresentations`**
  (auto-populate), `Services.addTransferObjectType` (mapped TO + attr bindings).
  *Status: current.* (Corrected an earlier wrong note: `setSelfBindingIfNeeded`
  does not exist.)
- **DECISION:** EMF `EList` via create is **append-only** → `move`/`relocate` to a
  position must do a **true reorder** (delete-and-reinsert preserving xmi:id).
  *Status: current.*

## End-to-end workflows `[27]`
- **DECISION:** capture real **page-building workflows** (e.g. a table page with
  operations) as a **connected graph wired through reference features**, grounded
  by querying the **rackinspect** model via the CLI (read-only). Evidence in
  `evidence/rackinspect-workflows.md`. *Status: current.* — *the earlier "Designer
  action → EsmUtils call" mapping was **not** what was asked; this replaced it as
  the workflow deliverable.*

## Generative development features `[28][29]`
- **DECISION:** capture the **general** generative features — (a) **custom
  implementation** (`customImplementation` → read-only `*.java.default` blueprint;
  generated signature derived from input/output/fault TOs) and (b) **TO attributes
  → the default generated interface** (dataType→widget, flags→behavior, default
  columns/fields, API/SDK DTO shape) — as **informational/teaching** guidance, NOT
  MUST mandatory steps. *Status: current.* — *consistent with the don't-over-steer
  stance from `[24]`.*

## CLI guiding-output format — web-research-grounded `[31]`
- **DECISION:** the guiding output is designed for an **LLM agent over bash reading
  stdout**. After web research on agent-CLI UX: (a) **hybrid** default — one output
  that is both human-readable AND machine-parseable (one record per next line:
  `<glyph> <why> <command>`); strict `--json` for parsers; `--verbose` for
  rationale+citation; `--no-next` to suppress. (b) Next-steps are **runnable
  `judo-cli` commands**, never prose or clickable links (corrects the earlier
  markdown-anchor framing). (c) **2-part actionable errors** (problem + `fix`
  command + `why`), on stderr, non-zero exit, **fail-fast** before side effects.
  (d) **Minimal by default** (token economy). *Status: current.*
- **REFINEMENT of the research** (validate, don't blindly apply): research said
  “templates beat literal commands (agents blind-copy literals).” For THIS tool we
  **resolve identity the CLI already knows** (model, parent FQN, verb, type) because
  FQNs are long and **duplicated** (caveat `[0]`) — forcing re-typing causes the very
  errors we prevent — and **placeholder only the genuine decision** param (enumerated
  inline). So: *runnable command with one hole to fill*, not a blank template, not a
  blind literal. Sources: Anthropic *Writing Effective Tools*; MCP tool-design
  patterns; “Backend Context Engineering” (verbose output wastes 30–50% of context).

## No icons — plain ASCII labels (web-research-grounded) `[32]`
- **DECISION:** the CLI output uses **plain ASCII only** — no Unicode glyphs/emoji
  (the earlier `✱ + ◆ ☆ ⊚ ⚡` are replaced by `MUST` / `OPT` / `PICK`, `goal:`,
  `open-mandatory:`, `SEM`). Evidence: GPT/Claude tokenizers split non-ASCII
  symbols into 3–7 tokens each (cost on every line); emoji/non-BMP chars cause
  unpaired UTF-16 surrogates → JSON parse failures / 500s / segfaults in tool-call
  serialization (llama.cpp #21660, claude-code surrogate tests); PUA/Nerd-Font
  glyphs render invisible in some agent CLIs (copilot-cli #3004); claude-code
  #28457 asked for plain English over Unicode; agent-CLI specs (clispec.dev,
  cli-agent-spec, posix-agent-standard, Terry Li “Seven patterns”) mandate ASCII/
  JSON with no decoration. The mandatory/optional/path **distinction is kept** —
  only the glyphs are dropped. *Status: current.*

## Write surface = commands; read = queries; GraphQL mutations = engine `[33]`
- **DECISION:** the agent-facing **write** surface is the `create`/`update`/`delete`/
  `move` **command syntax** (flat flags), NOT raw GraphQL mutations. Grounded in the
  current CLI: those commands already build + execute a GraphQL mutation internally
  (`CreateCommand.buildCreateMutation()` -> `schema.execute()`, Input-Container
  pattern) and print it. **Reads** use the `graphql` command (**queries**) to fetch
  state and enumerate decision options. **Raw GraphQL mutations** stay as the engine
  and an escape hatch (`graphql 'mutation{…}'`), not the primary affordance — they
  are bash-hostile (nested braces/quoting/multiline) and can't be emitted as clean
  one-line next-steps. **Nested create input** is a **JSON** payload to the wizard,
  never GraphQL syntax (one input language for the agent). *Status: current.*
  Rationale ties to `[31]` (next-steps are runnable bash commands) and `[32]` (ASCII).

## Typed flat commands beat query languages for LLMs (research) `[34]`
- **DECISION (refines `[33]`):** subagent web research confirmed and sharpened the
  surface choice. (a) **Writes** = typed flat-flag commands — function-calling/typed
  tools score ~8.4/10 (Claude) while LLM-authored GraphQL mutations “fail
  consistently on nested mutations” (IBM eval; QuerySculptor/Apollo-MCP exist
  *because* of this). (b) **Reads** = typed subcommands (`show`/`list`/`members`/
  `status`), NOT agent-authored GraphQL (schema hallucination + 55K-token schema in
  context; prior art wraps ops as tools). Raw `graphql` is a power/escape hatch
  only. (c) **Flatten params, avoid deep nesting** (LLMs hallucinate nested input);
  build incrementally via `update`. (d) **No inline JSON/GraphQL on the command
  line** — bash quoting corrupts it (`String!` history-expansion, quote chains);
  read structured payloads from **stdin/heredoc/`--file`**. (e) Highest reliability
  (<0.3% schema violation via constrained decoding) needs an **MCP/function-calling
  wrapper** — a future enhancement; a bash CLI approximates it with flat flags +
  strict validation + actionable errors. *Status: current.*
  Sources: function-calling reliability benchmarks (Claude/OpenAI/Gemini); IBM
  “Robust Evaluation of LLM-Generated GraphQL”; Apollo MCP / Cosmo / gqai prior art;
  CLI-token-economy (Infracost −79% tokens); bash-escaping bug reports.

## Consolidated, connection-first surface (research overhaul) `[35]`
- **DECISION:** a long-running subagent research overhaul (16 sources: BFCL/tool-
  explosion benchmarks, Unix orthogonality, JHipster JDL, Prisma/PrismaQL, Hasura,
  EMF, MDE+LLM papers, ontology->tools) **validated the user's connections-first
  hypothesis**. Apply: (a) **type is a parameter** (one `create -t <Type>`, not a
  command per element type); (b) **connections are first-class typed edges**
  (`connect`/`disconnect` over a closed edge-type set = the JUDO reference
  features), validated at call time; (c) **consolidate reads** under
  `show --format tree|json|members|status|graphql` (drop `list`/`members`/`status`/
  `next` as commands; next-steps embed in every result); (d) add an **OPTIONAL
  declarative `apply --file` DSL** (Prisma/JDL/Hasura desired-state reconcile) for
  bulk scaffolding alongside the incremental verbs. Resulting surface ≈ 9-11 verbs.
  *Status: current.*
- **JUDICIOUS PUSHBACK (validate, don't blindly apply):**
  1. The report's “99 tools -> <30% accuracy” is the **MCP/function-calling**
     tool-count cliff (BFCL/RAG-MCP). A **bash CLI** does not load 66 tool defs into
     context — the agent calls `create -t X` and discovers types lazily via
     `--schema`. So the catastrophe is overstated for our runtime; the
     simplification is still worth it and future-proofs an optional MCP wrapper.
  2. **Keep `fill`** (the report says fold into `prop set`) — it is a high-value
     non-CRUD domain verb (wraps `addFeaturesToRepresentations`); the report's own
     caveat #2 says keep non-CRUD domain verbs.
  3. **Keep `move` and `relocate` DISTINCT** (the report says merge `relocate` into
     `move --to`) — contradicts our hard naming-discipline decision; we keep them
     separate.
  4. Kept `create`/`update`/`delete`/`move` names (match the EXISTING CLI) instead
     of renaming to `node add`/`prop set`/`edge bind` — less churn, same shape.
- Sources: tool-explosion/BFCL benchmarks; Anthropic “Writing Effective Tools”;
  JHipster JDL + jhipster-mcp; Prisma/PrismaQL; Hasura metadata; EMF; MDE+LLM
  (ATLAS, MDPI domain-model gen); ontology->tools (Zhou 2026). See `design.md` §0b.

## Fill-only wizard surface; connections are fields; GraphQL leaves the surface `[36]`
- **DECISION (refines `[33]`/`[34]`/`[35]`):** the agent NEVER authors a query
  language. The only input is **filling typed fields of a per-type wizard** (the
  input schema behind `create -t <Type>`, discovered via `--schema`). **Connections
  are typed reference fields** of those wizards (`mapping.target`, `dataFeature`,
  `relationFeature`, `binding`, `operation`, `target`, `principal`, `access`) —
  filled like any field, validated at call time. **The `connect`/`disconnect` verb
  is DROPPED** (it was an over-literal reading of “connections-first”; the research
  required *typed* connections, which a field satisfies). **GraphQL leaves the agent
  surface** entirely — it is the internal engine wizards compile to; a `graphql`
  command may exist for humans/debug only. *Status: current.*
- **Why GraphQL ≠ tool-call despite both “having a schema”** (the key insight):
  tool-call/structured-output schemas bind at **generation time** (constrained
  decoding — the model *cannot* emit invalid tokens, <0.3% errors); a GraphQL schema
  binds at **execution time** (server validates *after* the model writes free text),
  so an LLM-authored GraphQL string gets no generation-time guarantee and
  hallucinates against a huge unfamiliar schema, deeply nested, through bash quoting.
  “Fill typed fields” (wizard/flags/JSON form) beats “author a statement in a query
  language.” The fixes for GraphQL (persisted ops + fill-the-variables, or
  constrained-decode the grammar) all collapse back to the fill-the-form pattern.
- **Surface shape:** bash = flat `--set <field>=<value>` flags + JSON payload via
  stdin/`--file` for nested; ideal = an **MCP `create` tool with a
  discriminated-union schema keyed by `type`** (one constrained-decoded form, not 85
  tools). Keep wizards for standalone elements; nested = shallow fields or
  `update --add`.

## Wizard format by element kind: flat structural vs shallow discriminated UI tree `[37]`
- **DECISION (refines `[34]`'s blunt “flatten everything”):** a second research overhaul
  (Carrick/Kalvium depth benchmarks, JSONSchemaBench, planning-horizon paper,
  XGrammar/llguidance, CopilotKit/v0/Builder.io prior art) settled the wizard FORMAT:
  - **Structural** (entity/TO/enum/operation/access/types) = **flat incremental
    fills** (`--set` flags; `create` then `update --add`). Schema known upfront, no
    polymorphism/recursion — most reliable.
  - **UI trees** (view/form/table+widgets) = **one-shot SHALLOW (≤3 levels) nested
    wizard**, widgets as a **discriminated union keyed by a required `type` field**
    (NOT `oneOf`/`anyOf` — broken across providers); deeper parts via `fill`/
    `update --add` once the parent is fixed. Passed via stdin/`--file`. Validate +
    retry (≤2) since bash has no constrained decoding.
- **The user was right (and corrected me):** (a) LLMs ARE good at continuing lists
  (flat arrays 100% adherence even where 7-level nesting fails 0% — Carrick), so a
  `widgets:[…]` array SUITS autoregressive models at shallow depth; (b) you genuinely
  CANNOT show a fixed form upfront for a dynamic/recursive UI tree (the model decides
  the widget set) — so pure flat-incremental is wrong for UI. My earlier
  “flatten/avoid nesting” holds ONLY for structural elements.
- **Depth is the enemy, not nesting:** ≤3 lvl ~100%; 4 lvl ~2x errors; 5–7 lvl
  catastrophic (silent string-wrapping). Polymorphic arrays need a `type`
  discriminator emitted first, never schema-level `oneOf`.
- **Constrained decoding** fixes FORMAT not SEMANTICS and exists only at the
  API/function-calling layer (or local XGrammar/llguidance), NOT bash → reinforces
  shallow + validate + retry; the MCP discriminated-union form `[36]` is the ideal.
- Sources: Carrick structured-output benchmark; KalviumLabs depth study;
  JSONSchemaBench (2501.10868); “Do Agents Need to Plan Step-by-Step?” (2605.08477);
  XGrammar/llguidance; CopilotKit A2UI / Builder.io one-shot UI-tree prior art.

## Mirror the Designer: flat per-element + tree, NOT nested wizards `[38]`
- **DECISION (supersedes the UI-tree part of `[37]`):** parallel subagents inspected
  the real Designer. `description/esm.odesign` (24,760 lines): the properties panel
  is **FLAT, one element at a time** (`var:self`); **containment is the tree**, not
  the panel; a child is created by **select parent -> New child -> edit flat
  properties**; **NO nested-document editing exists**. The `designer-wizard` project
  is just a **New Project** wizard (3 flat fields) + a declarative **template
  model**. So: **drop the one-shot nested `widgets:[…]` UI wizard.** EVERY element
  (structural AND UI) is authored the SAME flat way: `create -t <Type> --ns
  <parentFqn> --set <field>=<value>` (= “New child + properties panel”), containment
  via parent FQN, tree grown incrementally with next-step guidance. Per-type fields
  = the element's **properties-panel descriptors** (incl. state-conditional fields),
  via `--schema`. Bulk = `fill` (auto-populate) + `apply --file` (template model).
  *Status: current.*
- **Why this beats the nested wizard:** uniform across all 66 types; no
  polymorphic/`oneOf`/recursion reliability problems; dissolves “can't show the form
  upfront” (each node's form is its panel; the tree is incremental) — which is
  exactly how the Designer already solves it for humans. The autoregressive-list
  benefit from `[37]` is recovered by `fill` (one call populates a page) without an
  imperative nested document.
- Evidence: `designer/description/esm.odesign` (flat `var:self` panel, tree
  containment, dialog-create children); `designer-wizard` (`EsmModelWizard` +
  `DefaultEsmTemplateModelProvider`/`EmptyEsmTemplateModelProvider` template models).
- **The wizard = the element's COMPLETE properties window.** Every element exposes
  its full attribute/setting set in one flat form; the per-type wizard exposes
  exactly that complete set (fill any subset at `create`, edit via `update --set`),
  `--schema` returns the whole form + marks state-conditional fields. Real per-type
  field lists extracted from `esm.odesign` into
  `evidence/designer-property-panels.md` (e.g. Operation: Name/OperationType/
  Modifier/Cardinality/customImplementation/FeaturesAsOptional/RangeType/
  RangeExpression/operationBody/faults; Access conditional Cardinality+
  GetterExpression when accessType==DERIVED). UI-widget panels (DataField/Column/
  …) are not in the `.odesign` extensions — their fields fall back to the ecore
  features (`evidence/esm-metamodel-parts.md`); flagged to confirm the EEF source.

## Feature-bound widgets: place a feature, CLI auto-selects the EClass `[39]`
- **DECISION:** there is no agent-named "OperationForm"/"DataField"/etc. Mirroring the
  Designer's "Feature from transfer object" action, the agent **places a FEATURE in a
  container** and the CLI **auto-selects the widget EClass** from (container kind x
  feature kind): `update <containerFqn> --add feature --feature <featureFqn> [--as <role>]`.
  Container(view/form/group): attribute->DataField, relation->TabularReferenceField,
  operation->OperationForm (= a button; plain if no input, dialog if input TO).
  Tabular(table): attribute->DataColumn (or DataFilter via `--as filter`),
  relation->RelationColumn, operation->TableOperation (`--as rowAction|tableAction|bulkAction`).
  `fill` does this for all features at once. The agent never names the 7 feature-bound
  widget EClasses; non-feature widgets (Group/TabBar/Divider/Icon/TextField/
  ActionGroup/ActionButton) stay `create -t <Type>`. *Status: current.*
- **Verified in code:** `EsmContextMenuActionProvider` "Feature from transfer object"
  (DESIGNER:2550-2593) dispatches DataFeature->addDataField, RelationFeature->
  addTabularReferenceField, Operation->addOperationForm; tabular path (DESIGNER:1177-1451)
  -> addDataColumn/addDataFilter/addRelationColumn/addOperationFormToTable*; bulk
  `EsmUtils.addFeaturesToRepresentations` (5064) does the same mapping. Extends the
  connectors/auto-select theme: don't hand-pick a derivable EClass.
- **Ergonomics (confirmed answers):** (a) the result ECHOES the resolved EClass + new
  FQN + role per placed feature (the agent didn't name the EClass, so the CLI must
  tell it — the return contract already carries `created[]{role,fqn,type}`); (b)
  `--feature` takes a LIST (`name,vatId,active`) for mass add, `fill` for all;
  (c) features use SHORT NAMES resolved against the container's feature-source TO
  (no full FQN — cuts the FQN-retyping caveat); (d) placeable features come from
  `show <container> --candidates feature` + inline `next:` enumeration + invalid->error.

### [40] An entity is ALREADY a default mapped TO -> "project a TO" is OPT, not MUST

**Trigger:** "allegedly create creates a default TO for an entity, we don't need a
MUST after create to create those; it is OPT if the user wants another scoped TO
that provides data from that entity."

**Verified in code (the earlier claim was unfounded — its design-table row had an
empty source column):**
- `esm.ecore:140` — `EClass name="EntityType" eSuperTypes="#//structure/TransferObjectType"`.
  An EntityType **IS** a TransferObjectType; it inherits `attributes`, `relations`,
  `operations`, `mapping`, and the `view`/`form`/`table` containments.
- `EsmUtils.createEntity:3319-3332` — creates a `Mapping` with `target = entity`
  (self-mapping) on every entity.

**Therefore** a freshly created entity is a complete, mapped, directly usable TO:
it can be `fill`ed, given pages, and targeted by an `Access`. The old next-step
"MUST create a TransferObjectType (entities aren't UI-exposed)" was **false** on
both halves and wrongly gated completion.

**Decision:** an EntityType emits **no mandatory** TO-projection step
(`open-mandatory: 0` on a fresh entity). A separate TO is **OPT**, for a *scoped
projection*: a `mapping.filter`, a member subset, per-actor scoping, or a distinct
payload shape. `fill <entityFqn>` is also offered as OPT (it is self-mapped).
Applied in `cli-format-catalog.md` (EntityType), `design.md` (semantic-rule table),
`flows/build-table-page.md` (Phase 1 + a Phase 2 rationale note), and a new spec
invariant + scenario.

**Convention nuance kept:** service-scoped TOs remain the *recommended* shape for
actor-facing pages (they isolate the domain entity from per-actor CRUD/filters) —
but that is guidance, not a completion gate.

### [41] relationKind is decided by the LAYER; two-way is entity-only (Designer authoritative)

**Trigger:** "the OneWayRelation has a rule to never use ASSOCIATION, isn't it
AGGREGATION? what does the designer say?"

**The retired rules** (both cited *advanced-modeling-patterns §5*):
- "entity relation never ASSOCIATION (AGGREGATION/COMPOSITION only)"
- "two-way asymmetric (owner-collection AGGREGATION / child ASSOCIATION), ≥1 end `lower=0`"

**Authority: the Designer** (user ruling: “only the Entity layer has two-way
relations, TO has aggregation only, take Designer as authoritative”). EVL is kept
as a cross-check; the agent-docs prose is superseded where it disagrees.

**The model — the LAYER decides the kind:**

| layer | plain reference | owning / containment | two-way |
|---|---|---|---|
| **EntityType** | `ASSOCIATION` (ecore default) | **`COMPOSITION`** | **yes — entity-only** |
| **TransferObjectType** | `ASSOCIATION` | **`AGGREGATION`** | **never** |

`COMPOSITION` is **entity-only**; `AGGREGATION` is **TO-only**. They are the same
“owning” role on their respective layers, which is why binding projects
`COMPOSITION`→`AGGREGATION` and `ASSOCIATION`→`ASSOCIATION`
(`createRelationBinding`, esm.odesign:3008-3023).

Designer controls confirm the split: entity relations get a **Composition**
checkbox toggling `COMPOSITION⇄ASSOCIATION` (esm.odesign:17632); TO relations get
an **Aggregation** checkbox toggling `AGGREGATION⇄ASSOCIATION` (esm.odesign:18917).
AGGREGATION is never offered on an entity relation, COMPOSITION never on a TO one.

**Two-way is entity-layer only** — a TO never holds a `TwoWayRelationMember`; TO
relations are always one-way (`TwoWayRelationContainerIsEntityType`). Two-way must
be `STORED`, never `COMPOSITION` either end, and `AGGREGATION` on one end forces
`ASSOCIATION` on the partner. `createTwoWayRelation` (EsmUtils:3479) sets no kind,
so both ends start at the ecore default `ASSOCIATION` (esm.ecore:271).

**Two distinct errors were found:**
1. **Layers inverted.** The retired rule put `AGGREGATION` on the entity layer and
   banned `ASSOCIATION` there. In fact `AGGREGATION` is the **TO-layer** kind and is
   never offered on an entity relation, while `ASSOCIATION` is the entity default.
2. **Severity overstated.** “≥1 end `lower=0`” is an EVL **critique** (warning),
   not a constraint — so it is OPT and must not gate completion. We had it as MUST.

**Doc conflict (superseded).** `advanced-modeling-patterns.md:194-202` asserts both
retired rules, including “on an entity every unidirectional relation must be
`AGGREGATION` or `COMPOSITION`; `ASSOCIATION` is reserved for TO-to-TO relations.”
That inverts the layer model and no EVL constraint implements it. The doc's quoted
EVL messages are real but describe the *pairing* constraints
(`AggregationOnBothSidesAreNotAllowed`, `TwoWayRelationIsNotComposition`) — they
forbid AGGREGATION+AGGREGATION and COMPOSITION; they do **not** mandate an
AGGREGATION owner. Designer authoritative; doc correction to be raised upstream.

**Method note.** Both bad rules *had* citations, so the "empty source column"
heuristic that caught `[40]` would have missed these. Citation presence is not
sufficient — the cited source must be read, and where a doc and an executable
validator disagree, **the validator wins**.

### [42] The rule layer is DERIVED from four sources, not hand-written

**Trigger:** after `[40]`/`[41]` and a full Designer audit (~18 more wrong or
unsupported rules), plus: *"the EVL would be good except EVL usually does not cover
what the designer covers (non-existent button or options) — we need to collect both
and take both findings without duplicates: what EVL gates and what designer allows."*

**Problem:** every failure had the same shape — a claim checked against ONE source
when the truth lived in another. Hand-curated prose cannot keep up: we documented
~30 rules; the EVL alone has 240, and the Designer contributes hundreds more that
EVL never expresses.

**Decision:** generate the rule layer with `tools/extract-rules.js` from four
sources, merged and deduped (full method in `tools/README.md`):

| id | source | answers | catches |
|---|---|---|---|
| **A** | Designer (`esm.odesign` panels/options/pickers, New> menu) | *what can I even express?* | absent buttons/options/pickers |
| **G** | EVL (`constraint`=ERROR/MUST, `critique`=WARNING/OPT) | *what fails validation?* | constructible but rejected |
| **E** | ecore (`lowerBound`, `defaultValueLiteral`) | *what must be set?* | mandatory features |
| **F** | EsmUtils factories | *what is already done?* | auto-created ⇒ suppress next-step |

**The asymmetry that makes A mandatory:** the CLI **bypasses the Designer**, so an
*A-only* rule (Designer won't offer it, EVL silent) is one where **the CLI is the
only guardrail** — exactly the class that produced `[41]`. An EVL-only extraction
would have missed it entirely.

**Dedup:** rules key on `(type, subject)`, with the EVL subject recovered by parsing
the `check` expression. A rule attested by both Designer and EVL is ONE rule with
TWO citations. Classes: `A^G` (unafforded AND gated) · `A-only` (CLI sole guardrail)
· `G-only` · `E` · `F`.

**Validation:** the extractor reproduces all three known bugs — `[41]` falls out as
RelationKind-per-panel (entity: ASSOCIATION/COMPOSITION; TO: AGGREGATION/ASSOCIATION)
with no prose input; `[40]` appears under F; the `lower=0` rule emits as OPT/WARNING.
Seven bring-up defects were found and fixed (see `tools/README.md`), including an
`enumOption` undercount 18→147 that revealed conditional option sets such as
`OperationType::ABSTRACT` being offered **only when `model.advanced`**.

**Honesty note:** the `A-only` count (304) is mostly `panelField`/`candidateFilter`
**inventory** (the `--schema`/`--candidates` surface), NOT prohibitions. Genuine
"Designer refuses and EVL is silent" prohibitions are a few dozen. Do not quote 304
as a guardrail count — an earlier draft of this analysis did, and it was wrong.

**Status:** the tool and `rules.json` land now; regenerating the catalog's MUST/OPT
layer from `rules.json` is the next step, not yet done.

---

### Supersession summary
| earlier | superseded by | trigger |
|---|---|---|
| wizard per object `[7]` | wizards only for standalone elements `[8]` | "too granular" |
| `generateView/Form/Table` booleans `[7]` | `next`-offered UI wizard that creates+fills `[12]` | "generateView makes an empty element" |
| always-on full spine `[21]` | minimal always-on + on-demand `status` `[24]` | research on over-steering |
| Designer-action→EsmUtils mapping `[26]` | connected-graph page workflows `[27]` | "not the workflows I requested" |
| markdown clickable next-steps (catalog v1) | runnable `judo-cli` command lines (hybrid, --json) `[31]` | "this is a CLI driven by a coding agent via bash" |
| Unicode cardinality glyphs `✱ + ◆ ☆ ⊚` | ASCII labels `MUST/OPT/PICK`, `goal:`, `open-mandatory:` `[32]` | "do we need the icons?" + tokenization/JSON-safety research |
| 14 commands + per-type wizards; `list`/`members`/`status`/`next` as commands | ≈9-11 verbs; type-as-param; ~~connect/disconnect edges~~; reads under `show --format`; optional `apply` DSL `[35]` | "a lot of commands" + connections-first research overhaul |
| `connect`/`disconnect` verb; GraphQL as agent escape hatch `[35]` | connections are typed **fields** (no verb); GraphQL is **engine-only**; input = filled per-type wizard / JSON form `[36]` | "connect is weird; isn't a JSON form better; why is GraphQL not working" |
| blunt “flatten everything / avoid nesting” `[34]` | case split: structural=flat; UI tree=shallow one-shot discriminated `[37]` | "can't show the full form upfront" |
| one-shot nested `widgets:[…]` UI wizard `[37]` | **uniform flat-per-element + tree containment** (mirror the Designer); bulk via `fill`/`apply` `[38]` | "I don't understand why we'd need this" + Designer uses a flat panel, never nested editing |
| EntityType MUST "create a mapped TO (entities not UI-exposed)" | **OPT scoped projection** — an entity is already a self-mapped default TO `[40]` | "create creates a default TO for an entity" + verified `EntityType:TransferObjectType` (esm.ecore:140) and `mapping.target=self` (EsmUtils:3328) |
| hand-written prose rule layer (~30 rules, doc-sourced) | **derived** layer from Designer+EVL+ecore+factories, merged/deduped `[42]` | 3 rules proven wrong + ~18 more found by audit; "EVL does not cover what the designer covers — collect both without duplicates" |
| "entity relation never ASSOCIATION" + "two-way asymmetric AGGREGATION/ASSOCIATION, ≥1 end lower=0 (MUST)" | **layer decides the kind** — entity: ASSOCIATION\|COMPOSITION, TO: ASSOCIATION\|AGGREGATION; two-way = **entity layer only**; `lower=0` is a **critique/OPT** `[41]` | "isn't it AGGREGATION? what does the designer say?" → "only Entity layer has two-way relation! TO has aggregation only! Take designer as authoritative" |
