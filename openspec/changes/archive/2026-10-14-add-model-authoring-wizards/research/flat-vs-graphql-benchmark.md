# Flat typed commands vs GraphQL mutations — an empirical benchmark

**Status**: research artifact for `add-model-authoring-wizards`.
**Author of the commands**: the LLM agent running the benchmark (self-generated; see
*Threats to validity*).
**Harness**: `/tmp/flatbench/bench.py`, per-run logs in `/tmp/flatbench/results/*.json`,
raw CLI transcripts reproducible from those JSON files.
**Model under edit**: a fresh copy of `rackinspect/model/rackinspect.model`
(ESM only, ~5 300 elements; derived models are lazy-loaded by the CLI and were never
touched). No file outside `/tmp/flatbench` was modified.

**Bottom line**: 18/20 vs 13/20 first-try and 19/20 vs 15/20 verified end state in favour of
GraphQL, with 1.35 vs 1.90 attempts per task and 1 vs 15 command errors — but the flat arm's
losses concentrate in one structural place (element kinds whose name is *derived*, and
multi-containment children, which the flat surface cannot express at all), and the author
had the full GraphQL SDL while the flat arm had only prose docs. See §7 for the bias.

**Relation to prior work**: `flat-vs-graphql-sources.md` (same directory) searched the
literature for a study comparing LLM-written GraphQL mutations with flat CLI/flag commands
and found **none**; it also found the `DECISIONS.md` `[31]`–`[37]` claim that “LLMs emit
flat typed commands more reliably than GraphQL” is not supported by the sources it cites.
This document is that missing experiment — and on *mutations* it points the other way, with
the biases declared in §7.

## 1. Method

### 1.1 Arms

Two arms edit the *same* model through the *same* CLI binary, using only one
documentation set each:

| Arm | Interface | Docs available to the author |
|---|---|---|
| **FLAT** | `create -t <Type> --ns <parent> -n <name> --set k=v`, `update -f <fqn> --set/--unset/-n`, `delete -f <fqn>`, `move -f <fqn> --index/--before/--after` | `create\|update\|delete\|move --help`; `.pi/skills/judo-cli/SKILL.md`; `.pi/skills/judo-cli/docs/**` (esp. `commands/create.md`, `commands/update.md`, `commands/delete.md`, `commands/graphql.md`, `user-guide/model-mutations.md`) |
| **GRAPHQL** | `graphql '<mutation …>'` — `create(input: EsmCreateInput!)`, `update(fqn, input: EsmUpdateInput!)`, `delete(fqn, force)`, `move(fqn, input: MoveInput!)` | `graphql --help`; the exported SDL (`graphql --schema`, 812 KB, 550 types); `openspec/specs/graphql-mutations/spec.md`; the same skill docs |

Everything else is identical: same jar
(`judo-model-cli-1.1.0.20260512_085126_670ebc47_develop-standalone.jar`), same daemon
architecture, same warm/cold-start behaviour, same verification queries.

### 1.2 Tasks

20 realistic model-editing tasks, mixed difficulty (single-attribute update → multi-command
create with reference wiring → positional insert → delete of a referenced element).
FQNs, type names and target elements are real (read out of the model with read-only
queries before authoring). Both arms use the *same* semantic command list: the only
difference is the surface syntax (26 commands per arm).

### 1.3 Run protocol

* One run = one task × one arm on a **fresh copy** of `base.model` (its own model path →
  its own daemon session → its own containment state).
* The command set for a task is authored **before** the run.
* **Attempts**: each command is executed once; if it reports failure, up to **3 retries**
  (corrected commands) are tried before moving on. A step that reports success is never
  retried.
* **Success of a command** = exit code 0 **and** no GraphQL `errors` array **and**
  explicit `"success": true`. The CLI's `[ERROR] EVL validation failed` line is *not* a
  command failure: the pristine base model already fails EVL, so nearly every mutation
  prints it while still applying (calibrated on an untouched copy).
* **Verification** always happens after the command set, with an independent read query
  against the expected end state (never by trusting the mutation response).
* After each run: `discard --force` + `server stop --force`. All daemons were stopped at
  the end of the benchmark (`discard --force` run for every model copy).

### 1.4 Metric definitions

| Metric | Definition |
|---|---|
| **first-try success** | every command in the task succeeded on its *first* invocation **and** the verified end state matches |
| **final success** | the verified end state matches, allowing up to 3 retries per failed command |
| **attempts** | CLI invocations actually issued for the task (retries included) |
| **silent wrong result** | *every* step (after its retries) reported success, yet the verified end state is wrong |
| **chars** | characters of the arm-specific command text, excluding the shared `java -jar $JAR -m $M` prefix |

## 2. Tasks and expected end states

| # | Task | Expected end state (verified by read query) |
|---|---|---|
| T01 | add a String attribute to an entity | `DataMember rackinspect::entities::Brand.externalCode`, dataType `rackinspect::types::String` |
| T02 | add an enum with 3 members | `EnumerationType rackinspect::types::InspectionGrade` with members LOW, MEDIUM, HIGH |
| T03 | add a one-way relation | `OneWayRelationMember rackinspect::entities::Unit.defaultCurrency` → `entities::Currency` |
| T04 | add an operation with an input TO | `Operation entities::User.validateExchangeRates` whose `input` Parameter targets `partner_service::ExchangeRatesForUser` |
| T05 | add a DataColumn to a table | `DataColumn entities::Unit::Unit_Table::navId`, label `Nav ID` |
| T06 | set a DataField label | `…Address_View_Edit::AddressInformationGroup::addressInformation` label `Address information (full)` |
| T07 | rename an attribute | `Brand.manufacturer` → `manufacturerName` |
| T08 | set `hiddenBy` on a widget | `…lotNumberGroup::lotNumber` hiddenBy `Address.manualAddressInformation` |
| T09 | delete a column | `Unit_Table::standaloneStorable` gone |
| T10 | reorder a column | `User_Table` column order starts with `active` (index 0) |
| T11 | add an Access to an actor | `Access GenericUser.currencies` → `partner_service::Currency`, `accessType DERIVED` |
| T12 | create a TO mapped to an entity | `TransferObjectType partner_service::BrandAudit` whose `mapping.target` = `entities::Brand` |
| T13 | add a Group with a field to a view | `Group BenchmarkNotesGroup` in `Address_View_Edit` containing a DataField bound to `Address.notes`, label `Benchmark Notes` |
| T14 | mark an attribute required | `Brand.type` `required = true` |
| T15 | update a table label | `Unit_Table` label `Units Overview` |
| T16 | clear documentation on an element | `FieldConfidence.documentation` is null |
| T17 | insert an enum member after a named sibling | member `ARCHIVED` directly after `FINALIZED` in `DefectTicketState` |
| T18 | move an attribute before a sibling | `Brand.type` before `Brand.name` |
| T19 | add a static TextField to a view group | `TextField …AddressInformationGroup::infoText` label `Info` |
| T20 | delete a derived attribute | `Brand.aggregatedName` gone (referenced → needs `--force`/`force: true` if applicable) |

## 3. Per-run results

Column groups: `first` = first-try success, `fin` = final (verified) success, `att` = attempts, `ch` = chars,
`silent` = silent wrong result, `errors` = error types encountered.

| # | Task | FLAT: first \| fin \| att \| ch \| silent \| errors | GRAPHQL: first \| fin \| att \| ch \| silent \| errors |
|---|---|---|---|
| T01 | add a String attribute to an entity | yes \| yes \| 1 \| 112 \| no \| — | yes \| yes \| 1 \| 185 \| no \| — |
| T02 | add an enum with 3 members | **no** \| yes \| 8 \| 566 \| no \| schema/field name ×4 | yes \| yes \| 4 \| 597 \| no \| — |
| T03 | add a one-way relation | yes \| yes \| 1 \| 172 \| no \| — | yes \| yes \| 1 \| 239 \| no \| — |
| T04 | add an operation with an input TO | **no** \| **no** \| 3 \| 384 \| **yes** \| schema/field name | **no** \| yes \| 3 \| 623 \| no \| schema/field name |
| T05 | add a DataColumn to a table | **no** \| **no** \| 3 \| 444 \| no \| schema/field name ×2, semantic | yes \| yes \| 1 \| 201 \| no \| — |
| T06 | set a DataField label | yes \| yes \| 1 \| 164 \| no \| — | yes \| yes \| 1 \| 236 \| no \| — |
| T07 | rename an attribute | yes \| yes \| 1 \| 71 \| no \| — | yes \| yes \| 1 \| 156 \| no \| — |
| T08 | set hiddenBy on a widget | yes \| yes \| 1 \| 193 \| no \| — | yes \| yes \| 1 \| 267 \| no \| — |
| T09 | delete a column | yes \| yes \| 1 \| 75 \| no \| — | yes \| yes \| 1 \| 128 \| no \| — |
| T10 | reorder a column | yes \| yes \| 1 \| 65 \| no \| — | yes \| yes \| 1 \| 130 \| no \| — |
| T11 | add an Access to an actor | yes \| yes \| 1 \| 157 \| no \| — | yes \| yes \| 1 \| 228 \| no \| — |
| T12 | create a TO mapped to an entity | **no** \| **no** \| 4 \| 465 \| no \| schema/field name ×2, semantic | yes \| yes \| 2 \| 367 \| no \| — |
| T13 | add a Group with a field to a view | **no** \| **no** \| 4 \| 830 \| no \| schema/field name ×2, semantic | yes \| yes \| 2 \| 488 \| no \| — |
| T14 | mark an attribute required | yes \| yes \| 1 \| 63 \| no \| — | yes \| yes \| 1 \| 138 \| no \| — |
| T15 | update a table label | yes \| yes \| 1 \| 78 \| no \| — | yes \| yes \| 1 \| 162 \| no \| — |
| T16 | clear documentation on an element | **no** \| **no** \| 1 \| 70 \| **yes** \| — | **no** \| **no** \| 1 \| 148 \| **yes** \| — |
| T17 | insert an enum member after a named sibling | **no** \| yes \| 2 \| 315 \| no \| schema/field name | yes \| yes \| 1 \| 234 \| no \| — |
| T18 | move an attribute before a sibling | yes \| yes \| 1 \| 84 \| no \| — | yes \| yes \| 1 \| 151 \| no \| — |
| T19 | add a static TextField to a view group | yes \| yes \| 1 \| 184 \| no \| — | yes \| yes \| 1 \| 249 \| no \| — |
| T20 | delete a derived attribute | yes \| yes \| 1 \| 59 \| no \| — | yes \| yes \| 1 \| 112 \| no \| — |

Partial runs (some steps succeeded, the goal was not reached): FLAT T12 (TO created,
`mapping` missing), FLAT T13 (group created, field missing).

## 4. Aggregate per arm (n = 20 runs each, 26 authored commands each)

| Metric | FLAT | GRAPHQL |
|---|---|---|
| First-try success (verified end state on first attempt) | **13/20 = 65 %** | **18/20 = 90 %** |
| Final success (verified, ≤3 retries per failed step) | **15/20 = 75 %** | **19/20 = 95 %** |
| Mean attempts per task | **1.90** | **1.35** |
| Total CLI invocations (26 commands) | **38** | **27** |
| Invocations that reported an error | **15** | **1** |
| Error types: syntax/quoting | 0 | 0 |
| Error types: schema / field-name mismatch | **12** | **1** |
| Error types: wrong FQN / reference | 0 | 0 |
| Error types: semantic (incl. flat client-side pre-flight) | 3 | 0 |
| Silent wrong results (all steps said success, model wrong) | **2** (T04, T16) | **1** (T16) |
| Tasks unrecoverable within the retry budget | **5** (T04, T05, T12, T13, T16) | **1** (T16) |
| Characters per authored command (text only, mean) | **114** | **186** (1.64× flat) |
| Characters per run of authored commands (mean) | **148** | **242** (1.64× flat) |
| Characters actually issued per run incl. retries (mean) | **228** | **252** |

Interpretation of the character column: for the same 20 tasks the GraphQL surface costs
~64 % more characters per command (explicit `input:` wrapper, camelCase slot, quoted FQN
arguments, double-quoted enum/boolean literals) — but the flat arm spends that back in
retries, so the *net* difference issued against the CLI is only ~10 % (228 vs 252 chars).

## 5. Failure taxonomy and verbatim examples

All five flat failures and the single GraphQL failure split into three root causes.

### (a) The flat interface cannot express "this element has no name" (3 of the 5 flat failures: T05, T12, T13)

`create` requires `-n/--name`, but the generated `*CreateInput` types for derived-name
elements contain **no `name` field**. The flat arm therefore has no legal spelling for
these creates.

`DataColumn` (T05):

```
"message" : "Validation error (WrongType@[create]) : argument 'input.dataColumn' with value
'ObjectValue{objectFields=[ObjectField{name='dataColumn', value=ObjectValue{objectFields=[
ObjectField{name='container', value=StringValue{value='rackinspect::entities::Unit::Unit_Table'}},
ObjectField{name='name', value=StringValue{value='navId'}},
ObjectField{name='dataFeature', value=StringValue{value='rackinspect::entities::Unit.navId'}},
ObjectField{name='label', value=StringValue{value='Nav ID'}}]}}]}'
contains a field not in 'DataColumnCreateInput': 'name'"
```

`Mapping` (T12) — `contains a field not in 'MappingCreateInput': 'name'`;
`DataField` (T13) — `contains a field not in 'DataFieldCreateInput': 'name'`.

The retry budget was spent proving there is no alternative spelling:

```
--name=            →  [ERROR] Element name is required
--name=<anything>  →  contains a field not in '<Type>CreateInput': 'name'
```

Consequence: FLAT **structurally cannot** perform T05 (add a DataColumn), the mapping half
of T12 (mapped TO), or the field half of T13 (Group + field). T12/T13 end as half-applied
edits — the worst possible outcome for an agent-driven edit flow, because the model is
now in a state the user did not ask for.

### (b) The flat interface cannot choose a containment (1 flat failure, silent)

T04 creates a `Parameter` that belongs in `Operation.input`, but `Operation` has two
Parameter containments (`input`, `faults`) and flat `create` exposes **no**
`--containment` option (the mutation input has one). Flat reported success — with an FQN
that *looks* plausible:

```
"success" : true,
"fqn" : "rackinspect::entities::User.validateExchangeRates/faults[input]",
"message" : "Created successfully"
```

The parameter landed in `operation.faults`; `operation.input` stayed `null`. The read query
that exposed it:

```json
"operations": { "items": [ { "name": "validateExchangeRates", "input": null } ] },
"parameters": { "items": [ { "fqn": "…/faults[input]", "target": { "fqn": "…ExchangeRatesForUser" } } ] }
```

The same task in the GraphQL arm passes `containment: "input"` and is correct on retry.
Out-of-band calibration showed the flat arm *can* be forced to the right slot by smuggling
a GraphQL-only field through `--set`, which is evidence that the option is missing rather
than impossible:

```
create -t Parameter --ns …::User.validateExchangeRates -n input --set target=… --set containment=input
```

### (c) Stale/renamed element type names in the flat docs (+ an undiscoverable required field)

T02/T17: `commands/create.md` and `user-guide/model-mutations.md` document `EnumType` and
`EnumMember`; the schema slots are `enumerationType` / `enumerationMember`:

```
"message" : "Validation error (WrongType@[create]) : argument 'input' with value
'ObjectValue{objectFields=[ObjectField{name='enumType', …}]}]}' contains a field not in
'EsmCreateInput': 'enumType'"
```

The retry is a one-word rename, so this is a documentation defect, not a capability gap —
but it cost 4 extra invocations in T02 (the enum + 3 members) and 1 in T17.

T04 additionally cost both arms one attempt for an *undocumented required field*:
`OperationCreateInput.binding` is `String!`, so an operation create that omits it fails with

```
"message" : "Validation error (WrongType@[create]) : argument 'input.operation' with value
'ObjectValue{objectFields=[ObjectField{name='operation', …}]}]}' is missing required fields '[binding]'"
```

while every existing operation in the model carries `"binding": ""`. Neither arm's docs
mention `binding`; only the server error reveals it. This is the **only** GraphQL-arm error
in the whole benchmark, and it is a *metamodel-documentation* defect shared by both arms.

### (d) The one silent failure both arms share: nothing can be unset (T16)

`update --unset documentation` is documented for flat. It is a **silent no-op**, because
the flat arm compiles `--unset` to an explicit `null` and the mutation layer drops nulls:

```
# GraphQL: mutation { update(fqn: "rackinspect::entities::FieldConfidence", input: { entityType: {documentation: null} }) { success fqn type message } }
{
  "data" : { "update" : { "success" : true, "fqn" : "…FieldConfidence", "type" : "EntityType",
             "message" : "No attributes were updated" } }
}
```

The GraphQL arm has the identical hole: `EntityTypeUpdateInput.documentation` is a nullable
String, so `documentation: null` is *schema-valid* and silently ignored. Since both arms
reported `success: true`, neither triggered a retry, both scored first-try **failure**
(they are the two silent wrong results, plus the one GraphQL silent wrong result).
Empty-string is the only reachable state (`--set documentation=""` → `"documentation": ""`,
verified out of band), i.e. "cleared" is not expressible at all — for either arm, through
either interface.

## 6. What the numbers do and do not say

* Where the flat surface *can* express the edit, it is competitive and cheaper: 13 of the
  15 flat-reachable tasks passed first try, and every flat command that reached the server
  succeeded (no `syntax/quoting` errors, no `wrong FQN` errors except the T04 consequence).
* The flat arm's losses are concentrated in one structural place — **element kinds whose
  identity is derived rather than given** (DataColumn, DataField, Mapping, and any
  multi-containment child). 3 of 20 tasks are unreachable, 1 is silently mis-slotted.
* The GraphQL arm's advantage is not syntax fluency but **expressiveness**: it can omit a
  name that must not exist, and name a containment. Its single failure was a metamodel
  fact (required `binding`) that no doc records.
* Both arms fail identically at the same non-expressible edit (clearing a value), which
  suggests the gap is in the mutation layer / update-input design, not in the CLI surface.

## 7. Threats to validity

1. **Self-generated commands (declared bias).** The same model authored both arms and had
   already read *both* doc sets, plus the repo's SDL export and
   `openspec/specs/graphql-mutations/spec.md`. That materially favours GRAPHQL: the SDL is
   a complete, machine-generated statement of every slot and field name, whereas the flat
   arm's only discovery surface is `--help` plus server errors. **The reported 90 % vs 65 %
   first-try gap should be read as "an agent with the SDL and the mutation spec vs an agent
   with prose docs", not as an intrinsic property of the two syntaxes.**
2. **Single author, single pass, no repeats.** n = 20 tasks × 2 arms, one run each; no
   variance estimate. Attempt counts are deterministic per arm, so the direction of the
   result is stable, but the absolute percentages are not.
3. **Task-set authorship.** Tasks were written after the author knew the model and the
   surfaces; the mix (13 creates, 5 updates, 2 deletes, 1 reference-heavy operation task)
   may over- or under-represent the flat arm's weak spots. Notably, **3 of 20 tasks are
   ones the flat surface cannot express at all** — an agent that knew this would simply not
   have attempted them with flat, which would flatter flat's percentages.
4. **The retry budget is only consumed after a *reported* error.** Silent wrong results
   (T04, T16) therefore stop after the first attempt; a stricter protocol that retried on
   verification failure would produce different attempts/chars for those runs only.
5. **One verification fixture was corrected mid-benchmark.** T13's first check asserted an
   explicit DataField name (`benchmarkNotes`); DataField names are derived from the bound
   feature, so the GraphQL arm had already produced the *intended* end state (a field
   labelled `Benchmark Notes` bound to `Address.notes`, auto-named `notes`) and was scored
   as a silent failure. The check was corrected to assert group + binding + label. This was
   a fixture error, not an arm failure; it is the only post-hoc change to any expectation.
6. **Environment noise.** The base model already fails `esm.evl` on a pristine copy, so
   `[ERROR] EVL validation failed` is printed after almost every mutation. Success was
   therefore judged by exit code + the mutation's own `success` flag, and EVL cleanliness
   was *not* measured. A benchmark that also grades post-edit validation could rank the two
   arms differently (the flat arm cannot disambiguate containment, so its "successful"
   creates are more likely to leave EVL-visible damage).
7. **Infrastructure, not interface, is excluded.** Both arms pay the same daemon/startup
   cost (~0.5 s warm, ~2-3 s cold per model copy); no latency claim is made here. Each fresh
   model copy also creates a `~/.judo/sessions/<hash>` directory which was left in place
   (100 dirs); no source code, and nothing inside the Rackinspect repository, was modified.

## 8. Reproduction

```bash
cd /tmp/flatbench
cp /Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model base.model
python3 bench.py            # 40 runs, ~7 min; writes results/*.json
python3 bench.py T05-flat   # single run
```

`bench.py` holds the full task table (`TASKS`), the arm-specific command lists, the
verification queries/assertions and the error classifier; `retries.json` holds the retry
commands discovered during the first pass.

`/tmp/flatbench` is an ephemeral workspace: the primary evidence kept for this change is the
per-run tables in §3–§5 and the verbatim transcripts quoted there. To re-create the harness,
author each task's flat and GraphQL command set from the *Docs available* column in §1.1
(the command form is unambiguous from the examples in §3–§5), then re-run.
