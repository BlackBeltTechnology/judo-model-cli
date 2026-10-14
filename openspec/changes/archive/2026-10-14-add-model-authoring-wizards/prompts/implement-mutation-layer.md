# Prompt: implement the CLI mutation layer on the new EsmUtils API (Slice 0, CLI part)

You are working in `/Users/bmiller/Projects/judo-ng/runtime/judo-model-cli`, branch
`feature/JNG-6380_cli_guidance`, OpenSpec change `add-model-authoring-wizards`.

## Goal

Replace the CLI's reflective model editing (`src/main/java/hu/blackbelt/judo/cli/graphql/EsmMutations.java`:
`handleCreate`, `setAttributes`, delete(force), moveUp/moveDown) with a mutation layer that calls
the `EsmUtils` helpers added by the `judo-meta-esm` change `extend-esm-utils` (done). A
CLI-made element must equal a Designer-made one.

This is **Slice 0, "judo-model-cli (mutation layer)"** in `tasks.md`. Do not start Slice 0a or later.

## Read first

1. `openspec/changes/add-model-authoring-wizards/DECISIONS.md`: [44] field-report fixes,
   [48] flat edits primary + GraphQL equal path, [50] module split (the mutator belongs to the CLI).
2. The CLI spec: the "EsmUtils only", command-surface and field-report requirements.
3. The archived `judo-meta-esm` changes `extend-esm-utils` and `add-esm-editing-session`, plus
   the Javadoc of `EsmUtils`, `EsmEditingSession` and `EsmModelCompare` in
   `model/src/main/java/hu/blackbelt/judo/meta/esm/runtime/`. Their shipped APIs are authoritative
   where they differ from older research reports and spikes.

## Architecture (fixed)

```
judo-model-cli  ──►  judo-meta-esm (metamodel + EsmUtils)  ──►  judo-cli-api (unchanged)
```

- All mutation code lives in **judo-model-cli**. Add nothing to `judo-cli-api` or `judo-meta-esm`.
- Commands stay `create` / `update` / `delete` / `move` / `relocate` / `fill`. No command per
  EsmUtils method; `EsmMutator` picks the function.
- Use `EsmEditingSession` for every mutation boundary and `EsmModelCompare` for state differences.
  Do not create a CLI-owned raw EMF `ChangeRecorder`, do not implement reverse application, and do
  not add Edapt or a sidecar transaction history. Git commits are the durable model versions.

## The EsmUtils API to use

Conventions (ESM design D1, D2, D3, D8):
- All helpers are plain public static methods on `EsmUtils`; no new types. EMF types are used
  for results.
- Invalid input or a state the model forbids throws `IllegalArgumentException` **before** the
  model is changed. The message names the elements.
- `delete(EObject)` **never refuses**: it runs the typed delete for the element's kind (so
  `deleteClass` purifies, `deleteRelation` removes the partner, …), removes the element, then
  clears every remaining reference to it or its contents in the ResourceSet. Unsetting a
  required reference (e.g. an attribute's `dataType`) leaves EVL errors, never a dangling reference.
- **The caller clears the FQN cache** (`EsmFqnResolverImpl.invalidateCurrentCache()`) after any
  create, delete, move, relocate or rename.

| Group | Signature |
|---|---|
| Structure | `List<EStructuralFeature.Setting> findReferrers(EObject)`; `void delete(EObject)`; `void move(EObject, int index)`; `void relocate(EObject, EObject newParent, EReference feature, int index)` |
| Wiring | `Generalization addSuperType(Class sub, Class sup)`; `boolean removeSuperType(Class sub, Class sup)`; `void setPrincipal(ActorType, TransferObjectType)` (null clears and removes claims); `Mapping setMapping(TransferObjectType, EntityType)`; `boolean removeMapping(TransferObjectType)`; `Parameter setInput(Operation, TransferObjectType)`; `Parameter setOutput(Operation, TransferObjectType)`; `Parameter addFault(Operation, TransferObjectType)`; `boolean removeFault(Operation, TransferObjectType)` |
| Creation | `Package createPackage(Namespace)`; `EnumerationType createEnumerationType(Namespace)`; `EnumerationMember addEnumerationMember(EnumerationType)`; `Primitive createPrimitiveType(Namespace, EClass)`; `Measure createMeasure(Namespace)`; `Unit addUnit(Measure)`; `DurationUnit addDurationUnit(Measure)`; `MeasureDefinitionTerm addMeasureDefinitionTerm(Measure, Unit)`; `MeasuredType createMeasuredType(Namespace, Unit storeUnit)`; `TransferObjectType createMappedTransferObject(Namespace, EntityType)`; `Claim addClaim(ActorType, ClaimType, DataMember)`; `MenuItemGroup addMenuItemGroup(ActorType, MenuItemGroup parent)`; `MenuItemOperation addMenuItemOperation(ActorType, Operation, TransferObjectType target, MenuItemGroup parent)`; `Annotation addAnnotation(Model)`; `MimeType addMimeType(Model, String type, String subType)` |
| Widgets | `addGroup / addTabBar / addStepper / addTextField / addDivider / addIcon / addPlaceholder / addActionGroup / addActionButton (Container)`; `addActionButton(ActionGroup)`; `Group addTab(SwitchView)`; `List<Group> splitContainer(Container, Layout)` |

Plus the existing functions (`createEntity`, `createTransferObject`, `createAttribute`,
`createOneWayRelation`, `createTwoWayRelation`, `createOperation`, `createActor`, `createAccess`,
`create*Binding`, `addAllPages`, `addDataField/addDataColumn/…`, `addOperationForm*`,
`fixTransferUi`, `purify*`, `getNextOrdinal`, …).

**Deliberately not in EsmUtils (extend-esm-utils proposal, "Not added (by decision)"):**
- **No generic `unset`:** plain `eUnset` has no follow-up work. `--unset` uses typed `eUnset`, except
  where a helper does the follow-up: `mapping` → `removeMapping`, `principal` → `setPrincipal(a, null)`,
  `input`/`output` → `setInput/setOutput(op, null)`, supertype → `removeSuperType`, fault → `removeFault`.
- **No flag setters**, for the same reason. Plain features (`confirmation`, `postCallAccessNavigation`,
  `identifier`, relation `lower`/`upper`, CRUD flags, `customImplementation`, labels, icon names, …)
  use typed `eSet` after the shared valid-set check.
- **No creators for classes no Designer path creates** (sequences, `StaticData`, `StaticNavigation`,
  Custom/Password/XML types, `Column`/`FilterReference`): generated factory call + attach + `getUniqueName`.
- **No delete refusal or CLI policy**: those are the caller's job. Use
  `EsmUtils.deleteAndCleanUp` for cascade deletion; `EsmEditingSession` owns transaction rollback
  and `EsmModelCompare` supplies state differences for reports.
- **Relation retarget is deferred** (`setRelationTarget`, proposal "Out of scope": the Designer's
  `JudoDesignerResourceAdapter` purifies after a `target` change and moves a two-way partner).
  Until it exists, `update <relation> --set target=…` SHALL fail with an error saying it is not
  supported yet (suggest delete + create). Do not re-implement the adapter in the CLI.

Designer preconditions G4.1–G4.4 (pages before `addFeaturesToRepresentations`, no `RelationColumn`
before `fixTabularColumns`, re-link `requiredBy`, set `customImplementation` after creation):
satisfy them before calling, as the Designer does.

If a create/update matches none of the above, **stop and report it**; do not write a CLI-local
creator that copies Designer logic.

## Delete in the CLI

- `delete <x>`: call `findReferrers(x)` first. If any setting comes from outside `x`'s own subtree,
  refuse: exit 2, nothing changed, list each referrer (FQN + feature) and the fix
  (`delete <x> --cascade`, or the matching `--unset`), in the syntax the user used.
- `delete <x> --cascade`: call `EsmUtils.deleteAndCleanUp(x)` inside the mutation's editing-session
  step. Derive removed/changed entries from the pre/post `EsmModelCompare.diff`, then run validation
  and print any EVL errors caused by cleared required references.

## Atomicity and versioning (`EsmEditingSession` + `EsmModelCompare`)

Create one `EsmEditingSession` for the loaded ESM model. Each flat command runs its entire helper
sequence in one `execute(comment, work)` call. A GraphQL document runs all of its mutations in one
call. Continue resolving and validating inputs before writes for good errors, but atomicity SHALL
come from EMF Transaction: if any helper or validation fails, the complete step rolls back and the
original error is returned.

Before a step, snapshot the independently loadable model state. After success, call
`EsmModelCompare.diff(before, working)` and derive `MutationResult` from its differences.
`--dry-run` executes the same step, computes the same result, then calls session `undo`; the model
must be byte-identical and the session must have no new dirty state or comments when it returns.

On `save`, validate and write the model, diff the prior committed state against working state, and
create a git commit whose intent section comes from `getComments()` and change section from
`EsmModelCompare.summarize`. Call `flush()` only after write and commit both succeed. The merge
driver loads merge-base/ours/theirs independently and calls `EsmModelCompare.merge`; it never
replays transactions and does not save or commit when REAL conflicts remain.

## Tasks (TDD: tests first)

0. **Dependency.** Build ESM locally: `cd /Users/bmiller/Projects/judo-ng/models/judo-meta-esm && ./mvnw -q install -DskipTests`.
   Set `judo-meta-esm-version` (pom.xml:55) to the version containing `extend-esm-utils` and
   `add-esm-editing-session`. Leave `judo-cli-api-version`. Package the EMF Transaction and EMF
   Compare runtime bundles required by those APIs into the standalone CLI from the approved
   JUDO/Eclipse dependency source; do not add `org.eclipse.emf.ecore.change` for a raw recorder.
1. **`MutationRequest` / `MutationResult`** (package `hu.blackbelt.judo.cli.mutation`). Request:
   verb, target (FQN, short name or `id:<xmi:id>`), type, parent/ns, field ops (`set`, `unset`,
   `add`, `remove`, `clear`; list values as lists), index, `cascade`, `dryRun`. Result:
   `created` / `changed` / `removed` `{fqn, eClass, auto}`, `errors` `{error, valid}`, exit code
   (0 written, 2 nothing written). Fill all change lists from the pre/post
   `EsmModelCompare.diff`, including auto-created children.
2. **`EsmMutator`**: map `(verb, EClass, field)` to the calls above; satisfy G4 preconditions;
   clear the FQN cache after each change; mark dirty only when something changed; run
   post-mutation validation and include findings.
3. **Wire both front ends**: flat commands and GraphQL resolvers build the same `MutationRequest`.
   Remove reflective create/update and `moveUp`/`moveDown` from `EsmMutations.java`; `move`
   takes an absolute index.
4. **Output**: `created|changed|removed <eClass> <fqn>`, `error …`, `valid …`; `--json`
   `{status, exit, created[], changed[], removed[], errors[]}`. No code-generation hints.

## Tests

- Flat and GraphQL give identical results and identical models for each verb.
- Entity create has its self-Mapping; `createMappedTransferObject` gives an AttributeBinding per
  entity attribute; two-way relation has its partner; operation has its output Parameter; enum member
  ordinal comes from `getNextOrdinal`; widgets get page-unique names.
- `delete` on a referenced element: exit 2, referrers listed, model unchanged. `--cascade`: no
  reference to the element remains; EVL errors from cleared required refs are printed.
- A rejected command (bad value, unknown type, cycle) changes nothing and `save` writes nothing new.
- `--unset` vs `--set f=""` differ; `--set f=null` is an error.
- After `relocate`, the old FQN no longer resolves and the new one does.
- `update <relation> --set target=…` fails with the "not supported yet" error.
- Existing suite (`mvn test`) and the rackinspect spike commands (`research/rackinspect-spike.md`)
  on a `/tmp` copy of `/Users/bmiller/Projects/Rackinspect/rackinspect`.

## Done when

- `mvn test` and `openspec validate add-model-authoring-wizards` pass.
- `rg "EcoreUtil.create|\.eSet\(|\.eUnset\(" src/main/java` shows only the plain-feature setter
  and the factory path for classes no Designer path creates.
- Slice 0 CLI checkboxes ticked; nearest `AGENTS.md` rows updated.
- Do not commit; report a summary, the EsmUtils call used per verb/EClass, and anything with no helper.
