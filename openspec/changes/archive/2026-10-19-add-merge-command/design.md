## Context

See proposal.md (Why). Current state:
- The daemon holds one ESM `ResourceSet` and one `EsmEditingSession` (`EsmTransaction`). Every
  edit is one `execute(comment, work)` step (DECISIONS [51]). Unsaved state is persisted as the
  overlay (`.dirty`, `.base`, `.intent`).
- The CLI uses `EsmModelCompare.diff/summarize` only, for edit results (`EsmTransaction`) and for
  `status`/`save` (`ModelChanges.sinceSaved`).
- `EsmModelCompare.merge(base, mine, theirs)` (judo-meta-esm, branch `feature/JNG-6380_cli_guidance`)
  matches by `xmi:id` using `UseIdentifiers.ONLY`, copies the non-conflicting RIGHT diffs into
  `mine` with `BatchMerger.copyAllRightToLeft`, and returns `MergeResult(int, List<String>)`.
  The conflict strings are summaries and cannot generate fix commands.
- DECISIONS [52]: the CLI never runs git. The merge driver was removed as git integration.

## Goals / Non-Goals

**Goals:**
- Merge model copies with one CLI command, without git, inside the existing unsaved-state model.
- Make every conflict resolvable with existing flat CLI commands. Fix lines are commands, not prose.

**Non-Goals:**
- No git merge driver, no `git merge-base` lookup. The caller passes `--base`.
- No parallel edits on one session: that stays unsupported (DECISIONS [53]).
- No persistent conflict state or "resolved" markers. Conflicts are recomputed on every run.
- No merge for derived models (PSM/ASM/RDBMS/UI); they are regenerated from the merged ESM.

## Decisions

**D1. `mine` is the live session model, `base` and `theirs` are files.** Merge into the
in-memory resource so unsaved edits take part and the result is a normal unsaved step.
Rejected alternative: a file-to-file merge (`merge A B --base M --out X`), which bypasses the
session, the overlay, `status` and `save`, and needs a reload.

**D2. One editing step.** The merge runs in `EsmEditingSession.execute("merge <theirs>", ...)`.
Undo, `--dry-run` (execute + undo) and intent all reuse the edit path. The result lines
come from the same pre/post `EsmModelCompare.diff` as other edits.

**D3. Structured conflicts in judo-meta-esm, not in the CLI.** Extend `MergeResult` with
`List<MergeConflict> details`, where `MergeConflict(kind, element, feature, baseValue, mineValue,
theirsValue, summary)` maps `Conflict`/`Diff` to element + feature. `MergeConflict` holds the
`EObject`s (or `xmi:id` + FQN), and the CLI renders values and FQNs. Also add
`merge(base, mine, theirs, Prefer)`: with `THEIRS`, the conflicting RIGHT diffs are merged too.
Rejected alternative: re-running EMF Compare in the CLI, which duplicates the matcher and goes
against [51] (the CLI implements no compare/merge logic).

**D4. Fix commands come from conflict kind + feature** (in `ModelMerge`). *Revised while
implementing:* every conflict gets `merge <theirs> --base <base> --take <key>` as its exact
resolution (keys `<xmi:id>[.<feature>]`, `add:<xmi:id>`). It works for every kind and keeps
`xmi:id`s, so the planned `create`-line recreation for delete-change was dropped (fragile, loses
ids). Flat commands are printed first where they resolve the conflict alone:
- change-change attribute: `update <fqn> --set <f>=<theirs>`; keep mine: nothing to do.
- change-change single reference: `update <fqn> --set <f>=<theirsTargetFqn>`; multi-valued:
  `--add/--remove` lines; containment move: `relocate <fqn> --to <theirsParent>`; reorder:
  `move <fqn> --index <i>`.
- delete-change (mine deleted): take theirs = only the `--take` line. It restores the element, its
  subtree and the references mine's delete had cleaned up (`deleteCleanups`).
- change-delete (theirs deleted): take theirs = `delete <fqn> [--cascade]`.
- add-add (same name, same parent, different `xmi:id`): keep mine = `delete <incomingFqn>`; take
  theirs = `delete <mineFqn>` then `update <incoming> --set name=<name>`. Before the commands run,
  the incoming element is created as `<name>_theirs` so the step stays valid.
- validation: only findings new after the merge (multiset diff of quick ESM EVL before/after);
  the finding plus `fix inspect: validate --skip esm2ui,transform`. EVL findings carry no
  element/feature to derive a resolving command from.
- Values are rendered the way `update --set` parses them (enum literal, FQN, quoted string),
  so every command can be copied as is.

**D5. Exit codes.** 0 = merged, no open conflicts; 4 = merged, conflicts reported (new code,
because 1 is a refusal and 2 a rejection, and both mean nothing changed); 2 = bad input; 1 = refusal.

**D6. Same-model guard.** Compare the root `Model` `xmi:id` of base/theirs/mine. Copies share it,
unrelated models do not. Cheap and avoids nonsense merges.

**D7. DECISIONS [53].** "Parallel editing = copies + `merge`; one session = one writer."
Supersedes the merge-driver removal in [52] only for the merge function: no git still holds.

**D8. Findings from implementing (judo-meta-esm `EsmModelCompare`).**
- *Implicit delete conflicts:* EMF Compare treats "deleted vs. changed to the default value" as
  compatible and raises no conflict. Then theirs' edit was silently dropped, or theirs' delete
  silently merged over mine's change. `addImplicitDeleteConflicts` groups every containment delete
  with the other side's non-conflicting edits inside the deleted subtree (only where the element
  still exists on the editing side, so a delete on both sides is no conflict).
- *Shared changes:* diffs in PSEUDO conflicts (both sides did the same) are not merged or counted,
  so a repeated merge reports `merged 0`.
- *Revert order:* when theirs wins, containment deletes are reverted first, so theirs' feature
  changes land on the restored element.
- API: `MergeConflict`, `MergeConflictKind`, `MergeResult.details()`, `Prefer`,
  `merge(base, mine, theirs, Predicate<MergeConflict>)`.

## Risks / Trade-offs

- [EMF Compare reports a conflict as several diffs (e.g. containment + attribute)] → group by
  `Conflict`, render one block per conflict, keep the summary line as the fallback.
- [Recreated elements lose their `xmi:id` (delete-change take theirs)] → stated in the fix line;
  `--prefer theirs` keeps it because it merges the original diff.
- [add-add has no EMF REAL conflict, only an invalid name clash] → detected after the merge by a
  name-uniqueness check per container, reported as `add-add`.
- [Large models: three loaded resources] → base/theirs are loaded only for the command and
  unloaded afterwards. Measure on demo (~5k ESM elements) and report the timing in the tests.
- [Keep-mine conflicts reappear on a re-merge with the same base] → documented. After `save`,
  the merged file becomes the next base for that pair.

## Migration Plan

Additive command. Ship judo-meta-esm first (SNAPSHOT), then the CLI with
`-Djudo-meta-esm-version=1.2.0-SNAPSHOT`. Rollback = drop the command; no data format changes.
