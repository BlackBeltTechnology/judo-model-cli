# Design — Model-Authoring Wizards (living document)

> Canonical, evolving catalog. Add rows as new wizards/auto-wiring are invented.
> Each row cites the `EsmUtils` pipeline it wraps.
>
> **Companion artifacts:**
> - **`cli-format-catalog.md`** — every concrete ESM model part (66 EClasses) as a
>   CLI format with linkable next-steps, what it prints/generates, and model-source
>   provenance (the "every part written" reference; two-level UI chain + §JQL).
> - `evidence/esm-metamodel-parts.md` — ecore-derived feature backbone per EClass.
> - `evidence/rackinspect-workflows.md` — real end-to-end page workflows.
> - **`flows/build-table-page.md`** — the desired-goal flow: a full typed-command
>   transcript building a table page with operations in the new formula.
> - `DECISIONS.md` — decision log with supersessions.

## 0a. Command surface vs GraphQL engine (READ FIRST)

Three layers, do not confuse them (verified in the current CLI):
- **Write surface = the `create`/`update`/`delete`/`move` commands** (flat flags:
  `create -t <Type> --ns <parentFqn> --set k=v`). This is what the agent calls and
  what every next-step prints. It already **compiles to a GraphQL mutation** under
  the hood (`CreateCommand.buildCreateMutation()` -> `schema.execute(mutation)`,
  Input-Container pattern `create(input:{ <type>:{ container:"<parentFqn>", … } })`)
  and prints it (`# GraphQL: …`) for learning/debugging.
- **Read surface = the `graphql` command (QUERIES)** — used to read state, compute
  `next`/`status`, and enumerate a decision's legal options. Reads, never writes.
- **GraphQL mutations = the engine + escape hatch**, NOT the agent's primary
  surface. Available via `graphql 'mutation{…}'` for power/batch cases no wizard
  covers yet; but raw mutation documents are bash-hostile (nested braces, quoting,
  multiline) and cannot be emitted as clean one-line next-steps — so the commands,
  not raw GraphQL, are the affordance.
- **Nested input** (a whole entity with attributes/ops in one call) that flat flags
  can't express is supplied as a **JSON payload** to the `create` wizard (the same
  format as `--json`), never as GraphQL syntax — one input language for the agent.

So: **typed commands for writes AND reads; GraphQL mutations are the substrate;
raw GraphQL is a power/escape hatch.** (See `DECISIONS.md` “write surface”.)

**Refinements (web-research-grounded — LLMs handle flat typed commands far better
than query languages):**
- **Reads = typed subcommands** (`show`/`list`/`members`/`status`), NOT
  LLM-authored GraphQL. Evidence: LLM-generated GraphQL queries hallucinate schema
  names and carry a huge schema in context; prior art (Apollo MCP, Cosmo, gqai)
  wraps operations as typed tools. Raw `graphql '{ … }'` stays only as a power
  hatch.
- **Flatten parameters; avoid deep nesting.** LLMs reliably emit flat
  `--set k=v` flags but hallucinate nested input objects. Prefer building
  incrementally with `update` over one giant nested `create`.
- **Never inline JSON/GraphQL on the command line.** Bash quoting corrupts it
  (`String!` history-expansion, quote-escape chains). Any structured payload (the
  nested-create wizard input) is read from **stdin/heredoc or `--file`**, never an
  inline `--set json='…'`.
- **Highest reliability = an optional MCP/function-calling wrapper** (constrained
  decoding gives <0.3% schema-violation vs free-form text). A bash CLI cannot get
  that guarantee, so we approximate it with flat flags + strict validation +
  actionable errors; an MCP front-end is a future enhancement, not the baseline.

## 0b. Fill-only wizard surface (research overhaul + the JSON-form refinement)

A long-running research overhaul (16 sources; see `DECISIONS.md` `[35]`/`[36]`)
validated the **connections-first** hypothesis AND sharpened it: the agent should
NEVER author a query language. The only input is **filling typed fields of a
per-type wizard**. Connections are just **typed reference fields** of those wizards
(no `connect` verb). GraphQL is the **internal engine only**.

Why: the most reliable LLM input is a typed form bound at GENERATION time
(constrained decoding, <0.3% errors) — “fill fields,” not “write a statement.”
GraphQL has a schema but it binds at EXECUTION time, so an LLM-written GraphQL
string gets no generation-time benefit (it hallucinates, then the server rejects).

**The surface (uniform flat-per-element — mirrors the Designer; see §0c):**
```
WRITE   create -t <Type> --ns <parentFqn> [--set <field>=<value>]...   # “New child + properties panel”
        update <fqn> [--set|--add|--remove|--move|--sort|--split]      # operation bag
        delete <fqn> [--cascade]
        move <fqn> (--index|--before|--after)        # reorder within parent
        relocate <fqn> --to <parent>                 # change parent (DISTINCT)
        fill <toFqn> [--pages …]                      # bulk auto-populate a page
READ    show [<fqn>|--type T] [--format tree|json|members|status] [--where k=v]
BULK    apply --file <judo-model|->                  # OPTIONAL declarative template-model reconcile
LIFE    save / discard
```
Every element — structural AND UI — is created the same flat way; containment is the
parent FQN, NOT a nested document (see §0c). GraphQL stays internal; a `graphql`
command may exist for humans/debug but is not the agent surface.

## 0c. Mirror the Designer: flat per-element, tree containment (NOT nested wizards)

Verified from the real Designer (`description/esm.odesign`, 24,760 lines; the
`designer-wizard` project): the properties panel is **flat, one element at a time**
(`var:self`); **containment is the tree**, never the panel; a child is made by
**select parent -> New child -> edit flat properties**; there is **NO
nested-document editing**. The only Designer wizard is **New Project** (3 flat
fields) + a declarative **template model**.

Consequence: we DROP the one-shot nested `widgets:[...]` UI wizard (superseding the
`[37]` nested-tree idea). Even UI trees are authored **flat, per element**:
`create -t <Type> --ns <parentFqn> --set <field>=<value>` (= “New child + panel”),
containment via parent FQN, the tree grown incrementally with next-step guidance.
The per-type fields = that element's **properties-panel descriptors** (with
state-conditional fields, e.g. mapped-only), discovered via `--schema`. This is
uniform across all 66 types, kills the polymorphic/`oneOf`/recursion problems, and
dissolves “can't show the form upfront” (each node's form is its panel; the tree is
incremental). Bulk stays covered by **`fill`** (auto-populate) and **`apply --file`**
(the template-model pattern).

**Connections = typed reference fields** (filled like any field, validated at call
time): `mapping.target` (TO→Entity), `dataFeature` (field/column→DataMember),
`relationFeature` (→relation), `binding` (mapped op→entity op), `operation`
(OperationForm/TableOperation→Operation), `target` (Access/Parameter→TO),
`principal` (Actor→TO), `access` (MenuItemAccess→Access).

**Migration (easiest path):** keep `create`/`update`/`delete`/`move`/`relocate`/
`fill`; **drop** the `connect`/`disconnect` verb (connections are `--set <ref>=<fqn>`
fields); **remove GraphQL from the agent surface** (engine + optional debug only);
**fold** `list`/`members`/`status`/`next` into `show --format` + per-result output;
add **OPTIONAL** `apply`. `create -t <Type>` already made type a parameter — the
per-type wizards are input schemas behind `-t`, discovered via `--schema`, not 85
commands.

**Honest nuance:** the research's catastrophic tool-count numbers are for
MCP/function-calling exposure (66 tool defs in context). A bash CLI discovers
types lazily, so the danger is smaller — but the small surface still helps and the
MCP discriminated-union form is the highest-reliability target. We KEPT `fill`
(non-CRUD domain verb) and KEPT `move`/`relocate` distinct (naming discipline).

## 0. The granularity rule (READ FIRST)

The unit of a wizard is a **Designer model element** — something you can create
as a standalone node via a tree/diagram "New" action. Everything reachable only
through a *parent's* "New >" submenu is **nested**, never its own wizard.

```
   Is the element creatable as a standalone Designer tree node?
        │
        ├── YES → it gets a WIZARD (top-level create).
        │         Nested children are supplied INLINE in the wizard input
        │         at first creation (as nested templates).
        │
        └── NO  → it is NESTED. You never "create an attribute that belongs to
                  nothing". You either:
                    (a) include it in its parent's wizard at creation, or
                    (b) add it later via `update <parentFqn>` which appends to the
                        parent's containment list.
```

Why this matters: a bare `Attribute` with no owner is meaningless. The old
catalog had `attribute`, `dataField`, `dataColumn`, `operation`, `enumMember` as
peer "wizards" — that is too granular and lets you create orphans. Corrected: an
attribute is born *inside* an entity wizard or *added to* an entity via update.

### The Designer hierarchy (verified from `EsmContextMenuActionProvider`)

```
Model / Package
  New > Package · EntityType · TransferObjectType · EnumerationType   ← WIZARDS
  (+ ActorType, Annotation at model scope)                            ← WIZARDS

EntityType                          ← WIZARD
  New > Attribute · Relation · Operation · Query     ┐
  Generate UI > View · Form · Table                  ├ NESTED (inline or update)
TransferObjectType                  ← WIZARD          │
  New > Attribute · Relation · Operation             ┘
  Generate UI > View · Form · Table

EnumerationType                     ← WIZARD
  New > EnumMember                                   ← NESTED

View / Form / Table (Container/Tabular)  ← NOT a wizard; born with parent TO
  New > DataField · Group / DataColumn · DataFilter · ActionGroup→OperationForm  ← NESTED
```

## 1. Wizard catalog — TOP-LEVEL ONLY (EVOLVE THIS TABLE)

Only standalone Designer model elements appear here. Nested elements are in §2.

| Wizard | Scope (container) | Top-level intent fields | Nested templates (inline at create) | EsmUtils | Status |
|---|---|---|---|---|---|
| `package` | Model / Package | `name` | — | factory | proposed |
| `entity` | Model / Package | `name`, `abstract?` | `attributes[]`, `relations[]`, `operations[]`, `queries[]` | `createEntity` (+ self-`Mapping`) then nested adders | proposed |
| `transferObject` | Model / Package | `name`, `mapTo?` | `attributes[]`, `relations[]`, `operations[]` | `createTransferObject` + nested adders | proposed |
| `mappedTransferObject` | Model / Package | `name`, `entity`, `bindAllAttributes?`, `bindAllOperations?` | `bindAttributes[]`, `bindOperations[]` | `createTransferObject` + `createAttributeBinding`/`createOperationBinding` | proposed |
| `enumType` | Model / Package | `name` | `members[]` (each `{name, ordinal?}`) | factory + `getNextOrdinal` | proposed |
| `actor` | Model / Package | `name`, `realm?`, `kind?` (HUMAN/SYSTEM), `anonymous?` | `principal{…}`, `claims[]`, `accesses[]`, `menuItems[]` | `createActor` (+ principal/claim/access wiring) | proposed |
| `annotation` | any NamespaceElement | `key`, `value` | — | factory | proposed |
| `view` | TransferObjectType (target=toFqn) | `fill` (ALL/[features]/explicit), `layout?`, `components[]` | nested widget tree (groups/tabs/fields/actions) | `addView` + `addDataField`/group/… | proposed |
| `form` | TransferObjectType (target=toFqn) | `fill`, `layout?`, `components[]` | nested widget tree | `addForm` + adders | proposed |
| `table` | TransferObjectType (target=toFqn) | `columns[]`, `relationColumns[]`, `filters[]`, `rowActions[]`, `tableActions[]`, `bulkActions[]` | columns/filters/operations wired | `addTable` + `addDataColumn`/`addDataFilter`/… | proposed |

> View/Form/Table are UI wizards (target = owning TO fqn) that **create AND fill**
> the page — see §2e for examples. They are NOT entity/TO-wizard booleans.

## 1.5 The mutation verb family (create · update · delete · relocate)

The Designer's full edit vocabulary (verified from `EsmContextMenuActionProvider`)
reduces to a small, orthogonal set of verbs. We keep the create wizard as-is and
design update/delete/relocate to be equally intuitive. Naming is deliberate — we
do NOT mingle "move" (reorder within a parent) with "relocate/cut+paste" (change
parent). Designer's irrelevant verbs (copy/duplicate, diagram-locate, page-open,
show-related navigation) are dropped.

### Verb map: Designer action → CLI verb

```
 Designer action                         CLI verb              category
 ─────────────────────────────────────── ───────────────────── ──────────────
 New > <top-level type>                   create <wizard>       CREATE
 New > <nested> / Generate UI             create <ui-wizard>    CREATE
   or  update <parent> { add }            update.add            (nested create)
 (edit a field in props view)            update <fqn> { set }  UPDATE (props)
 Move Up / Move Down                      update { move }       REORDER (sugar removed as top-level moveUp/Down)
 Move to…  (cross-parent)                 relocate <fqn> → <newParent>   RELOCATE (cut+paste)
 Delete <element>                         delete <fqn>          DELETE
 Remove empty pages                       delete --empty-pages <toFqn>   DELETE (bulk)
 Split container H/V                      update { split }      RESTRUCTURE
 Sort features                            update <fqn> { sort } NORMALIZE
 ─────────────────────────────────────── ───────────────────── ──────────────
 Copy / Duplicate                         (DROPPED — irrelevant for CLI authoring)
 Locate in diagrams / Open page           (DROPPED — GUI navigation)
 Show related/sub/super types             query (already exists)
```

### The four core verbs

```
  ┌────────────────────────────────────────────────────────────────────┐
  │ create <wizard> { … }         intent-shaped, makes a complete subtree │
  │ update <fqn>    { ops… }       operation-bag on an existing element    │
  │ delete <fqn>    [--cascade?]   remove element (+ dependents)           │
  │ relocate <fqn>  → <newParent>  cut element from old parent, paste into │
  │                  [pos]          new parent (NOT "move" — that's reorder)│
  └────────────────────────────────────────────────────────────────────┘
```

**Naming discipline (per the requirement):**
- **`move`** = reposition a child *within its current parent's* ordered list
  (`index`/`before`/`after`). It is an operation of `update` (§2d). Maps to
  Designer "Move Up/Down".
- **`relocate`** = change an element's *parent* (cut from here, paste there), with
  an optional position in the target. Maps to Designer "Move to…". This is the
  cut-and-paste sense; it is a distinct top-level verb, never called "move".

The two are kept separate because they have different validation (relocate must
check the target accepts the element's type — see Designer's target-type filter:
Group→Container/SwitchView, Component→Container, PerformableAction→ActionGroup)
and different blast radius (relocate can break FQN-addressed references; move
cannot).

## 1.6 End-to-end page workflows — the connected graph (grounded in rackinspect)

The verbs above build *elements*. A **page** is not one element — it is a
connected graph (entity → mapped TO → table/form/view → widgets → operations →
input/output/fault TOs → their forms → actor Access → menu) wired through
**reference features**. The `next` system (§2g) must guide an author *across* this
graph, not just within one node. This recipe is reconstructed from 3 real
rackinspect pages by read-only CLI queries — full evidence + FQNs in
`evidence/rackinspect-workflows.md`.

**Dependency-ordered recipe for "a table page with operations" (you cannot wire a
feature before its target exists):**
```
L1 DOMAIN      entity → data/relation members → entity INSTANCE ops
L2 SERVICE TO  mapped TO (mapping→entity) → bound DataMembers → relations → MAPPED+INSTANCE ops
L3 I/O TOs     per dialog op: unmapped input TO (+members); wire input/output/faults targets
L4 TABLE       [AUTO] table → DataColumns(dataFeature→member) → row/bulk TableOperation(operation→op)
L5 CREATE FORM [AUTO] form → DataFields(dataFeature→member) → TabularReferenceFields(relationFeature→relation)
L6 DETAIL VIEW [AUTO] view → groups/tabbars → OperationForm widgets(operation="name") → per-tab TabularReferenceField + rowOperations
L7 INPUT FORMS [AUTO] form per input TO → fields/ref-fields wired to input-TO members
L8 ACCESS      Access(target→page TO; list 0..-1 | singleton 0..1) → MenuItemAccess(access→Access; menuGroup→group)
```

**Connecting features (the wiring "through features" — what links two parts):**
| reference | from → to | role |
|---|---|---|
| `Mapping.target` | TO → EntityType | bind TO to entity |
| `DataMember.binding` | DataMember(TO) → DataMember(entity) | bind attribute |
| `Operation.binding` (MAPPED) | Op(TO) → entity op name | delegate to entity |
| `DataColumn.dataFeature` | column → DataMember | attribute as column |
| `OperationForm.operation` (String) | widget → Op by name on owning TO | button → op |
| `TableOperation.operation` | table/row btn → Op (page TO **or relation target TO**) | wire op |
| `Operation.input/output/faults.target` | Op → TO | dialog in / nav-on-success / error |
| `OperationForm.postCallAccessNavigation` | widget → Access | navigate after call |
| `TabularReferenceField.relationFeature` | widget → RelationMember | embed relation as table |
| inner `DataColumn.dataFeature` | column → InheritedDataFeatureReference | proxy target-TO member |
| `Access.target` | Access(ActorType) → TO | expose TO as a page |
| `MenuItemAccess.access` | menu → Access | put page in menu |
| `ActorType.principal` | actor → TO | logged-in user's TO |

**Observed facts the guidance must encode**: list pages use Access `0..-1`,
singleton panels `0..1`; a panel TO can map an *unrelated* entity and expose data
via a **DERIVED relation + getterExpression**; rowOperations inside a
TabularReferenceField bind to ops on the **relation's target TO**; Table/Form/View
leaves are platform **[AUTO]**-created — only children are authored.

## 1.7 Generative development features — model → generated artifact (grounded)

Beyond placing elements, the author's model choices DETERMINE what the platform
generates. The guidance must surface these consequences so an agent understands
why a choice matters. Two general features, both verified in agent-docs:

### (a) Custom implementation — how a TO operation becomes generated code
An `Operation.customImplementation` flag selects who writes the body:
- `false` → body is a generated **JCL** script (declarative) [operation.md:105];
- `true` → body is documentation only; the platform emits a READ-ONLY
  `X.java.default` blueprint and the developer renames it to `X.java` once and
  fills it in (generator never touches `X.java` again) [backend/README.md:77,
  custom-operations.md:15,43].

The **generated interface signature is derived from the operation's TOs**, not
hand-written:
```
  Operation.input.target  (TransferObjectType) → method PARAMETER type
  Operation.output.target (TransferObjectType) → method RETURN type (void if none)
  Operation.faults[].target                    → thrown EXCEPTION types
  ⇒ INSTANCE op  : void accept(TO _this)  |  Result accept(Input input)
```
[operation.md:13/31/32, custom-operations.md:260/300/593, error-handling-guide.md:47]
Registered as `@Component(service = <OperationInterface>.class)` with
`property="judo.model.name=<model>"` [custom-operations.md:244]. Prereqs: input/
output TOs must exist; `MAPPED` requires `binding`; operationType context rules.
Interceptors add `preCall`/`postCall` hooks bound by FQN [interceptors.md:194];
`rangeType=ANY` relations auto-generate `_getRangeReference<Rel>` [interceptors.md:644].

### (b) TO attributes → the DEFAULT generated interface
With no UI authored, the platform generates a default interface FROM the
attributes ("Add features to representations" auto-creates form/table/view and
fills them) [model-development.md:48]. Attribute properties drive it:

| attribute property | generated default | source |
|---|---|---|
| dataType String | TextField; `maxLength>255` → textarea | esm-to-ui README |
| dataType Numeric | NumericInput; precision/scale → formatting | README |
| dataType Boolean | Checkbox (or COMBO/SWITCH variant) | widgets.md |
| dataType Date/Time/Timestamp | Date/Time/DateTime picker | README |
| dataType Enum | Dropdown / RADIO / TOGGLE_BUTTONBAR | widgets.md |
| dataType Binary | file upload (+ maxFileSize) | README |
| required=true | validation + mandatory marker | README |
| memberType DERIVED | read-only field / property | structure.md |
| memberType TRANSIENT | UI-only, not persisted | structure.md |
| createable/updateable | controls field editability / button visibility | README |
| regExp / maxLength | client+server validation | patterns §5 |
| defaultExpression | pre-populated field value | type.md |
| (each STORED/MAPPED attr) | one DataColumn + one DataField, ordered by declaration | README |
| name (no explicit label) | i18n label `"{TO}.{attr}"` | README |

The SAME attributes shape the generated **API/SDK** DTO: DataMember → typed field
(`required` → non-null, `DERIVED` → read-only), RelationMember → nested
object/array, `identifier` → primary key; loading without a mask uses the **full
default mask** (every field + composition) [patterns §"full default mask":284].

> Implication for guidance: when the author adds an attribute or operation, the
> `next` block can show the *generated consequence* ("this String>255 will render
> as a textarea"; "this op will emit `Result accept(Input)` as a `.java.default`")
> — a key teaching signal, marked as informational (not a `MUST` step).

## 2. Nested element templates (NOT wizards — inline or via `update`)

These are the shapes accepted inside a parent wizard's array fields, and the same
shapes accepted by `update <parentFqn>` to append later. Each cites its EsmUtils
adder so the auto-wiring is identical to the Designer.

| Nested element | Parent | Template fields | Auto-wired | EsmUtils adder |
|---|---|---|---|---|
| attribute | Entity/TO | `name`, `dataType?`, `required?` | default primitive when `dataType` omitted | `createAttribute` |
| relation (one-way) | Entity/TO | `name`, `target`, `lower?`, `upper?` | `InheritedRelationFeatureReference` | `createOneWayRelation` |
| relation (two-way) | Entity | `name`, `target`, `reverseName?` | reverse member + `partner` both ways + 2 inherited refs | `createTwoWayRelation` |
| operation | Entity/TO | `name`, `kind`, `input?{target,lower,upper,name}`, `output?{…}`, `faults?[{…}]` | output/input/fault Parameters, `InheritedOperationReference`, `operationType` | `createOperation` |
| query | Entity | `name`, `target`, `expression?` | — | `createQuery` |
| enumMember | EnumType | `name`, `ordinal?` | ordinal auto-assigned (next free) | `getNextOrdinal` |
| binding (attr) | mapped TO | `feature` | MAPPED + binding + copied dataType/required | `createAttributeBinding` |
| binding (op) | mapped TO | `operation` | MAPPED + binding + cloned input/output/faults | `createOperationBinding` |
| dataField/group | View/Form Container | `feature` (+ nesting for group) | icon, effective label | `addDataField` |
| dataColumn/filter | Table Tabular | `feature` | icon, effective label | `addDataColumn`/`addDataFilter` |
| operationForm | ActionGroup/Table | `operation`, `placement` | wired form | `addOperationForm`/… |

> **View/Form/Table are NOT nested templates and NOT TO-wizard booleans.** They
> are first-class **UI wizards** (§2e) that both create the page AND fill it.
> Creating a TO does not auto-make pages; the TO wizard's return lists
> `create view|form|table <toFqn>` as next actions.

### Two creation paths for nested elements

```
   PATH A — inline at parent creation (first creation):
     create(entity:{ name:"User",
                     attributes:[{name:"email", dataType:"M::types::String"}],
                     operations:[{name:"deactivate", kind:ACTION}] })

   PATH B — add later via update (append to parent containment):
     update("M::entities::User", { add:{ attributes:[{name:"phone", dataType:"…"}] } })
     # pages are made by the UI wizard, NOT by the entity/TO wizard (see §2e)
```

`update` is the *only* way to add a nested element to an existing parent — there
is no standalone `create attribute`. This removes the orphan problem entirely.

## 2a. The principal — what makes an actor meaningful

An `ActorType` is nearly useless without its **principal**: the `TransferObjectType`
that represents the logged-in user. This is the single most important piece of
actor wiring and the easiest to get wrong with raw mutations.

```
   ActorType ──principal──▶ TransferObjectType        (esm.ecore:430)
        ▲                          │
        └──────actorType<-──────────┘  eOpposite (esm.ecore:347-348)
              BIDIRECTIONAL — both ends must be set or the model is half-wired
```

Verified facts:
- `ActorType.principal : TransferObjectType` with `eOpposite
  TransferObjectType.actorType` (`esm.ecore:430`, `:347`). Setting one end via EMF
  auto-sets the other — but only if you go through the typed setter, which the
  CLI's reflective `eSet` path does NOT guarantee for eOpposites.
- `ActorType.claims : Claim[]` (containment) — each `Claim` has a `claimType`
  (EMAIL/USERNAME/UNDEFINED) and points to a `DataMember` (`attribute`) that MUST
  live on the principal TO (e.g. the user's `email` attribute is the EMAIL claim).
- `EsmUtils.getAccessibleTransferObjects(actor, …)` and `getIdentifierClaim`
  traverse `actor.getPrincipal()` — downstream tatami/access logic is built on the
  principal being set. A null principal silently breaks access derivation.
- park-here confirms the shape: `ActorType name="Actor" principal="_fGWE…"` →
  `TransferObjectType name="AccessUser" actorType="_f3ZY…"` (both ends wired).

### Actor wizard — principal intent

```
   create actor {
     name: "Actor", realm: "PARKHERE", kind: HUMAN,
     principal: {                         // REQUIRED for a usable actor
       use: "M::svc::AccessUser"          // existing mapped TO …
       // OR create: { name:"AccessUser", mapTo:"M::entities::User" }  // … or make one
     },
     claims: [                            // each attribute MUST be on the principal TO
       { claimType: EMAIL,    attribute: "M::svc::AccessUser::email" },
       { claimType: USERNAME, attribute: "M::svc::AccessUser::login" }
     ],
     accesses: [ … ], menuItems: [ … ]
   }
```

The wizard:
1. `EsmUtils.createActor(ns)` → bare actor.
2. Resolve/create the principal TO; set `actor.principal` via the **typed setter**
   so the `actorType` eOpposite is auto-populated (both ends wired).
3. Validate every claim's `attribute` is contained by the principal TO; reject
   otherwise with a clear message.
4. Add nested `accesses` (`createAccess`) and `menuItems`.
5. If no principal is supplied, the result is `DONE` but `nextActions` includes
   `update <actorFqn>  # set principal — actor is not usable until then` and a
   warning in `message`.

## 2b. UI is a free-form, ordered, deeply-nested tree (CORRECTION)

Two things I got wrong earlier, now corrected:

1. **View/Form/Table are NOT create-time-only.** They are created (and filled) by
   the dedicated UI wizards (§2e), and once they exist their **internal widget
   tree is fully editable at any time** — add/move/delete widgets, groups, columns,
   filters, actions. The CLI must support both the bulk build AND every granular
   edit, not just initial generation.
2. **`move` is ESSENTIAL for UI and must stay** (I previously over-removed). The
   Designer's UI editing is built on `EList.move()` — Move Up / Move Down / Move
   To… — because **UI element order is semantically load-bearing** (form field
   order, column order, tab order, action order all render in containment order).
   What gets removed is only the two *sugar* mutations `moveUp`/`moveDown`; the
   general `move(fqn, {index|before|after})` is the backbone of UI authoring and
   is **built into the UI wizard/update surface**.

### Scope: ESM `ui` subpackage (38 EClasses), NOT judo-meta-ui (116, generated)

The author edits the **ESM `ui` subpackage** embedded inside TransferObjectTypes.
`judo-meta-ui` (116 EClasses) is the *downstream generated* UI model produced by
`esm2ui` — out of scope (same non-goal as PSM/ASM/RDBMS). All widget wizards below
operate on the ESM ui types.

### The full ESM UI widget tree (verified from esm.ecore ui subpackage)

```
TransferObjectView  (Container)        components: Component[]   <- ordered
TransferObjectForm  (Container)        components: Component[]   <- ordered
TransferObjectTable (Tabular)          columns: Column[]         <- ordered
                                       filters: Filter[]         <- ordered
                                       rowOperations/tableOperations: TableOperation[]

Container (abstract: View/Form/Group)  components: Component[]
Component (abstract)
  ├ Widget (abstract)
  │   ├ DataField          (bound to a DataFeature; enum/text/boolean widget variants)
  │   ├ TextField          (static text)
  │   ├ Divider
  │   ├ Icon
  │   ├ Placeholder
  │   ├ ActionButton       (PerformableAction)
  │   ├ OperationForm      (PerformableAction; wraps an operation)
  │   ├ ReferenceField (abstract) → TabularReferenceField (Tabular + ReferenceField)
  │   └ ActionGroup        actions: PerformableAction[]  <- ordered
  ├ Group   (Container)    components: Component[]       <- ordered, NESTABLE
  └ SwitchView (abstract)  tabs: Group[]                 <- ordered
        ├ TabBar
        └ Stepper

Tabular (abstract: Table/TabularReferenceField)
  columns: Column[]  → DataColumn | RelationColumn
  filters: Filter[]  → DataFilter
  rowOperations/tableOperations: TableOperation[]  (each wraps an OperationForm)

MenuItem (abstract, on ActorType): MenuItemAccess | MenuItemGroup | MenuItemOperation
```

Key properties: Groups nest arbitrarily; SwitchView/TabBar/Stepper hold Group
tabs; every `[]` containment is **ordered**; DataField/Column/Filter are the
"mirror" nodes bound to entity features (the FQN-collision source).

## 2c. UI widget catalog — nested under view/form/table (EVOLVE)

These are NOT standalone wizards. They are added to an existing page/container via
`update <containerFqn> { add:{ … } }` and reordered via `move`. Each cites its
Designer add-action and EsmUtils adder.

| Widget | Valid parent(s) | Template fields | Designer action | EsmUtils |
|---|---|---|---|---|
| dataField | View/Form Container, Group | `feature` (DataFeatureRef) | Create widget > from TO | `addDataField` |
| textField | Container/Group | `text` | Create widget > Text | (factory) |
| divider | Container/Group | — | Create widget > Divider | (factory) |
| icon | Container/Group | `icon` | Create widget > Icon | (factory) |
| placeholder | Container/Group | — | Create widget > Placeholder | (factory) |
| actionButton | Container/Group, ActionGroup | `action`/`operation` | Create widget > Action Button | (factory) |
| actionGroup | Container/Group | `actions[]` | Create widget > Action Group | (factory) |
| group | Container/Group, SwitchView(tab) | `layout?`, `components[]` (nestable) | Create container > Group | (factory) |
| tabs (TabBar/Stepper) | Container/Group | `tabs[]` (Groups) | Create container > Tabs | (factory) |
| operationForm | ActionGroup, Table action slots, MenuItem | `operation`, `placement` | Add Operation/Action | `addOperationForm`/`…ToActionGroup`/`…ToTableActions`/`…ToTableRowActions` |
| dataColumn | Table/TabularRefField | `feature` | Add Column (from TO) | `addDataColumn` |
| relationColumn | Table/TabularRefField | `relationFeature` | Add Relation Column | `addRelationColumn` |
| dataFilter | Table/TabularRefField | `feature` | Add Filter | `addDataFilter` |
| tableOperation | Table (row/table/bulk) | `operation`, slot | Add Table/Row/Bulk Action | (factory + operationForm) |
| tabularReferenceField | Container/Group | `relation`, columns/filters | (tabular ref) | `addTabularReferenceField` |
| splitHorizontally/Vertically | Container | — (restructures into Groups) | Split container | (factory) |
| menuItem (Access/Group/Operation) | ActorType.menuItems | type-specific | Menu editor | (factory) |

## 2d. UI Wizards — create AND fill a view/form/table (REPLACES generate* booleans)

Decision: **drop `generateView/Form/Table` booleans from the entity/TO wizard.**
Those only ever made empty shells (`addView` sets layout + name + label, nothing
inside). Instead, view/form/table are **first-class UI wizards** that create the
page *and populate it*. The TO wizard's return surfaces them as next actions:

```
$ create transferObject { name:"Order", attributes:[…], relations:[…] }
status: DONE
fqn:    M::svc::Order
created: [ transferObject M::svc::Order, attr …::total, … ]
nextActions:
  - create view  M::svc::Order     # build an editable view (filled)
  - create form  M::svc::Order     # build an input form (filled)
  - create table M::svc::Order     # build a table (columns + filters)
  - update M::svc::Order  ;  trace M::svc::Order  ;  query …  ;  delete …
```

A UI wizard takes the **owning TO fqn** as its target (the page is a single-valued
containment on the TO, so no separate name needed) and an intent body describing
what to put inside. Three fill strategies:

```
   fill: ALL          → every mappable feature becomes a widget/column (Designer
                        "add all features" equivalent), in feature order
   fill: ["a","b"]    → only the named features, in the given order
   fill: explicit     → a full nested widget tree you specify (groups, tabs, …)
```

### Example 1 — view wizard, fill ALL features

```
create view M::svc::Order {
  fill: ALL                      # one DataField per mappable attribute, in order
  layout: VERTICAL
}
→ creates M::svc::Order::Order_View_Edit
  with components: [ DataField(orderNo), DataField(total), DataField(status), … ]
return:
  created: [ view …Order_View_Edit, field …::orderNo, field …::total, … ]
  nextActions: [ move <fieldFqn>{…}, update <viewFqn>{add…}, delete <fieldFqn> ]
```

### Example 2 — view wizard, explicit grouped layout

```
create view M::svc::Order {
  layout: VERTICAL,
  components: [
    { group: { label:"Header", layout:HORIZONTAL, components:[
        { dataField:{ feature:"orderNo" } },
        { dataField:{ feature:"orderDate" } } ] } },
    { group: { label:"Lines", components:[
        { tabularReferenceField:{ relation:"items", columns:["product","qty","price"] } } ] } },
    { tabs: { tabs:[
        { group:{ label:"Totals", components:[ {dataField:{feature:"total"}},
                                                {dataField:{feature:"tax"}} ] } },
        { group:{ label:"Notes",  components:[ {dataField:{feature:"note"}} ] } } ] } },
    { actionGroup: { actions:[ { operationForm:{ operation:"submit" } } ] } }
  ]
}
→ creates the view with the full nested, ordered widget tree in one call.
```

### Example 3 — table wizard

```
create table M::svc::Order {
  columns: ["orderNo", "total", "status"],         # DataColumns in this order
  relationColumns: ["customer"],                     # RelationColumn
  filters: ["status", "orderDate"],                  # DataFilters
  rowActions:  [ { operation:"open" } ],
  tableActions:[ { operation:"export" } ],
  bulkActions: [ { operation:"archive" } ]
}
→ creates M::svc::Order::Order_Table with columns/filters/operations wired.
```

### Example 4 — form wizard, partial fill

```
create form M::svc::Order { fill: ["orderNo","note"] }   # only these two fields
```

### Idempotency & later edits

- If the page already exists, the UI wizard SHALL either fill the existing page
  (default) or error if `--if-absent` is set — it never duplicates the page.
- After creation, the page is edited with the §2d operations
  (`update <containerFqn> {add…}`, `move`, `delete`, `update <widgetFqn>{props}`).
- The UI wizard is just the convenient *bulk* front-end over the same
  `EsmUtils.addView`+`addDataField`/`addDataColumn`/… pipelines used incrementally.

### `--schema` for a UI wizard

`create view --schema` returns the fillable skeleton including the `fill` strategy
enum, `layout`, and the recursive `components[]` widget templates (group, tabs,
dataField, actionGroup, operationForm, tabularReferenceField, …) so an agent can
assemble a whole page in one structured document.

## 2e. The `update` pattern — full design (granular edits, co-equal with bulk wizards)

> Bulk UI wizards (§2d) and granular `update` are two front-ends over the SAME
> EsmUtils pipelines — neither is primary. Bulk scaffolds a page in one document;
> `update` does the nuanced, iterative, surgical edits. `move` is an operation OF
> `update` (not only a standalone mutation), so reorders batch atomically with adds/edits.

`update <fqn> { …operations… }` is an **operation bag**: a single call carries any
mix of operations, applied in declaration order, in one transaction (all-or-
nothing). It is symmetric for structural elements (entity/TO/enum) and UI
elements (view/form/table/group/…) — the available operations differ by element
type but the shape is identical.

### The operation set

```
 update <fqn> {
   set:    { <prop>:<value>, … }                 # edit own scalar/enum/ref props
   add:    { <nestedTemplate>, … }               # create a child (same templates as create)
   move:   { target:<childFqn>, index|before|after }   # REORDER child within this parent
   remove: { target:<childFqn> }                 # delete a direct child (shallow)
   sort:   { by: NAME|ORDINAL|FEATURE }          # normalize child order (Designer "Sort features")
   split:  { target:<childFqn>, HORIZONTAL|VERTICAL }   # UI: wrap child in a split Group
 }
```

- **`set`** is the pure property editor (what the Designer properties view does):
  rename, change `dataType`, toggle `required`/`createable`, set `label`/`layout`/
  widget variant, change `cardinality`, `operationType`, etc. Scalar/enum/
  non-containment-ref features only — never containment (that's `add`/`remove`).
- **`add`** reuses the exact nested templates from `create` (§2/§2c). One code
  path for "make a child", whether at create-time or later.
- **`move`** reorders within THIS parent. Sugar `moveUp/moveDown` removed.
- **`remove`** deletes a direct child by fqn (shallow; for deep removal use the
  top-level `delete` verb with cascade).
- **`sort`/`split`** are the normalize/restructure helpers Designer exposes.

### Examples

```
 # rename + change type of an attribute (pure set)
 update("M::e::User::email", { set:{ name:"emailAddress", dataType:"M::types::Email", required:true } })

 # entity: add an attribute, then sort
 update("M::e::User", { add:{ attribute:{ name:"phone", dataType:"M::types::String" } },
                         sort:{ by:NAME } })

 # form: batched add + move + relabel (atomic)
 update("M::svc::Order::Order_Form", {
   add:  { dataField:{ feature:"discount" } },
   move: { target:"…Order_Form::discount", before:"…Order_Form::total" },
   set:  { label:"Order form (edited)" }
 })

 # operation: change its output target (set on a child handle)
 update("M::svc::Order::total", { set:{ output:{ target:"M::dto::Money2" } } })
```

### Validation & result

- Each operation is pre-validated; on any failure the whole `update` rolls back
  (`status: FAILED`, `message` names the offending op). No partial application.
- Result lists `changed`/`created`/`removed` FQNs and the usual `nextActions`.
- `update <fqn> --schema` lists exactly which ops are legal for that element type
  (which props are settable, which child templates `add` accepts, whether it is
  orderable, sortable, splittable).

## 2f. The `delete` and `relocate` pattern — full design

Two distinct verbs, deliberately not folded into `update`, because they have
model-wide blast radius (they can invalidate references elsewhere).

### `delete <fqn> [--cascade] [--dry-run]`

Designer deletes are reference-aware: `EsmUtils.deleteOperation` removes the op
AND every `OperationForm` that referenced it; `deleteAttribute` uses
`UsageCrossReferencer` to scrub all references. The CLI `delete` SHALL mirror
this:

```
 delete <fqn>                # delete element; if other elements REFERENCE it,
                             #   fail with the list of referrers (safe default)
 delete <fqn> --cascade      # also delete/clean dependents (UI mirrors bound to a
                             #   deleted attribute, OperationForms of a deleted op,
                             #   columns/fields referencing a removed feature)
 delete <fqn> --dry-run      # report what WOULD be deleted/cleaned, change nothing
 delete --empty-pages <toFqn># Designer "Remove empty pages": drop empty view/form/table
```

```
   delete attribute "User::email"
     │
     ├─ no --cascade: referenced by [User_Form::email (DataField),
     │                              User_Table::email (DataColumn)]
     │                → FAILED, lists referrers, nothing changed
     │
     └─ --cascade:   removes the attribute AND the bound DataField + DataColumn
                     (EsmUtils.deleteAttribute + UsageCrossReferencer scrub)
                     → DONE, created:[], removed:[email, …field, …column]
```

Delete result lists every `removed` FQN and any `cleaned` references, so the
blast radius is explicit and reviewable (pair with `--dry-run` first).

### `relocate <fqn> --to <newParentFqn> [index|before|after]`  (cut + paste)

The cut-and-paste sense of Designer "Move to…". Distinct from `move` (reorder):

```
 relocate "M::a::Order::Order_Form::total"  --to "M::a::Order::Order_Form::Totals"  --before "tax"
   = CUT the `total` field out of the form root,
     PASTE it into the `Totals` group, before `tax`.
```

Contract (mirrors Designer's target-type filter + ancestor guard):
- Target parent MUST accept the element's type (Group→Container/SwitchView,
  Component→Container, PerformableAction→ActionGroup, NamespaceElement→Namespace).
  Reject with the legal target types otherwise.
- Target MUST NOT be the element itself or a descendant (no cycles —
  `EcoreUtil.isAncestor` guard).
- Optional position (`index`/`before`/`after`) places it in the target's ordered
  list; default appends.
- Because relocate changes the element's FQN (new parent path), the result
  returns BOTH the old and new FQN and flags any references that were addressed
  by the old positional FQN (xmi:id-pinned references survive; positional ones
  must be re-pointed). This ties into the canonical-FQN scheme (§5).

```
   relocate result:
     status: DONE
     fromFqn: M::a::Order::Order_Form::total
     toFqn:   M::a::Order::Order_Form::Totals::total
     warnings: [ "2 positional references re-resolved; verify <fqnA>, <fqnB>" ]
     nextActions: [ move …, update …, delete … ]
```

### Why relocate is NOT `move`

```
   move      : same parent, change ORDER         → never changes FQN parent path,
                                                   cannot break references
   relocate  : change PARENT (cut+paste)         → changes FQN parent path,
                                                   may invalidate positional refs
```

Keeping them as separate verbs makes the dangerous one (relocate) explicit and
the cheap one (move) ubiquitous. They are never named the same.

## 2g. The `next` system — self-guiding output (merges guidance, cardinality, spine)

> **Output is for an LLM agent over bash** (web-research-grounded; see `DECISIONS.md`
> “CLI guiding-output” and `cli-format-catalog.md` §0). Each next-step is a
> **runnable `judo-cli` command** (never prose/links): default = one
> human-readable AND parseable record per line `<MUST|OPT|PICK> <why> <command>`; `--json`
> = schema-stable `nextActions[]`; `--verbose` = +rationale/citation; `--no-next` =
> off. Identity the CLI knows (model, parent FQN, verb, type) is pre-resolved;
> only the genuine decision param is a placeholder (FQNs are long/duplicated —
> re-typing them is the error we avoid). Errors are 2-part (problem + `fix`
> command), on stderr, non-zero exit, fail-fast before side effects.

Every mutation returns a `next` block so the agent is never lost. It is ONE object
with three facets — don't treat them as separate features:

- **source**: `structural` (type→verbs, the legal-safety-net) or `semantic`
  (JUDO conventions, the PRIMARY guidance, SEM-marked, each cited from agent-docs).
- **cardinality** (ASCII labels, no glyphs): `MUST` (model/convention invalid
  without it — gates "done") · `OPT` (skip freely) · `PICK` (choose 1-of-N or k-of-N
  destinations).
- **drift guard**: a MINIMAL always-on signal counters goal drift; the full spine
  is on-demand (see below — this is evidence-tuned, not always-on).

Switch: `--next` (force) / `--no-next` (scripts) ; expand one step with
`judo-cli next <verb> <fqn>` ; per-member verbs with `next --members <fqn>`.
Full format exploration: **`mock/suggestions.html`**.

### Drift guard — minimal always-on, full spine on-demand (evidence-tuned)
Research cuts both ways, so the design splits the difference:
- Goal drift is real (arXiv 2505.02709, 2603.03258); the upfront plan decays at
  long horizons — catastrophic forgetting dominates (2604.11978). So a plan-phase
  TODO alone is NOT enough; re-grounding must come from the environment
  (externalization: 2604.08224).
- BUT instruction density degrades performance (IFScale 2507.11538) and guidance
  interferes with task-solving (2601.22047). So re-injecting a full breadcrumb +
  return chain + depth guard EVERY turn is over-steering.

Resolution — two tiers:
```
  ALWAYS (≈1 line, ~10 tokens):  goal:"view with refund button" open-mandatory:3 · judo-cli status
  ON DEMAND (judo-cli status):   full breadcrumb + return chain + depth guard + open-MUST list
```
The always-on line carries only the two empirically-justified anti-drift tokens
(north-star + open-`MUST` count). Everything heavier moves into `status`, called
*when the agent notices it's lost* — not paid every turn.

All of it stays **derived** (so it can't drift): the open-`MUST` set is a stateless
scan of the model; the breadcrumb/return is walked from reference edges
(`input.target` ← op ← operationForm ← view). The only stored bit is the
north-star label (`goal push "…"`), for intent not yet in the model.

### `judo-cli status` (on-demand full view)
```
goal: goal   : "Order view with a refund button"
> path   : Order_View → button(refund) → RefundInput → form → T2 → form  <- here
open-mandatory (global, 3):
    T2_Form           needs ≥1 field            judo-cli next attr App::svc::T2
    RefundInput.form  needs a submit button     judo-cli next operationForm App::svc::RefundInput
    Order_View        refund button not placed  judo-cli next operationForm App::svc::Order
return: return : finish T2_Form → RefundInput.form → Order_View's button   (WARN depth 5)
```

### Deterministic source — structural (safety net)
| element / child type | → verbs |
|---|---|
| TO / Entity | view, form, table, +attr, +op, +rel, sort |
| attr String/Numeric/Date/Bool | dataField, dataColumn, dataFilter |
| attr Enum | dataField(combo/radio), dataColumn |
| attr Binary | dataField only |
| relation to-one / to-many | reference,relationColumn / tabularReferenceField,relationColumn |
| operation | PICK path: operationForm·rowAction·tableAction·bulkAction·actionGroup·menuItem |
| any ordered child | move, relocate, delete |

### Auto-apply — inherited from EsmUtils/Designer (verified from source)
Create/update delegate to the SAME `EsmUtils` pipelines the Eclipse Designer
calls, so the agent gets the identical cascade a human modeler gets — we do not
re-implement a subset. Confirmed cascades (file:line in EsmUtils.java):

| author intent | auto-creates / auto-wires | pipeline |
|---|---|---|
| create entity | self `Mapping` (target=self), CRUD off | createEntity 3319 |
| two-way relation | reverse `TwoWayRelationMember` + `setPartner` both ends | createTwoWayRelation 3479 |
| operation w/ output | `output` Parameter | createOperation 3528 |
| mapped op binding | copies input/output/fault params, `MAPPED`, `binding=name` | createOperationBinding 4940 |
| pages for a TO | `<TO>_View_Edit`/`_Form`/`_Table` (idempotent) | addAllPages 2737 |
| populate a page | DataField/TabularRefField, DataColumn/DataFilter, OperationForm + default icon/label/filterOp | addFeaturesToRepresentations 5064 |
| mapped TO from entity | mapping + `AttributeBinding` for every entity attribute | Services.addTransferObjectType 634 |
| add field/column/filter | default icon, effective label, default filterOpType | addDataField/Column/Filter 4206/4236/4286 |

`createMappedTransferObject` / `setSelfBindingIfNeeded` do NOT exist — entity
self-mapping is inside `createEntity`; mapped-TO-from-entity is `Services`.

> **EMF EList is append-only via the create path.** `move`/`relocate` to an
> explicit index/before/after must perform a TRUE reorder through `ModelMutator`
> (delete-and-reinsert preserving `xmi:id` + inbound refs where in-place is
> impossible). Plain create/add with no position appends to the end. (ui-authoring §1/§16)

### Deterministic source — semantic (PRIMARY, cited, with cardinality)
A structurally-legal element that violates a `MUST` semantic rule is an incomplete
deliverable. Rules are added ONLY with a doc citation.

| WHEN | card | THEN | source |
|---|---|---|---|
| op WITH input | MUST | input TO needs fields (else empty dialog); place via PICK path | widgets.md:150 |
| op WITHOUT input | PICK | it's a button; add input→dialog, or + confirmation | widgets.md:150 |
| op has output | + | postCallAccessNavigation / autoOpen to show result | widgets.md |
| op has faults | MUST | handle the fault (interceptor) | patterns:189 |
| EntityType | OPT | entity is ALREADY a self-mapped default TO (`EntityType:TransferObjectType` esm.ecore:140; `createEntity` sets `mapping.target=self` EsmUtils:3328) — a separate TO is only for a *scoped* projection (filter / member subset / per-actor scope) | esm.ecore:140, EsmUtils:3328 |
| TO entity-facing | MUST | create view/form/table (op-only TO: OPT optional) | README:19 |
| relation rangeType=ANY | MUST | range interceptor for auto `_getRangeReference*` op | interceptors:644 |
| ActorType | MUST | set principal + claims | §2a |
| ActorType managed | MUST | principal must be a mapped TO with ≥1 Claim | accesspoint.md |
| input-only TO | MUST | give it a Form (= the operation input dialog) | README:371 |
| mapped TO via Access | MUST | needs view+form+table triplet | ui-authoring §1/§2 |
| Access upper=-1 (list) | MUST | target table needs ≥1 column | accesspoint.md |
| Access upper=1 (single) | MUST | target needs view/form | accesspoint.md |
| Access (any) | MUST | pair a MenuItemAccess or it's API-only | accesspoint pairing |
| mapped operation | MUST | binding = op name string; input TO→form, output TO→view | ui-authoring §5 |
| enum members | MUST | assign ordinals before first schema apply | patterns §5 |
| two-way relation | MUST | **entity layer ONLY** (a TO never holds one); STORED; never COMPOSITION either end; AGGREGATION on one end forces ASSOCIATION on the partner | Designer entity panel; twoWayRelationMember.evl |
| two-way relation | OPT | ≥1 end `lower=0` — a **critique** (warning), not an error | twoWayRelationMember.evl:critique |
| relation kind | MUST | **layer decides**: entity → ASSOCIATION \| **COMPOSITION**; TO → ASSOCIATION \| **AGGREGATION**. COMPOSITION entity-only, AGGREGATION TO-only; binding projects COMPOSITION→AGGREGATION | esm.odesign:17632, 18917, 3008-3023 |
| RelationColumn on top-level table | FORBIDDEN | FORBIDDEN (codegen defect) | ui-authoring §14 |

### Format rules (token-lean, never over-guide)
- **Tier-1 default**: one-line verb menu; full template only on `next <verb>`.
- **Frame once**: templates show `dataField{feature:$A}` with `$A ∈ a·b·c` —
  never repeat the frame per candidate.
- **Done-gating**: open `MUST` count = definition-of-done; agent can't claim success
  while `MUST` remain. `+`/`PICK` never nag.
- **One data source, many renderers**: Tier-1/Tier-2/`--members`/`--schema`/JSON
  are views of the same `next` object — not separate engines.
## 3. `--schema` flag (every wizard self-describes)

Every wizard SHALL support a `--schema` flag that returns the **full input format**
including all nested template shapes, as a fillable JSON skeleton with type hints
and required/optional markers. No element is created.

```
$ judo-cli create entity --schema
{
  "entity": {
    "name": "<string, required>",
    "abstract": "<boolean, optional, default false>",
    "attributes": [                       // nested template (optional, repeatable)
      { "name": "<string, required>",
        "dataType": "<fqn, optional — default primitive if omitted>",
        "required": "<boolean, optional>" }
    ],
    "relations": [
      { "name": "<string>", "target": "<fqn>", "upper": "<int, -1 for many>",
        "twoWay": "<boolean>", "reverseName": "<string, if twoWay>" }
    ],
    "operations": [
      { "name": "<string>", "kind": "<ACTION|FUNCTION>",
        "input":  { "target": "<fqn>", "lower": "<int>", "upper": "<int>" },
        "output": { "target": "<fqn>" },
        "faults": [ { "target": "<fqn>", "name": "<string>" } ] }
    ],
    "generateView": "<boolean>", "generateForm": "<boolean>", "generateTable": "<boolean>"
  }
}
```

The schema is generated from the wizard's declared field model (single source of
truth), so it can never drift from what the wizard actually accepts. `--schema`
works for both the create wizards (§1) and the `update` add-shapes (§2).

## 4. Return contract — pragmatic, actionable

Every wizard/update returns: status, the FQN(s) created, and a short list of
**next commands callable with that FQN**. Terse, agent-friendly.

```graphql
type WizardResult {
  status: Status!                 # DONE | FAILED
  fqn: String                     # primary element
  created: [CreatedRef!]!         # primary + auto-generated children, with roles
  message: String                 # one line on failure
  nextActions: [NextAction!]!     # what you can now do with this fqn
}
type CreatedRef  { role: String!, fqn: String!, type: String! }
type NextAction  { command: String!, hint: String! }   # e.g. {command:"trace <fqn>", hint:"see PSM/ASM mapping"}
```

Example response for `create entity { name:"User", attributes:[…], generateTable:true }`:

```
status: DONE
fqn:    M::entities::User
created:
  - entity  M::entities::User
  - mapping M::entities::User::<mapping>
  - attr    M::entities::User::email
  - table   M::entities::User::User_Table
nextActions:
  - update M::entities::User        # add more attributes/relations/operations
  - trace  M::entities::User        # see how it maps to PSM/ASM/RDBMS
  - query  M::entities::User        # inspect full structure
  - move   M::entities::User::email # reorder a child
  - delete M::entities::User
```

`nextActions` is derived from the element's type (e.g. only mappable types get
`trace`; only multi-valued-containment parents get `move`; everything gets
`update`/`query`/`delete`). It surfaces the rest of the CLI's capabilities right
where the agent needs them, keyed to the fqn just produced.

## 5. Unique, pattern-following FQNs

Unchanged from prior revision (see §"Unique FQNs" in spec delta). Key points:
- Unnamed UI mirror nodes collide on `parent::<boundFeatureName>`; resolve via
  ordered positional segment and/or `xmi:id` pin.
- `resolveByXmiId` **already exists** in `EsmFqnResolverImpl` → id-pinned stable
  handles are viable today.
- Ambiguous-FQN query returns ALL matches in UI/containment order, each with its
  canonical FQN + `xmi:id`.

## 6. Move consolidation

Remove `moveUp`/`moveDown`; keep absolute `move(fqn, {index|before|after})`.
`moveUp` ≡ `move(fqn,{index:i-1})`, `moveDown` ≡ `+1`. Reverses part of the
archived `2026-05-12-graphql-mutations-ordering` change.

## 7. Wiring without circular dependencies (confirmed)

```
   judo-cli-api  (no judo.meta deps)
     interface FqnResolver   (exists)
     interface ModelMutator  (ADD — wizard + nested-add pipelines)
        ▲ impl                          ▲ consume
   judo-meta-esm/model               judo-model-cli
     EsmModelMutator → EsmUtils          EsmMutations routes wizard/update slots
     (typed casts legal)                 JudoModelServer: .mutator(new EsmModelMutator())
```

## 8. First slice (proves the seam)

`enumType` wizard with inline `members[]` and auto-ordinal:
1. `ModelMutator.createEnumType(ns, name)` + `addEnumMember(enumType, name)` → `EsmUtils.getNextOrdinal`.
2. Wire in `JudoModelServer`; route `enumType` create slot through it.
3. `--schema` returns the enumType skeleton including the `members[]` template.
4. Return contract: DONE + enumType fqn + member fqns + nextActions (update/query/trace/delete).
5. Acceptance: create enumType with 3 members, no ordinals → ordinals 0,1,2; members addressable; `update` adds a 4th.
