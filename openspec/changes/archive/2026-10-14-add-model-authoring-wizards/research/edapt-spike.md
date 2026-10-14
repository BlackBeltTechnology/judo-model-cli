# Spike: Eclipse Edapt for CLI model version management (rackinspect)

Date: 2026-10-12. Question: can Edapt record CLI edits on a real ESM model, persist them as a
history for commits, and undo a failed command (so ChangeRecorder can be dropped)?

## Setup

- Model: copy of `/Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model`
  (2.8 MB, 11,175 elements) at `/tmp/edapt-spike/rack.model`.
- ESM: `judo-meta-esm/model/target/hu.blackbelt.judo.meta.esm.model-1.2.0-SNAPSHOT.jar`
  (with the `extend-esm-utils` helpers), plus the CLI standalone jar for EMF/Epsilon.
- Edapt 1.5.0.202201311430 (last release, 2022-05-20), from the p2 site
  `https://download.eclipse.org/edapt/releases/15x/150/plugins/` (not on Maven Central).
  Needed jars: `org.eclipse.emf.edapt.history`, `.common`, `.declaration` (≈590 KB);
  without `declaration` → `NoClassDefFoundError: DeclarationPackage`. `migration` not needed.
- Plain JVM, no OSGi: works (no Platform/activator errors).
- Recorder: `org.eclipse.emf.edapt.history.recorder.ChangeRecorder(List.of(model))`, one per CLI
  command, `endRecording()`, `getChanges()` → `CompositeChange` added to a `Release` of a `History`.
- Code: `research/edapt-spike/Spike.java`; output `research/edapt-spike/run2.log`.

## Results

| # | Test | Result |
|---|---|---|
| T1 | Load rackinspect.model | 281 ms cold, **96–99 ms warm** (38–39 ms later in the run) |
| T2 | Recorder per command | attach 2–7 ms, `getChanges` <1 ms; recording overhead negligible |
| T3 | `createEntity` + `createAttribute` | ✅ `Create=2` (+8 initializer values); auto-created children captured |
| T3 | `createMappedTransferObject` | ✅ `Create=2, Set=13`: TO, Mapping.target, bindings, page renames all captured |
| T4 | `move SpikeEntity 0` (reorder) | ❌ **0 changes recorded.** `ChangeRecorder.handleMove(...) { // ignore }` (ChangeRecorder.java:230). Reorders are invisible in the history. |
| T6 | `relocate` to another package | ✅ `Move=1` |
| T6 | `delete --cascade Brand` (7 referrers) | ✅ `Delete=8, Set=35`; inbound cleanup captured. Deleted subtree is **moved into** the `Delete` change (containment), so the history holds it. |
| T7 | Persist history (`rack.history`, XMI) next to the saved model; reload both in a fresh ResourceSet | ✅ 1 release, 5 commands, **175 cross-references to model elements, 0 unresolved** (hrefs by `xmi:id`). 23 KB for 5 commands. |
| T5 | Failing command (create, then `addSuperType` cycle throws) → undo by inverse-applying recorded changes | ✅ byte-identical (only `Create`s to reverse) |
| T8 | `delete --cascade Address` (38 referrers), then failure → undo from recorded changes | ❌ **not restorable.** Order lost (Address re-added at end: `Add/Remove/Create/Delete` have **no index** in the history metamodel) **and content lost**: 29 lines missing after undo (3 `Mapping`s targeting Address, bindings, relation targets). |
| T9 | Reorder then failure → undo | ❌ nothing recorded, so nothing to undo (content equal, order wrong) |
| — | Reload instead of undo | **38–100 ms** warm for rackinspect: exact by construction |

Edapt's own `EcoreBackwardReconstructor` only rebuilds **metamodels** (`EPackage` extents into a
folder); it has no in-place undo for instance models.

## Commit message from recorded changes

Works, needs filtering. Example (`createMappedTransferObject`):

```
create -t TransferObjectType --set mapping=SpikeEntity
created TransferObjectType entities::SpikeEntity_2
changed entities::SpikeEntity_2::Mapping.target
created DataMember entities::SpikeEntity_2::spikeName
changed entities::SpikeEntity_2::SpikeEntity_2_View_Edit.name   (auto renames: noise)
```

For deletes, children of the deleted element appear as separate `Delete`s whose container path is
now inside the history (`CompositeChange::Delete::Brand`): collapse them under the top deleted
element.

## Conclusions

1. **History + commits: Edapt works** for create, set, add/remove, relocate and delete on a real
   ESM model, standalone, persisted next to the model with resolvable references. Recording costs
   a few ms per command.
2. **Reorders are not recorded** (`handleMove` ignored, no list indices). `move` and any order
   change by EsmUtils (e.g. `sortClassFeatures`) are missing from the history. Fixing that means
   patching Edapt, which is EOL (a fork), or recording `move` outside Edapt.
3. **Edapt cannot undo a failed command.** Use **reload of the last good state** instead
   (≈40–100 ms on rackinspect, warm): requires the `.model.dirty` overlay to be written after each
   successful command (model+history save took 26 ms). This replaces ChangeRecorder for rollback
   and also gives `--dry-run` (run, report, reload).
4. **Packaging:** 3 Edapt jars from p2 (no Maven Central), EPL-2.0, last release 2022. They must be
   vendored or republished to the JUDO Maven repository.

## Follow-up: EMF Transaction for multi-step commands (`Spike2.java`, `run-tx.log`)

Setup: `TransactionalEditingDomain.Factory.INSTANCE.createEditingDomain(esm.getResourceSet())`,
each CLI command = one `RecordingCommand` on the `TransactionalCommandStack`, Edapt
`ChangeRecorder` started and stopped **inside** the command. On a failure the command keeps the
original exception and throws `OperationCanceledException`, which rolls the transaction back.
EMF Transaction 1.10.0 (EPL-2.0, not on Maven Central, taken from the Designer's p2 cache in `~/.m2`).

| # | Test | Result |
|---|---|---|
| X1 | Change outside a transaction | rejected: `IllegalStateException: Cannot modify resource set without a write transaction` (guard against unwrapped edits) |
| X2 | create, then `addSuperType` cycle throws (multi-step) | ✅ rolled back, **byte-identical**, 24 ms; no history entry; nothing on undo stack |
| X3 | `delete --cascade Address` (38 referrers, 155 changes), then failure | ✅ rolled back, **byte-identical** (the case Edapt-undo failed), 467 ms |
| X4 | reorder (`move`), then failure | ✅ rolled back, **byte-identical** (the case Edapt could not see) |
| X5 | successful `delete --cascade Brand`, then `commandStack.undo()` / `redo()` | ✅ undo 0 ms, **byte-identical**; redo 0 ms re-applies (`--dry-run` = execute + undo) |
| X6 | successful `createMappedTransferObject` | ✅ committed; Edapt recorded 21 changes for the history |

Notes:
- Rolling back by throwing a plain exception from `doExecute` also works, but EMF Transaction then
  fails to build its own message (`MissingResourceException: _UI_IgnoreException_exception`,
  missing `plugin.properties` outside OSGi) and the original exception is lost. Catch the
  exception inside the command, keep it, and throw `OperationCanceledException` instead.
- Load + domain creation: 246 ms + 29 ms (once per session).
- Classpath outside OSGi needs (from `~/.m2/repository/p2/osgi/bundle/`, ≈3.4 MB):
  `emf.transaction`, `emf.workspace`, `emf.edit`, `emf.validation`, `core.commands`,
  `core.runtime`, `core.jobs`, `core.contenttype`, `equinox.common`, `equinox.registry`,
  `equinox.preferences`, `osgi` (`ModelValidationService` is loaded at commit). Full list:
  `research/edapt-spike/classpath-tx.txt`.

### Side finding: `EsmUtils.delete` leaves dangling references (`Spike3.java`)

`delete --cascade Address` leaves **6** `OneWayRelationMember.binding` references pointing at
deleted relations (`facility`, `addresses`, `billingAddress`, `headquarters`, `site`, …). Same
count in all four modes (plain, Edapt, transaction, transaction+Edapt), so it is an `EsmUtils.delete`
bug, not caused by recording. Saving the model then fails with `DanglingHREFException`. Brand
(7 referrers) is clean. This contradicts the `extend-esm-utils` spec "Delete without dangling
references"; needs a fix and a test in judo-meta-esm.

### Revised verdict

- **Multi-step atomicity, failed commands, `--dry-run`: EMF Transaction.** Exact rollback in every
  case, including the cascade delete and reorders that Edapt cannot undo. No reload needed.
- **History and commit messages: Edapt**, recorded inside the same transaction; a rolled-back
  command leaves no history entry.
- **Reorders** still missing from the Edapt history (they are rolled back correctly, just not
  recorded).

## Recommended design for the CLI (superseded by the transaction follow-up above)

- Each successful command: Edapt `ChangeRecorder` → `CompositeChange` with a generated message →
  appended to the session release; overlay saved.
- Failed command or `--dry-run`: reload the last saved overlay (no ChangeRecorder).
- `move` (and any reorder): record a CLI-side note in the change description, since Edapt does not.
- `save`/commit: write model + `.history`, then commit with the session's messages (git via JGit,
  if wanted).
