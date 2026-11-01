# 0021 — Self-mapping `filter=""` cannot be reproduced

**Status: ignored.** The northwind reference is too old to judge the CLI by: it predates the 2020 creator defaults (judo-meta-esm 0992cb3b, a87b64e4), and `filter=""` came from hand edits that no creator has ever made. Modern Designer models (judo-tatami-tests) do not show it.

Source: reconstruction-test (northwind), northwind: 22 entities + 5 TOs.

## What happens

The reference's entity self-mappings and TO mappings carry `filter=""`. `create -t EntityType` / `--set mapping=` leave it unset and the Mapping has no FQN to update.

## Repro

- 27 lines `<entity or TO>/mapping|filter reference=` (empty string)
