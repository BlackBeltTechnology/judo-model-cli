---
name: model-reconstruction
description: Rebuild a Designer-made ESM .model through the JUDO Model CLI alone and validate the result against the original. Tools seed an empty start model, describe the reference as a readable element tree, and compare the rebuilt model with the reference (score + differences). Use on "reconstruct this model", "can the CLI rebuild this model", "reconstruction test".
---

# Model reconstruction

Goal: rebuild a reference model from an empty start model using ONLY CLI commands, then compare.
Every remaining difference is either a CLI defect (write a finding) or something the CLI cannot
express yet (note it).

## Step 0: ask for the reference

Ask the user for the reference: an ESM `.model` file, or a path to one. Do not pick a model yourself.
Recommend a model saved by a current Designer version. Very old models carry legacy values that
today's Designer no longer produces.

## Tools

`recon.sh` in this skill's directory. It needs the CLI standalone jar (build it as the `judo-cli`
skill describes).

| Call | Does |
|---|---|
| `recon.sh seed <ref> <work>/model.model` | Empty start model: reference root attributes only |
| `recon.sh describe <ref> [<scope>...]` | Readable tree of what to build; scope = canonical path prefix, e.g. `/elements[entities]` |
| `recon.sh compare <ref> <work>/model.model [--scope p]... [--limit N]` | `score matched= missing= extra= changed= of=` + diff lines (`--limit 0` = all); exit 0 = identical |

Canonical paths look like `/elements[entities]/elements[Order]/attributes[total]`. Keys are
`<path>|<feature>`. References are compared as paths, and list order as `<feature>.order`.
xmi:ids are ignored.

## Automated rebuild (large models)

For a large model, let the planner do the waves instead of hand-written commands:
`python3 rebuild.py <ref> <work>/model.model <work>/run [--waves 25]`. Every wave plans the commands
that turn the current model into the reference (`recon.sh plan`), runs them through the CLI, saves and
compares; it stops when nothing is left or a wave repeats. Read `<work>/run/calls.jsonl` for every
failed command (`exit != 0`) and `diff.txt` for what is left; classify each into cli-defect /
not-expressible / reference leftover. Example run: `cli-tester/results/rackinspect-reconstruction.md`.

## Procedure

1. Pick a scratch work dir `<work>`, then run `recon.sh seed <ref> <work>/model.model`.
2. Run `recon.sh describe <ref> > <work>/reference.txt` and read it part by part
   (types → entities → services/TOs → actors/UI).
3. Build each part with CLI commands on `<work>/model.model` (`-m <work>/model.model`).
   Learn commands from `--help`, `--schema` and error fix lines. Never edit or copy a model
   file by hand. Read the reference only through `describe`. Run `save` after each part.
4. After each part, run `recon.sh compare <ref> <work>/model.model --scope <part prefix> --limit 50`.
   Fix what the CLI can fix, then move on.
5. At the end: `save`, `server stop`, then the full `recon.sh compare <ref> <work>/model.model --limit 0 > <work>/diff.txt`.
6. Write `<work>/report.md`:
   - the final score line;
   - the remaining differences and any workarounds, grouped by cause, each with its count, one
     example key, and a verdict:
     - `cli-defect`: the CLI accepts a step but stores something else, or refuses a valid build
       step. Cite the command and its message.
     - `not-expressible`: no CLI way was found.
