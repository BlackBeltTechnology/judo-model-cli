# 0001 — Every documented CLI example named another project's model file

- **Date:** 2026-09-08
- **Outcome:** `misleading`
- **Severity:** high — every copy-pasteable CLI example in the canonical reference was unusable
- **Status:** fixed

## What was tried

Reading `.pi/skills/judo-model-cli/SKILL.md` to find the correct model-CLI invocation for this
project, per the root `AGENTS.md` rule "Model Changes Go Through the CLI".

## What was expected

Examples referencing this project's model, `model/rackinspect.model`.

## What happened

Every example referenced **`model/compsychletter.model`** — a model file from an unrelated JUDO
project. That file does not exist in this repo:

```
$ ls model/*.model
model/rackinspect.model

$ ls model/compsychletter.model
ls: model/compsychletter.model: No such file or directory
```

An agent following the documentation literally gets a load failure. An agent that "helpfully"
substitutes a path is guessing at the one input the whole CLI depends on.

## Scale

**413 occurrences across 41 files** in `.pi/skills/`. Worst offenders:

| File | Occurrences |
|---|---:|
| `judo-model-cli-mutations/mutations.md` | 79 |
| `judo-deployment-docs/schema-evolution.md` | 37 |
| `judo-model-cli/tracing.md` | 36 |
| `judo-deployment-docs/application-config.md` | 33 |
| `judo-model-docs/model-development.md` | 22 |
| `judo-backend-docs/interceptors.md` | 19 |
| `judo-frontend-docs/SKILL.md` | 16 |
| *(34 further files)* | 171 |

Authoritative values, for the record:

```
judo.properties:  app_name=rackinspect
model file:       model/rackinspect.model
java package:     hu.blackbelt.rackinspect
```

## Root cause

The `.pi/skills/` corpus was produced by restyling a *compsychletter* copy of the JUDO template
docs, not by adapting the rackinspect-corrected copy. Evidence: the retired
`.claude/skills/judo-domain-docs/SKILL.md` carried the **correct** `rackinspect.model` in all 6
places, while its `.pi/` counterpart carried `compsychletter` in all 6 — the `.pi` version was
newer in *style* (caveman prose, corrected `.pi/skills/` paths) but older in *project identity*.
The same inversion held for `judo-integration-testing-docs` (2 occurrences each way).

So this was a regression introduced during the `.pi/skills/` migration, not an upstream template
defect.

## Fix applied

Targeted replacement of the unhyphenated token only:

```bash
grep -rl 'compsychletter' .pi/skills/ | while read f; do
  perl -pi -e 's/compsychletter/rackinspect/g' "$f"
done
```

Result: 413 → 0; `rackinspect` 42 → 455.

**The hyphenated form `compsych-letter-demo` was deliberately preserved (17 occurrences).** Those
are legitimate provenance citations — "validated 2026-05-11 on compsych-letter-demo",
"Observed real-world failure mode (compsych-letter-demo, 2026-05-12)" — several inside
`<!-- local-addition: ... Preserve on re-import -->` markers. They record *where* a behaviour was
empirically verified and are evidence, not errors. A naive `s/compsych/rackinspect/` would have
destroyed all 17.

## Prevention

1. `.pi/bin/judo-cli` now resolves `-m model/rackinspect.model` itself, so no example needs to
   carry a model path at all. A future project-rename cannot re-break 413 call sites.
2. Any re-import of template docs must re-check `app_name` before landing. Add a guard:
   `grep -rn 'compsychletter\|<other-app-name>' .pi/skills/ | grep -v 'compsych-letter-demo'`
   should return nothing.

## judo-cli improvement suggestion

The CLI could refuse to run — or warn loudly — when `-m` names a file that does not exist,
rather than surfacing a generic load error. A message naming the missing path and listing
`model/*.md` candidates in the repo would have made this obvious on first use instead of
surviving 413 occurrences.
