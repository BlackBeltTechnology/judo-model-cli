# CLI format catalog — every ESM model part as a wizard command

The complete, linkable reference for the redesigned CLI. **Each concrete ESM model
part** is documented as a CLI format with: the command shape, where its data lives
in the model (provenance), what the platform auto-applies, what it prints/generates,
and its self-guiding **next steps** (linked to the parts they create). This is the
"every part written" deliverable.

> **Status**: living/draft. Claims are grounded in source — see *Provenance key*.
> Verified by reading EsmUtils, the Designer, judo-meta-ui + the React template,
> the JQL/JCL docs, agent-docs, and by querying the real **rackinspect** model
> read-only via the CLI.

## Provenance key
- **ecore** → `evidence/esm-metamodel-parts.md` (auto-derived feature list per EClass).
- **EsmUtils:N** → `models/judo-meta-esm/model/.../runtime/EsmUtils.java` line N (the factory pipeline the CLI delegates to).
- **DESIGNER:N** → `models/judo-meta-esm/designer/.../EsmContextMenuActionProvider.java` line N (how the Eclipse Designer wires the same call into a context-menu button + its containment filter).
- **query** → the GraphQL field to READ the current value (`java -jar judo-model-cli-*-standalone.jar -m <model> graphql '{ esm { … } }'`).
- **docs** → `~/BB/park-here/agent-docs/...` authoritative reference.
- **rackinspect** → real FQN from `~/BB/rackinspect/model/rackinspect.model`.

## Reading the entries
Each part carries a tag:
- **〔standalone〕** has its own `create` wizard (a top-level Designer element).
- **〔nested〕** authored inline in a parent wizard or via `update <parent> { add: … }` — no orphan create.
- **〔auto〕** the platform creates it; never hand-authored (e.g. inherited refs, the self-Mapping).

Next-step cardinality uses **plain ASCII labels** (no Unicode glyphs — they cost
extra tokens, tokenize unpredictably, and can break JSON; see DECISIONS “no icons”):
`MUST` (incomplete without it) · `OPT` (optional) · `PICK` (choose 1-of-N / k-of-N).
Drift guard per session: `judo-cli status` (see design §2g).

## §0 · Next-steps are bash commands (CLI runtime contract — READ FIRST)

This is a **CLI-only** tool driven by a coding agent over **bash**. There are no
clickable links at runtime. Every `judo-cli …` shown in a **Next** line below is a
**literal command the agent copies and runs**. The `…` is a placeholder the running
CLI fills with the concrete parent FQN and feature values it already knows.

**Real command grammar** (verified against the CLI):
```
judo-cli -m <model> create -t <Type> [-n <name>] [--ns <parentFqn>] [--set k=v]... [--index N|--before <fqn>|--after <fqn>] [--dry-run]
judo-cli -m <model> update -f <fqn> [--set k=v]... [--unset k]... [--name <n>]
judo-cli -m <model> delete -f <fqn> [--dry-run] [--yes]
judo-cli -m <model> move   -f <fqn> [--index N|--before <fqn>|--after <fqn>]
judo-cli -m <model> graphql '{ esm { … } }'      # read current state
judo-cli -m <model> status                       # full drift-guard view
```
(`-m <model>` is shown as `$M` in entries for brevity. Nested elements pass the
parent via `--ns <parentFqn>`; the containment feature is inferred from `-t`, or
set with `--set containment=<feature>` when ambiguous.)

**Output doctrine (web-research-grounded — see DECISIONS “CLI guiding-output”):**
Research consensus for agent-facing CLIs: (a) **hybrid** — one default output that
is BOTH human-readable AND machine-parseable, with strict `--json` for parsers and
progressive disclosure (`--verbose`, `--no-next`); (b) **command affordances** so
the agent never re-derives the next move; (c) **2-part actionable errors** (problem
OPT how-to-fix); (d) **fail-fast** validation before side effects; (e) **minimal by
default** to save context tokens. Sources: Anthropic *Writing Effective Tools*; MCP
tool-design patterns; “Backend Context Engineering” (verbose output wastes 30–50%
of agent context); agent-CLI design write-ups.

**Resolved-identity + decision-placeholder (our reconciliation):** the research
splits on *literal commands vs templates*. For THIS tool we resolve everything the
CLI already knows (`-m`, parent `--ns` FQN, verb, `-t` type) because FQNs are long
and **duplicated** (our #1 caveat) — making the agent re-type them invites the exact
errors we prevent. We leave a **placeholder or enumerated choice only for the
genuine decision** (which feature/value/target). A next-step is a *runnable* command
with one hole to fill — not a fully-blank template, not a blind literal.

**What a mutation PRINTS** (default — human-readable AND line-parseable):
```
ok  created  App::svc::Order::Order_Table::total   (DataColumn)
next:
  MUST  table needs ≥1 column     judo-cli -m $M create -t DataColumn --ns App::svc::Order::Order_Table --set dataFeature=<App::svc::Order attr: amount|status|customer>
  MUST  page is API-only         judo-cli -m $M create -t Access --ns App::svc::GenericUser --set target=App::svc::Order   # MenuItemAccess auto-created
  PICK  add a row action         judo-cli -m $M create -t TableOperation --ns App::svc::Order::Order_Table --set operation=<App::svc::Order op> --set isBulk=false
  OPT add a search filter      judo-cli -m $M create -t DataFilter --ns App::svc::Order::Order_Table --set dataFeature=<App::svc::Order attr>
goal:"order list page" open-mandatory:3   (judo-cli -m $M status)
```
Print contract (each next line = one whitespace-delimited record, stable order):
`<MUST|OPT|PICK>  <short why>  <runnable judo-cli command>`
- Identity is resolved (real FQNs); the **only** `<…>` is the decision — with legal
  options enumerated inline when the set is small.
- `PICK` paths print **one line per alternative**; the agent picks one and runs it.
- Last line = minimal drift guard (goal + open-MUST count + `status` pointer).

**Strict machine mode** (`--json`): same data, schema-stable —
```
{ "status":"ok", "fqn":"…", "created":[…],
  "nextActions":[ { "cardinality":"mandatory|optional|path", "why":"…",
                    "command":"judo-cli -m $M create -t DataColumn --ns … --set dataFeature=<…>",
                    "decision":{ "param":"dataFeature", "options":["…"] } } ],
  "openMandatory":3, "goal":"order list page" }
```
**`--verbose`** adds rationale + doc citation per step; **`--no-next`** suppresses
the block. The catalog's **Next** lines are the *source* the CLI renders from — at
runtime they are commands, never prose or links.

**Errors** (2-part, always to stderr, non-zero exit, validated before any write):
```
error  App::svc::Order::Order_Table  has no columns; a list Access needs ≥1
fix    judo-cli -m $M create -t DataColumn --ns App::svc::Order::Order_Table --set dataFeature=<App::svc::Order attr>
why    ui-authoring-guide §2 (list Access → target table ≥1 column)
```
`--json` error: `{ "status":"error", "error":"…", "fix":"judo-cli …", "why":"…", "code":"…" }`.

---

## The two-level UI chain (read before the UI section)

The CLI authors **ESM `ui:*`** parts (DataField, DataColumn, TabularReferenceField,
OperationForm, …). These are NOT React components — they are the *authoring* model.
The transformation pipeline turns them into **`judo-meta-ui`** generated widgets,
which the **React template** renders to **MUI** components:

```
ESM ui:DataField (dataType=String)  ──tatami──▶  judo-meta-ui:TextInput  ──react-template──▶  MUI <DebouncedTextField>
ESM ui:DataField (dataType=Numeric) ──────────▶  judo-meta-ui:NumericInput ─────────────────▶  <DebouncedNumericInput>
ESM ui:DataField (dataType=Bool)    ──────────▶  judo-meta-ui:Checkbox/Switch ──────────────▶  MUI <Checkbox>/<Switch>
ESM ui:DataField (dataType=Enum)    ──────────▶  judo-meta-ui:EnumerationCombo/Radio ───────▶  MUI <Autocomplete>/<RadioGroup>
ESM ui:TransferObjectTable          ──────────▶  judo-meta-ui:Table ────────────────────────▶  generated table component
ESM ui:Group                        ──────────▶  judo-meta-ui:Flex ─────────────────────────▶  MUI <Grid>/<Accordion>
```
- judo-meta-ui metamodel: `models/judo-meta-ui/model/model/ui.ecore` (Flex:34, Table:175, TextInput:246, NumericInput:259, EnumerationCombo:489).
- React templates: `template/judo-ui-react-template/.../widget-fragments/*.hbs`; dispatch `container.tsx.hbs:70` via `UiWidgetHelper.java:46` (lowercased EClass name → `<name>.hbs`).
- So a UI part's **"prints/generates"** = its judo-meta-ui widget → MUI component. The `next` system surfaces this as an *informational* signal (design §1.7), not a MUST step.

---

## §0b · Cardinality index — every type's MUST / OPT / PICK at a glance

> **Derived index, not the source of truth.** Every cell is a condensed restatement
> of that type's `- **Next**:` line below; the per-type entry keeps the citations
> (ecore / EsmUtils:N / DESIGNER:N / docs) and wins on any conflict. Keep both in
> sync when a rule changes.
>
> `MUST` = mandatory (model invalid or a JUDO convention violated; **gates "done"**
> via `open-mandatory`) · `OPT` = enhancement (never gates) · `PICK` = path, choose
> 1-of-N or k-of-N. `— *(gap)*` = **no next-step defined yet** (see §0c).

### 1 · namespace
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [Model](#model) | `create -t Package` **or** directly `create -t EntityType` / `create -t ActorType` | — | — |
| [Package](#package) | — | `create -t` EntityType · TransferObjectType · EnumType · ActorType | — |
| [Annotation](#annotation) | — | — *(gap)* | — |
| [MimeType](#mimetype) | — | — *(gap)* | — |

### 2 · type
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [StringType](#stringtype) | used by `DataField`/`DataColumn` | add `regExp` validation | — |
| [NumericType](#numerictype) | — *(gap)* | — *(gap)* | — |
| [BooleanType](#booleantype) | — *(gap)* | — *(gap)* | — |
| [DateType](#datetype) · [TimeType](#timetype) · [TimestampType](#timestamptype) | — *(gap)* | — *(gap)* | — |
| [BinaryType](#binarytype) | `mimeTypes` **not null** (EMF validation) | — | — |
| [PasswordType](#passwordtype) · [XMLType](#xmltype) · [CustomType](#customtype) | — *(gap)* | — *(gap)* | — |
| [EnumerationType](#enumerationtype) | **assign ordinals before first schema apply** (auto via `getNextOrdinal` when omitted) | used by `DataField` | — |
| [EnumerationMember](#enumerationmember) | `ordinal` is `[1..1]` with no ecore default → must be set | — | — |

### 3 · measure
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [Measure](#measure) | ≥1 `create -t Unit` | used by `create -t MeasuredType` | — |
| [Unit](#unit) · [DurationUnit](#durationunit) | — *(gap)* | — *(gap)* | — |
| [MeasuredType](#measuredtype) | — *(gap)* | — *(gap)* | — |

### 4 · structure
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [EntityType](#entitytype) | **none** — an entity is ALREADY a self-mapped default TO (`EntityType:TransferObjectType` esm.ecore:140; `mapping.target=self` EsmUtils:3328) | `--add attribute` · `--add relation` · `--add operation` · `--set superTypes=` (auto Generalization) · `fill <entityFqn>` (self-mapped) · **scoped projection** `create -t TransferObjectType --set mapping.target=` | — |
| [TransferObjectType](#transferobjecttype) | if reachable via Access → needs the **view+form+table triplet** | `create -t DataMember`/binding · `create -t Operation` | surface via `Access` + `MenuItemAccess` |
| [Mapping](#mapping) | — (auto/nested) | — | — |
| [Generalization](#generalization) | **never** a `create -t` target — auto from the `superTypes` field | — | — |
| [DataMember](#datamember) | if `DERIVED` → write `getterExpression` (§JQL) | place as `DataField`/`DataColumn`/`DataFilter` · if `MAPPED` → `required` must match source | — |
| [OneWayRelationMember](#onewayrelationmember) | **the LAYER determines the kind** — entity: `ASSOCIATION` or **`COMPOSITION`**; TO: `ASSOCIATION` or **`AGGREGATION`**. `COMPOSITION` is **entity-only**, `AGGREGATION` is **TO-only** · `TRANSIENT` (TO) must be `AGGREGATION` · if `rangeType=ANY` → range interceptor `_getRangeReference*` | place as `TabularReferenceField` | — |
| [TwoWayRelationMember](#twowayrelationmember) | **entity layer ONLY** (a TO never holds a two-way relation — TO relations are one-way) · `memberType` must be `STORED` · **never `COMPOSITION`** on either end · if one end is `AGGREGATION` → partner must be `ASSOCIATION` · partner links reciprocal + type-aligned | ≥1 end `lower=0` (a **critique/warning**, not an error) | — |
| [StaticData](#staticdata) · [StaticNavigation](#staticnavigation) | — *(gap)* | — *(gap)* | — |
| [EntitySequence](#entitysequence) · [NamespaceSequence](#namespacesequence) | — *(gap)* | — *(gap)* | — |
| [InvariantConstraint](#invariantconstraint) | — *(gap)* | — *(gap)* | — |
| [Inherited\*FeatureReference](#inherited) | **never hand-authored** (auto; CLI hides them) | — | — |

### 5 · operation
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [Operation](#operation) | if `input.target` → input TO needs a **Form** + its DataFields · if `MAPPED` → `binding` = entity op **name string** · **handle each `fault`** (interceptor) | if `output.target` → `postCallAccessNavigation` to show result | **k-of-N placement**: `OperationForm` \| `TableOperation` (row/table/bulk) \| in an `ActionGroup` \| `MenuItemOperation` |
| [Parameter](#parameter) | authored via the operation's `input`/`output`/`faults`, **not standalone** | — | — |
| [InheritedOperationReference](#inheritedoperationreference) | auto — never hand-authored | — | — |

### 6 · accesspoint
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [ActorType](#actortype) | if `managed` → **mapped principal TO** + ≥1 `Claim` | `create -t Access` per page | organize with `MenuItemGroup` |
| [Access](#access) | list (`upper=-1`) → target table needs **≥1 DataColumn** · **pair a `MenuItemAccess`** (else API-only) | — | — |
| [Claim](#claim) | for a `managed` actor: ≥1 Claim, `attribute` is a **MAPPED DataMember on the principal TO** | — | — |

### 7 · ui
| Type | MUST | OPT | PICK |
|---|---|---|---|
| [TransferObjectView](#transferobjectview) · [Form](#transferobjectform) · [Table](#transferobjecttable) | `fill <toFqn>` **or** add `DataField`/`DataColumn` · table needs **≥1 column** if reached by a list Access | `Group`/`TabBar` layout · view-level `OperationForm` | — |
| [fill](#fill) | — (a command, not an element) | — | — |
| [Group](#group) | **12-col grid**: Σ sibling `col` ≤ 12 | — | — |
| [TabBar](#tabbar) · [Stepper](#stepper) | only `Group` children allowed as tabs | — | — |
| [DataField](#datafield) | — | variant switch (`textWidget`/`enumWidget`/`booleanWidget`) · `hiddenBy`/`enabledBy`/`requiredBy` → boolean DataMember on the same TO | — |
| [TextField](#textfield) | — | — *(gap)* | — |
| [DataColumn](#datacolumn) | — *(gap)* | — *(gap)* | — |
| [RelationColumn](#relationcolumn) | **FORBIDDEN on a top-level `TransferObjectTable`** (codegen defect) — only inside a `TabularReferenceField` | — | — |
| [DataFilter](#datafilter) | — *(gap)* | — *(gap)* | — |
| [TabularReferenceField](#tabularreferencefield) | `rowOperations` bind to ops on the **relation's TARGET TO** (not the page TO) | — | — |
| [OperationForm](#operationform) | `operation` is the **string name** resolved on the owning TO | — | with input → **dialog** (input TO's Form) · without input → **plain button** |
| [TableOperation](#tableoperation) | — *(gap)* | — *(gap)* | role: `rowAction` \| `tableAction` \| `bulkAction` |
| [ActionGroup](#actiongroup) · [ActionButton](#actionbutton) | ActionGroup accepts **only** `ActionButton`/`OperationForm` | — | — |
| [Divider](#divider) · [Icon](#icon) · [Placeholder](#placeholder) | — | — | — |
| [MenuItemGroup](#menuitemgroup) | — *(gap)* | — *(gap)* | — |
| [MenuItemAccess](#menuitemaccess) | **the bridge** that makes an Access visible in the UI | — | — |
| [MenuItemOperation](#menuitemoperation) | — *(gap)* | — *(gap)* | — |
| [ColumnReference](#columnreference) · [FilterReference](#filterreference) | auto — never hand-authored | — | — |

### Cross-cutting: the 8 grounded semantic invariants (all MANDATORY, all cited)

These fire conditionally on element state, independent of the per-type rows above
(spec: *Grounded semantic next-rule catalog*):

| # | WHEN | THEN (mandatory) | source |
|---|---|---|---|
| 1 | mapped TO reachable via Access | needs the **view+form+table** triplet | ui-authoring-guide §1/§2 |
| 2 | Access `upper=-1` (list) / `upper=1` | target needs a **table with ≥1 column** / a **view or form** | accesspoint.md |
| 3 | Access without a paired MenuItemAccess | flagged **API-only** (invisible in the UI) | accesspoint pairing rule |
| 4 | mapped operation | `binding` = op name string; input TO needs a **form**, output TO a **view** | ui-authoring-guide §5; patterns §5 |
| 5 | enum members without ordinals | **assign before first schema apply** | advanced-modeling-patterns §5 |
| 6 | two-way relation | **entity layer only** (never on a TO), `STORED`; never `COMPOSITION`; `AGGREGATION` on one end forces `ASSOCIATION` on the partner. ≥1 end `lower=0` is a **critique/warning**, not an error | Designer entity panel; `twoWayRelationMember.evl` |
| 6b | relation kind by layer | **entity** → `ASSOCIATION` \| `COMPOSITION` (Composition checkbox) · **TO** → `ASSOCIATION` \| `AGGREGATION` (Aggregation checkbox). `COMPOSITION` entity-only; `AGGREGATION` TO-only; binding projects entity `COMPOSITION` → TO `AGGREGATION` | esm.odesign:17632, 18917, 3008-3023 |
| 7 | `RelationColumn` on a top-level table | **FORBIDDEN** (codegen defect) | ui-authoring-guide §14 |
| 8 | `managed` ActorType | mapped principal TO with **≥1 Claim** | accesspoint.md |
| 9 | **EntityType created** | **SHALL NOT** emit a mandatory "project a TO" step — it is already self-mapped | esm.ecore:140; EsmUtils:3328 |

### §0c · Known coverage gaps (types with no next-step defined)

**21 of 66 types carry neither a MUST nor an OPT.** Split honestly:

- **Legitimately terminal** (auto-created or pure leaf, nothing to suggest):
  `Annotation`, `MimeType`, `Mapping`, `Inherited*` ×3, `Parameter`,
  `InheritedOperationReference`, `ColumnReference`, `FilterReference`,
  `Divider`, `Icon`, `Placeholder`, `TextField`.
- **Real gaps to fill** (each has a mandatory ecore feature already recorded in its
  *Model source* line, so a MUST is derivable):
  `NumericType` (precision/scale; asymmetric with StringType which has both cells),
  `BooleanType`, `DateType`/`TimeType`/`TimestampType`,
  `PasswordType`/`XMLType`/`CustomType` (should at least mirror StringType's
  "used by DataField/DataColumn"), `MeasuredType` (MUST `measure`+`unit`),
  `Unit`/`DurationUnit` (MUST `rateDividend`/`rateDivisor`),
  `InvariantConstraint` (MUST boolean `expression` — exactly parallel to
  DataMember's DERIVED→`getterExpression`), `StaticData`/`StaticNavigation`
  (MUST `getterExpression`), `EntitySequence`/`NamespaceSequence`,
  `DataColumn`, `DataFilter`, `TableOperation`, `MenuItemGroup`,
  `MenuItemOperation` (MUST an `operation` ref).

> Filling these is a **content change requiring its own verification pass** against
> ecore lowerBounds + EsmUtils, not an index edit — tracked separately.

---

# 1 · namespace

### Model {#model}
〔standalone〕 `esm::namespace` · the root.
- **Format**: `create model { name }` (usually pre-existing).
- **Model source**: ecore Model(elements:NamespaceElement[0..*]); **query** `{ esm { _models { name } } }`.
- **Next**: MUST `judo-cli -m $M create -t Package …` or directly `judo-cli -m $M create -t EntityType …` / `judo-cli -m $M create -t ActorType …`.
- **docs**: `model/esm_metamodel/structure.md`.

### Package {#package}
〔standalone〕 namespace container.
- **Format**: `create package { name, parent:<fqn> }`.
- **Model source**: ecore Package(elements[0..*]); creator: no EsmUtils helper (Designer `NamespaceFactory.createPackage` DESIGNER:849, default name `package`+counter DESIGNER:857). **query** `{ esm { packages { items{fqn} } } }`.
- **Auto-applies**: unique name counter.
- **Next**: OPT `judo-cli -m $M create -t EntityType …`, + `judo-cli -m $M create -t TransferObjectType …`, + `judo-cli -m $M create -t EnumType …`, + `judo-cli -m $M create -t ActorType …`.

### Annotation {#annotation} · MimeType {#mimetype}
〔nested〕 metadata. `update <element> { add:{ annotation:{ key,value } } }`. MimeType used by BinaryType. ecore Annotation/MimeType; generic create. **docs**: `model/esm_metamodel/other.md`.

---

# 2 · type

> Types are 〔standalone〕 reusable definitions referenced by `DataMember.dataType`
> and `Parameter`. **No EsmUtils factory helpers** — created generically (the CLI
> sets fields directly). **docs**: `model/esm_metamodel/type.md`.
> The chosen type **drives the default generated widget + API field** (design §1.7).

### StringType {#stringtype}
- **Format**: `create stringType { name, maxLength, regExp?, minLength? }`.
- **Model source**: ecore StringType(maxLength:EInt, regExp:EString). **query** `{ esm { stringtypes{ items{fqn maxLength regExp} } } }`.
- **Prints/generates**: TextField → `TextInput` (or **textarea** when `maxLength>255`); API `string` (+ regex validation).
- **Next**: MUST used by `judo-cli -m $M create -t DataField …`/`judo-cli -m $M create -t DataColumn …`; OPT add `regExp` for validation.
- **rackinspect**: `types::Email` maxLength=255 regExp=`^[_A-Za-z0-9-\+]+…$`; `types::Text` maxLength=4000.

### NumericType {#numerictype}
- **Format**: `create numericType { name, precision, scale }`.
- **Model source**: ecore NumericType(precision,scale). **query** `numerictypes{items{fqn precision scale}}`.
- **Prints/generates**: `NumericInput`; `DataField.formatValue`/`textMask` control display; API `number` with precision/scale.
- **rackinspect**: `types::Decimal` precision=30 scale=4; `types::Float` precision=7 scale=4.

### BooleanType {#booleantype}
- **Format**: `create booleanType { name }`. Generates `Checkbox` (or `Switch`/`Combo` via DataField.`booleanWidget`). **rackinspect**: used widely (`Address.active`).

### DateType {#datetype} · TimeType {#timetype} · TimestampType {#timestamptype}
- **Format**: `create dateType|timeType|timestampType { name }`. Generate Date/Time/DateTime pickers (`@mui/x-date-pickers`).

### BinaryType {#binarytype}
- **Format**: `create binaryType { name, mimeTypes:[<MimeType fqn>], maxFileSize? }`.
- **Model source**: ecore BinaryType(mimeTypes[*], maxFileSize). MUST **mimeTypes not null** (EMF validation). Generates file-upload widget.
- **docs**: `model/esm_metamodel/type.md`.

### PasswordType {#passwordtype} · XMLType {#xmltype} · CustomType {#customtype}
- **Format**: `create passwordType|xmlType|customType { name, … }`. PasswordType → masked input. CustomType → developer-supplied mapped type (custom Java). **rackinspect**: CustomType ABSENT.

### EnumerationType {#enumerationtype}
〔standalone〕
- **Format**: `create enum { name, members:[{ name, ordinal? }] }` (members nested).
- **Model source**: ecore EnumerationType(members:EnumerationMember[0..*] C); Designer `TypeFactory.createEnumerationType` DESIGNER:936. **query** `enumerationtypes{items{fqn members{items{name ordinal}}}}`.
- **Auto-applies**: MUST **ordinal auto-assigned** when omitted (`getNextOrdinal` EsmUtils:3126; Designer sets `ordinal=members.size()` DESIGNER:1574).
- **Prints/generates**: `EnumerationCombo`/`Radio`/`ToggleButtonbar` (via DataField.`enumWidget`); API enum.
- **Next**: MUST assign ordinals **before first schema apply**; OPT used by `judo-cli -m $M create -t DataField …`.
- **rackinspect**: `entities::ErrorType` { GREEN=1, YELLOW=2, RED=3 }.

### EnumerationMember {#enumerationmember}
〔nested〕 inside enum or `update <enum> { add:{ member:{ name, ordinal? } } }`. ecore (name, ordinal:EInt[1..1] — lowerBound 1, no default → must be set). **docs**: `type.md §Enumeration`.

---

# 3 · measure

> 〔standalone〕 units of measure. No EsmUtils factory helpers (generic create);
> `deleteMeasure`/`isReferred` exist. **docs**: `model/esm_metamodel/other.md §measure`.

### Measure {#measure}
- **Format**: `create measure { name, symbol?, units:[{ name, symbol, rateDividend, rateDivisor }] }`.
- **Model source**: ecore Measure(units:Unit[0..*] C, terms:MeasureDefinitionTerm). **query** `measures{items{fqn units{items{name symbol rateDividend rateDivisor}}}}`.
- **Next**: MUST ≥1 `judo-cli -m $M create -t Unit …`; OPT used by `judo-cli -m $M create -t MeasuredType …`.
- **rackinspect**: `measures::Area` units {mm²=1e-6, m²=1, hectare=10000, km²=1e6}.

### Unit {#unit} · DurationUnit {#durationunit}
〔nested〕 inside Measure. ecore Unit(symbol, rateDividend, rateDivisor, …); DurationUnit adds `unitType` (time). `update <measure> { add:{ unit:{…} } }`.

### MeasuredType {#measuredtype}
〔standalone〕 a NumericType bound to a Measure+Unit. `create measuredType { name, precision, scale, measure:<fqn>, unit:<fqn> }`. **rackinspect**: ABSENT.

---

# 4 · structure

### EntityType {#entitytype}
〔standalone〕 the domain root. **docs**: `model/esm_metamodel/structure.md`.
- **Format**:
  ```
  create entity {
    name, abstract?,
    attributes:[{…DataMember}], relations:[{…Relation}], operations:[{…Operation}],
    superTypes:[<entity fqn>],         # single-sided field; auto-creates the Generalization connector
    constraints:[{…}], sequences:[{…}]
  }
  ```
- **Model source**: ecore EntityType:TransferObjectType (abstract:EBool, constraints[*]C, sequences[*]C; inherits attributes/relations/operations/mapping). Creator **`EsmUtils.createEntity(ns)` EsmUtils:3319**; Designer `Services.createEntity` DESIGNER:893. **query** `entitytypes{items{fqn abstract attributes{items{fqn}} }}`.
- **Auto-applies** yes: self-`Mapping`(target=self) EsmUtils:3328; CRUD flags=false.
  > **An entity IS already a default mapped TO.** `EntityType eSuperTypes=TransferObjectType`
  > (esm.ecore:140), and `createEntity` sets `mapping.target=self` (EsmUtils:3328). So a
  > fresh entity inherits `attributes`/`relations`/`operations`/`view`/`form`/`table` and is
  > directly usable as a TO (Access target, `fill`-able pages). A SEPARATE TO is therefore
  > **never mandatory** — it is how you add a *narrowed/scoped projection*.
- **Prints/generates**: DB table + ASM/PSM + SDK entity; **also directly exposable** (self-mapped TO) — its own view/form/table can be created and filled.
- **Next**: OPT `judo-cli -m $M update <entity> --add attribute …` · OPT `… --add relation …` · OPT `… --add operation …` · OPT inherit via `update <entity> --set superTypes=<entity fqn>` (auto-creates the Generalization) · OPT expose the entity itself: `judo-cli -m $M fill <entityFqn>` (it is self-mapped) · OPT **scoped projection** — `judo-cli -m $M create -t TransferObjectType --ns app::svc -n <Name> --set mapping.target=<entityFqn>` when you need a *narrowed* view: a `mapping.filter`, a member subset, per-actor scoping, or a differently-shaped payload.
- **rackinspect**: `entities::Partner`, `entities::User`.

### TransferObjectType (TO) {#transferobjecttype}
〔standalone〕 the service/UI projection. **docs**: `structure.md`, `ui-authoring-guide.md`.
- **Format**:
  ```
  create transferObject {
    name, mapping:{ target:<entity fqn>, filter?<JQL> }?,   # omit → unmapped (e.g. operation input)
    attributes:[…], relations:[…], operations:[…],
    pages?: ALL | NONE                                       # ALL ⇒ addAllPages + fill
  }
  ```
- **Model source**: ecore TransferObjectType(mapping:Mapping C, attributes:DataMember[*]C, relations:RelationMember[*]C, operations:Operation[*]C, view/form/table C, actorType R, queries[*]C). Creator **`createTransferObject(ns)` EsmUtils:3341** (no auto-mapping); mapped-from-entity → **`Services.addTransferObjectType(entity)` DESIGNER:1874** (auto mapping + AttributeBindings). **query** `transferobjecttypes{items{fqn mapping{target{fqn}} form{name} table{name} view{name}}}`.
- **Auto-applies** (when pages=ALL): `judo-cli -m $M create -t TransferObjectView …` + `judo-cli -m $M fill <toFqn>` fills them.
- **Prints/generates**: GraphQL/REST DTO; with mapping → projects the entity; pages → UI.
- **Next**: MUST if reachable via Access: needs view+form+table triplet · OPT `judo-cli -m $M create -t DataMember …`/binding · OPT `judo-cli -m $M create -t Operation …` · PICK surface via `judo-cli -m $M create -t Access …`+MenuItemAccess.
- **rackinspect**: `partner_service::Partner` (mapped), `partner_service::WarehouseInput` (unmapped input).

### Mapping {#mapping}
〔auto/nested〕 binds a TO to an entity. ecore Mapping(target:EntityType R, filter:LogicalExpression). Auto-created in `createEntity`; for TOs set via `mapping:{target,filter}`. **filter** = JQL on entity instances. **docs**: `structure.md`.

### Generalization {#generalization}
〔auto from a field〕 inheritance is a **single-sided field on the entity**, NOT a
hand-created element: `update <entity> --set superTypes=<entity fqn>` (or `superTypes:[…]`
at create) auto-creates and binds the `Generalization` connector. ecore
Generalization(target R) — a pure single-ref connector with no own props, so it is
never a `create -t` target (Designer shows entity `SuperTypes` as a read-only list).

### DataMember (attribute) {#datamember}
〔nested〕 a TO/entity attribute. **docs**: `structure.md §DataMember`, `ui-behaviour.md`.
- **Format** (inline or `update <owner> { add:{ attribute:{…} } }`):
  ```
  attribute {
    name, dataType:<type fqn>, required?, identifier?,
    memberType: STORED|MAPPED|DERIVED|TRANSIENT,
    binding?:<entity attr fqn>,         # MAPPED
    getterExpression?:<JQL>,            # DERIVED (see §JQL)
    defaultExpression?:<JQL/literal>,
    createable?, updateable?
  }
  ```
- **Model source**: ecore DataMember(dataType R, memberType, getterExpression:DataExpression, defaultExpression:DataExpression, required, identifier, inherited:InheritedDataFeatureReference C). Creators: **`createAttribute` EsmUtils:3355** (entity→binding=self; TO→TRANSIENT), **`createQuery` EsmUtils:3401** (DERIVED+isQuery), **`createAttributeBinding(to, feature)` EsmUtils:4839** (MAPPED). Designer DESIGNER:970. **query** `datamembers(where:{memberType:{eq:"DERIVED"}}){items{fqn getterExpression}}`.
- **Auto-applies**: `InheritedDataFeatureReference` EsmUtils:3389; entity attr self-binds.
- **Prints/generates**: typed API/SDK field (`required`→non-null, `DERIVED`→read-only); default widget by `dataType` (see two-level chain).
- **Next**: OPT place as `judo-cli -m $M create -t DataField …`/`judo-cli -m $M create -t DataColumn …`/`judo-cli -m $M create -t DataFilter …`; MUST if DERIVED → write `getterExpression` (§JQL); OPT MAPPED → `required` must match source.
- **rackinspect**: DERIVED `Address.cityAndPostalCode` = `self.city + "(" + self.postalCode + ")"`; default `Address.active` = `"true"`; TRANSIENT `GenericOperationError.operation`.

### OneWayRelationMember {#onewayrelationmember}
〔nested〕 a single-direction relation. **docs**: `structure.md §RelationMember`.
- **Format**:
  ```
  relation {
    name, target:<type fqn>, lower?, upper?,    # upper=-1 → to-many
    relationKind: ASSOCIATION|AGGREGATION|COMPOSITION,
    memberType: STORED|MAPPED|DERIVED|TRANSIENT,
    binding?, getterExpression?<JQL>, rangeExpression?<JQL>, rangeType?: ANY|DERIVED
  }
  ```
- **Model source**: ecore OneWayRelationMember(target R, relationKind, getterExpression:ReferenceExpression, rangeExpression:ReferenceExpression, rangeType, partner R). Creators **`createOneWayRelation` EsmUtils:3420**, **`createComplexQuery` EsmUtils:3457** (DERIVED query), **`createRelationBinding` EsmUtils:4887** (MAPPED). Designer DESIGNER:1001, target-type filter DESIGNER:1110 (entity→entity, TO→TO).
- **Prints/generates**: nested object/array in DTO; to-many → `judo-cli -m $M create -t TabularReferenceField …`/`judo-cli -m $M create -t RelationColumn …` candidate.
- **Next**: MUST — **the layer determines the relationKind** (Designer is authoritative):

  | layer | plain reference | owning / containment | Designer control |
  |---|---|---|---|
  | **EntityType** | `ASSOCIATION` (default) | **`COMPOSITION`** | **Composition** checkbox, `COMPOSITION⇄ASSOCIATION` (esm.odesign:17632) |
  | **TransferObjectType** | `ASSOCIATION` | **`AGGREGATION`** | **Aggregation** checkbox, `AGGREGATION⇄ASSOCIATION` (esm.odesign:18917) |

  **`COMPOSITION` is entity-only; `AGGREGATION` is TO-only.** They are the same
  “owning” role on their respective layers — which is why binding a TO relation to an
  entity relation projects `COMPOSITION` → `AGGREGATION` and `ASSOCIATION` →
  `ASSOCIATION` (`createRelationBinding`, esm.odesign:3008-3023). The Designer never
  offers AGGREGATION on an entity relation, nor COMPOSITION on a TO relation.

  Layer-consistent `memberType` rules (EVL cross-check, `oneWayRelationMember.evl`):
  `STORED` → entity container, must self-bind · `TRANSIENT` → TO container, **must be
  `AGGREGATION`** (`AggregationIfTransient`) · `MAPPED` → TO container, not
  `COMPOSITION`, `binding` set, container+target mapped · `DERIVED` → not
  `COMPOSITION`, `lower=0`, `upper∈{1,-1}`, target mapped, non-empty getter.

  MUST if `rangeType=ANY` → range interceptor `_getRangeReference*` (§JQL); OPT place as `judo-cli -m $M create -t TabularReferenceField …`.
- **rackinspect**: DERIVED `Address.container` = `self!container(entities::Partner)`; MAPPED `Partner.billingAddress` rangeExpression `self.addresses!filter(a | a.active)` (rangeType DERIVED).

### TwoWayRelationMember {#twowayrelationmember}
〔nested〕 bidirectional. `create`/`update` on the source; the **reverse side is auto-created**.
- **Model source**: ecore TwoWayRelationMember(partner R, primary). Creator **`createTwoWayRelation` EsmUtils:3479** — auto-creates the reverse `TwoWayRelationMember` on target + `setPartner` both ways + `InheritedRelationFeatureReference` x2; sets `primary=true`, reverse `upper=1`, CRUD=false. Designer DESIGNER:1033.
- **Next**: MUST — **two-way relations exist on the ENTITY LAYER ONLY.** A
  TransferObjectType never holds a `TwoWayRelationMember`; TO relations are always
  one-way (`TwoWayRelationContainerIsEntityType`). Further:
  `memberType` **must be `STORED`** (`TwoWayRelationIsStored`); **never
  `COMPOSITION`** on either end (`TwoWayRelationIsNotComposition`); if one end
  `isAggregation()` its partner **must be** `ASSOCIATION`
  (`AggregationOnBothSidesAreNotAllowed`); partner links must be reciprocal
  (`ValidPartnerRelations`) and type-aligned (`ValidPartnerType`).
  `createTwoWayRelation` (EsmUtils:3479) sets no `relationKind`, so both ends start
  at the ecore default `ASSOCIATION` (esm.ecore:271).
  OPT — ≥1 end with `lower=0` is a **critique** (warning), not a constraint
  (`AtLeastOneReferenceOfBidirectionalAssociationHasZeroLowerBound`).
  > **Doc conflict (superseded by the Designer).**
  > `agent-docs/model/advanced-modeling-patterns.md:194-202` claims the owner end
  > “must” be `AGGREGATION` with an `ASSOCIATION` child, and that “on an entity every
  > unidirectional relation must be `AGGREGATION` or `COMPOSITION`; `ASSOCIATION` is
  > reserved for TO-to-TO relations.” That inverts the layer model: **`AGGREGATION`
  > is the TO-layer kind and is never offered on an entity relation**, while
  > `COMPOSITION` is entity-only. No EVL constraint implements the doc's claim
  > either. Designer is authoritative; the doc needs correcting upstream.
- **docs**: `advanced-modeling-patterns.md §5`.

### StaticData {#staticdata} · StaticNavigation {#staticnavigation}
〔standalone〕 model-level derived constants/navigations. ecore StaticData(getterExpression:DataExpression), StaticNavigation(target R, getterExpression:ReferenceExpression). `create staticData { name, dataType, getterExpression:<JQL> }` / `create staticNavigation { name, target, getterExpression:<JQL> }`. **rackinspect**: ABSENT. **docs**: `other.md`.

### EntitySequence {#entitysequence} · NamespaceSequence {#namespacesequence}
〔nested/standalone〕 numeric sequences. `update <entity> { add:{ sequence:{ name } } }` / `create namespaceSequence { name }`. ecore (increment/start). Used by JQL `…!getVariable('SEQUENCE',…)`.

### InvariantConstraint {#invariantconstraint}
〔nested〕 entity validation rule. `update <entity> { add:{ constraint:{ name, expression:<JQL boolean> } } }`. ecore InvariantConstraint(LogicalExpression). Generates EVL validation. **docs**: `structure.md §InvariantConstraint`.

### Inherited*FeatureReference {#inherited}
〔auto〕 `InheritedDataFeatureReference`, `InheritedRelationFeatureReference`, `InheritedOperationReference` — **never hand-authored**; auto-created by the EsmUtils creators above (EsmUtils:3389/3445/3557) to track inherited/proxied features (e.g. inner-column `dataFeature` → target-TO member). The CLI hides these from authoring.

---

# 5 · operation

### Operation {#operation}
〔nested〕 a method on entity/TO. **docs**: `model/esm_metamodel/operation.md`, `backend/custom-operations.md`.
- **Format** (inline or `update <owner> { add:{ operation:{…} } }`):
  ```
  operation {
    name, operationType: INSTANCE|STATIC|MAPPED,
    input?:  { target:<TO fqn>, lower?, upper? },
    output?: { target:<TO fqn> },
    faults?: [ <TO fqn> ],            # just the error TO(s); the Parameter connector + name are auto-created
    binding?:<entity op name>,          # MAPPED
    customImplementation?, body?:<JCL>  # false→generated JCL; true→Java blueprint
  }
  ```
- **Model source**: ecore Operation(input/output:Parameter[0..1]C, faults:Parameter[*]C, operationType=INSTANCE, customImplementation=true, binding:EString[1..1], body:Script, inherited C). Creators **`createOperation(owner,outputTarget)` EsmUtils:3528** (auto output Parameter; STATIC if not entity), **`createOperationBinding` EsmUtils:4940** (MAPPED; clones input/output/fault). Designer DESIGNER:1154.
- **Prints/generates**: a generated interface `Result accept(Input input) throws Fault` — `customImplementation=true` → read-only `*.java.default` blueprint to rename+fill; `false` → generated JCL body. Signature derived from the TOs (design §1.7a).
- **Next** PICK (k-of-N placement): surface as `judo-cli -m $M create -t OperationForm …` | `judo-cli -m $M create -t TableOperation …` (row/table/bulk) | inside `judo-cli -m $M create -t ActionGroup …` | `judo-cli -m $M create -t MenuItemOperation …`. MUST if `input.target` set → input TO needs a Form (the dialog) and its DataFields; OPT if `output.target` → `postCallAccessNavigation` to show result; MUST MAPPED → `binding` = entity op name string; MUST handle each `fault` (interceptor).
- **rackinspect**: `Partner.toggleActive` (MAPPED, binding="toggleActive"); `ItemsPanel.createItem` (INSTANCE, input=ItemInput, fault=BusinessError).

### Parameter {#parameter}
〔auto/nested〕 operation input/output/fault. ecore Parameter(target:TransferObjectType R, lower/upper, rangeExpression). Created inside `createOperation`/`createOperationBinding` — authored via the operation's `input/output/faults` fields, not standalone. `rangeExpression` filters operation-input pickers (§JQL).

### InheritedOperationReference {#inheritedoperationreference}
〔auto〕 see Inherited*.

---

# 6 · accesspoint

### ActorType {#actortype}
〔standalone〕 a user role / app entry. **docs**: `accesspoint.md`, `advanced-modeling-patterns.md §2/§4`.
- **Format**:
  ```
  create actor {
    name, kind: HUMAN|TECHNICAL, managed?, anonymous?, realm?,
    principal?:<TO fqn>,           # the logged-in user's TO (eOpposite TO.actorType)
    claims?:[{ claimType: EMAIL|USERNAME|…, attribute:<principal TO attr fqn> }],
    accesses?:[{…Access}]
  }
  ```
- **Model source**: ecore ActorType(principal:TransferObjectType R opp=actorType, claims:Claim[*]C, accesses:Access[*]C, menuItems C, kind, managed, realm). Creator **`createActor(ns)` EsmUtils:3306** (no principal/menu auto-wired). **query** `actortypes{items{fqn kind managed principal{fqn} claims{items{claimType attribute{fqn}}} accesses{items{fqn target{fqn}}}}`.
- **Auto-applies**: principal back-link is exclusive single-valued (eOpposite).
- **Next**: MUST set `judo-cli -m $M create -t ActorType …` + MUST if `managed` → mapped principal TO + ≥1 `judo-cli -m $M create -t Claim …`; OPT `judo-cli -m $M create -t Access …` per page; PICK organize `judo-cli -m $M create -t MenuItemGroup …`.
- **rackinspect**: `services::GenericUser` (managed, anonymous, principal=`user_service::User`).

### Access {#access}
〔nested〕 exposes a TO as a page/endpoint on an actor.
- **Format**: `update <actor> { add:{ access:{ name, target:<TO fqn>, lower?, upper?, createable?, updateable?, deleteable?, getterExpression?<JQL> } } }`.
- **Model source**: ecore Access(target:TransferObjectType R, getterExpression:ReferenceExpression, lower/upper, CRUD). Creator **`createAccess(actor,target)` EsmUtils:3237** — sets `lower=0,upper=-1`,CRUD=false and **auto-creates a paired MenuItemAccess** (EsmUtils:3259) on `actor.menuItems`.
- **Auto-applies** yes: paired MenuItemAccess (so it surfaces in the UI).
- **Prints/generates**: list (`upper=-1`)→needs target table≥1 col → AccessTablePage; single (`upper=1`)→target view/form; `getterExpression` = per-actor row scoping (JQL).
- **Next**: MUST list → target table needs ≥1 DataColumn; MUST pair a MenuItemAccess (else API-only).
- **rackinspect**: `GenericUser.partners` getterExpression `entities::Partner!filter(p | not entities::User!filter(u | u.email == String!getVariable("ACTOR","email") and u.permissionToPartners)!empty())` (upper=-1).

### Claim {#claim}
〔nested〕 maps a JWT claim to a principal attribute. `update <actor> { add:{ claim:{ claimType, attribute:<principal attr fqn> } } }`. ecore Claim(claimType, attribute R). Generic create. MUST for managed actor: ≥1 Claim, attribute is a MAPPED DataMember on the principal TO. **rackinspect**: `GenericUser::email::EMAIL` → `User.email`.

---

# 7 · ui  (authoring parts → generated widgets; see two-level chain)

> **Feature-bound widgets are NOT named by the agent.** Mirroring the Designer's
> "Feature from transfer object", you place a FEATURE in a container and the CLI
> auto-selects the EClass: `update <containerFqn> --add feature --feature <featureFqn> [--as <role>]`.
> Container(view/form/group): attribute->DataField, relation->TabularReferenceField,
> operation->**OperationForm (the button)**. Tabular(table): attribute->DataColumn
> (or DataFilter via `--as filter`), relation->RelationColumn, operation->TableOperation
> (`--as rowAction|tableAction|bulkAction`). So the entries below for DataField/
> DataColumn/DataFilter/RelationColumn/TabularReferenceField/OperationForm/
> TableOperation describe the AUTO-SELECTED result — the agent issues `--add feature`,
> not `create -t <thatEClass>`. Non-feature widgets (Group/TabBar/Divider/Icon/
> TextField/ActionGroup/ActionButton) are still `create -t <Type>`.
>
> - **List:** `--feature name,vatId,active` places many at once; `fill` places all.
> - **Short names:** features resolve against the container's feature-source TO — no full FQN needed.
> - **Discover:** `show <containerFqn> --candidates feature` lists placeable (not-yet-placed) members.
> - **Result echoes** each placed feature's resolved EClass + new FQN + role (the agent didn't name the EClass, so the CLI tells it).

### TransferObjectView {#transferobjectview} · TransferObjectForm {#transferobjectform} · TransferObjectTable {#transferobjecttable}
〔standalone-on-TO / auto〕 the three page roots. **docs**: `ui-authoring-guide.md`, `ui.md`.
- **Format** (Designer-faithful: **flat per element**, like “New child + properties panel” — NOT a nested document; see DECISIONS “mirror the Designer”):
  ```
  create -t TransferObjectView --ns <TO fqn> [--set layout=VERTICAL]      # the page root (often AUTO via addAllPages)
  # then add children flat, each under its parent:
  create -t DataColumn --ns <TO fqn>::<Table> --set dataFeature=<memberFqn>
  create -t Group      --ns <TO fqn>::<View>  --set label=Details
  create -t DataField  --ns <TO fqn>::<View>::Details --set dataFeature=<memberFqn>
  ```
  Containment = the parent FQN; the dynamic widget tree is built incrementally with next-step guidance, not a nested `widgets:[...]` doc. Bulk: `fill <toFqn>` (auto-populate from members) or `apply --file` (declarative). Replaced `generateView/Form/Table` booleans.
- **Model source**: ecore TransferObjectView(components:Component[*]C, layout), TransferObjectForm(components, layout, dialogSize), TransferObjectTable(columns:Column[*]C, filters:DataFilter[*]C, rowOperations/tableOperations C, rowsPerPage). Creators **`addView` EsmUtils:2685 / `addForm` 2704 / `addTable` 2721** (idempotent; names `<TO>_View_Edit`/`_Form`/`_Table`); **`addAllPages` 2737** = all three; Designer lazy-creates via **`fixTransferUi` EsmUtils:2743** (DESIGNER:2496).
- **Auto-applies** yes: canonical name+label+layout=VERTICAL; idempotent.
- **Prints/generates**: judo-meta-ui page → React route/component.
- **Next**: MUST `judo-cli -m $M fill <toFqn>` or add `judo-cli -m $M create -t DataField …`/`judo-cli -m $M create -t DataColumn …`; table MUST ≥1 column if reached by list Access; OPT `judo-cli -m $M create -t Group …`/`judo-cli -m $M create -t TabBar …` layout; OPT view-level `judo-cli -m $M create -t OperationForm …`.
- **rackinspect**: `Partner::Partner_Table`, `Partner::Partner_View_Edit`.

### addFeaturesToRepresentations (the "fill" verb) {#fill}
〔command〕 **`addFeaturesToRepresentations(to)` EsmUtils:5064** — auto-fills the TO's pages: a DataField per attribute (view+form), DataColumn+DataFilter per attribute (table), TabularReferenceField per non-query relation, OperationForm per operation; default icon/label/filterOp applied. Designer "Add features to representations" DESIGNER:1905. This is the bulk counterpart to granular `update`.

### Group {#group}
〔nested〕 layout container. `update <container> { add:{ group:{ name, layout:HORIZONTAL|VERTICAL, col, components:[…] } } }`. ecore Group:Container(components[*]C, layout, col). Generic create (Designer `UiFactory.createGroup` DESIGNER:2930); `split` op wraps children. → judo-meta-ui `Flex` → MUI `Grid`/`Accordion`. MUST 12-col grid (Σ sibling col ≤ 12).

### TabBar {#tabbar} · Stepper {#stepper}
〔nested〕 `Group`-holding switch containers. ecore TabBar/Stepper(tabs:Group[*]C). `update <container> { add:{ tabBar:{ tabs:[{ group… }] } } }`. Designer DESIGNER:2960 (only `Group` tabs allowed). → `TabController` → `ModeledTabs`.

### DataField {#datafield}
〔nested〕 a form/view input bound to an attribute.
- **Format**: `update <container> { add:{ dataField:{ feature:<DataMember fqn>, textWidget?:INPUT|TEXT, enumWidget?:COMBO|RADIO|TOGGLE_BUTTONBAR, booleanWidget?:CHECKBOX|COMBO|SWITCH, textMask?, formatValue?, label? } } }`.
- **Model source**: ecore DataField:Widget(dataFeature:DataFeatureReference[1..1]R, enumWidget=COMBO, textWidget=INPUT, booleanWidget=CHECKBOX, textMultiLine, textMask, formatValue, tooltipText). Creator **`addDataField(container,attrRef)` EsmUtils:4206** (default icon EsmUtils:4133). Designer "Feature from transfer object" DESIGNER:2583.
- **Prints/generates** (by feature.dataType): String→`TextInput`(>255 textarea); Numeric→`NumericInput`; Bool→`Checkbox`/`Switch`; Enum→`EnumerationCombo`/`Radio`; Date→picker.
- **Next**: OPT variant switch (textWidget/enumWidget/booleanWidget); OPT `hiddenBy`/`enabledBy`/`requiredBy` → boolean DataMember on same TO.
- **docs**: `esm_metamodel/ui.md`, `ui-behaviour.md §DataField type-specific`.

### TextField {#textfield}
〔nested〕 static text (not data-bound). `update <container> { add:{ textField:{ label } } }`. Designer `createTextField` DESIGNER:2618 (auto label=name).

### DataColumn {#datacolumn}
〔nested〕 a table column bound to an attribute. `update <table|tabularRef> { add:{ dataColumn:{ feature:<DataMember fqn>, label? } } }`. ecore DataColumn(dataFeature R, visible=true, sort=NONE). Creator **`addDataColumn` EsmUtils:4236** (default icon). Designer DESIGNER:1187. Inner-table columns proxy target-TO members via `InheritedDataFeatureReference`.

### RelationColumn {#relationcolumn}
〔nested〕 a column showing a relation. `update <tabularRef> { add:{ relationColumn:{ feature:<relation fqn> } } }`. ecore RelationColumn(relationFeature R). Creator **`addRelationColumn` EsmUtils:4258**. Designer candidate filter DESIGNER:1260 (OneWay, AGGREGATION/composition, collection). MUST **FORBIDDEN on a top-level TransferObjectTable** (codegen defect, `ui-authoring-guide §14`) — only inside a TabularReferenceField.

### DataFilter {#datafilter}
〔nested〕 a table search filter. `update <table> { add:{ dataFilter:{ feature:<DataMember fqn> } } }`. ecore DataFilter(dataFeature R, filterOperationType). Creator **`addDataFilter` EsmUtils:4279** (default filterOpType EsmUtils:4186). Designer DESIGNER:1332.

### TabularReferenceField {#tabularreferencefield}
〔nested〕 embeds a relation as a table inside a form/view.
- **Format**: `update <container> { add:{ tabularReferenceField:{ feature:<relation fqn>, representationComponent?:table|button|card|tag, columns:[…], rowOperations:[…] } } }`.
- **Model source**: ecore TabularReferenceField(relationFeature R, columns C, filters C, rowOperations C). Creator **`addTabularReferenceField` EsmUtils:4302** — **auto-adds DataColumn+DataFilter for each target attribute**; `row=4` for multi-valued aggregation. Designer DESIGNER:2814.
- **Next**: rowOperations bind to ops on the **relation's TARGET TO** (not the page TO); inner columns proxy target members.
- **rackinspect**: `Partner_View_Edit::warehouses::warehouses` → `Partner.warehouses`.

### OperationForm {#operationform}
〔nested〕 an operation surfaced as a button/dialog (the widget). `update <container|actionGroup> { add:{ operationForm:{ operation:"<name>", iconName?, label?, postCallAccessNavigation?:<Access fqn>, confirmationCondition?:<bool member> } } }`. ecore OperationForm(operation:EString by name!, postCallAccessNavigation R). Creator **`addOperationForm` EsmUtils:4356** / **`addOperationFormToActionGroup` 4378**. MUST `operation` is the **string name** resolved on the owning TO; op WITH input → renders the input TO's Form as a dialog; WITHOUT input → plain button.

### TableOperation {#tableoperation}
〔nested/auto〕 an operation on a table (row/table/bulk). `update <table> { add:{ rowOperation|tableOperation|bulkOperation:{ operation:<op fqn> } } }`. ecore TableOperation(operation R, isBulk). Creator **`operationToTableOperation` EsmUtils:4399** (auto-creates child OperationForm); **`addOperationFormToTableActions` 4436** (table, isBulk param), **`addOperationFormToTableRowActions` 4453** (row). Designer DESIGNER:1371/1410/1451.

### ActionGroup {#actiongroup} · ActionButton {#actionbutton}
〔nested〕 a grouped set of action buttons. `update <container> { add:{ actionGroup:{ alignment?, actions:[{ operationForm… }|{ actionButton… }] } } }`. ecore ActionGroup(actions:PerformableAction[*]C, alignment, featuredActions). Designer `createActionGroup` DESIGNER:2684 (auto label+icon `chevron-down`); ActionGroup accepts only ActionButton/OperationForm (DESIGNER:223). **rackinspect**: `racks::actionGroup` { createRack, copyRack }.

### Divider {#divider} · Icon {#icon} · Placeholder {#placeholder}
〔nested〕 static visual elements. `update <container> { add:{ divider:{} | icon:{ iconName } | placeholder:{} } }`. Designer DESIGNER:2636/2652/2668 (Icon auto `texture`).

### MenuItemGroup {#menuitemgroup}
〔nested-on-actor〕 a navigation section. `update <actor> { add:{ menuItemGroup:{ label, iconName?, menuItems:[…] } } }`. ecore MenuItemGroup(menuItems:MenuItem[*]C, label, iconName). **rackinspect**: `GenericUser::rackinspectGroup` label="Master data" icon="database".

### MenuItemAccess {#menuitemaccess}
〔auto/nested〕 a menu entry pointing at an Access. Auto-created by `createAccess` (EsmUtils:3259); or `update <menuGroup> { add:{ menuItemAccess:{ access:<Access fqn>, label, iconName } } }`. ecore MenuItemAccess(access R, label, iconName). MUST the bridge that makes an Access visible. **rackinspect**: `GenericUser::Menu` label="Partners" → `partners`.

### MenuItemOperation {#menuitemoperation}
〔nested〕 a menu entry that runs an operation. `update <menuGroup> { add:{ menuItemOperation:{ operation:<op fqn>, label } } }`. ecore MenuItemOperation(operation R). **rackinspect**: ABSENT.

### ColumnReference {#columnreference} · FilterReference {#filterreference}
〔auto〕 internal references linking inner-table columns/filters to features; not hand-authored.

---

## §JQL — expressions in the model {#jql}

The fields above that take expressions, and how to write them. **docs**:
`documentation/.../application_modeling/03_expressions.adoc` (JQL), `04_jcl.adoc` (JCL),
`developer-guide/backend/02_jql_variables.adoc` (variables); patterns in
`agent-docs/model/advanced-modeling-patterns.md`.

**Where expressions live (EClass → field → type):**
| field | EClass(es) | expr type | purpose |
|---|---|---|---|
| `getterExpression` | DataMember | DataExpression | DERIVED attribute value |
| `getterExpression` | OneWayRelationMember, StaticNavigation, Access | ReferenceExpression | DERIVED navigation / per-actor row scope |
| `defaultExpression` | DataMember, relation | Data/ReferenceExpression | initial value on create |
| `rangeExpression` | OneWayRelationMember, Parameter | ReferenceExpression | selectable instances in a picker (when `rangeType=DERIVED`) |
| `body` | Operation | Script (JCL) | imperative implementation |
| `filter` | Mapping | LogicalExpression | entity-instance filter on the TO projection |
| `expression` | InvariantConstraint | LogicalExpression | EVL validation |

**Syntax essentials** (JQL):
- `self` = current instance (entity / mapped TO). JCL uses `this` in operation bodies.
- Navigation: `self.rel` (or `self->rel` single, `self=>rel` collection), nested `self.owner.fullName`.
- Operators: `!filter(x | pred)`, `!count() !sum() !avg() !min() !max()`, `!any() !head() !tail()`, `!isDefined() !empty()`, `!container(<Type fqn>)`, `!getVariable('ACTOR'|'PRINCIPAL'|'REQUEST'|'SYSTEM'|'SEQUENCE', 'key')`.
- **Access context has no `self`** — filter from an entity FQN: `Model::entities::E!filter(e | e.tenant == String!getVariable('REQUEST','tenantId'))`.
- `rangeType=ANY` → backend `_getRangeReference<Rel>` returns all; `=DERIVED` → applies `rangeExpression` server-side (range interceptor, `agent-docs/backend/interceptors.md:640`).

**Real rackinspect expressions** (copy-ready patterns):
- DERIVED attr: `self.name + "-" + (self.type!isDefined() ? self.type : "")` (`Brand.aggregatedName`).
- DERIVED relation: `self!container(rackinspect::entities::Partner)` (`Address.container`).
- range filter: `self.addresses!filter(a | a.active)` (`Partner.billingAddress`).
- actor scope: `entities::Partner!filter(p | not entities::User!filter(u | u.email == String!getVariable("ACTOR","email") and u.permissionToPartners)!empty())`.
- default: `"true"`, `"false"`, `"2"`, or `Date!now()`.

---

## Doc index (every concrete EClass) — page navigation only, NOT runtime output

> These are headings in THIS document for a human/agent reading the reference.
> They are not links the CLI emits. At runtime the CLI prints **bash commands**
> (see §0). Plain list of covered parts:

namespace: Model · Package · Annotation · MimeType
type: String · Numeric · Boolean · Date · Time · Timestamp · Binary · Password · XML · Custom · Enumeration · EnumerationMember
measure: Measure · Unit · DurationUnit · MeasuredType
structure: EntityType · TransferObjectType · Mapping · Generalization · DataMember · OneWayRelationMember · TwoWayRelationMember · StaticData · StaticNavigation · EntitySequence · NamespaceSequence · InvariantConstraint · Inherited*
operation: Operation · Parameter · InheritedOperationReference
accesspoint: ActorType · Access · Claim
ui: View · Form · Table · fill · Group · TabBar · Stepper · DataField · TextField · DataColumn · RelationColumn · DataFilter · TabularReferenceField · OperationForm · TableOperation · ActionGroup · ActionButton · Divider · Icon · Placeholder · MenuItemGroup · MenuItemAccess · MenuItemOperation · ColumnReference · FilterReference
