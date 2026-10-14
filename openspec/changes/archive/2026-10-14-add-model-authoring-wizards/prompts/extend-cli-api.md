# Prompt: extend `judo-cli-api` (read connector) for the CLI mutation layer

You are working in `/Users/bmiller/Projects/judo-ng/models/judo-cli-api`, branch
`feature/JNG-6380_cli_guidance`. Create an OpenSpec change `extend-cli-api` there
(`openspec/changes/extend-cli-api/`: proposal, design, specs, tasks), get it approved, then
implement it TDD. Same style as `judo-meta-esm/openspec/changes/extend-esm-utils/`.

## Background (read first)

- CLI change: `/Users/bmiller/Projects/judo-ng/runtime/judo-model-cli/openspec/changes/add-model-authoring-wizards/`
  - `DECISIONS.md` [44] field-report fixes (issues 6, 7, 8, 10, 11), [50] module split.
  - `prompts/implement-mutation-layer.md` (the consumer of this change).
- ESM change (done): `/Users/bmiller/Projects/judo-ng/models/judo-meta-esm/openspec/changes/extend-esm-utils/`
  - design D8: "FQN cache clearing stays with the caller (the CLI)."
- Current API (5 files, `src/main/java/hu/blackbelt/judo/cli/api/`): `FqnResolver`, `FqnCache`,
  `ModelValidator`, `CliValidationException`, `ValidationType`.
- Implementations: `judo-meta-{esm,psm,asm,rdbms,ui}/model/.../cli/*FqnResolverImpl`,
  `*ValidatorImpl`. Wired in judo-model-cli `JudoModelServer.java:611-664`.

## Hard rules

1. **`judo-cli-api` stays the read connector.** No mutation interface, no `ModelMutator`, no
   ESM/PSM/UI types, no EsmUtils. Dependencies stay `emf.ecore`, `emf.common`, `slf4j`, `guava`
   (DECISIONS [50]: model-cli → meta-* → cli-api, no cycle).
2. **Additive and source-compatible.** New interface methods are `default` methods, so the five
   model modules still compile against the new version without changes. Existing signatures and
   behaviour stay. `CliValidationException` stays.
3. **Model-agnostic.** Nothing may assume ESM's FQN separator or naming; anything model-specific is
   a default the implementations can override.

## Needs (verify each against the code before proposing; drop any that turns out wrong)

| # | Need | Why (CLI decision) | Current state |
|---|---|---|---|
| A1 | **Cache invalidation through the interface**: `default void invalidate()` on `FqnResolver` (clears forward/reverse/index for the bound ResourceSet) | Mutator must clear FQN caches after every create/delete/move/relocate/rename, for every bound model, without knowing impl classes (ESM D8) | Only a static ESM-specific `EsmFqnResolverImpl.invalidateCurrentCache()` via a static `currentInstance`; CLI calls it at `EsmMutations.java:2228`. `FqnCache.invalidate(ResourceSet)` drops the provider entry but resolvers keep their own `cache` field |
| A2 | **Complete FQN listing**: `getFqnCollection()` / `findByPattern()` return every FQN of the bound model | `--schema` valid lists, short-name lookup and "unknown element" errors with a `valid` line need the full set | **Bug:** `FqnCache.getFqnCollection/findByPattern` return `forwardIndex.keySet()`, which is filled only as a side effect of earlier `resolve`/`getFqn` calls, so listings are partial and depend on history. Fix: build the index with one full scan on first use and after invalidation |
| A3 | **Short-name / xmi:id lookup with ambiguity**: e.g. `default List<EObject> findCandidates(String nameOrFqnOrId)` returning all matches (FQN exact → `id:<xmi:id>` via `resolveByXmiId` → simple name) | Issues 8 and 10: accept short name, FQN or `id:<xmi:id>`; ambiguous names must fail with the candidate FQNs, never pick one silently | `resolve` is FQN-exact only; ambiguity is handled ad hoc in the CLI. The simple-name rule (last FQN segment) needs a model-specific separator: add `default String getSimpleName(EObject)` or let impls override |
| A4 | **Structured validation result**: `default ValidationReport check(Logger, Object model)` returning diagnostics `{severity ERROR/WARNING, constraint, elementFqn, message}`; default wraps `validate` and maps `CliValidationException.getErrors()` to ERROR diagnostics | Issues 6, 7, 11: honest exit codes (errors ≠ exit 0), warnings (EVL critiques) shown but not failing, post-mutation validation printed per element, `--json` output | Only `void validate(...) throws CliValidationException` with `List<String>`; warnings are lost; UI EVL path reported "All constraints have been satisfied" on errors (fixed in the CLI, but the API cannot carry severity) |

Not needed in cli-api (keep out): the mutation request/result types, version management /
history/versioning (`EsmEditingSession`, `EsmModelCompare` and git integration are owned by ESM/model-cli), the valid-set function for `--schema` (CLI-side, uses ESM types), generation events.

## Steps

1. Read the five API files and all five `*FqnResolverImpl` / `*ValidatorImpl` classes; confirm
   A1–A4 (write a failing test for A2 first: resolve nothing, call `getFqnCollection()`, expect
   all elements).
2. Write the OpenSpec change (proposal with `## Discipline Skills: doubt-driven-review` (public
   API), design with alternatives, one spec per need with scenarios, tasks).
   **Stop and ask for approval.**
3. Implement in `judo-cli-api` with unit tests (small EMF test model built from `EcorePackage`,
   no JUDO metamodel dependency). `mvn test`.
4. `mvn install` locally; give the new version for the downstream bumps.

## Downstream (list in the proposal's Impact; do NOT implement here)

Release order: **judo-cli-api** → each `judo-meta-*` bumps `judo-cli-api-version` and overrides
`invalidate()` (drop ESM's static `invalidateCurrentCache`/`currentInstance` later) and, where
useful, `getSimpleName` / `check` (ESM + UI first: they carry EVL critiques) → **judo-model-cli**
bumps all and uses `invalidate()`, `findCandidates`, `check`. Thanks to default methods, each
model module can follow at its own pace.

## Done when

- Change validated (`openspec validate extend-cli-api`), approved, implemented, tests green.
- No new runtime dependency; all existing public signatures unchanged (`git diff` shows only
  additions plus the A2 bug fix).
- `AGENTS.md`/`llms.txt` rows updated for changed files. Do not commit; report a summary.

## Open questions to raise in the proposal

- A3: is "simple name = last FQN segment" right for every model, or must each impl override?
- A4: should `check` replace `validate` long-term (deprecate), or stay alongside?
- A1: should `invalidate()` also be triggered automatically by an EMF adapter on the
  ResourceSet, instead of the caller's job? (ESM D8 chose caller's job; keep unless there is a reason.)
