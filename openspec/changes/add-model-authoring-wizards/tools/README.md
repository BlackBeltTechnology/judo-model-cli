# Rule extraction — how the ESM authoring rule layer is derived

`extract-rules.js` derives the CLI's MUST/OPT rule layer from the JUDO ESM sources
instead of hand-curating it in prose.

## Why this exists

The rule layer was originally written by hand from `agent-docs` prose. It failed
three audits in a row, and every failure had the same shape: **a claim was checked
against one source, when the truth lived in another.**

| bug | wrong claim | truth | source we failed to consult |
|---|---|---|---|
| `[40]` | "EntityType MUST get a TransferObjectType (entities aren't UI-exposed)" | an entity **is** a self-mapped TO already | **F** — `createEntity` auto-creates the `Mapping` |
| `[41]` | "entity relation never `ASSOCIATION` (AGGREGATION/COMPOSITION only)" | inverted: `COMPOSITION` is entity-only, `AGGREGATION` is TO-only | **A** — no EVL rule exists; the Designer simply never offers the option |
| severity | "two-way needs ≥1 end `lower=0`" as **MUST** | it is an EVL **critique** (warning) | **G** — we read the rule but ignored `constraint` vs `critique` |

A later full audit against the Designer found ~18 further wrong or unsupported
rules, and showed we documented ~30 rules where the EVL alone has **240**.

## The four sources

No single source is sufficient. They answer different questions:

| id | source | answers | catches |
|---|---|---|---|
| **A** | Designer — `esm.odesign` panels / enum options / candidate pickers, `EsmContextMenuActionProvider` New> menu | *what can I even express?* | non-existent buttons, absent enum options, filtered pickers |
| **G** | EVL — `constraint` = ERROR/MUST, `critique` = WARNING/OPT | *what fails validation?* | things you can build that get rejected |
| **E** | ecore — `lowerBound`, `defaultValueLiteral` | *what must be set at all?* | mandatory features with no default |
| **F** | EsmUtils factories — `create*`/`add*`/`fix*`/`bind*` | *what is already done for me?* | auto-created children ⇒ suppress the next-step |

### The critical asymmetry

**The CLI bypasses the Designer.** So an *A-only* rule — the Designer declines to
offer something and EVL stays silent — is one where **the CLI is the only
guardrail**. Nothing downstream will catch it. That is precisely the class that
produced `[41]`, and it is why an EVL-only extraction would be insufficient.

Conversely *G-only* rules are constructible in the Designer but rejected by
validation, so the author gets feedback eventually.

## Merge and dedup

Rules are keyed by `(type, subject)`, where `subject` is the model feature under
discussion. For EVL rules the subject is recovered by parsing the `check`
expression for `self.<feature>` and `isX()` predicates (with `isAggregation()` /
`isComposition()` / `isAssociation()` normalised to `relationKind`, and Epsilon
plumbing such as `isDefined()` / `isKindOf()` filtered out).

A rule attested by both the Designer and the EVL therefore becomes **one** rule
carrying **two** citations — not two rules. Each merged rule is then classified:

- `A^G` — unafforded **and** gated (strongest)
- `A-only` — **CLI is the sole guardrail**
- `G-only` — constructible, then rejected
- `E` — structural (ecore)
- `F` — auto-created ⇒ suppress the next-step

Cardinality resolves as the strongest across sources (`MUST` > `OPT`).

## Usage

```bash
# derive every input from a judo-meta-esm checkout
node extract-rules.js --esm-root /path/to/judo-meta-esm --out rules.json

# or point at individual files (any subset overrides the derived path)
node extract-rules.js \
  --evl      /path/to/model/src/main/epsilon/validations \
  --ecore    /path/to/model/model/esm.ecore \
  --odesign  /path/to/designer/description/esm.odesign \
  --menu     /path/to/.../EsmContextMenuActionProvider.java \
  --esmutils /path/to/.../EsmUtils.java

node extract-rules.js --help
```

`ESM_ROOT` is honoured when `--esm-root` is absent; failing that the script
searches upward for `models/judo-meta-esm`. Missing inputs produce an actionable
error naming each unresolved flag. Citations are stored **repo-relative**, so a
committed `rules.json` is portable across checkouts.

## Current output

```
RAW 1263  →  MERGED 723
  G 240   199 constraint + 41 critique   (the complete EVL surface)
  A 613   267 panelField · 199 candidateFilter · 147 enumOption
  F 269   auto-created
  E 141   39 required + 102 defaults

304  A-only   Designer-only — CLI IS THE SOLE GUARDRAIL
192  F        auto-created (suppress next-step)
137  G-only   EVL-gated (constructible, then rejected)
 81  E        structural (ecore)
  9  A^G      gated AND unafforded (strongest)
```

### Reading `A-only` honestly

The 304 is **mostly inventory, not prohibitions**: `panelField` and
`candidateFilter` records describe the `--schema` / `--candidates` surface (which
fields exist, which targets a picker allows). They are not constraints.

The genuine "Designer refuses and EVL is silent" prohibitions are the
`enumOption` restrictions plus container placements — a few dozen, not 304. Do
not quote 304 as a guardrail count.

## Validation

The extractor is checked against the three known bugs; it reproduces all of them:

- `[41]` — `RelationKind` options per panel, derived with no prose input:

  | panel | offers |
  |---|---|
  | `OneWayRelation` (**entity**) | `ASSOCIATION`, `COMPOSITION` |
  | `TransferObjectRelation` (**TO**) | `AGGREGATION`, `ASSOCIATION` |
  | `ComplexQuery` | `AGGREGATION`, `ASSOCIATION` |
  | `*TreeTable` / `TableTree` | `AGGREGATION` only |

- `[40]` — `createEntity` appears under **F** as auto-creating `Mapping`.
- severity — the two-way `lower=0` rule is emitted as `OPT`/`WARNING`.

### Defects found and fixed during bring-up

1. **EVL parse loss** (233/240) — line-based parsing dropped multi-line rule
   bodies; replaced with brace-aware scanning. Now 240/240.
2. **`A^G` never merged** (0 pairs) — Designer rules keyed on field names, EVL
   rules on constraint names, so they never collided. Fixed by deriving the
   subject from the EVL `check` expression. Now 9 pairs.
3. **`candidateFilter` collapse** — all 199 pickers merged into one entry because
   `type`/`subject` were `undefined`. Now keyed by enclosing `panel::field`.
4. **Bogus New> children** — the regex read `addDeleteVisualElementAction` as a
   creatable child; `Delete|Move|Order|Open|…` are now filtered out.
5. **ecore default bleed** — a fixed 3-line lookahead attributed
   `accessType`'s default (`ALL`) to `Access.getterExpression`. The window now
   stops at the feature boundary.
6. **Null-subject merge blob** — `name`/`eContainer` were excluded as subjects,
   so five unrelated `NamedElement` naming rules merged into one. Epsilon
   plumbing predicates are now filtered instead, with the rule name as fallback.
7. **`enumOption` undercount** (18 → 147) — only `SetValue` literals were read;
   the real dropdown sets live in `candidatesExpression`. This also surfaced
   conditional option sets, e.g. `OperationType` offers `ABSTRACT` **only when
   `model.advanced`** is true.

## Caveats

- Subject normalisation is heuristic (regex over EVL `check` expressions), so
  `A^G` pairings should be eyeballed rather than trusted blindly.
- `rules.json` is a **derived artifact**. Regenerate it rather than editing it;
  it goes stale whenever `judo-meta-esm` changes.
- The extractor reports what the sources *say*. Where the Designer and the EVL
  disagree with `agent-docs` prose, the executable sources win — see
  `DECISIONS.md [41]`.
