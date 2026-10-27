# 0005 — ESM EVL passes a DERIVED→DERIVED reference that `transform` then rejects

- **Date:** 2026-09-16
- **Outcome:** `misleading`
- **Severity:** medium — `validate --model esm` is documented as the fast gate for pure model
  changes, but it green-lights an expression the pipeline cannot compile
- **Status:** open (behaviour unchanged; documented here and in `PERMISSION_MATRIX.md` §2.0)
- **Discovered during:** `scope-role-access-to-own-records`, phase 0 spike

## What was tried

Question under test: may a `DERIVED` `DataMember` getter reference **another** `DERIVED`
`DataMember` on the same transfer object? The live model contains zero such references, so the
answer was unknown — and the change hinged on it (composition would have removed four
hand-maintained copies of a role list).

```bash
.pi/bin/judo-cli graphql 'mutation {
  update(fqn: "rackinspect::services::user_service::User.menuGroupHiddenOperations",
         input: { dataMember: { getterExpression:
           "self.menuHiddenFaultRegistries and self.menuHiddenOffersPanel and self.menuHiddenJobSheets" } })
  { success message } }'
# → success: true, "Updated 1 attribute(s)"
```

All three referenced members are `DERIVED` `DataMember`s on the same TO
(`rackinspect::services::user_service::User`).

## What the CLI reported

**Step 1 — ESM validation passes.**

```bash
.pi/bin/judo-cli validate --model esm
# [INFO] ESM model validation passed          exit=0
```

`judo-model-cli/SKILL.md` presents this as the fast gate for pure model changes:

> For **pure model changes** (no Java changes), use the CLI validator instead of `./judo.sh build`
> — it runs in seconds and surfaces all EVL errors. […] catches: missing self-mappings,
> **invalid JQL**, cardinality violations, type reference errors.

A reference to a non-materialised feature is precisely "invalid JQL", and it is not caught.

**Step 2 — `save`, then `transform` fails.**

```bash
.pi/bin/judo-cli save
.pi/bin/judo-cli transform --load --skip rdbms,liquibase
# [ERROR] Feature menuHiddenFaultRegistries of org.eclipse.emf.ecore.impl.EClassImpl@6ece9eac
#         (name: User) (instanceClassName: null) (abstract: false, interface: false) not found
# [ERROR] Work 'hu.blackbelt.judo.tatami.asm2expression.Asm2ExpressionWork - rackinspect' has failed
# [ERROR] Transformation error: Transformation failed        exit=1
```

## Why it is misleading

The two gates disagree about the same expression, and the cheap one is the permissive one. An
agent following the documented fast path (`validate --model esm` for pure model changes) gets a
green result and would reasonably save and move on.

Mitigating: the eventual failure is **loud** — non-zero exit, named work unit, named feature. This
is not the silent fail-open of finding 0002; the change is simply rejected later than advertised.

## The substantive answer (for the model, not the CLI)

**A `DERIVED` attribute may not reference another `DERIVED` attribute on the same transfer
object.** The ESM→ASM pipeline materialises derived attributes as EMF `EAttribute`s with
`derived="true"` and moves the expression into a PSM `dataProperties/getterExpression`; the
expression compiler (`Asm2ExpressionWork`) resolves `self.<x>` against the **class features**, and
a peer derived property is not one of them.

Consequence: composed gates such as
`self.menuHiddenA and self.menuHiddenB` are not expressible. Shared role logic must be **written
out** in each getter, and kept in step by a test rather than by reference.

## Two incidental confirmations

- **Finding 0002 reproduced.** `transform --load` run *before* `save` transformed the on-disk
  model and reported success while the in-memory ESM held the new expression. The PSM still
  carried `expression="false"`. The failure only appeared after `save`.
- **Expressions do not live in the ASM.** `rackinspect-asm.model` carries no `getterExpression`
  attribute and no `<getterExpression>` element at all — only `derived="true"` on the
  `EAttribute`. Getter expressions are in `rackinspect-psm.model` as
  `<dataProperties><getterExpression expression="…"/></dataProperties>`. Any instruction to
  "grep the ASM for the expression" to confirm a gate is live is checking the wrong file.

## Suggested doc corrections

1. `judo-model-cli/SKILL.md` — qualify the `validate --model esm` claim: it does not resolve
   expression feature references; a getter change still needs `save` + `transform`.
2. Anywhere advising ASM-grep verification of a getter — point at the PSM instead.
