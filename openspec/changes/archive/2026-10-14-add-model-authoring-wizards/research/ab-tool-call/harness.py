#!/usr/bin/env python3
"""Native tool-call A/B: the model only ever emits JSON tool arguments.
usage: harness.py <out.jsonl> <models,comma> <arms,comma> <reps> [task,ids]
"""
import json, os, shlex, shutil, subprocess, sys, tempfile, time, urllib.request
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
PROV = json.load(open(os.path.expanduser('~/.pi/agent/providers.json')))['providers']['local']
TASKS = json.load(open(os.path.join(ROOT, 'tasks.json')))['tasks']
MAX_TURNS = 14

STR = {"type": "string"}
KV = {"type": "object", "additionalProperties": {"anyOf": [STR, {"type": "array", "items": STR}]}}
TOOLS = {
 "T1": {"name": "model_edit", "description": "Edit or inspect the model. See system prompt.",
        "parameters": {"type": "object", "required": ["op"], "properties": {
            "op": {"type": "string", "enum": ["create", "update", "delete", "move", "schema"]},
            "fqn": STR, "type": STR, "ns": STR, "name": STR, "target": STR,
            "set": KV, "unset": {"type": "array", "items": STR}, "add": KV, "remove": KV,
            "cascade": {"type": "boolean"}, "index": {"type": "integer"}}}},
 "T2": {"name": "judo_cli", "description": "Run one model command line. See system prompt.",
        "parameters": {"type": "object", "required": ["args"], "properties": {"args": STR}}},
 "T3": {"name": "judo_graphql", "description": "Run one GraphQL document against the model. See system prompt.",
        "parameters": {"type": "object", "required": ["document"], "properties": {"document": STR}}},
}

class BadInput(Exception): pass

def argv_for(arm, a):
    if arm == "T2":
        if not isinstance(a.get("args"), str): raise BadInput("args must be a string")
        try: return shlex.split(a["args"])
        except ValueError as e: raise BadInput("cannot split args: %s" % e)
    if arm == "T3":
        if not isinstance(a.get("document"), str): raise BadInput("document must be a string")
        return ["graphql", a["document"]]
    op = a.get("op")
    def kv(flag, d):
        out = []
        for k, v in (d or {}).items():
            for x in (v if isinstance(v, list) else [v]): out += [flag, "%s=%s" % (k, x)]
        return out
    def need(*ks):
        for k in ks:
            if a.get(k) in (None, ""): raise BadInput("op %s requires '%s'" % (op, k))
    if op == "schema": need("target"); return ["schema", a["target"]]
    if op == "create":
        need("type", "ns", "name")
        return ["create", "-t", a["type"], "--ns", a["ns"], "-n", a["name"]] + kv("--set", a.get("set"))
    if op == "update":
        need("fqn"); v = ["update", a["fqn"]] + kv("--set", a.get("set"))
        for k in a.get("unset") or []: v += ["--unset", k]
        return v + kv("--add", a.get("add")) + kv("--remove", a.get("remove"))
    if op == "delete": need("fqn"); return ["delete", a["fqn"]] + (["--cascade"] if a.get("cascade") else [])
    if op == "move": need("fqn"); return ["move", a["fqn"], "--index", str(a.get("index", ""))]
    raise BadInput("unknown op %r" % op)

def is_mutation(arm, argv):
    if arm == "T3": return argv[1].lstrip().startswith("mutation")
    return bool(argv) and argv[0] in ("create", "update", "delete", "move")

def chat(model, messages, tool):
    body = {"model": model, "stream": False, "messages": messages, "temperature": 0.2,
            "tools": [{"type": "function", "function": tool}]}
    for attempt in range(4):
        try:
            req = urllib.request.Request(PROV['baseUrl'] + '/chat/completions', data=json.dumps(body).encode(),
                  headers={'Authorization': 'Bearer ' + PROV['apiKey'], 'Content-Type': 'application/json'})
            return json.load(urllib.request.urlopen(req, timeout=240))
        except Exception as e:
            err = e; time.sleep(5 * (attempt + 1))
    raise err

def run_one(model, arm, task, rep):
    d = tempfile.mkdtemp(); mp = os.path.join(d, 'model.json')
    shutil.copy(os.path.join(ROOT, 'seed.json'), mp)
    tool = TOOLS[arm]; sysmsg = open(os.path.join(HERE, 'docs-%s.md' % arm)).read()
    msgs = [{"role": "system", "content": sysmsg}, {"role": "user", "content": task["prompt"]}]
    rec = dict(model=model, arm=arm, task=task["id"], rep=rep, calls=0, mut=0, rejected=0, mut_rejected=0,
               bad_json=0, bad_input=0, first_mut_ok=None, out_tokens=0, arg_chars=0, turns=0, log=[], error=None)
    try:
        for turn in range(MAX_TURNS):
            r = chat(model, msgs, tool); rec["turns"] += 1
            rec["out_tokens"] += (r.get("usage") or {}).get("completion_tokens", 0)
            m = r["choices"][0]["message"]; tcs = m.get("tool_calls") or []
            msgs.append({k: v for k, v in m.items() if k in ("role", "content", "tool_calls")} | {"content": m.get("content") or ""})
            if not tcs: break
            for tc in tcs:
                raw = tc["function"]["arguments"]; rec["calls"] += 1; rec["arg_chars"] += len(raw)
                ent = {"args": raw}
                try:
                    a = json.loads(raw)
                    if not isinstance(a, dict): raise ValueError("not an object")
                except Exception as e:
                    rec["bad_json"] += 1; out = "error invalid tool arguments JSON: %s" % e; ent["res"] = "BADJSON"
                else:
                    try:
                        argv = argv_for(arm, a)
                    except BadInput as e:
                        rec["bad_input"] += 1; out = "error %s" % e; ent["res"] = "BADINPUT"
                    else:
                        p = subprocess.run([sys.executable, os.path.join(ROOT, 'mockcli'), '-m', mp] + argv,
                                           capture_output=True, text=True, timeout=30)
                        out = "exit %d\n%s%s" % (p.returncode, p.stdout, p.stderr); ent["res"] = p.returncode
                        mut = is_mutation(arm, argv)
                        if p.returncode != 0:
                            rec["rejected"] += 1; ent["err"] = p.stderr.strip()[:200]
                            if mut: rec["mut_rejected"] += 1
                        if mut:
                            rec["mut"] += 1
                            if rec["first_mut_ok"] is None: rec["first_mut_ok"] = p.returncode == 0
                rec["log"].append(ent)
                msgs.append({"role": "tool", "tool_call_id": tc["id"], "content": out[:4000]})
    except Exception as e:
        rec["error"] = repr(e)[:300]
    c = subprocess.run([sys.executable, os.path.join(ROOT, 'check.py'), task["id"], mp], capture_output=True, text=True)
    rec["pass"] = c.stdout.startswith("PASS"); rec["check"] = c.stdout[:400]
    shutil.rmtree(d, ignore_errors=True)
    return rec

if __name__ == "__main__":
    out, models, arms, reps = sys.argv[1], sys.argv[2].split(','), sys.argv[3].split(','), int(sys.argv[4])
    ids = sys.argv[5].split(',') if len(sys.argv) > 5 else None
    tasks = [t for t in TASKS if not ids or t["id"] in ids]
    jobs = [(m, a, t, r) for r in range(reps) for m in models for a in arms for t in tasks]
    with ThreadPoolExecutor(int(os.environ.get("CONC", "8"))) as ex, open(out, "a") as fh:
        for rec in ex.map(lambda j: run_one(*j), jobs):
            fh.write(json.dumps(rec) + "\n"); fh.flush()
            print(rec["model"], rec["arm"], rec["task"], rec["rep"], "PASS" if rec["pass"] else "FAIL",
                  "calls=%d rej=%d bad=%d" % (rec["calls"], rec["rejected"], rec["bad_json"] + rec["bad_input"]),
                  rec["error"] or "", flush=True)
