# mutation — CLI mutation layer (DECISIONS [50], [51])

| File | Purpose |
|---|---|
| `EsmMutator.java` | Maps (verb, EClass, field) to EsmUtils calls. `createWithEsmUtils`, `createWithTarget` (relation/access/mapped TO/function), `createWithFactory` (no-Designer classes), connector fields (`mapping`, `principal`, `input`/`output`, `superTypes`, `faults`), `autoTypeFix` rejects auto types, `deleteCascade` = `EsmUtils.deleteAndCleanUp`, `move`/`relocate`/`fill`. See change: add-model-authoring-wizards. |
| `EsmTransaction.java` | Owns the `EsmEditingSession` of the loaded ESM model. `run(comment, dryRun, work)` = one EMF transaction; exception or `Rejected` rolls back the whole step; dry-run executes then undoes; result from `EsmModelCompare`. No raw ChangeRecorder. See change: add-model-authoring-wizards. |
| `ModelChanges.java` | `sinceSaved(modelFile, working)`: EMF Compare of saved file vs. in-memory model, folded summary for `save`/`status`. No git (DECISIONS [52]). See change: add-model-authoring-wizards. |
| `ModelSnapshots.java` | Serialize/load ESM states as independent resources (stable xmi:ids). Fast load options (deferred IDREF, parser pool, name map): ~50 ms vs ~2.2 s on 2.8 MB; snapshot taken per edit. See change: add-model-authoring-wizards. |
| `SchemaDescriber.java` | `--schema` 3 levels (type / in-context / element) from the metamodel: `describe`, `ops`, `lines`, `json`. Conditional markers, computed vs fallback names, connector fields. Read-only. See change: add-model-authoring-wizards. |
| `UiCheck.java` | esm2ui + UI EVL on a snapshot of the in-memory ESM. `run`, `transform`, `validateUi`; reads `getUnsatisfiedErrors/Warnings` (upstream formatter masks them, 0004). Expensive (~5 min on a large model): `validate`/`transform` only, never per mutation. See change: add-model-authoring-wizards. |
| `ValidSets.java` | The one valid-set function shared by `--schema` and `--set`/`--add`: owner-TO scoped `dataFeature`/`relationFeature`/`operation`/`hiddenBy`/`enabledBy`/`requiredBy`, `mapping`, `superTypes` without cycles, TO targets, enums. `inline` caps with `+N more`. See change: add-model-authoring-wizards. |
| `MutationResult.java` | created/changed/removed entries parsed from `EsmModelCompare.summarize`; `toMap` → response `changes`. See change: add-model-authoring-wizards. |
