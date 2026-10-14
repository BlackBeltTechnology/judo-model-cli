# CLI field report — root causes in code

Source evidence: `cli-user-reports/judo-cli-report/` (findings) and `cli-user-report-analysis.md`.
Code paths are relative to `src/main/java/hu/blackbelt/judo/cli/` unless they are prefixed with a
repo name (`judo-meta-esm`, `judo-meta-ui`, `judo-tatami`, `epsilon-runtime`, all under
`~/Projects/judo-ng/`). Line numbers are from the working tree as of this note.

JUDO semantics used throughout: **null ≠ empty**. "Unset" (`eUnset`, the attribute is absent in
the XMI) is not the same as `""` or `[]`.

---

## 1. Dirty state (decided: all commands operate on the in-memory dirty state) — verified in code

**Root cause**
- `commands/TransformCommand.java:157` takes `server.getModelPath()`, and `:196` passes
  `.esmModelSourceURI(modelPath.toUri())`. The tatami workflow therefore reloads the **on-disk**
  ESM. The in-memory `server.getLoadedEsmModel()` is never used.
- The workflow already accepts an in-memory model:
  `judo-tatami/judo-tatami-workflow/.../DefaultWorkflowSetupParameters.java:45-49`
  ("When esmModel is defined esmModelSourceURI is ignored"), loaded via
  `WorkflowHelper.java:136-147`.
- ESM `validate` already runs in memory. `ValidateCommand.java:115` calls `schema.validate`, and
  the ESM schema is bound to the loaded resource set (`JudoModelServer.java:844-846`). `graphql`
  and `query` also read memory. The PSM, ASM, RDBMS and UI schemas are loaded from
  `application/model/target/generated-resources/model` (`JudoModelServer.java:866-875`) or from
  the `transform --load` output. Those derived models are always older than a dirty ESM.
- Related honesty defect: without `--strict`, `validate` exits **0 even when validation fails**
  (`ValidateCommand.java:131-150`; `strict` defaults to false at `:51-55`).

**Implementation note for the decision.** `EcoreUtil.copy` does **not** keep `xmi:id`s, because
the ids live in the `XMLResource` and not on the objects. The derived-model ids are composites of
the ESM ids (`util/XmiIdTracer.java`). So hand the workflow either:
- a model serialized from the in-memory resource to a byte buffer and re-loaded under the
  original URI, or
- the live `EsmModel` while holding the model lock.

The buffer route is safer: it isolates the transformation and it surfaces dangling references
before the transformation runs. Also make `validate` exit non-zero on failure by default.

## 2. Dirty overlay (decided: base-file hash, refuse on mismatch) — verified in code

**Root cause**
- `JudoModelServer.java:669-675` loads `.<name>.model.dirty` instead of the model whenever that
  file exists. There is no base hash or mtime, and nothing checks the overlay against the
  current base file.
- `server/PersistenceThread.java:295-334` writes the whole resource to the overlay. It stores no
  metadata.
- External changes are detected only while the daemon is running.
  `server/FileWatcher.java:182-189` triggers `JudoModelServer.onFileChanged` at
  `:1168-1180`. That method **silently discards** the overlay and logs a WARN to the daemon log,
  not to the client. When the daemon is down (idle timeout), a `git checkout` followed by the
  next call loads the stale overlay over the new base. This is the reported "re-run duplicates
  elements" case.
- **Additional defect found:** the overlay is written from a stale resource set.
  `PersistenceThread` keeps a `final ResourceSet` (`PersistenceThread.java:55`) that is captured
  once, in `JudoModelServer.java:1158-1163`. `loadEsmModel` (`:844`) builds a **new** resource
  set on:
  - `discard --force` (`DiscardCommand.java:91` → `reloadModel` at `:1328-1330`),
  - the file-watcher reload (`:1176`).

  After either one, mutations go to the new resource set, but the overlay is still written from
  the old one. A crash or idle restart after a discard therefore brings the discarded state back.
- `FileWatcher` does not ignore the CLI's own `save` write (see §3).

**Implementation note.** Store `{baseSha256, baseSize, baseMtime}` as an overlay header or in a
sidecar file. On load, compare and refuse on mismatch. Have `onFileChanged` raise the same
refusal instead of discarding silently. Recreate (or re-point) `PersistenceThread` on every
`loadEsmModel`. Ignore watcher events whose file hash equals the hash of the last CLI save.

## 3. `save` (decided: keep the write, report the failing phase, fix the exit code) — verified in code

**Root cause**
- `commands/SaveCommand.java:54-68` opens a `FileOutputStream` on the **real model file** (this
  truncates it) and calls `resource.save`.
- EMF `XMLSaveImpl.endSave` writes and flushes the whole document first. Only then does it throw
  `Resource.IOWrappedException(DanglingHREFException)`. I checked this in the
  `org.eclipse.emf.ecore.xmi` 2.39.0 bytecode: the `processDanglingHREF == "THROW"` branch comes
  after `write`/`flush`. This produces "The object … is not contained in a resource" after a
  correct write.
- `SaveCommand.java:76-79` logs "Failed to save model" and returns 1, which skips
  `clearDirty`/`deleteDirtyFile` (`:71-72`).
- The CLI's own write then fires `FileWatcher` → `onFileChanged`
  (`JudoModelServer.java:1168-1180`). That clears the dirty flag, deletes the overlay and reloads
  from disk. This explains 0014 ("exit 1, yet `.dirty` removed"). Because the watcher reacts
  asynchronously (on macOS the JDK `WatchService` polls), it also explains the inconsistent
  `status` in 0009.
- **Trigger:** the dangling reference comes from `delete(force:true)`.
  `graph*/EsmMutations.java:1263-1288` detaches the element but never removes the **inbound**
  references to it. `findReferences` (`:2155-2200`) is used only to *refuse* a non-force delete.
  So `performableActions`, `hiddenBy` and similar keep pointing at a detached object.
- **Latent risk:** truncating before serializing means that any non-dangling serialization error
  leaves a partial model file.

**Implementation note.** Report phases: `serialize → write → post-write`. Write to a temp file in
the same directory and use an atomic move. Pre-scan for dangling references before writing. Fix
the trigger: `delete(force)` should remove inbound references (`EcoreUtil.delete(obj, true)`, or
`UsageCrossReferencer` over the deleted subtree). With that fix, 0009 and 0014 no longer occur.

---

## 5. 0013 — a many-valued reference cannot be emptied (`[]`)

**Root cause** (`graph*/EsmMutations.java`)
- `:805-807`: the GraphQL input type of a many-valued non-containment reference is `[String]`.
- `:1729-1732`: `setAttributes` skips `null`. This gives the `success:true, "No attributes were
  updated"` result (`:1170-1180`) — the same path as 0011.
- `:1767`: `String targetFqn = value.toString()`. For a `List` this becomes `"[]"` or
  `"[a, b]"`, which then fails to resolve. **No** many-valued reference can be set through
  `update` or `create` at all, empty or not. A single-element list also fails, and even if it
  resolved, `element.eSet(ref, target)` at `:1792` would throw `ClassCastException` on an
  `EList` feature.
- The "3 entries still counted" after force-delete is the dangling-reference defect from §3
  (`:1263-1288`).

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Replace semantics: when `ref.isMany()`, resolve every element (all or nothing) and `eSet(ref, list)`. `[]` → `eUnset(ref)` (an empty EList is the unset state for EMF many-features). `null` → error, as decided in #4. | Smallest change and matches the GraphQL type. Caller must resend the whole list. Order is preserved. |
| B | Add list ops to the typed CLI: `--clear f`, `--add f=<fqn>`, `--remove f=<fqn>`. Map them to `[]`/add/remove on the GraphQL side (`<ref>Add` / `<ref>Remove` input fields, or a `listOps` input). | Fits agents well and is order-safe for single edits. Larger schema surface. |
| C | Only `--clear`, plus documentation that says to re-create the list. | Cheapest. Does not fix the fact that non-empty lists cannot be set either. |

**Recommendation:** A as the core fix, with B on top in the typed CLI (`--clear` is sugar for
`[]`). For many-features, `[]` and "unset" are the same EMF state, so this does not break
null ≠ empty: there is no "empty but set" list in XMI. Keep `null` an error (#4). Also fix
`delete(force)` inbound-reference cleanup (§3).

## 6. 0004 — UI EVL throws "All constraints have been satisfied"; `transform` never runs esm2ui

**Root cause**
- **Message masking — exact path:**
  - `epsilon-runtime/.../contexts/EvlExecutionContext.java:127-135`: when no expected errors or
    warnings are given (the normal build and CLI path), the exception is built with **only**
    `unsatisfiedErrors`/`unsatisfiedWarnings` (`List<UnsatisfiedConstraint>`).
    `unexpectedErrors`/`unexpectedWarnings` keep their empty defaults
    (`EvlScriptExecutionException.java:45-49`).
  - `judo-meta-ui/model/.../runtime/UiEpsilonValidatorExecutor.java:71-72` formats the message
    from `getUnexpectedErrors()`/`getUnexpectedWarnings()`. Those are **always empty** on this
    path, so `UiValidator.format` (`UiValidator.java:12-15`) returns the success string.
  - The real violations are in `getUnsatisfiedErrors()` and are thrown away. This is a
    deterministic bug, not a rare "EVL aborted" case: every UI EVL error on the default path is
    masked.
- **Extra bug, same file:** `UiValidator.java:103-104`, `validateUi(log, model, boolean
  ignoreRootElementValidation)`, ignores its parameter and passes `true`.
- **Extra cause of lost diagnostics:** tatami `UiValidationWork.java:43-45` wraps the log in a
  `StringBuilderLogger`.
- **Same bug in the CLI:** `validate --model ui` uses `judo-meta-ui .../cli/UiValidatorImpl`, so
  it inherits the masking. It also validates the **disk** UI model, not esm2ui output of the
  current ESM.
- **No esm2ui in the CLI:**
  - `commands/TransformCommand.java:125-143` (`SkipCandidates`) and `:194-214` build only the
    tatami `EsmDefaultWorkflow`, which runs ESM→PSM→ASM→RDBMS.
  - The pom (`pom.xml:116-150, 160-250`) has no `judo-tatami-esm2ui` or `judo-tatami-client-workflow`
    dependency.
  - esm2ui accepts an in-memory `EsmModel`
    (`judo-tatami-client/judo-tatami-esm2ui/.../Esm2Ui.java:65-98`).
  - The pipeline with validation is `AbstractTatamiClientPipelineWorkflow.java:72-101`.

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Fix upstream in judo-meta-ui: format from `getUnsatisfiedErrors/Warnings` (use `UnsatisfiedConstraint.getConstraint().getName()`, `getMessage()`, `getInstance()` FQN). Never emit the success string from a failure path; fall back to `e.getMessage()` + cause. Fix the `:103` parameter bug. | Fixes the Maven build as well as the CLI. Needs a judo-meta-ui release. |
| B | Workaround in the CLI only: catch `UiValidationException`, unwrap the cause `EvlScriptExecutionException`, and print `getUnsatisfiedErrors()` there. | Ships immediately. Does not help `./judo.sh build`. Depends on how the cause is chained (today the executor throws a new exception without the cause, so this needs A anyway). |
| C | Add esm2ui and UI validation to `transform` and `validate`. Build a `UiModel` from the in-memory ESM (same snapshot as §1), run `Esm2Ui` per application, then UI EVL. Add a `--skip esm2ui` candidate. | Closes "CLI-green ≠ build-green". Adds a heavy dependency (tatami-client) and runtime. |

**Recommendation:** A + C. Do A upstream; it is a two-line, deterministic fix and also makes the
Maven build honest. Until it is released, use a CLI-side formatter that reads
`getUnsatisfiedErrors()` (this requires the executor to keep the cause, which is part of A). Do C
so that `validate` and `transform` include esm2ui and UI EVL on the dirty state and name the
constraint and element FQN. Separately, add the missing ESM/UI EVL constraints the report found:
- an operation input TO form with zero components while the TO has required members,
- `TabularReferenceField` without `representationComponent`.

The second one can also become a create-time default.

## 7. 0005 — ESM EVL passes a DERIVED→DERIVED reference that `transform` rejects

**Root cause**
- The ESM EVL only checks that a getter expression is **non-empty**: it never parses it or
  resolves features. See `judo-meta-esm/model/src/main/epsilon/validations/structure/dataMember.evl:7`
  (and the same check in `staticData.evl:10`, `staticNavigation.evl:4`, `oneWayRelationMember.evl:19`).
- JQL is first resolved in `asm2expression` (tatami `EsmDefaultWorkflow`), which produces
  "Feature … not found".
- An ESM-level JQL validator exists:
  - `judo-meta-expression-esm/adapter-esm/.../ExpressionValidatorOnEsm.java:35-40`
  - wrapped as `judo-tatami-expression-esm-validation/.../ExpressionValidationOnEsmWork.java`.

  Neither the CLI nor `EsmDefaultWorkflow` runs it. The default workflow validates only through
  `EsmValidationWork` and `PsmValidationWork` (`WorkflowHelper.java:380,391`), and only when
  `validateModels` is set.
- **Semantics (to confirm with JUDO owners):** this is most likely not an EVL bug but mapped-TO
  semantics. In a getter on a *mapped* TO, `self` is evaluated against the mapped entity class,
  so a TO-only derived member is not a feature of `self`. I have not checked whether
  `ExpressionValidatorOnEsm` models this.

**Options**
| | Option | Trade-off |
|---|---|---|
| A | `validate` = ESM EVL + transform dry-run (esm2psm→psm2asm→asm2expression, no save, in memory per §1). Report the stage that failed. | Authoritative: the same code as the build. Takes seconds rather than milliseconds. |
| B | Run `ExpressionValidatorOnEsm` as part of `validate --model esm`. | Fast. Its coverage of this case is **unverified** and must be proven with a test from the finding. |
| C | Upstream EVL constraint in judo-meta-esm: on a mapped TO, a getter must not reference a TO-only derived member. | Gives the best message, at the right layer. Needs semantic confirmation and a metamodel release. |

**Recommendation:** A as the guarantee: the `validate` gate must equal the build gate. Add B if
a regression test shows it catches the 0005 expression. Open C upstream once the mapped-TO `self`
semantics are confirmed. Until then, the docs must not call `validate --model esm` the full gate.

## 8. 0005 FQN — a full FQN in `OperationForm.operation` corrupts the widget name

**Root cause**
- `OperationForm.operation` is a **String EAttribute**, not a reference
  (`judo-meta-esm/model/model/esm.ecore:728`). It is resolved **by simple name**:
  - `getOperationReference` → `TransferObjectType.getOperationReferenceByName`, which uses
    `op.getName().equalsIgnoreCase(name)` (`esm.genmodel:372-374, 882-883`).
- `OperationForm.getName()` is a *fallback* getter: stored `name`, or `getOperation()` when that
  is blank (`esm.genmodel:884`).
- The CLI:
  - writes the string verbatim through `convertValue` (`EsmMutations.java:1752-1757, 1812-1813`);
  - hides `name` from the create input (`EsmMutations.java:767`, see #9), so `name` stays blank
    and the widget name and FQN become the raw FQN.
- The binding is **also broken**, not only the name: `getOperationReferenceByName("a::B.op")`
  returns null. By the metamodel, ESM EVL `OperationIsValid` (`validations/ui/operationForm.evl:3-6`)
  should then fail. The finding says it was not flagged. Likely cause: non-strict `validate`
  exits 0 (§1), so an error printed in the log goes unnoticed. This needs a repro.

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Normalize in the CLI: if the value contains `::` or `.`, resolve it as an FQN. Require the operation to be reachable from the form's root TO (own or inherited). Store `op.getName()`. Otherwise reject with the list of valid simple names. | Accepts both forms and stores the metamodel's canonical form. Needs the "reachable from root TO" rule (TableOperation/MenuItemOperation containers resolve differently, `esm.genmodel:883`). |
| B | Reject anything that is not a simple name, with an actionable message. | Simple and explicit. Callers keep a bad recipe until they fix it. |
| C | Validate after the write: after create/update, if `getOperationReference()==null`, roll back and fail. | Catches every unresolvable value, including typos. Gives no help on what to send. |

**Recommendation:** A + C. Normalize the FQN to a simple name when it identifies an operation of
the root TO. Otherwise fail with the candidates. Always verify `getOperationReference()!=null`
before committing (this uses the atomic bag from #11). Fix the `ui-mutations.md` recipe.

## 9. 0008 — UI widget update inputs have no `name`

**Root cause**
- `graph*/EsmMutations.java:767` (schema build), `:1742-1750` (`setAttributes`) and `:1682`
  (create required-check) drop **every** attribute that `DerivedAttributes.findGetterOverride`
  (`util/DerivedAttributes.java:95-103`) matches. That check treats any no-arg
  `getName` EOperation as "fully derived".
- The metamodel has two kinds of getter (`esm.genmodel`):
  - **fallback getters** — `OperationForm` (`:884`), `DataField` (`:863`), `ReferenceField`
    (`:936`): the stored `name` wins when it is non-blank. **`name` is writable** and the CLI
    hides it wrongly.
  - **pure derived getters** — `DataColumn` (`:973`), `RelationColumn` (`:986`), `DataFilter`
    (`:1157`): the name is computed from `dataFeature.member.name` (+ `"Filter"`). The stored
    `name` is ignored, so these widgets **cannot** have their own name. They are renamed by
    renaming the bound member, which matches the report's side observation.
- 0008's stuck `discard` name: the form had a stored `name="discard"`, so it did not follow its
  `operation`.

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Classify getters: if the override body reads the stored `name` (fallback), expose `name` in Create and Update input. If pure derived, keep it hidden and return a clear error ("name is derived from dataFeature; rename the member"). | Correct per metamodel. Needs a classification source: a hand-kept table of the 3+3 classes, or a genmodel annotation. |
| B | When `operation` changes, also update a stored `name` that equals the old operation (or unset it so it follows). | Gives the rename behaviour agents expect. Implicit side effect. |
| C | Status quo plus documentation ("recreate"). | Loses `xmi:id`s, which is what 0008 tried to avoid. |

**Recommendation:** A, using an explicit, tested allow-list of fallback-getter classes
(`OperationForm`, `DataField`, `ReferenceField`). A body-text heuristic is too fragile. For pure
derived widgets, `--set name=` should fail with "rename the bound member" instead of being
silently dropped (today `:1742` drops it without a message). Offer B only as an explicit flag
(`--follow-operation`), never implicitly.

## 10. 0001 — `-m` to a missing file gives a generic error; FQN vs xmi:id

**Root cause**
- `JudoModelClient.java:262-268`: when `-m` is given and the path is not a regular file,
  `discoverModelPath` returns `null`. It drops the path the user gave and also skips
  auto-discovery.
- `:188-192` then prints "No model file found. Use -m <path>…". The message does not name the
  missing path or the candidates.
- With `--help`, a bad `-m` falls through to local help with exit 0 (`:178-185`).
- **xmi:id:** `FqnResolver.resolveByXmiId` already exists (`judo-cli-api/.../FqnResolver.java:92`),
  implemented in `judo-meta-esm/.../cli/EsmFqnResolverImpl.java:104`. However,
  `GenericModelSchema.resolve` (`GenericModelSchema.java:349-351`) only calls `resolve(fqn)`,
  and every mutation resolves through it (`EsmMutations.java:1149, 1256, 1363, 1475, 1768`, etc.). Reads already
  expose ids (`CrossModelSchema.java:1031-1041`, `getXmiId`).

**Options (`-m`)**
| | Option | Trade-off |
|---|---|---|
| A | Fail fast in the client: `Model file not found: <abs path>`. List the `model/*.model` files (and `**/model/*.model` up to depth 2) with exit 2. Distinguish "missing" from "unreadable" and "not an ESM". | Cheap, local, no daemon start. |
| B | A, plus a `judo.properties` hint (`app_name` → `model/<app_name>.model`). | Catches the cross-project case directly. Couples the CLI to project layout. |

**Options (xmi:id)**
| | Option | Trade-off |
|---|---|---|
| A | Accept an id wherever an FQN is accepted: if the token matches `^_[A-Za-z0-9_-]{22}$` and the FQN lookup fails, try `resolveByXmiId`. | Easiest to use. A name that looks like an id could be ambiguous, but FQN wins first. |
| B | Explicit prefix `id:_abc…`. | Unambiguous. Callers must know the prefix. |
| C | Do not accept ids; improve the error ("looks like an xmi:id; FQN is …"). | Keeps one identity form. Still costs a round trip. |

**Recommendation:** `-m` option A (exit 2 for usage errors). For ids: accept them (option A
pattern-matching, with option B `id:` also allowed). Always **return the canonical FQN** in the
result so the transcript stays FQN-based. The resolver already exists, so the change is small
(expose `resolveByXmiId` on `GenericModelSchema` and add one fallback in a shared `resolveRef`
helper).

## 11. 0012 / 0003 — a failed update still applies other fields (atomicity)

**Root cause — confirmed**
- `graph*/EsmMutations.java:1711-1797` (`setAttributes`) loops over the input map and calls
  `element.eSet` **immediately** for each field (`:1756`, `:1792`). A later field that fails to
  resolve throws `MutationInputException` (`:1770-1790`), which is caught at `:1209-1211`.
  Nothing records or rolls back the earlier `eSet`s.
- **Worse than reported:** on that error path `markDirty()` (`:1190`) is **not** called. The
  partial change is in memory, but:
  - `isDirty` stays false, so the overlay is not refreshed and `status` can say "no";
  - the FQN cache is not invalidated (`:2222-2229`), so a partially applied rename leaves stale FQNs;
  - `save` will still write the partial change.
- Silent partial no-ops also exist:
  - `convertValue` returning null skips the field quietly (`:1755-1758`, `:1856-1863`);
  - derived-name writes are dropped (`:1742-1750`).
- `create` is effectively atomic, because attributes are set on a detached object before
  `addToContainerAt` (`:1047-1055`).
- 0003 (the result is only in `success`) is by design for GraphQL. The typed `update` command
  already maps `success:false` to exit 1 (`commands/UpdateCommand.java:200-210`).

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Two phases: (1) resolve and convert every field into a list of `(feature, value | UNSET)` without touching the model; any error → fail with nothing changed. (2) apply all. | Simple and deterministic. Covers resolution and conversion errors. Does not cover exceptions thrown during apply (rare). |
| B | EMF `ChangeRecorder` around the apply; on any exception, `changeDescription.applyAndReverse()`. | Also covers apply-time failures and post-apply checks (e.g. #8 C). More machinery. |
| C | Snapshot the element (copy), restore on failure. | Breaks identity and inbound references. Not recommended. |

**Recommendation:** A as the main path, plus B as a safety net around apply and post-apply
validation. That gives one transaction boundary for #4 (`--unset`), #5 (lists) and #8
(verify-or-rollback). Report every rejected field, not only the first. Turn the silent
skips (conversion null, derived name) into errors.

## 12. Launcher — `judo_cli` is a shell alias; the jar is under `target/`

**Findings**
- Packaging: `pom.xml:335-370` (maven-shade): a fat jar with classifier `standalone`, main class
  `hu.blackbelt.judo.cli.JudoModelClient`. Artifact: `hu.blackbelt.judo.runtime:judo-model-cli:${revision}`,
  with `revision=1.1.0-SNAPSHOT` (`pom.xml:30`). There are no scripts, no assembly, no jreleaser
  or jpackage, and no `bin/`.
- The client starts the daemon as `java -cp <java.class.path> JudoModelServer --model-path …`
  (`JudoModelClient.java:336-352`). The daemon is therefore **pinned to the jar path the client
  ran from**.
- `SessionMetadata` (written at `JudoModelServer.java:1108-1114`) stores no jar path or version.
  After `mvn package`, a new client talks to the **old** daemon. Overwriting a jar that a running
  JVM holds open can also crash the daemon.
- The version is hard-coded to `"1.0.0"` (`JudoModelClient.java:45`), while the pom says
  `1.1.0-SNAPSHOT`. That is why the report shows "judo-cli 1.0.0".
- `docs/installation.md:73-140` documents the alias and wrapper with stale names
  (`judo-tatami/judo-cli`, `judo-cli-1.1.0-SNAPSHOT-standalone.jar`, a GitHub release URL).
- Sessions and logs live in a hashed directory under the user's home (`server/ServerManager.java:53-88`).

**Options**
| | Option | Trade-off |
|---|---|---|
| A | Ship a `bin/judo-cli` POSIX script plus a `.cmd` in an assembly zip next to `lib/judo-model-cli-standalone.jar`. The script resolves `JAVA_HOME` and checks Java ≥ 17. If the jar is missing, it prints an actionable message ("build with `mvn -q package -DskipTests` in …" or "download …"). | Cheap, works everywhere, keeps the JVM. |
| B | A, plus an install step: `judo-cli self install` copies the jar to `~/.judo-cli/lib/<version>/` and links `~/.local/bin/judo-cli`. The daemon then never runs from `target/`. | Decouples from rebuilds. Adds a versioned install dir. |
| C | jpackage or GraalVM native image. | Fastest start and no JDK needed. EMF/Epsilon reflection makes native image costly. jpackage gives large per-OS artifacts. |

**Recommendation:** A + B, plus a version handshake:
- write the jar path, version and jar hash into `SessionMetadata`;
- have the client restart the daemon (when it is clean) or refuse (when it is dirty) on a
  mismatch;
- take the version from the manifest (`Implementation-Version`) instead of the literal `"1.0.0"`;
- fix `docs/installation.md`.

---

## Cross-cutting: one defect behind 0009, 0013 and 0014

`delete(force:true)` leaves inbound references to a detached object (`EsmMutations.java:1263-1288`).
That one defect produces the "not contained in a resource" save error (0009, 0014), the
"unresolvable `#//` entries" (0013) and the save/exit-code mismatch. Removing inbound references
on force-delete makes most of §3 unnecessary. The phase reporting from §3 is still needed for
genuine I/O errors.
