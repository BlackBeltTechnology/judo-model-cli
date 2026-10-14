import json, sys, collections
R = [json.loads(l) for l in open(sys.argv[1])]
def agg(rows):
    n = len(rows); f = lambda k: sum(r[k] for r in rows)
    fm = [r for r in rows if r["first_mut_ok"] is not None]
    return dict(n=n, pass_=sum(r["pass"] for r in rows), first_mut_ok=sum(r["first_mut_ok"] for r in fm), fm_n=len(fm),
                clean=sum(r["pass"] and r["rejected"] == 0 and r["bad_json"] + r["bad_input"] == 0 for r in rows),
                calls=f("calls"), mut=f("mut"), rejected=f("rejected"), mut_rej=f("mut_rejected"),
                bad=f("bad_json") + f("bad_input"), toks=f("out_tokens"), chars=f("arg_chars"),
                errs=sum(1 for r in rows if r["error"]))
def line(k, a):
    return "| %s | %d/%d (%.0f%%) | %d/%d | %d | %.2f | %d | %d | %d | %.0f | %.0f | %d |" % (
        k, a["pass_"], a["n"], 100 * a["pass_"] / a["n"], a["first_mut_ok"], a["fm_n"], a["clean"],
        a["calls"] / a["n"], a["rejected"], a["mut_rej"], a["bad"], a["toks"] / a["n"], a["chars"] / max(a["calls"], 1), a["errs"])
H = "| %s | pass | 1st mutation ok | clean runs | calls/run | rejected | rej. mutations | bad tool input | out tok/run | arg chars/call | API err |\n|---|---|---|---|---|---|---|---|---|---|---|"
print("## By arm\n" + H % "arm")
for arm in sorted({r["arm"] for r in R}): print(line(arm, agg([r for r in R if r["arm"] == arm])))
print("\n## By model x arm\n" + H % "model/arm")
for m in sorted({r["model"] for r in R}):
    for arm in sorted({r["arm"] for r in R}): print(line(m.split('/')[-1] + " " + arm, agg([r for r in R if r["model"] == m and r["arm"] == arm])))
print("\n## Pass by task (T1/T2/T3, out of n each)")
for t in sorted({r["task"] for r in R}):
    print("- %s: %s" % (t, " / ".join("%d/%d" % (sum(r["pass"] for r in R if r["task"] == t and r["arm"] == a), sum(1 for r in R if r["task"] == t and r["arm"] == a)) for a in ("T1", "T2", "T3"))))
print("\n## Failures")
for r in R:
    if not r["pass"]: print("- %s %s %s r%d: %s %s" % (r["model"].split('/')[-1], r["arm"], r["task"], r["rep"], (r["error"] or ""), r["check"].replace("\n", " ")[:220]))
print("\n## Rejection / bad-input messages by arm")
for arm in ("T1", "T2", "T3"):
    c = collections.Counter()
    for r in R:
        if r["arm"] != arm: continue
        for e in r["log"]:
            if e["res"] in ("BADJSON", "BADINPUT"): c["[%s]" % e["res"]] += 1
            elif e.get("err"): c[e["err"].split("\n")[0][:70]] += 1
    print("### " + arm); [print("- %dx %s" % (v, k)) for k, v in c.most_common(12)]
