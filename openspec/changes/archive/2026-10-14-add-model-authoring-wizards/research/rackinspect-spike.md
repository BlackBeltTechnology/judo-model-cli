# Spike — verify the field-report decisions against the real rackinspect model

Date: 2026-10-07. Companion to `cli-report-root-causes.md` (the decisions) and
`cli-user-reports/judo-cli-report/` (the findings).

## Setup

- **The original was never touched.** I copied `rackinspect/model/rackinspect.model` to
  `/tmp/ri-spike/` and kept a pristine copy at `/tmp/ri-spike-base-orig.model` for resets.
  `git status model/` in rackinspect stays clean.
- **Jar:** `~/.m2/.../judo-model-cli-1.1.0.20260512_085126_670ebc47_develop-standalone.jar`.
  `target/` does not exist. `git diff 670ebc47 HEAD -- src pom.xml` is empty, so this jar
  **is** the current source and I did not rebuild it.
- **Wrapper:** `C=/tmp/ri-spike-cli.sh` runs `java -jar <jar> -m /tmp/ri-spike/rackinspect.model "$@"`.
- **Daemon:** session `~/.judo/sessions/63f1cd21/` (`daemon.log`). Between tests I reset with
  `server stop --force`, `rm .dirty` and `cp` of the pristine base. At the end I stopped every
  daemon I had started (`server status` → `Not running`).
- **Fixtures used:**
  - DataField `…partner_service::Partner::Partner_View_Edit::mainBar::partnerConfigurations::aiProcessing`,
    whose `hiddenBy` is `…partner_service::Partner.aiSwitchesHidden`.
  - TO view `…fault_registry_services::Attachment::Attachment_View_Edit`, which has 1
    `performableActions` entry.

## Verdict table

| # | Decision | Current behaviour reproduced | Resolution feasible | Verdict |
|---|---|---|---|---|
| 1 | All commands on in-memory dirty state | `validate` sees memory; `transform` reads disk | yes: the workflow takes an `EsmModel`, and an overlay serialization transforms cleanly | **CONFIRMED** |
| 2 | Overlay base-hash, refuse on mismatch | Stale overlay loads silently and re-run duplicates. With the daemon up, the overlay is silently dropped | yes | **CONFIRMED** |
| 3 | `save`: keep write, report phase, fix exit | exit 1 + error, but the file **is** written and `.dirty` is removed | yes | **CONFIRMED** (+ surprise) |
| 4 | null ≠ empty | `null` → `success:true` "No attributes were updated"; `""` stored as `label=""` | yes | **CONFIRMED** (+ `--unset` is also a no-op) |
| 5 | Lists: `[]` → unset, list → replace | `[]`, `[fqn]` and bare `"fqn"` all fail as `'[…]'`; `null` is a no-op | yes | **CONFIRMED** |
| 6 | Add esm2ui to transform/validate | no esm2ui step; client-workflow + esm2ui + ui-validation resolve offline | yes | **CONFIRMED** |
| 7 | validate = build gate (dry-run) | `validate --strict` passes; `transform` fails in **`Asm2ExpressionWork`** | option A yes; option B validator not in `~/.m2` | **CONFIRMED** |
| 8 | OperationForm FQN → normalize + verify | FQN stored verbatim (name and FQN corrupted). Strict EVL **does** catch it | yes | **PARTIAL** (EVL catches it, unlike the report) |
| — | PersistenceThread stale resource set | discarded change comes back after restart; post-discard edit lost | yes | **CONFIRMED** |

---

## 1. Dirty state — `validate` vs `transform`

```bash
$C validate                                   # baseline: "ESM model validation passed", exit 0
$C -q graphql 'mutation { create(input:{dataMember:{container:"rackinspect::entities::Brand",
  name:"spikeAttr", memberType:"STORED", dataType:"rackinspect::types::String", required:false}}) { success message fqn } }'
# success:true, fqn rackinspect::entities::Brand.spikeAttr
$C -q graphql 'mutation { create(input:{dataMember:{container:"rackinspect::entities::Brand",
  name:"spikeDerivedNoGetter", memberType:"DERIVED", dataType:"rackinspect::types::String"}}) { success } }'
$C validate              # exit=0 (!)
#   Getter of derived data member: spikeDerivedNoGetter (in: Brand) cannot be empty.
#   [ERROR] Invalid model / [WARN] 1 model(s) have issues: [ESM]
$C validate --strict     # exit=1, "[ERROR] 1 model(s) failed: [ESM]"
# (delete spikeDerivedNoGetter, keep spikeAttr)
$C transform -o /tmp/ri-spike-out1     # exit 0, 45 s
grep -ci spikeattr /tmp/ri-spike-out1/{rackinspect-esm,rackinspect-psm,rackinspect-rdbms_postgresql}.model \
     /tmp/ri-spike-out1/rackinspect-liquibase_postgresql.changelog.xml      # 0 0 0 0
grep -c spikeAttr /tmp/ri-spike/.rackinspect.model.dirty                     # 1
```

**Feasibility probe.** I copied the overlay (`.dirty`) as a `.model` into its own directory and
ran `transform` on it:

```bash
cp /tmp/ri-spike/.rackinspect.model.dirty /tmp/ri-spike-dirtyproof/rackinspect.model
java -jar $J -m /tmp/ri-spike-dirtyproof/rackinspect.model transform -o /tmp/ri-spike-out3 --skip keycloak
# completed successfully, 42 s; spikeAttr hits: psm 4, rdbms 1, liquibase 1
# xmi:id check: base 11260 ids, overlay 11261, 0 base ids missing
```

`javap` shows that `DefaultWorkflowSetupParameters` (bundled in the CLI jar) has
`getEsmModel()` next to `getEsmModelSourceURI()`.

**Verdict: CONFIRMED.**
- `validate` reads memory.
- `transform` reads disk, so the dirty change is invisible to it.
- Non-strict `validate` exits 0 on an invalid model.
- The serialize-to-buffer route is proven: the in-memory resource keeps `xmi:id`s and
  transforms end to end.

## 2. Overlay vs changed base

```bash
# dirty state contains Brand.spikeAttr
$C server stop            # "[WARN] There are unsaved changes. Use --force…" exit=1
$C server stop --force    # simulate idle-timeout/crash; .dirty stays on disk
sed -i '' '165s/name="manufacturer"/name="manufacturerBASEEDIT"/' /tmp/ri-spike/rackinspect.model   # "git checkout"
$C -q graphql '{ esm { datamembers(where:{fqn:{startsWith:"rackinspect::entities::Brand."}}) { items { fqn } } } }'
# …Brand.manufacturer (NOT manufacturerBASEEDIT), …Brand.spikeAttr  -> stale overlay loaded, no client warning
# re-run the same create:
#   success:true "Created successfully" -> query now returns Brand.spikeAttr TWICE
# daemon.log: "Named element spikeAttr is not unique in its container" (x2) - only in the daemon log
```

With the daemon **running**, editing the base again
(`manufacturerBASEEDIT` → `manufacturerEDIT2`) gives this, after about 15 s:
- `.dirty` is gone;
- `Unsaved Changes: no`;
- both `spikeAttr`s are gone and `manufacturerEDIT2` is visible;
- the only trace is `daemon.log:1292 [WARN] Model reloaded. Unsaved changes were discarded.`

**Verdict: CONFIRMED.**
- When the daemon is down, the stale overlay wins over the new base, and re-running creates
  duplicates with `success:true`.
- When the daemon is up, the overlay is silently discarded.

The base-hash header/sidecar is straightforward. There is one surprise: the daemon runs EVL after
each mutation and sees the duplicate, but it reports it only in the daemon log. That hook is the
natural place for the "refuse" message, or for `next` guidance.

## 3. `save` after force-delete

```bash
$C -q graphql 'mutation { delete(fqn:"rackinspect::services::partner_service::Partner.aiSwitchesHidden") { success message } }'
# success:false "Element is referenced by: …partnerConfigurations, …aiProcessing, …photoHelp, …confidence. Use force=true…"
$C -q graphql 'mutation { delete(fqn:"…Partner.aiSwitchesHidden", force:true) { success message } }'   # success:true
$C -q graphql '{ esm { datafields(where:{name:{eq:"aiProcessing"}}) { items { hiddenBy { fqn name } } } } }'
# hiddenBy { fqn:null, name:"aiSwitchesHidden" } + error "Cannot invoke …NamespaceElement.getName() because namespaceElement is null"
md5 rackinspect.model     # f87d9f… (before)
$C save
# [ERROR] Failed to save model: The object '…DataMemberImpl@224932b0' is not contained in a resource.
# save exit=1
md5 rackinspect.model     # 545ca2… (CHANGED — file was written, 2896218 B = overlay size)
ls -la                    # .rackinspect.model.dirty REMOVED
$C server status          # Unsaved Changes: no ; daemon.log "[WARN] Model reloaded. Unsaved changes were discarded."
xmllint --noout rackinspect.model    # well-formed
grep -o 'hiddenBy="…"' | wc -l      # 178 -> 174: the 4 dangling hiddenBy were silently DROPPED
$C validate --strict                 # ESM model validation passed
```

**Verdict: CONFIRMED.**
- The reported behaviour reproduces: the CLI says exit 1 and "Failed", yet the file was
  written, and the FileWatcher self-reload then removed `.dirty`.
- After the force-delete, a read query on a referrer also throws a GraphQL error.

**Surprise:** the written file is **not** corrupt. EMF omitted the dangling single-valued
`hiddenBy` attributes, which effectively unset 4 references, and the result validates. So the
outcome on disk equals a correct inbound-reference cleanup, but it was reached by accident and
reported as a failure. Fixing `delete(force)` to remove inbound references
(`EcoreUtil.delete(obj, true)`) is feasible and makes the outcome intentional. Phase reporting is
still needed.

## 4. null vs empty

```bash
F=…partnerConfigurations::aiProcessing
$C -q graphql "mutation { update(fqn:\"$F\", input:{dataField:{hiddenBy:null}}) { success message } }"
# success:true, "No attributes were updated"; hiddenBy still …Partner.aiSwitchesHidden; Unsaved Changes: no
$C -q graphql "mutation { update(fqn:\"$F\", input:{dataField:{label:\"\", tooltipText:\"\"}}) { success message } }"
# success:true, "Updated 2 attribute(s)"; overlay XMI: label="" tooltipText="" (tooltipText was previously absent/null)
$C update -f "$F" --unset hiddenBy
# prints: # GraphQL: mutation { update(… input: { dataField: {hiddenBy: null} }) …}
# success:true "No attributes were updated", exit 0; hiddenBy unchanged
$C update -f "$F" --unset label        # likewise no-op; label="" stays
```

**Verdict: CONFIRMED.**
- `null` is a silent `success:true` no-op.
- `""` is stored as an explicit empty string, distinct from absent, so null ≠ empty already holds
  on the write side.

**Surprise (not in the report):** the typed `update --unset` is translated into `field: null`.
So **`--unset` is a no-op for every feature** (attributes as well as references), and it returns
`success:true` with exit 0. The decided `--unset` → `eUnset` fix has to happen at the GraphQL layer
(an explicit unset list or sentinel), not just in the typed CLI.

## 5. Many-valued references

```bash
V=…fault_registry_services::Attachment::Attachment_View_Edit; A=$V::deleteAttachment
# resolve(fqn:A) -> _type OperationForm (the FQN itself is valid)
performableActions: []        -> success:false "Could not resolve reference target '[]' for attribute 'performableActions'…"
performableActions: ["$A"]    -> success:false "Could not resolve reference target '[…deleteAttachment]'…"
performableActions: "$A"      -> same as above (GraphQL coerces a scalar to a 1-element list)
performableActions: null      -> success:true "No attributes were updated"
# query afterwards: still 1 entry (deleteAttachment)
```

**Verdict: CONFIRMED.**
- No many-valued reference can be set at all: `List.toString()` is resolved as an FQN.
- `null` is a no-op.

Option A (resolve every element, then `eSet(list)`; `[]` → `eUnset`) is feasible. The input type is
already `[String]`.

## 6. UI / esm2ui

```bash
$C transform --help   # skip candidates: esm2psm psm2asm psm2measure asm2expression asm2script
                      #   script2operation rdbms keycloak liquibase  -> no esm2ui
ls ~/.m2/repository/hu/blackbelt/judo/tatami/
# judo-tatami-client-workflow, judo-tatami-esm2ui, judo-tatami-ui-validation
#   all at 1.1.0.20260511_084509_f2af5314_develop (= rackinspect judo-tatami-client-version)
mvn -o -q dependency:get -Dartifact=hu.blackbelt.judo.tatami:judo-tatami-client-workflow:1.1.0.20260511_084509_f2af5314_develop
# exit=0 (full transitive closure resolvable OFFLINE)
javap Esm2Ui  -> public static void executeEsm2UiTransformation(Esm2Ui$Esm2UiParameter)
client-workflow classes: AbstractTatamiClientPipelineWorkflow, EsmDefaultWorkflowClient,
  DefaultClientWorkflowSetupParameters, WorkflowHelper, …
```

**Verdict: CONFIRMED.**
- `transform` has no esm2ui step.
- Adding the dependency is feasible: the version matches the rackinspect build and resolves
  offline.
- Not measured: the shaded-jar size impact and any dependency-version conflicts. The CLI pins
  `judo-tatami-version 1.1.0.20260511_090024_efcd03f5`, while client 084509 is a sibling
  release.

## 7. DERIVED → DERIVED through a derived relation

The live model has no such reference, so I created one. In it:
- `User.primaryUserEmail` is a DERIVED relation on the TO, with target TO `UserEmail`;
- `UserEmail.isPrimary` is DERIVED and exists only on the TO (the entity `UserEmail` has no
  `isPrimary`).

```bash
$C -q graphql 'mutation { create(input:{dataMember:{container:"rackinspect::services::user_service::User",
  name:"spikeViaRel", memberType:"DERIVED", dataType:"rackinspect::types::Boolean",
  getterExpression:"self.primaryUserEmail.isPrimary"}}) { success fqn } }'     # success:true
$C validate --strict          # "ESM model validation passed", exit 0
$C save                       # exit 0 (transform reads disk, see #1)
$C transform -o /tmp/ri-spike-out2 --skip rdbms,liquibase,keycloak
# [ERROR] Feature isPrimary of …EClassImpl@733db368 (name: UserEmail) … not found
# [ERROR] Work 'hu.blackbelt.judo.tatami.asm2expression.Asm2ExpressionWork - rackinspect' has failed, skipping subsequent works
# [ERROR] Work 'Parallel ASM Transformations' has failed …
# [ERROR] Transformation error: Transformation failed        exit=1
```

**Verdict: CONFIRMED.** The failing stage is **`Asm2ExpressionWork`** (asm2expression). The
case also holds one hop away (derived relation → TO-only derived member), not only for a peer
member on the same TO.
- Option A (in-memory dry-run up to asm2expression) is feasible: the work units are in the CLI
  jar, and the run takes about 40 s with `--skip rdbms,liquibase,keycloak`.
- Option B (`ExpressionValidatorOnEsm`) is **not in `~/.m2`**: there is no `*expression-esm*`
  artifact. It needs a dependency fetch and its coverage still needs proof.

## 8. `OperationForm.operation`: simple name vs FQN

```bash
V=rackinspect::entities::User::User_View_Edit
create operationForm{container:V, operation:"recalculatePermissions", label:"Simple"}
# fqn …User_View_Edit::recalculatePermissions ; name recalculatePermissions ; validate --strict passes
create operationForm{container:V, operation:"rackinspect::entities::User.recalculatePermissions", label:"Fqn"}
# success:true
# fqn  …User_View_Edit::rackinspect::entities::User.recalculatePermissions   (resolve() finds it)
# name rackinspect::entities::User.recalculatePermissions ; operation stored verbatim
$C validate --strict    # exit 1, 2 error(s):
#   Operation: rackinspect::entities::User.recalculatePermissions of operation form … must belong to the root type: User
#   Named element's name can only contain English letters … : rackinspect::entities::User.recalculatePermissions
```

**Verdict: PARTIAL.**
- Confirmed: the FQN is stored verbatim, the widget name and FQN are corrupted, and the binding
  does not resolve. "Must belong to root type" means `getOperationReference()` is null.
- **Refuted:** the report says EVL does not flag this. It does. `validate --strict` fails with two
  named errors. The finding most likely ran non-strict `validate` (exit 0, see #1), as the
  root-cause note suspected.
- Resolution A + C (normalize the FQN to `op.getName()` when it is an operation of the root TO,
  then verify) is feasible. Note that `operationforms` in GraphQL exposes no `operationReference`
  field, so the post-write check has to be done in Java.

## Persistence-thread bug (discard → restart)

```bash
create Brand.spikeA                  # overlay has spikeA
$C discard --force                   # "Deleted dirty file", "model reloaded"
create Brand.spikeB                  # success:true
# .dirty re-appears: spikeA=1 spikeB=0   <- written from the OLD resource set
query Brand.spike*                   # live daemon: spikeB only
$C server stop --force ; query again # after restart: spikeA only (discarded change resurrected, spikeB lost)
```

**Verdict: CONFIRMED.** The bug costs data in both directions: the discarded edit comes back and
the real post-discard edit is lost. The fix (re-create or re-point `PersistenceThread` on every
`loadEsmModel`) is feasible. The FileWatcher reload in #2 makes the same thread stale, so the
`.dirty` file written after an external change has the same defect.

## Surprises (summary)

1. The typed `update --unset X` sends `X: null`, so `--unset` is a universal silent no-op with
   exit 0 (#4).
2. Save after force-delete writes a **valid** model with the dangling single refs dropped.
   Only the reporting is wrong (#3).
3. ESM EVL **does** catch the OperationForm FQN, but only with `--strict`. Non-strict `validate`
   exits 0 on every failure (#1, #8).
4. The daemon runs EVL after each mutation (it sees the duplicate `spikeAttr`), yet the mutation
   still returns `success:true` and the error goes only to `daemon.log` (#2).
5. After force-delete, reading a referrer's `hiddenBy { fqn }` raises a GraphQL NPE error (#3).
6. `server stop` without `--force` refuses when dirty (exit 1), but `--force` keeps `.dirty`.
   That is how the stale-overlay scenario arises (#2).
7. `query --help` starts the daemon.
