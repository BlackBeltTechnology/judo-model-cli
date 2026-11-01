# 0036 — A field enabled by an earlier field of the same command is rejected

**Status: closed (2026-10-27).** Fields are validated and written in command order; any failure rolls the step back (`WriteReportingTest.dependentFieldsInOneCommand`).

Source: model-reconstruction (SimpleOrderManagement), 2026-10-27. 4 commands.

## What happens

`create -t Access … --set accessType=DERIVED --set getterExpression=…` → `error getterExpression: read-only on Access in its current state`; `create -t ActorType … --set principal=… --set realm=…` → `error realm: does not apply to this ActorType (applies when not anonymous)`. Every field was checked against the state before the command.
