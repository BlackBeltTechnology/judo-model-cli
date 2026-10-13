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

(Next-step guidance moved out of this change, DECISIONS [46].) 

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
- So a UI part's **"prints/generates"** = its judo-meta-ui widget → MUI component.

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
