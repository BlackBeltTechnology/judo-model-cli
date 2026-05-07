## 1. Shared derivation-aware helper

- [x] 1.1 Add `hu.blackbelt.judo.cli.util.DerivedAttributes` in `judo-model-cli` with two static methods: `findGetterOverride(EClass cls, EAttribute attr)` returning `Optional<EOperation>`, and `readEffective(EObject obj, EAttribute attr)` returning the EOperation result when an override is found, otherwise `eGet(attr)`.
- [x] 1.2 Implement override detection: scan `cls.getEAllOperations()`, match a no-arg, non-void operation whose name equals either the attribute's name or `"get" + capitalize(attr.getName())`, and whose return type is assignment-compatible with the attribute's type.
- [x] 1.3 Add an internal cache keyed on `(EClass, attrName)` so each EClass is scanned only once.
- [x] 1.4 Add unit tests covering: (a) DataColumn `name` resolves to the EOperation override, (b) plain EAttribute without override falls back to `eGet`, (c) parametrised `EOperation` with the same name is NOT treated as a getter override, (d) cache returns the same instance on repeated lookups.

## 2. CrossModelSchema integration

- [x] 2.1 In `CrossModelSchema.addAttributeField(...)`, replace the inline `eObject.eGet(attr)` call inside the registered DataFetcher with `DerivedAttributes.readEffective(ctx.eObject(), attr)`.
- [x] 2.2 In `CrossModelSchema.createElementRecord(...)`, replace the `getAttributeValue(obj, "name")` call with `DerivedAttributes.readEffective(obj, nameAttr)` where `nameAttr` is resolved from the EClass; preserve the same enum-to-string handling already in place for record fields.
- [x] 2.3 Verify with a manual GraphQL query against the rackinspect ESM that `{ datacolumns { items { name fqn } } }` returns non-blank, distinct values for `name` and `fqn`. **Verified**: 1196 / 1196 unique FQNs (zero duplicates); `name` populated from genmodel-derived getter (e.g. `name="code"`, `fqn="rackinspect::entities::Currency::Currency_Table::code"`). Logs in `tmp/verify/05-datacolumns-after.log` and `tmp/verify/06-datacolumns-fqn-all.log`.

## 3. EsmMutations integration

- [x] 3.1 In `EsmMutations.buildTypeSpecificInput(...)`, skip an EAttribute when `DerivedAttributes.findGetterOverride(eClass, attr).isPresent()` so derived-name attributes never appear in `<Type>CreateInput`.
- [x] 3.2 In `EsmMutations.setAttributes(...)`, before calling `eObject.eSet(...)` for an attribute, check `DerivedAttributes.findGetterOverride(...)`; if present, log at DEBUG level and continue without mutating, so writes to derived-name fields are silent no-ops.
- [x] 3.3 Confirm via introspection that `__type(name: "DataColumnCreateInput") { inputFields { name } }` no longer lists `name` while still listing `dataFeature`, `label`, `iconName`, `visible`, `sort`, `sortPrecedence`, `width`, `formatValue`, `container`, and `containment`. **Verified**: introspection of `DataColumnCreateInput` lists 14 fields including `container!` (NonNull String), `containment`, `dataFeature`, `label`, `iconName`, `visible`, `sort`, `sortPrecedence`, `width`, `formatValue`, `customImplementation`, `subTheme`, `documentation`, `appliedAnnotations` — NO `name` field. Log in `tmp/verify/13-datacolumn-input.log`.

## 4. EsmFqnResolverImpl FQN computation

- [x] 4.1 In `EsmFqnResolverImpl.computeFqn(...)`, add a new branch that fires when the EObject's EClass declares a `getName` EOperation override (detection inlined in the resolver to avoid a cross-module dependency on `judo-model-cli`'s `DerivedAttributes`).
- [x] 4.2 ~~Use `<containerFqn>/<containmentFeatureName>[<derivedName>]`.~~ **Revised after verification on rackinspect**: 11% of DataColumn FQNs still collided because the bracketed form left the *container* FQN to the broken generic fallback. The resolver now follows the **judo-ng `parent::name` convention** that `judo-meta-ui`'s `NamedElement.getFQName()` and `judo-tatami-esm2ui`'s ETL `fqName()` operation already use: replace the generic fallback with `parentFqn + "::" + effectiveName` recursively, where `effectiveName` invokes the `getName` EOperation when present and falls back to the stored `name` EAttribute. Recursion bottoms out at a `NamespaceElement`. The bracketed form (`/columns[…]`, `/faults[…]`) stays only for the pre-existing slot-disambiguating cases (Parameter, MeasureDefinitionTerm, Inherited*).
- [x] 4.3 Ensure the resolver still supports lookup in both directions: `resolve("<parentFqn>::<name>")` returns the same EObject that produced the FQN, and `getFqn(eObject)` round-trips. `FqnCache` is unchanged — it uses `computeFqn` for both directions and round-trips automatically when `computeFqn` is deterministic.
- [x] 4.4 ~~Add a unit test in judo-meta-esm.~~ **Skipped by decision.** The judo-meta-esm `model-test` module has no existing tests for the `cli/*` package (FqnResolver / FqnCache); adding one only for this change would introduce a new test pattern there. End-to-end coverage of the resolver behaviour is provided by the cli-tester scenarios in tasks 5.x.

## 5. End-to-end verification with cli-tester

- [x] 5.1 Cli-tester scenario `datacolumn-crud-roundtrip` added as **Test 560** in `.claude/skills/cli-tester/tests/500-model-mutations.md` (covers introspection, create with no `name`, resolve round-trip, label update, rebind via `dataFeature` change, delete).
- [x] 5.2 Cli-tester scenario `datafilter-crud-roundtrip` added as **Test 561** in the same file (verifies `<feature>Filter` derived name and resolve round-trip).
- [x] 5.3 Cli-tester scenario `operationform-crud-roundtrip` added as **Test 562** (verifies `operation`-derived name fallback when stored name is blank).
- [x] 5.4 Regression scenario `datacolumn-fqn-uniqueness` added as **Test 563** (asserts every DataColumn has a unique fqn; rackinspect baseline 1196/1196 verified in `tmp/verify/06-datacolumns-fqn-all.log`).

## 6. Documentation

- [x] 6.1 Update the `cross-model-schema` capability spec (post-archive) to mention derived-getter-aware fetchers as part of the architecture description. **Already in place**: the change's spec delta at `openspec/changes/fix-derived-name-fqn-resolution/specs/cross-model-schema/spec.md` adds the `Derived-getter-aware attribute fetchers` and `Element record uses derived getters consistently` requirements; these merge into the main spec at archive time.
- [x] 6.2 Update the `graphql-mutations` capability spec (post-archive) to document that derived-name attributes are absent from `<Type>CreateInput` and silently no-op on `update`. **Already in place**: the change's spec delta at `openspec/changes/fix-derived-name-fqn-resolution/specs/graphql-mutations/spec.md` adds `CreateInput excludes derived-name attributes`, `Update mutation silently skips derived-name attributes`, `Rebinding via update returns new derived FQN`, etc. — these merge into the main spec at archive time.
- [x] 6.3 Add a short note in the project README under "GraphQL schema" describing the FQN format for contained, derived-name elements with a worked example. **Done**: new `### GraphQL Schema: FQN Format` section in `README.md` between Model Mutations and Transformations, with the recursive `parent::name` rule explained, an ASCII layered example, and a `create` + `update` (rebind) GraphQL transcript.
