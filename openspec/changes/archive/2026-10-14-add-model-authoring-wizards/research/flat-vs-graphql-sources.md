# Flat typed commands vs GraphQL / deep nesting — source verification

Source-verification pass over the evidence cited by `DECISIONS.md` entries
`[31]`–`[37]` for the claim that **LLMs emit flat typed commands/flags more
reliably than GraphQL or deeply nested JSON**.

- **Method:** each cited source was located on the public web and read (abstract
  + the specific passages the claim rests on). Numbers are quoted from the
  source, not from the DECISIONS summary. No code was modified.
- **Verified:** 2026-10-09.
- **Bottom line:** the *depth / flat-vs-nested* half of the claim is genuinely
  supported — but by two **vendor blogs** (Carrick, Kalvium), not by any of the
  peer-reviewed papers named. The **GraphQL half is not supported by any cited
  source**: the named papers measure something adjacent (GraphQL *queries*, not
  mutations; planning horizon; constrained-decoding coverage), and the one paper
  found that *directly* compares GraphQL against JSON function calling reaches
  the **opposite** conclusion. **No source directly tests LLM-written GraphQL
  mutations against CLI/flag commands or function calls.**

## Answer to the direct-comparison question

> Is there any study that directly compares LLM-written GraphQL mutations with
> CLI/flag commands or function calls?

**NOT FOUND.** No study was found that pits LLM-authored GraphQL *mutations*
against a CLI flag surface (or against JSON function calls) on a shared task or
benchmark. The closest adjacent works:

| Work | What it actually compares | Direction |
|---|---|---|
| Zhakhalov, *A framework for efficient and secure LLM agency: a case for the GraphQL paradigm* (CEUR-WS Vol‑4260, paper 07; CS&SE@SW 2025, pub. 2026-09-10) | GraphQL vs JSON/RPC function calling vs imperative code, for agent tool use | **Opposite** — argues GraphQL is better (token economy + pre-execution validation). Position paper, one illustrative task. |
| *Sequential API Function Calling Using GraphQL Schema* (GraphQLRestBench, EMNLP 2024, `aclanthology.org/2024.emnlp-main.1083`) | Uses a **GraphQL schema as the representation** for sequential REST function calling | GraphQL schema as an *aid*, not a competitor to flags |
| *Synthetic Data Generation for Schema-Aware Query Interfaces: Benchmarking NL2GraphQL Systems* (ACM workshop 2026, `doi:10.1145/3814574.3816745`) | LLM-generated GraphQL **queries**; documents structural invalidity, schema misalignment, incorrect argument binding | Supports "GraphQL hallucination" for **queries**, not mutations vs flags |

The DECISIONS entries infer the flat-vs-GraphQL conclusion from *sources about
other things*; the direct experiment does not appear to exist.

## Verdict table

| # | Claim (DECISIONS) | Source(s) actually located | What the source measured | Numbers match? | Verdict |
|---|---|---|---|---|---|
| 1 | `[34]` "function-calling/typed tools score **~8.4/10** (Claude) … (function-calling reliability benchmarks — Claude/OpenAI/Gemini)" | digitalapplied.com/blog/ai-function-calling-guide-openai-anthropic-google (2026-04-01) | Editorial "reliability score": Anthropic 8.4, Google 7.9, OpenAI 6.3. No dataset, no methodology | Number present (8.4) but not from a benchmark | **MISATTRIBUTED** |
| 2 | `[34]`/`[36]` LLM-authored GraphQL mutations "**fail consistently on nested mutations**" (IBM eval) | IBM, *Robust Evaluation of LLM-Generated GraphQL **Queries** for Web Services* (Sonthalia/Kesarwani/Mehta, IEEE ICWS 2025, DOI 10.1109/ICWS67624.2025.00042) | Introduces RGEval, a pipeline to *evaluate* LLM-generated GraphQL **queries** (schema-aware, structural variation). No mutation study; no nested-failure statistic | No | **MISATTRIBUTED** |
| 3 | `[34]`/`[36]` "**55K-token schema** in context" driving reads away from agent-authored GraphQL | Anthropic MCP guidance via Pickuma / CertSafari / getunblocked: 5 MCP servers, 58 tools ≈ 55K tokens; GitHub MCP 93 tools ≈ 55K | Tool-**definition** bloat (JSON tool schemas), not a GraphQL schema measurement | 55K real, but wrong object | **MISATTRIBUTED** |
| 4 | `[34]`/`[34]`(d) prior art "QuerySculptor/Apollo-MCP exist **because of** [LLM GraphQL failing]" | github.com/flinstonedev/querysculptor; github.com/apollographql/apollo-mcp-server; gqai (fotoetienne) | All three exist and expose curated GraphQL ops as tools / step-by-step builders | Projects exist as described; causation is not stated by any source | **OVERSTATED** (existence SUPPORTED, causal clause unsupported) |
| 5 | `[34]`(e)/`[36]` "Highest reliability (**<0.3%** schema violation via constrained decoding)" | KalviumLabs, *LLM Structured Output: JSON Mode vs Function Calling* | Production telemetry table: Structured Outputs (strict) GPT-4o **0.2%**; Tool use + `additionalProperties:false` Claude Sonnet **0.3%**; JSON mode 9.3%/11.7%; function calling 1.2%/2.1% | Yes (~0.2–0.3%) | **SUPPORTED** (weak provenance: vendor blog, no dataset) |
| 6 | `[34]`(c)/`[37]` "≤3 lvl ~100%; **4 lvl ~2× errors**; 5–7 lvl catastrophic" | Kalvium blog + Carrick blog | Kalvium: "500 schemas of varying depth … at 3 levels … near baseline. At 4 levels … roughly double. At 5+ … 8–12%." Carrick: 3-level 100%, 7-level 0% (Sonnet 4.6, 20/20) / 65% (Opus 4.7, 7/20) | Yes | **SUPPORTED** (both vendor blogs, not peer-reviewed) |
| 7 | `[37]` "**flat arrays 100%** adherence even where **7-level nesting fails 0%** — Carrick" | carrick.tools/blog/benchmarking-llm-structured-outputs | 8 schemas × 6 models: S1 flat 100%, S2 3-level 100%, S3 7-level 0% (Sonnet)/65% (Opus), S7 20-item array 100% (post max-tokens fix) | Broadly yes | **SUPPORTED** with caveats (0% is Sonnet-specific; "continuing lists" overreaches a 20-item array) |
| 8 | `[37]` discriminated union "**NOT `oneOf`/`anyOf` — broken across providers**" | Carrick blog | OpenAI strict and Gemini pre-flight **reject `oneOf`**; Carrick's advice for Gemini is "**use `anyOf`** for unions". Anthropic handles the `oneOf` schema at 100% | `oneOf` yes; `anyOf` contradicts | **OVERSTATED** (`anyOf` is the recommended fix, not broken) |
| 9 | `[37]` cites **JSONSchemaBench (2501.10868)** as a source for the depth/flat claims | arXiv:2501.10868 (Guidance AI, Jan/Feb 2025) | Benchmark of 10K real-world JSON schemas × 6 constrained-decoding frameworks, scored on declared coverage / empirical coverage / **compliance rate**. **No nesting-depth or flat-vs-nested experiment** ("nesting"/"depth"/"flat" absent from the paper) | Not applicable | **MISATTRIBUTED** |
| 10 | `[37]` cites **"Do Agents Need to Plan Step-by-Step?" (2605.08477)** as a source for the shallow/incremental format | arXiv:2605.08477 (Megagon Labs, CAIS 2026) | FH vs SH **planning horizon** in KBQA/HotpotQA; topological complexity = depth/breadth of the *execution graph*. Finding: **FH (one-shot plan) + lazy replanning = SH accuracy at 2–3× fewer tokens**; "eager step-wise monitoring is often unnecessary" | Not applicable | **MISATTRIBUTED** (points *against* the stepwise rationale it is cited for) |
| 11 | `[35]` "**99 tools → <30% accuracy**" (BFCL/RAG-MCP) | BFCL (Patil et al., ICML 2025); RAG-MCP (arXiv:2505.03275) | BFCL measures function-calling accuracy by category/language (no tool-count sweep). RAG-MCP stress test: baseline tool-selection accuracy **13.62%** vs 43.13% with retrieval | Direction yes; "99" untraceable | **OVERSTATED** |
| 12 | `[34]` "CLI-token-economy (**Infracost −79% tokens**)" | Infracost (Glenn Gillen, LinkedIn; `infracost --llm`) | CLI output redesigned for agents cut Claude token use 79% | Yes | **SUPPORTED** (vendor claim) |
| 13 | `[37]` prior art "CopilotKit A2UI / Builder.io one-shot UI-tree" | docs.copilotkit.ai (A2UI); developers.googleblog.com; builder.io | A2UI = Google-led declarative Generative-UI spec (CopilotKit launch partner); "dynamic schema" has an LLM generate the whole UI. Builder.io = JSON-tree content model + AI page generation | Existence yes | **SUPPORTED** (as prior art) |
| 14 | `[37]` "XGrammar/llguidance" constrained decoding | XGrammar, llguidance project docs | Local grammar-constrained decoding engines | Yes | **SUPPORTED** |

## Claim-by-claim detail

### 1 — "function-calling/typed tools score ~8.4/10"
`DECISIONS.md:170`. The only match for "Anthropic … 8.4" is a **commercial
agency blog** (`digitalapplied.com`, 2026-04-01) that publishes a composite
"reliability score" (Anthropic 8.4 / Google 7.9 / OpenAI 6.3) with **no stated
methodology, dataset, or eval harness**. DECISIONS presents it as
"function-calling reliability benchmarks (Claude/OpenAI/Gemini)". The number is
real in that page; its provenance is not a benchmark. → **MISATTRIBUTED.**

### 2 — IBM "fail consistently on nested mutations"
`DECISIONS.md:170-172`. The located paper is *Robust Evaluation of
LLM-Generated GraphQL **Queries** for Web Services* (ICWS 2025). It introduces
**RGEval**, an evaluation pipeline; the abstract says LLMs "often generate
suboptimal queries due to limited schema awareness" and that GraphQL's
flexibility makes automatic evaluation hard. It is about **read queries** and
about **evaluation methodology** — it reports no mutation-reliability rate and
no nested-mutation failure statistic. The claim's *direction* (LLM GraphQL is
unreliable) is loosely consistent, but the specific claim and the "mutation"
framing are not in the source. → **MISATTRIBUTED.** (For the query case, better
support exists: the NL2GraphQL benchmarking paper, `doi:10.1145/3814574.3816745`,
documents "structural invalidity, schema misalignment, and incorrect argument
binding" in generated queries.)

### 3 — "55K-token schema in context"
`DECISIONS.md:173`. The 55K figure is **MCP tool-definition bloat**, widely
reported as Anthropic's own example: 5 servers / 58 tools ≈ 55,000 tokens
(Pickuma, CertSafari, getunblocked — the latter measuring GitHub MCP's 93 tools
at ~55K). It is not a GraphQL schema measurement. The *general* point — large
GraphQL schemas are token-heavy — does have real, if vendor-sourced, support:
Apollo's "Smart Schema Discovery" post describes naive introspection as
context-heavy for a 108-type / 2,000-line SDL schema, and a GraphQL subgraph
schema condenser reports 5.34M tokens of raw introspection across 30 subgraphs
(≈178K tokens/subgraph). But no source measures a *55K-token GraphQL schema*.
→ **MISATTRIBUTED.**

### 4 — QuerySculptor / Apollo MCP / gqai prior art
`DECISIONS.md:170-172, 183`. All three are real:
- **QuerySculptor** (`github.com/flinstonedev/querysculptor`): 26 MCP tools that
  "help AI agents interact with GraphQL APIs through structured tools instead of
  raw query generation", building queries step-by-step with validation.
- **Apollo MCP Server** (`github.com/apollographql/apollo-mcp-server`): wraps
  persisted GraphQL operations as MCP tools.
- **gqai**: exposes approved GraphQL operations as MCP tools with variables as
  tool parameters.

The existence claim holds and is directly on-point for `[36]`. The clause "exist
*because of* this" is causal inference that none of the projects states — their
own framing is control/governance and schema-awareness, not a measured failure
rate. → **OVERSTATED.**

### 5 and 6 — the `<0.3%` number and the depth curve
`DECISIONS.md:179, 256-262`. Both trace to the **KalviumLabs** blog, which
reports a production table and a "500 schemas of varying depth" test:
> "Structured Outputs (strict) — GPT-4o — 0.2% … Tool use + `additionalProperties: false` — Claude Sonnet — 0.3%"
> "At 3 levels deep, violation rates stay near the baseline. At 4 levels,
> violation rates roughly double. At 5+ levels, they can reach 8-12% … Schemas
> with 3+ levels of nesting fail at 3-5x the rate of flat schemas."

So `<0.3%` ≈ Kalvium's 0.2%/0.3%, and `4 lvl ~2x` matches verbatim. **Numbers
match.** Calibration: Kalvium is a vendor blog with no published dataset, and
Carrick (below) is a blog pilot — neither is peer-reviewed. → **SUPPORTED**
(provenance weak). Note the number is *not* from JSONSchemaBench.

### 7 and 8 — Carrick structured-output benchmark
`DECISIONS.md:256-263`. `carrick.tools/blog/benchmarking-llm-structured-outputs`
(+ open repo `carrick-tools/carrick-llm-structured-bench`) tests 8 stressor
schemas × 6 models:
- S1 flat baseline: 100% (Claude Sonnet 4.6, Opus 4.7)
- S2 3-level: 100% (both Claude)
- S3 7-level chain: **Sonnet 4.6 0% (20/20 silent failures)**, Opus 4.7 65%
  (7/20). Failure mode: the nested object is emitted as a **JSON-encoded
  string** — valid JSON, HTTP 200, schema-invalid.
- S7 20-item array: 100% (Anthropic, after raising `max_tokens` 4096→8192)
- **Gemini Pro 3.1 / Flash 3.5 handled the same 7-level schema at 100%**; OpenAI
  strict mode pre-rejects 6/8 schemas (nested objects lack
  `additionalProperties: false`, `oneOf`, type-arrays).
- Advice: "If a schema exceeds three or four levels of depth, consider
  refactoring it" and "Flatten structures into top-level arrays of sibling
  objects."

So the depth curve and the "silent string-wrapping" failure are exactly as
DECISIONS describes. Two caveats DECISIONS omits: the **0% is Sonnet-4.6-only**
(Opus 65%, Gemini 100%), and the array cell is "a 20-item array", not an
autoregressive list-continuation test — so "LLMs are good at *continuing lists*"
is a mild overreach. On `oneOf`/`anyOf`: Carrick shows OpenAI and Gemini
**reject `oneOf`**, but recommends **`anyOf`** for Gemini unions — so "`anyOf` —
broken across providers" is **contradicted** by the source. → 7 **SUPPORTED
(caveats)**, 8 **OVERSTATED.**

### 9 — JSONSchemaBench (2501.10868)
`DECISIONS.md:245, 268`. Real paper: *JSONSchemaBench: A Rigorous Benchmark of
Structured Outputs for Language Models* (arXiv:2501.10868, Guidance AI; v1
2025-01-18, v3 2025-02-27). It benchmarks **six constrained-decoding
frameworks** (Guidance, Outlines, LlamaCpp, XGrammar, OpenAI, Gemini) over **10K
real-world JSON schemas** and scores *declared coverage, empirical coverage, and
compliance rate*. A text search of the paper finds **no occurrence of
"nesting", "depth", or "flat"** — it contains no depth experiment. Its actual
finding (compliance rate varies by framework; LM-only lowest; closed providers
support a conservative feature subset) is relevant to constrained decoding in
general but cannot support the flat-vs-nested claims it is cited for. →
**MISATTRIBUTED.** (Independently, a *different* paper — *Learning to Generate
Structured Output with Schema Reinforcement Learning*, ACL 2025,
`aclanthology.org/2025.acl-long.243` — does report a depth curve: baseline
LLaMA‑3.1‑8B 87.41% at depth [0,3.33) → 26.03% at the deepest bin. That is the
kind of peer-reviewed depth evidence DECISIONS lacks; it is not cited.)

### 10 — planning-horizon paper (2605.08477)
`DECISIONS.md:245, 268`. Real: *Do Agents Need to Plan Step-by-Step? Rethinking
Planning Horizon in Data-Centric Tool Calling* (arXiv:2605.08477, Megagon Labs,
CAIS 2026). It compares **full-horizon (FH)** vs **single-step-horizon (SH)**
tool-calling plans on KBQA and HotpotQA and concludes FH-with-lazy-replanning
achieves **accuracy parity with SH at 2–3× fewer tokens**, and that "eager
step-wise monitoring is often unnecessary". It does **not** test schema nesting
or flat vs nested formats (its "depth"/"breadth" are properties of the
*tool-call execution graph*). Worse for the citation's purpose, its finding
favours an **upfront/one-shot plan** over incremental step-by-step — i.e. it
leans *against* the "build incrementally" rationale it is cited for. →
**MISATTRIBUTED.**

### 11 — "99 tools → <30% accuracy" (BFCL / RAG-MCP)
`DECISIONS.md:187, 200-201`. BFCL (Patil et al., ICML 2025;
`gorilla.cs.berkeley.edu`) is a genuine, rigorous function-calling benchmark —
but it scores **tool-call correctness by category** (simple / multiple /
parallel / irrelevance) and language (Python/Java/JS/REST). It contains no
tool-count sweep and no "<30% at 99 tools" result. RAG-MCP
(arXiv:2505.03275) runs a stress test on *many* MCP tools and reports baseline
tool-selection accuracy **13.62%** (vs 43.13% with retrieval) — directionally
consistent with "accuracy collapses at high tool counts" and consistent with a
sub-30% figure, but it does not report "99 tools". Third-party tool-count
studies (Chanl "past 50 tools", SixDegree 25–150 tools) corroborate the curve
without the 99 number. → **OVERSTATED.** (DECISIONS `[35]` already hedges this
as "the report's" claim, and correctly notes it is the MCP/function-calling
cliff, not a bash-CLI cliff.)

### 12–14 — supporting citations
`Infracost −79%`: real vendor claim (Glenn Gillen / `infracost --llm`), an
agent-oriented CLI output mode — relevant to CLI token economy, not to
GraphQL-vs-flags. `CopilotKit A2UI` / `Builder.io`: real prior art for
LLM-generated declarative UI trees (A2UI dynamic-schema generates the whole UI).
`XGrammar` / `llguidance`: real local constrained-decoding engines. All
**SUPPORTED** as cited; none bears on flat-vs-GraphQL.

## Net assessment against the DECISIONS claim

The verified position, stripped of misattribution:

- **Supported (by blogs, not papers):** structured-output/schema *nesting depth*
  degrades reliability; flat and ~3-level schemas are more reliable than 5–7
  levels; constrained decoding / strict function-calling reaches low
  single-digit-tenths violation rates; tool-count growth degrades tool
  selection; function calling is a well-measured capability.
- **Not supported:** that any cited source measured LLM-authored **GraphQL
  mutations** failing; that OpenAI/Anthropic/Gemini function calling scores
  "8.4/10" on a benchmark; that a "55K-token GraphQL schema" was measured; and
  that JSONSchemaBench or the planning-horizon paper underwrite the depth/flat
  claims.
- **Contradicted:** the one direct GraphQL-vs-function-calling comparison found
  (Zhakhalov, CEUR‑WS Vol‑4260 paper 07) argues GraphQL is *more* efficient and
  *more* reliable for agents; and the planning-horizon paper finds one-shot
  plans as accurate as stepwise ones at lower cost.

## Suggested corrections for `DECISIONS.md`

1. Replace "IBM eval" as the warrant for *mutation* failure with an explicit
   "**no direct study found**" and, if a warrant is wanted, cite the NL2GraphQL
   benchmarking paper for **query** structural invalidity.
2. Attribute `<0.3%` to **KalviumLabs (vendor blog)** and `4 lvl ~2×` to
   **KalviumLabs**, and `7-level ≈ 0%` to **Carrick (vendor blog, Sonnet-4.6
   only)**; add the peer-reviewed **Schema-RL / SchemaBench depth curve** (ACL
   2025) as the stronger source.
3. Drop "8.4/10" or relabel it as an agency-blog editorial score; drop the
   "55K-token schema" phrasing (it is tool-definition bloat).
4. Remove JSONSchemaBench and 2605.08477 from the depth/flat source list (or
   restate what they actually support); note that 2605.08477's finding cuts the
   other way.
5. Soften "`anyOf` broken across providers" — Carrick recommends `anyOf`.
