# models — Designer-made test fixtures (copied from judo-tatami-tests/models, ff4479cd)

Each directory is a Designer project: `model/<Name>.model` + `representations.aird`. Do not edit; tests copy them. Northwind is deprecated and not used.

| File | Purpose |
|------|---------|
| `DebateTest/` | Entities Debate/Argument/Pro/Con (Pro, Con extend Argument), mapped TOs ProTO/ConTO/DebateTO with view/form/table pages and TabularReferenceFields, operations with input, Actor; aird with Structure diagram nodes. Fixture of `ApiMigrationRegressionTest`, `ContractFreezeTest`, `EsmApiParityTest`, `AirdMerge*Test`. See change: esm-authoring-api-migration. |
| `OperationParametersTest/` | Many operations/parameters and tables (71 TabularReferenceFields). Second `EsmApiParityTest` model. See change: esm-authoring-api-migration. |
