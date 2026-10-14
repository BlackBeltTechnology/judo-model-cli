import json, sys, collections, statistics as st
R = []
for f in sys.argv[1:]:
    R += [json.loads(l) for l in open(f)]
ARMS = ["T1", "T2", "T3", "T4"]
NAME = {"T1": "T1 structured, 1 op/call", "T2": "T2 command string", "T3": "T3 GraphQL string", "T4": "T4 structured batch"}
def q(xs, p):
    xs = sorted(xs); return xs[min(len(xs) - 1, int(round(p * (len(xs) - 1))))] if xs else 0
def enc(r):  # tool-input encoding / syntax errors
    return sum(1 for e in r["log"] if e["res"] in ("BADJSON", "BADINPUT") or "graphql:" in (e.get("err") or "")
               or "cannot represent" in (e.get("err") or "") or "unexpected argument" in (e.get("err") or ""))
def table(rows, title):
    print("\n### " + title)
    print("| arm | pass | clean (no rejection) | wall s median / p90 | LLM s/run | turns/run | tool calls/run | ops applied/run | rejected/run | runs w/ encoding err | out tok/run | arg chars/call |")
    print("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for a in ARMS:
        rs = [r for r in rows if r["arm"] == a]
        if not rs: continue
        n = len(rs); m = lambda k: sum(r[k] for r in rs) / n
        w = [r["wall_s"] for r in rs]
        print("| %s | %d/%d (%.0f%%) | %d | %.0f / %.0f | %.0f | %.1f | %.1f | %.1f | %.2f | %d | %.0f | %.0f |" % (
            NAME[a], sum(r["pass"] for r in rs), n, 100 * sum(r["pass"] for r in rs) / n,
            sum(r["pass"] and r["rejected"] == 0 and r["bad_json"] + r["bad_input"] == 0 for r in rs),
            st.median(w), q(w, .9), m("llm_s"), m("turns"), m("calls"), m("ops"), m("rejected"),
            sum(enc(r) > 0 for r in rs), m("out_tokens"), sum(r["arg_chars"] for r in rs) / max(1, sum(r["calls"] for r in rs))))
cx = [r for r in R if r["task"].startswith("cx_")]; si = [r for r in R if not r["task"].startswith("cx_")]
print("## Summary by arm")
if si: table(si, "Simple tasks (16, 1 rep)")
if cx: table(cx, "Complex tasks (8, 3 reps)")
for label, rows in (("Complex", cx), ("Simple", si)):
    if not rows: continue
    print("\n## %s: per model (pass, median wall s, turns/run)" % label)
    print("| model | " + " | ".join(ARMS) + " |\n|---|" + "---|" * len(ARMS))
    for mo in sorted({r["model"] for r in rows}):
        cells = []
        for a in ARMS:
            rs = [r for r in rows if r["model"] == mo and r["arm"] == a]
            cells.append("%d/%d · %.0fs · %.1f" % (sum(r["pass"] for r in rs), len(rs), st.median([r["wall_s"] for r in rs]), sum(r["turns"] for r in rs) / len(rs)) if rs else "-")
        print("| %s | %s |" % (mo.split("/")[-1], " | ".join(cells)))
if cx:
    print("\n## Complex: per task (pass · median wall s · median turns)")
    print("| task | ref steps | " + " | ".join(ARMS) + " |\n|---|---|" + "---|" * len(ARMS))
    steps = {t["id"]: t.get("reference_steps") for t in json.load(open("/tmp/abmock/tasks.json"))["tasks"]}
    for t in sorted({r["task"] for r in cx}):
        cells = []
        for a in ARMS:
            rs = [r for r in cx if r["task"] == t and r["arm"] == a]
            cells.append("%d/%d · %.0f · %.0f" % (sum(r["pass"] for r in rs), len(rs), st.median([r["wall_s"] for r in rs]), st.median([r["turns"] for r in rs])) if rs else "-")
        print("| %s | %s | %s |" % (t, steps.get(t), " | ".join(cells)))
print("\n## Failures")
for r in R:
    if not r["pass"]:
        print("- %s %s %s r%d (%.0fs, %d turns): %s %s" % (r["model"].split("/")[-1], r["arm"], r["task"], r["rep"], r["wall_s"], r["turns"],
              r["error"] or "", r["check"].replace("\n", " ")[:200]))
print("\n## Most common rejections per arm")
for a in ARMS:
    c = collections.Counter()
    for r in R:
        if r["arm"] != a: continue
        for e in r["log"]:
            if e["res"] in ("BADJSON", "BADINPUT"): c["[%s]" % e["res"]] += 1
            elif e.get("err"): c[e["err"].split("\n")[0][:80]] += 1
    print("### " + a); [print("- %dx %s" % (v, k)) for k, v in c.most_common(8)]
