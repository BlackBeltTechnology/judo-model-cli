# Does offering two equal edit paths (flat + GraphQL) confuse the agent?

Web research, done before any own experiment. Research only; no spec change.

## Question

DECISIONS [48] keeps flat commands and GraphQL mutations as equal edit paths. If the
agent sees both, does the choice itself cost reliability?

## Findings

| Source | Type | What it says | Fits our case? |
|---|---|---|---|
| OpenAI, *A practical guide to building agents* (2025), p.16 | vendor guidance from deployments | "The issue isn't solely the number of tools, but their similarity or overlap. Some implementations successfully manage more than 15 well-defined, distinct tools while others struggle with fewer than 10 overlapping tools." | Yes. Overlap matters even with very few tools; ours is total overlap. |
| Anthropic, *Writing effective tools for agents* (2025) | vendor guidance from internal evals | "Too many tools or overlapping tools can also distract agents from pursuing efficient strategies." "When tools overlap in function or have a vague purpose, agents can get confused about which ones to use." Recommends each tool have "a clear, distinct purpose". | Yes, qualitative. No numbers given. |
| Liu et al., *ToolScope* (Oracle; ACL 2026, arXiv 2510.20036) | measured, 3 LLMs, 3 benchmarks | Merging semantically overlapping tools raised tool-selection accuracy by 8.8% (BFCL), 34.6% (Seal-Tools) and 38.6% (UltraTool). In the ablation, the merger was the largest single gain (+22% Seal-Tools). | Partly. Large catalogs (400–4,076 tools); shows overlap itself hurts, not our 2-path size. |
| Babu & Iyer, *ToolChoiceConfusion* (arXiv 2606.06284) | measured, 4 LLMs, 2,448 runs, synthetic | With 100 tools including near-duplicates (e.g. `search_emails`/`search_email_ids`), all-tools exposure scored 0.83 success and 1.25 wrong-tool calls per task; showing only the next needed tool scored 0.99 and 0.01. Weakest model: 0.48 → 0.94. | Partly. Confounded with catalog size; effect is strongest for small models. |
| Bench2Robust (arXiv 2608.11977), ToolMaze (arXiv 2606.05806) | measured, tool-failure recovery | Switching to an alternative path is a *valid* recovery when a tool genuinely fails (timeouts, outages). ToolMaze: agents get "trapped in futile trial-and-error loops" on complex paths. | Counterpoint, but not our situation: our rejections are input errors, where the fix is the corrected input, not another path. |
| Speakeasy, *Why less is more for MCP* | informal test | 107 near-similar tools: models hallucinated tool names; 10–20 tools: correct. | Weak; about catalog size. |

No source tests the exact case: **one capability exposed through two equivalent syntaxes**.

## Assessment

- **Consistent direction:** both vendors and both measured papers say overlapping options
  degrade selection and lead to inefficient strategies, and that the effect does not need
  a large tool count (OpenAI: "fewer than 10 overlapping tools").
- **Size of effect for us: unknown.** Measured numbers come from large catalogs. Two
  equivalent paths is a mild case: the agent cannot pick a "wrong" tool, because both work.
  The plausible costs are the ones our own logs hint at: switching syntax after an error,
  mixing syntaxes, and batching too much when GraphQL invites it.
- **Recovery by switching does not apply:** the literature's useful "switch" is for
  broken tools. Ours return `error` + `valid`, so switching syntax only adds new guesses.

## Recommendation

Matches the earlier reasoning, now with sources:

1. **The CLI keeps both paths, equal in behaviour** (DECISIONS [48]). Humans, scripts and
   cross-model reads need GraphQL.
2. **The agent-facing tool exposes one edit path** (the flat/structured one) with a clear,
   distinct purpose per tool, e.g. `model_edit` for changes and `model_query` for reads.
   This follows OpenAI's and Anthropic's guidance and ToolScope's "merge overlapping
   tools" result.
3. **Errors point back to the same syntax**, never "try GraphQL".
4. If GraphQL must be offered to agents too, give it a distinct, non-overlapping job
   (cross-model reads, `trace`, Mermaid), not "another way to edit".

An own A/B with both tools exposed would measure the size of the effect; it is optional
given the consistent guidance.
