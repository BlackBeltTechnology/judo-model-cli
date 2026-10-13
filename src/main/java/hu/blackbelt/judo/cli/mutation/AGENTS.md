# mutation — CLI mutation layer (DECISIONS [50], [51])

| File | Purpose |
|---|---|
| `EsmMutator.java` | Maps (verb, EClass, field) to EsmUtils calls. `createWithEsmUtils`, `createWithTarget` (relation/access/mapped TO/function), `createWithFactory` (no-Designer classes), connector fields (`mapping`, `principal`, `input`/`output`, `superTypes`, `faults`), `autoTypeFix` rejects auto types, `deleteCascade` = `EsmUtils.deleteAndCleanUp`, `move`/`relocate`/`fill`. See change: add-model-authoring-wizards. |
| `EsmTransaction.java` | Owns the `EsmEditingSession` of the loaded ESM model. `run(comment, dryRun, work)` = one EMF transaction; exception or `Rejected` rolls back the whole step; dry-run executes then undoes; result from `EsmModelCompare`. No raw ChangeRecorder. See change: add-model-authoring-wizards. |
| `ModelSnapshots.java` | Serializes ESM state (`bytes`) and loads it as an independent resource (`load`, `copy`); stable xmi:ids for compare/merge. See change: add-model-authoring-wizards. |
| `ModelVersioning.java` | Git versions: `changesSinceHead` (EMF Compare vs `HEAD:` blob), `commitMessage` (Intent + Changes sections), `commit` (model file only), `git` helper. No journal/replay. See change: add-model-authoring-wizards. |
| `SchemaDescriber.java` | `--schema` 3 levels (type / in-context / element) from the metamodel: `describe`, `ops`, `lines`, `json`. Conditional markers, computed vs fallback names, connector fields. Read-only. See change: add-model-authoring-wizards. |
| `UiCheck.java` | esm2ui + UI EVL on a snapshot of the in-memory ESM. `run`, `transform`, `validateUi`; reads `getUnsatisfiedErrors/Warnings` (upstream formatter masks them, 0004). Expensive (~5 min rackinspect): `validate`/`transform` only, never per mutation. See change: add-model-authoring-wizards. |
| `ValidSets.java` | The one valid-set function shared by `--schema` and `--set`/`--add`: owner-TO scoped `dataFeature`/`relationFeature`/`operation`/`hiddenBy`/`enabledBy`/`requiredBy`, `mapping`, `superTypes` without cycles, TO targets, enums. `inline` caps with `+N more`. See change: add-model-authoring-wizards. |
| `MutationResult.java` | created/changed/removed entries parsed from `EsmModelCompare.summarize`; `toMap` → response `changes`. See change: add-model-authoring-wizards. |
