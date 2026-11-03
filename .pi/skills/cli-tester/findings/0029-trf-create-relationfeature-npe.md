# 0029 — `create -t TabularReferenceField -s relationFeature=` throws NPE

**Status: closed (2026-10-27).** `create` of TabularReferenceField / DataField / DataColumn / DataFilter with its feature field goes through `placeFeature` (`ApiMigrationRegressionTest`).

Source: model-reconstruction (DebateTest, judo-tatami-tests), 2026-10-27.

## What happens

`create -t TabularReferenceField -n cons --ns DebateTest::ProTO::TransferObject_View::group -s relationFeature=cons`
fails with `error Create failed: Cannot invoke "...RelationFeatureReference.getMember()" because the return value of "...TabularReferenceFieldImpl.getRelationFeature()" is null`. That is a raw NPE with no fix line.

## Expected / fix direction

The create should work, because the Designer places it through `EsmUtils.placeFeature`: esm-authoring-api-migration task 5.1. Until then the error must name the working route. Workaround: `update <container> --add feature --feature cons`.
