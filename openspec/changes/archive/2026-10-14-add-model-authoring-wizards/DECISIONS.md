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

### [43] No MUST — EsmUtils is built in; the CLI surfaces effects + generated-hook KEYS only

**Trigger:** "MUST makes no sense — the EsmUtils calls should cover it as built-in
calls. All should be suggestions, but always surface what the model change does and
what happens after generation." + "generates hook: hook key — we index all of them
in a single .db and use kb_get."

**Decision:**
- **Drop the `MUST`/`OPT`/`PICK` cardinality, the `open-mandatory` count and the
  drift guard.** Everything EsmUtils can do is applied as a built-in cascade
  (`research/esmutils-mutators.md`, 73 mutators). What is left is the author's
  choice → plain `suggest` lines. EVL stays the validity safety net.
- **Every mutation result surfaces three things:** `did` (the model delta incl.
  auto-created children + the EsmUtils pipeline), `hook` (generated-code extension
  points switched on by this change), `suggest` (optional next commands).
- **The CLI prints hook KEYS + concrete code identifiers only — no file paths,
  never descriptions.** (The key finds the docs; the identifier is grep-able in
  the generated code.) Descriptions live in the knowledge base.
- **Division of labour:** a NEW pi package registered in
  `judo-esm-fullstack-project-template` (owned by the template, not this CLI)
  (a) indexes the template `agent-docs/` into one KB `.db` (pi-dashboard-kb engine),
  and (b) exposes ONE tool that runs `judo-cli`, parses its `hook` lines and
  auto-triggers `kb_get`/`kb_search` per key, returning CLI output + descriptions
  in a single tool call. The CLI's only obligation is a stable, parseable key
  contract.
- **Keys come from the generator, not the docs:** `hook-map.json` (trigger → key →
  identifier) is derived from the template sources
  (`research/generation-hooks.md`: 70 rows, 56 VERIFIED-IN-TEMPLATE). 14 doc-only
  keys (e.g. `REDIRECT_SERVICE_HOOK_INTERFACE_KEY` vs real
  `REDIRECT_HOOK_INTERFACE_KEY`) must be fixed in the docs.

**Supersedes:** `[20]` cardinality, `[21]`/`[24]` spine/drift guard, the semantic
MUST catalog as a gate (rules survive as `suggest` + EVL).

---

### [44] CLI field-report issues — resolutions (rackinspect report + spike)

**Evidence:** `research/cli-user-reports/judo-cli-report/`, `research/cli-user-report-analysis.md`,
`research/cli-report-root-causes.md` (file:line), `research/rackinspect-spike.md`
(7 CONFIRMED, 1 PARTIAL). All resolutions are expressed in the new wizard CLI format
(`create -t` / `update <fqn> --set|--unset|--add|--remove|--clear` / `did`/`hook`/`suggest`);
the GraphQL engine is fixed underneath. **No upstream changes** (judo-meta-ui, tatami) — CLI only.

| # | Issue | Decision |
|---|---|---|
| 1 | 0002 transform/validate read disk | Every command (read, validate, transform) operates on the in-memory dirty state (serialize to buffer, reload under the original URI so xmi:ids survive). Non-strict `validate` exits non-zero on errors. |
| 2 | stale `.dirty` overlay | Overlay stores the base-file hash; on mismatch the CLI REFUSES: `error` + `fix` = save-and-rebase or `discard --force`. Same on daemon reload (no silent discard). Persistence thread recreated on every model load (spike: discarded change resurrected after restart). |
| 3 | 0009/0014 save | Keep the current write; report the failing phase (serialize/write/post-write) with a matching exit code; dirty file state matches disk. `delete --cascade` removes inbound references (root trigger of 0009/0013/0014 + the NPE reading a dangling ref). |
| 4 | 0011 null vs empty | null != empty. `--unset <f>` = EMF eUnset (refs and attributes); `--set f=""` = a real empty string (string attrs only); `--set f=null` = error "use --unset". Fixed in the engine (spike: `--unset` is a no-op today). Result echoes `did f: unset` vs `did f: ""`. |
| 5 | 0013 lists | `--add <f>=<fqn>`, `--remove <f>=<fqn>`, `--clear <f>`; `--set <f>=a,b` = full replacement (all resolve or fail); `--unset <f>` = clear. Engine resolves lists (spike: no many-valued ref can be set today). |
| 6 | 0004 UI | Add `judo-tatami-client-workflow`; `transform`/`validate` run esm2ui + UI EVL on the dirty state (`--skip esm2ui`). The CLI reads the unsatisfied constraints itself (the upstream message is masked) → `error <constraint> <elementFqn>` + `fix`. |
| 7 | 0005 DERIVED→DERIVED | `validate` = ESM EVL + in-memory transform dry-run of both pipelines; report the failing stage + element (`error Asm2ExpressionWork <fqn> <msg>`). |
| 8 | 0005 OperationForm FQN | Accept short name or FQN; normalize an FQN of an op on the owning TO to the simple name; otherwise error listing valid names; verify it resolves before commit. |
| 9 | 0008 widget name | `--set name=` allowed for fallback-name classes (OperationForm, DataField, ReferenceField); for computed-name widgets (DataColumn, RelationColumn, DataFilter) error with fix `update <boundMemberFqn> --set name=…`. |
| 10 | 0001 `-m` / xmi:id | Missing `-m` → exit 2, `error model file not found <path>` + candidates `model/*.model`. Accept `id:<xmi:id>` anywhere an FQN is accepted; output always the canonical FQN. |
| 11 | 0012/0003 atomicity | Two-phase (resolve+convert all, then apply) inside an EMF ChangeRecorder; any error → full rollback, non-zero exit, every rejected field listed; no silent skips. Daemon post-mutation validation printed as `warn`/`error` lines, not only logged. |
| 12 | launcher | No script: a pi tool wraps the jar. CLI reads its version from the manifest; session file stores jar version+hash; a rebuilt jar restarts the daemon (refuses while dirty). |

Minor (spike): `query --help` must not start the daemon.

---

### [45] Events with descriptions instead of hook keys — the CLI stays standalone

**Trigger:** "Don't return the hook tags; write a short description of what happens
… created after running generate … I will add the hook keys in the tool so the CLI
can stay standalone. It just returns programmatic results of events that happen in
the model or will happen after generation."

**Decision:** replace `did`/`hook` with two event streams: `model <event> <fqn> <text>`
(happened now) and `generate <event> <fqn> <text>` (will happen on generation). No `suggest`: next-step
suggestions are written by the pi tool from agent-docs + KB search. `<event>` is a stable code; `<text>` is one short sentence. The CLI
prints no hook keys, file paths or doc references. The fullstack pi tool maps event
codes to hook keys/docs. **Supersedes** the `hook` lines and `hook-map.json` from `[43]`.

---

### [46] Scope cut — this change is CLI form + fixes only; guidance moves to a pi tool

**Decision:** this change keeps the CLI command format (flat `create -t`/`update` ops,
`--schema`/candidates, `fill`, `move`/`relocate`, `delete --cascade`, unique FQNs),
EsmUtils delegation, and the field-report fixes (`[44]`). Everything about guiding the
agent or injecting context — MUST/OPT/PICK, drift guard, `next`/`suggest`, semantic rule
catalog, `model`/`generate` events, hook keys, generated-artifact descriptions, page
workflows — is **deferred** to a separate pi package (fullstack template) that uses the
agent-docs KB for JIT context injection. Deferred material was moved to
`~/Downloads/judo-cli-guidance-deferred/` (README there). `[43]`, `[45]` and the
guidance parts of `[17]`–`[32]`, `[40]`–`[42]` now apply to that package, not this CLI.
Mutation results report only what changed in the model (created/changed/removed FQNs,
auto-created children) plus honest errors.

---

### [47] EsmUtils first; missing pipelines are marked gaps, upstreamed separately

**Trigger:** "Almost all actions should delegate to EsmUtils; if one is missing, mark it
for me and I upstream it to EsmUtils in a separate change."

**Decision:** every CLI action delegates to EsmUtils via `ModelMutator`. Missing
pipelines get a temporary local fallback marked `@EsmUtilsGap(<id>)` and are listed in
`research/esmutils-gaps.md` (G1 create ×10, G2 wiring ×5, G3 structure ×5, G4 Designer preconditions ×4).
Upstreaming happens in a separate judo-meta-esm change; fallbacks are then deleted.

---

### [48] Flat for edits, GraphQL kept as an equal path; reads via `query` + `graphql`

**Trigger:** "So we should stay with GraphQL?" after the tool-call A/B tests.

**Evidence:** `research/flat-vs-graphql-sources.md` (no source compares the two; the
GraphQL claims behind [34]–[37] are misattributed), `research/flat-vs-graphql-ab-mock.md`,
`research/flat-vs-graphql-tool-call.md` (5 models, 480 runs: GraphQL-in-JSON 14 runs
with broken input, flat 0) and `research/flat-vs-graphql-tool-call-timing.md` (Luna,
complex edits: flat 24/24 at 23 s median, GraphQL 22/24 at 10 s; complex queries:
24/24 for every shape once the operators are documented exactly).

**Decision:**
- **Edits:** flat `create`/`update`/`delete`/`move`/`relocate`/`fill`, one change per
  call, is the PRIMARY path (most reliable; per-step feedback). GraphQL mutations stay
  available as an EQUAL path, run through the same recipe runner and ChangeRecorder,
  and give identical results and errors. Multi-mutation documents are atomic.
- **Reads:** keep `query` (all models: esm/psm/asm/rdbms/ui) and `graphql` (cross-model
  schema, `trace`, Mermaid) as first-class read paths. `show` is not introduced.
- **Unknown operators/fields are rejected** with a `valid` line, never answered with an
  empty result.
**Supersedes** [36] "GraphQL is engine-only / not on the agent surface" and the
`show`-only read surface of [35]. Corrects the reasoning of [34]–[37]: flat is primary
for reliability and Designer parity, not because LLMs cannot write GraphQL.
**Agent exposure note** (`research/two-edit-paths-choice.md`): OpenAI and Anthropic
guidance and ToolScope/ToolChoiceConfusion measurements agree that overlapping options
degrade agent tool choice even with few tools. So the CLI keeps both paths, but the
agent-facing tool (user's pi package, out of scope) should expose ONE edit path, and CLI
errors SHALL suggest a fix in the same syntax, never a switch to the other path.

---

### [49] Core of this change: EsmUtils recipes + EMF ChangeRecorder transaction

**Trigger:** "We keep both, each tool has its format; we only care that we now use
EsmUtils and the Eclipse rollback." Plus earlier: "editing the CLI is much easier than
fixing EsmUtils; we need factories and a pattern to construct our own calls from CLI
parameters."

**Decision:**
- **Recipe runner behind `ModelMutator`.** A registry keyed by (verb, EClass), most
  specific match wins, with a generic default. Recipes are composed of steps, in order of
  preference: `EsmUtilsStep` (existing EsmUtils function) → `EcoreOpStep` (generated
  esm.ecore EOperation, e.g. `addGeneralization`, `setMappedEntity`, `setInputType`) →
  `FactoryStep` (generated EMF factories `StructureFactory`, `UiFactory`, …) +
  `DefaultsStep` + `AttachStep`, plus `CascadeStep` (EsmUtils cleanup such as
  `purifyTransferObject`), `PreconditionStep` (satisfy the G4 Designer preconditions before calling EsmUtils, as the Designer does; these are intentional and NOT upstreamed) and `ValidateStep`.
  Defaults: create = Factory+Defaults+Attach; set/unset/add/remove/clear = typed
  `eSet`/`eUnset`; delete = referrer scan, then block or cascade.
- **Every recipe runs inside one EMF `ChangeRecorder`** (`org.eclipse.emf.ecore.change`,
  added as a direct pom dependency). The resulting `ChangeDescription` drives:
  rollback on any failure (`applyAndReverse`), `--dry-run` (record, report, reverse),
  post-mutation validation (reverse if it fails), the `created`/`changed`/`removed`
  result (auto-created children included), and dirty marking only when non-empty.
- **Flat commands and GraphQL mutations both run through this runner**, each keeping its
  own input format ([48]).
- **Gaps are CLI recipes, not temporary fallbacks.** Each recipe is tagged with its
  source (`EsmUtils.x` / `ecore.x` / `cli`); `cli` recipes are the upstream backlog in
  `research/esmutils-gaps.md`. When an EsmUtils function lands, its recipe is swapped
  to an `EsmUtilsStep`; nothing else changes. **No hard dependency** on an upstream
  release.
**Supersedes** [47]'s "temporary local fallback marked `@EsmUtilsGap`".

---

### [50] New EsmUtils functions ship in an ESM release; the mutator belongs to the CLI

**Trigger:** "We will do the ESM release with the new EsmUtils and wire those to the API,
which is a connector, so we don't have a circular dependency."

**Decision:**
- **Missing functions are added to `EsmUtils` itself**, in a `judo-meta-esm` release that
  this change depends on (hard dependency). Additions only: existing EsmUtils behaviour
  and its Designer preconditions (G4) are NOT changed. Scope = the additive items in
  `research/esmutils-gaps.md` (G1 creators with setup, G2 wiring, G3 structure).
  Items that would change existing Designer behaviour (G1.4 ordinal, N1/N4 cascades on
  existing edits, N6 defaults, N7 OperationForm) are out unless decided separately.
- **Separation of concerns** (dependency direction model-cli → meta-esm → cli-api, no cycle):
  - `judo-meta-esm`: the metamodel plus `EsmUtils`, the reusable functions shared by the
    Designer and the CLI (existing + new additive helpers). No CLI code.
  - `judo-cli-api`: unchanged read connector (`FqnResolver`, `ModelValidator`). No
    mutation contract is added.
  - `judo-model-cli`: owns the mutation layer: flat and GraphQL parsers build a
    `MutationRequest`; `EsmMutator` maps each (verb, EClass, field) to EsmUtils calls,
    meets the G4 Designer preconditions, and runs inside the CLI's `ChangeRecorder`
    transaction; the result is printed. `EsmMutations.java`'s reflective create/update
    is removed.
- **Commands are not one-per-EsmUtils-method.** EsmUtils is fully available to
  `EsmMutator`, but the surface stays `create`/`update`/`delete`/`move`/`relocate`/`fill`;
  the mutator picks the function.
**Supersedes** [49]'s CLI-side recipe registry/steps and "no hard dependency"; its transaction
requirement is superseded by [51].

---

### [51] CLI uses ESM-owned EMF Transaction and EMF Compare APIs

**Trigger:** `judo-meta-esm` change `add-esm-editing-session` is implemented and committed; user:
"we will use emf compare and we will use emf transactions in the cli".

**Decision:**
- `judo-model-cli` consumes the released `EsmEditingSession` API. It creates one session for the
  loaded ESM model. Each flat mutation command is one `execute(comment, work)` step; all
  mutations in one GraphQL document are one step. The CLI no longer creates a raw
  `org.eclipse.emf.ecore.change.ChangeRecorder` or interprets a `ChangeDescription`.
- Failure rollback and undo/redo come from EMF Transaction through `EsmEditingSession`.
  `--dry-run` runs the real step, reports it, then undoes it; exact byte equality and clean state
  are required.
- `judo-model-cli` consumes `EsmModelCompare`. Pre-step/post-step differences produce the
  structured mutation result. Previous-commit/working-state differences produce folded FQN
  summary lines for the git commit message.
- Git commits are durable model versions. Commit intent comes from editing-session comments and
  the change section comes from `EsmModelCompare.summarize`. Flush the session only after write
  and commit succeed.
- The CLI merge driver loads git merge-base/ours/theirs as independent ESM resources and calls
  `EsmModelCompare.merge`. It validates and saves ours only without REAL conflicts. Conflicting
  mine values remain unchanged and transactions are never replayed.
- No Edapt runtime/history, transaction journal or sidecar history is used.

**Supersedes:** [49]'s raw ChangeRecorder mechanism; the ChangeRecorder clauses retained by
[50]; [44] issue 11's ChangeRecorder wording; [48]'s statement that both edit paths share a
ChangeRecorder. Their atomicity and parity requirements remain, now implemented with
`EsmEditingSession` and `EsmModelCompare`.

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
| CLI-side recipe registry; gaps as `cli` recipes, no upstream dependency `[49]` | new functions added to `EsmUtils` in an ESM release; mutator stays in `judo-model-cli`; `judo-cli-api` unchanged `[50]` | "we will do the ESM release with the new EsmUtils and wire those to the api which is a connector" |
| raw CLI `ChangeRecorder`, reload/Edapt rollback and sidecar history `[44][48][49][50]` | ESM-owned `EsmEditingSession` for transactions + `EsmModelCompare` for results, git commits and three-way merge `[51]` | "we will use emf compare and we will use emf transactions in the cli" |
| `@EsmUtilsGap` temporary fallbacks, deleted after upstream `[47]` | recipe runner (EsmUtils → ecore op → factory+defaults) in one ChangeRecorder transaction; `cli` recipes are the upstream backlog `[49]` | "editing the CLI is easier than fixing EsmUtils" + "we only care about EsmUtils and the Eclipse rollback" |
| GraphQL **engine-only**; reads only via `show` `[35][36]` | flat edits primary + GraphQL mutations an equal path on the same runner; reads via `query` + `graphql` `[48]` | "So we should stay with GraphQL?" + tool-call A/B (flat 24/24 reliable, GraphQL 2× faster, queries equal) |
| `connect`/`disconnect` verb; GraphQL as agent escape hatch `[35]` | connections are typed **fields** (no verb); GraphQL is **engine-only**; input = filled per-type wizard / JSON form `[36]` | "connect is weird; isn't a JSON form better; why is GraphQL not working" |
| blunt “flatten everything / avoid nesting” `[34]` | case split: structural=flat; UI tree=shallow one-shot discriminated `[37]` | "can't show the full form upfront" |
| one-shot nested `widgets:[…]` UI wizard `[37]` | **uniform flat-per-element + tree containment** (mirror the Designer); bulk via `fill`/`apply` `[38]` | "I don't understand why we'd need this" + Designer uses a flat panel, never nested editing |
| EntityType MUST "create a mapped TO (entities not UI-exposed)" | **OPT scoped projection** — an entity is already a self-mapped default TO `[40]` | "create creates a default TO for an entity" + verified `EntityType:TransferObjectType` (esm.ecore:140) and `mapping.target=self` (EsmUtils:3328) |
| MUST/OPT/PICK cardinality + open-mandatory + drift guard `[20][21][24]` | built-in EsmUtils cascades + `did`/`hook`/`suggest` output; hook KEYS resolved to docs by a template-owned pi package via kb_get `[43]` | "MUST makes no sense, EsmUtils covers it" + "index all hooks in one .db, kb_get" |
| `hook <key> <identifier>` lines + `hook-map.json` `[43]` | `model`/`generate` event codes + short text; tool maps codes to keys `[45]` | "CLI stays standalone; I add hook keys in the tool" |
| hand-written prose rule layer (~30 rules, doc-sourced) | **derived** layer from Designer+EVL+ecore+factories, merged/deduped `[42]` | 3 rules proven wrong + ~18 more found by audit; "EVL does not cover what the designer covers — collect both without duplicates" |
| "entity relation never ASSOCIATION" + "two-way asymmetric AGGREGATION/ASSOCIATION, ≥1 end lower=0 (MUST)" | **layer decides the kind** — entity: ASSOCIATION\|COMPOSITION, TO: ASSOCIATION\|AGGREGATION; two-way = **entity layer only**; `lower=0` is a **critique/OPT** `[41]` | "isn't it AGGREGATION? what does the designer say?" → "only Entity layer has two-way relation! TO has aggregation only! Take designer as authoritative" |


## [52] The CLI never runs git (supersedes the git parts of [51])

**Decision.** `save` merges the unsaved in-memory state into the model file and prints the
`EsmModelCompare` summary; it creates no commits. The CLI invokes no git command anywhere
(`status` compares against the saved file, the merge driver is removed), needs no credentials,
and leaves versioning to the user. "Commit" in [51] meant the EMF Compare merge of the dirty
state into the model, not a git commit.

**Kept from [51].** `EsmEditingSession` transactions, rollback, `--dry-run`, and `EsmModelCompare`
for mutation results and unsaved-change summaries.
