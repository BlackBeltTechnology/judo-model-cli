# 0026 — Entity members get a self-binding and empty expressions

**Status: ignored.** The northwind reference is too old to judge the CLI by: it predates the 2020 creator defaults (judo-meta-esm 0992cb3b, a87b64e4), and `filter=""` came from hand edits that no creator has ever made. Modern Designer models (judo-tatami-tests) do not show it.

Source: reconstruction-test (northwind), northwind: 74 entity members.

## What happens

Every entity attribute/relation created through the CLI (EsmUtils.createAttribute / createRelation) gets `binding` = itself and empty `defaultExpression`/`getterExpression`/`rangeExpression`; the reference (built by an older Designer) has neither.

## Repro

- `create -t DataMember --ns northwind::entities::Address -n address ...` -> extra `binding=/.../attributes[address]`, `getterExpression=`, `defaultExpression=`

## Expected / fix direction

Decide with judo-meta-esm whether the current Designer produces the same (then re-save the reference with the current Designer, or list `binding` / empty expressions as legacy) or the creator must not set them.
