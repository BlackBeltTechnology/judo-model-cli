# 0025 — Extra inherited reference and empty expressions on access-point members

**Status: ignored.** The northwind reference is too old to judge the CLI by: it predates the 2020 creator defaults (judo-meta-esm 0992cb3b, a87b64e4), and `filter=""` came from hand edits that no creator has ever made. Modern Designer models (judo-tatami-tests) do not show it.

Source: reconstruction-test (northwind), northwind: 3 members.

## What happens

Members created on access-point TOs (AuthExternalAP/AuthInternalAP email, AdminAP email via mapping) get an `inherited` reference and empty getter/default expressions the reference does not have.

## Repro

- `create -t DataMember --ns northwind::AuthExternalAP -n email ...` -> extra `/attributes[email]/inherited`, `getterExpression=`, `defaultExpression=`

## Expected / fix direction

Check against the current Designer: if EsmUtils creates them for access points too, the reference is legacy (volatile/ledger with reason); else fix the creator.
