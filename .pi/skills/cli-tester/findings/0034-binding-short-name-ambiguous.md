# 0034 — Short-name `binding` is ambiguous across entities

**Status: closed (2026-10-27).** A short-name `binding` now resolves among the mapped entity's own and inherited features first (`ApiMigrationRegressionTest.bindingByShortNameResolvesInTheMappedEntity`).

Source: model-reconstruction (DebateTest, 2nd run), 2026-10-27. 7 operations.

## What happens

`create -t Operation -n voteUp --ns DebateTest::ProTO -s operationType=MAPPED -s binding=voteUp` failed with `error 'voteUp' is ambiguous` / `valid DebateTest::Pro.voteUp · DebateTest::Con.voteUp`, although ProTO is mapped to Pro. The Designer offers only the mapped entity's features.
