# 0002 — `transform` transforms the on-disk ESM, not the in-memory dirty state

- **Date:** 2026-09-15
- **Outcome:** `misleading`
- **Severity:** high — the documented validation gate silently validates the *pre-mutation* model
- **Status:** open (documentation corrected; CLI behaviour unchanged)

## What was tried

The workflow documented in `.pi/skills/judo-model-cli-mutations/mutations.md`:

> **IMPORTANT**: Only save after validating with transform → discard --derived → query!

Applied to a single-attribute mutation — flipping `customImplementation` from `false` to `true`
on `rackinspect::services::fault_registry_services::FaultRegistryPanel.createFaultRegistry`
(ESM id `_gp25-o1qEfCxionaIOVwYw`):

```bash
.pi/bin/judo-cli graphql 'mutation {
  update(fqn: "rackinspect::services::fault_registry_services::FaultRegistryPanel.createFaultRegistry",
         input: { operation: { customImplementation: true } }) { success message }
}'
# → success: true, "Updated 1 attribute(s)"

.pi/bin/judo-cli transform --load     # the documented validation gate
.pi/bin/judo-cli save
```

## What was expected

`transform` runs the ESM→PSM→ASM pipeline over the **mutated** model, so a mutation that breaks
EVL is caught *before* `save` writes it to disk. That is the entire point of ordering the gate
before the write.

## What happened

`transform` emitted derived models built from the **unmutated on-disk ESM**. The flag was still
`false` in the resulting ASM:

```
# after mutation, before save — cli-generated/rackinspect-asm.model
(psm/(esm/_gp25-o1qEfCxionaIOVwYw)/InstanceTransferOperation)/.../CustomImplementation
  value="false"      ← the mutation is absent
```

The in-memory model, queried at the same moment, correctly reported `true`:

```bash
.pi/bin/judo-cli graphql '{ esm { operations(where: {name: {eq: "createFaultRegistry"}}, limit: 10)
  { items { fqn customImplementation } } } }'
# → FaultRegistryPanel.createFaultRegistry : true
```

Re-running the *identical* `transform --load` after `save` produced `value="true"`. The only
event between the two runs was `save`. That isolates the cause: **`transform` reads the file,
`graphql` reads memory.**

Both runs exited `0`. The stale run is indistinguishable from a passing validation by exit code,
by log output, or by anything short of diffing the emitted ASM.

## Why it matters

The failure mode is silent and inverted:

- A mutation that **would** break EVL passes the gate (the gate never saw it) and gets saved.
- The operator reads "transform exit=0" as "the mutation is valid". It means "the *previous*
  model is valid".
- On a clean tree the two models are identical, so the gate appears to work — it only diverges
  in exactly the case it exists to catch.

The documented `--derived --force` reset step does not help; it resets derived models, not the
ESM, so it cannot surface the discrepancy either.

## Working procedure

Until the CLI changes, invert the order and verify against the artifact, not the exit code:

1. `graphql` mutation
2. `save` — the mutation must reach disk before it can be transformed
3. `transform --load`
4. **Diff the emitted ASM against the last official build** and confirm the blast radius matches
   the intended change:

```bash
diff application/model/target/generated-resources/model/rackinspect-asm.model \
     application/model/target/cli-generated/rackinspect-asm.model | grep -c '^[<>]'
```

For the flip above this was 6 lines: the version stamp (always differs) plus two
`false`→`true` pairs, both tracing to the same ESM id — the `InstanceOperation` (bound) and
`InstanceTransferOperation` (transfer) projections of that one operation.

5. If the diff is wrong, revert the ESM from git and retry. `discard --force` cannot help after
   a `save`.

The cost of the inversion is that a bad mutation lands on disk before it is caught. That is
recoverable via git; a silently-unvalidated save is not detectable at all.

## judo-cli improvement suggestion

Either:

- **Preferred** — have `transform` operate on the in-memory ESM when the model is dirty, matching
  what `graphql` queries return and what the documentation promises; or
- **Minimum** — have `transform` refuse to run, or emit a loud warning, when a `.model.dirty`
  file exists, naming the mutations it is about to ignore.

Silently transforming a different model than the one the operator just mutated — and exiting `0`
— is the worst of the three options.
