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
validated the **connections-first** hypothesis. The primary input is **setting typed
fields of a per-type element** (`create -t` / `update --set`). Connections are just **typed reference fields** of those wizards
(no `connect` verb). Flat commands are the primary edit path; GraphQL mutations are an
equal path on the same recipe runner, and reads use `query` + `graphql` (`DECISIONS.md` `[48]`).

Why (revised by `[48]`): the tool-call A/B tests found no evidence that LLMs are worse
at GraphQL. Flat one-change-per-call edits were the most reliable (24/24 on complex
tasks); GraphQL was about 2× faster but slightly less reliable and has an extra
escaping failure mode inside JSON tool input. Reads were equal once operators were
documented exactly. See `research/flat-vs-graphql-tool-call-timing.md`.

**The surface (uniform flat-per-element — mirrors the Designer; see §0c):**
```
WRITE   create -t <Type> --ns <parentFqn> [--set <field>=<value>]...   # “New child + properties panel”
        update <fqn> [--set|--add|--remove|--move|--sort|--split]      # operation bag
        delete <fqn> [--cascade]
        move <fqn> (--index|--before|--after)        # reorder within parent
        relocate <fqn> --to <parent>                 # change parent (DISTINCT)
        fill <toFqn> [--pages …]                      # bulk auto-populate a page
READ    query <model> <Type> [--select] [--where] [--limit] [--offset]   # all models
        graphql '<query>'                             # cross-model, trace, Mermaid
EQUAL   graphql 'mutation {…}'                        # same runner as the flat verbs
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
fields); keep `graphql` (mutations as an equal path on the recipe runner; queries) and `query`
as the read paths (`[48]`); no separate `list`/`members`/`next` commands;
add **OPTIONAL** `apply`. `create -t <Type>` already made type a parameter — the
per-type wizards are input schemas behind `-t`, discovered via `--schema`, not 85
commands.

**Honest nuance:** the research's catastrophic tool-count numbers are for
MCP/function-calling exposure (66 tool defs in context). A bash CLI discovers
types lazily, so the danger is smaller — but the small surface still helps and the
MCP discriminated-union form is the highest-reliability target. We KEPT `fill`
(non-CRUD domain verb) and KEPT `move`/`relocate` distinct (naming discipline).

## 1. Element classes (flat authoring; replaces the nested-wizard catalog)

Every element is authored the same flat way (§0c): `create -t <Type> --ns <parentFqn>
[-n <name>] [--set f=v]...`, then `update <fqn> --set|--unset|--add|--remove|--clear|--move`.
Containment is the parent FQN. Kinds (see `evidence/element-coverage.md`):
- **standalone** (namespace-level): Package, EntityType, TransferObjectType, EnumerationType,
  primitive types, Measure, MeasuredType, ActorType, StaticData/Navigation, NamespaceSequence;
- **nested** (needs `--ns <parent>`): DataMember, relations, Operation, EnumerationMember,
  Access, Claim, Unit, UI widgets/menus. Creating one without a valid parent is an error;
- **auto** (never a `create -t` target): Mapping, Generalization, Parameter,
  Inherited*Reference, reverse TwoWayRelationMember, MenuItemAccess from Access,
  Column/FilterReference — created by the EsmUtils cascade from a field on the owner.

Bulk page population is `fill <toFqn> [--pages view,form,table]` (`addAllPages` +
`addFeaturesToRepresentations`). Feature-bound widgets are placed with
`update <container> --add feature --feature a,b [--as <role>]` (CLI picks the EClass).

## 3. `--schema` and value discovery

`create -t <Type> --schema` prints the element's complete flat field set (the Designer
properties panel; `evidence/designer-property-panels.md`; ecore for UI widgets), with
type, required/optional, enum literals inline and state-conditional markers. No nested
templates. With a context (`--ns` or an existing FQN) it also lists `valid:` values per
reference field and, for an existing element, current values and legal update ops;
`--schema <field>` prints one full list (no separate `--candidates`). The same
valid-set function rejects wrong `--set` values with the list. The schema is
generated from the metamodel + field model so it cannot drift (field report 0007).

## 1.5 The mutation verb family (create · update · delete · relocate)

The Designer's full edit vocabulary (verified from `EsmContextMenuActionProvider`)
reduces to a small, orthogonal set of verbs. We keep the create wizard as-is and
design update/delete/relocate to be equally intuitive. Naming is deliberate — we
do NOT mingle "move" (reorder within a parent) with "relocate/cut+paste" (change
parent). Designer's irrelevant verbs (copy/duplicate, diagram-locate, page-open,
show-related navigation) are dropped.

### Verb map: Designer action → CLI verb

```
 Designer action                         CLI command (as shipped)                       category
 ─────────────────────────────────────── ────────────────────────────────────────────── ──────────────
 New > <top-level / nested type>          create -t <Type> --ns <parent>                 CREATE
 Generate UI (pages + widgets)            fill <toFqn> [--pages]                         CREATE (bulk)
 Feature from transfer object             update <container> --add feature --feature a,b [--as role]   CREATE (widget)
 (edit a field in props view)             update <fqn> --set/--unset/--add/--remove/--clear            UPDATE (props)
 Move Up / Move Down                      move <fqn> --index|--before|--after            REORDER (moveUp/Down removed)
 Move to…  (cross-parent)                 relocate <fqn> --to <newParent>                RELOCATE (cut+paste)
 Delete <element>                         delete <fqn> [--cascade]                       DELETE
 Remove empty pages                       delete <fqn> --empty-pages                     DELETE (bulk)
 Split container H/V                      split <container> --layout VERTICAL|HORIZONTAL RESTRUCTURE
 Sort features                            (DROPPED — move covers ordering; tasks Slice 5b)
 ─────────────────────────────────────── ────────────────────────────────────────────── ──────────────
 Copy / Duplicate                         (DROPPED — irrelevant for CLI authoring)
 Locate in diagrams / Open page           (DROPPED — GUI navigation)
 Show related/sub/super types             query / graphql (already exist)
```

### The four core verbs

> **As shipped (DECISIONS [48]):** the brace/op-bag forms below (`create <wizard> { … }`,
> `update <fqn> { ops… }`) were superseded by the flat flags in the verb map above; batching
> is a GraphQL multi-mutation document (one transaction). The sketches are kept for history.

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
5. If no principal is supplied, the create succeeds with a `warn` line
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
- Result lists `changed`/`created`/`removed` FQNs.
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

## 7. Wiring without circular dependencies (DECISIONS [50], [51])

Separation of concerns: `judo-meta-esm` = metamodel + reusable editing/state APIs;
`judo-model-cli` = command parsing, mutation mapping, persistence and git integration;
`judo-cli-api` = unchanged read connector.

```mermaid
flowchart TB
  CLI["<b>judo-model-cli</b><br/>parsers → MutationRequest → EsmMutator<br/>EsmEditingSession lifecycle · MutationResult · git"]
  ESM["<b>judo-meta-esm</b><br/>metamodel + EsmUtils<br/>EsmEditingSession + EsmModelCompare"]
  PSM["judo-meta-psm"]
  ASM["judo-meta-asm"]
  RDB["judo-meta-rdbms"]
  UI["judo-meta-ui"]
  API["<b>judo-cli-api</b><br/>FqnResolver · ModelValidator (unchanged)"]
  CLI --> ESM & PSM & ASM & RDB & UI
  CLI --> API
  ESM & PSM & ASM & RDB & UI --> API
```

### 7.1 Transaction boundary

The CLI creates one `EsmEditingSession` for the loaded ESM ResourceSet. A flat mutation is one
`execute(comment, work)` step; all mutations in one GraphQL document are one step. The
`EsmMutator` calls only EsmUtils/typed EMF operations inside that step. Conversion and valid-set
checks still run before writes, but correctness does not depend on prechecking everything:
exceptions and validation failures roll the complete step back. `--dry-run` executes the real
step, computes its result, and undoes it before returning.

The CLI does not instantiate raw `ChangeRecorder`, interpret `ChangeDescription`, or implement
reverse application. EMF Transaction is reached through the ESM-owned `EsmEditingSession` API.

### 7.2 State comparison and durable versions

The CLI snapshots/loads model states and calls `EsmModelCompare`; it does not implement an EMF
Compare matcher or merger. A pre-step/post-step diff drives `MutationResult`. A previous-commit /
working-state diff drives the change section of the git commit message, while
`EsmEditingSession.getComments()` supplies intent. Git commits are the durable model versions;
there is no Edapt history, transaction journal, sidecar history or transaction replay.

For parallel worktrees, the CLI merge driver loads merge-base, ours and theirs independently,
then calls `EsmModelCompare.merge`. It validates and saves ours only when no REAL conflicts
remain. Conflicting mine values stay unchanged and are reported to the caller.
