#!/usr/bin/env python3
"""Native tool-call A/B: the model only ever emits JSON tool arguments.
usage: harness.py <out.jsonl> <models,comma> <arms,comma> <reps> [task,ids]
"""
import json, os, shlex, shutil, subprocess, sys, tempfile, time, urllib.request
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
PROV = json.load(open(os.path.expanduser('~/.pi/agent/providers.json')))['providers']['local']
TASKS = json.load(open(os.path.join(ROOT, 'tasks.json')))['tasks']
MAX_TURNS = 40

STR = {"type": "string"}
KV = {"type": "object", "additionalProperties": {"anyOf": [STR, {"type": "array", "items": STR}]}}
TOOLS = {
 "T1": {"name": "model_edit", "description": "Edit or inspect the model. See system prompt.",
        "parameters": {"type": "object", "required": ["op"], "properties": {
            "op": {"type": "string", "enum": ["create", "update", "delete", "move", "schema"]},
            "fqn": STR, "type": STR, "ns": STR, "name": STR, "target": STR,
            "set": KV, "unset": {"type": "array", "items": STR}, "add": KV, "remove": KV,
            "cascade": {"type": "boolean"}, "index": {"type": "integer"}}}},
 "T4": None,
 "T2": {"name": "judo_cli", "description": "Run one model command line. See system prompt.",
        "parameters": {"type": "object", "required": ["args"], "properties": {"args": STR}}},
 "T3": {"name": "judo_graphql", "description": "Run one GraphQL document against the model. See system prompt.",
        "parameters": {"type": "object", "required": ["document"], "properties": {"document": STR}}},
}

TOOLS["T4"] = {"name": "model_edit_batch", "description": "Apply one or more model ops atomically. See system prompt.",
               "parameters": {"type": "object", "required": ["ops"], "properties": {
                   "ops": {"type": "array", "minItems": 1, "items": TOOLS["T1"]["parameters"]}}}}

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
            for x in (v if isinstance(v, list) else [v]):
                out += [flag, "%s=%s" % (k, x if isinstance(x, str) else json.dumps(x))]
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

def to_anthropic(messages):
    system, out = "", []
    for m in messages:
        if m["role"] == "system": system = m["content"]; continue
        if m["role"] == "tool":
            blk = {"type": "tool_result", "tool_use_id": m["tool_call_id"], "content": m["content"]}
            if out and out[-1]["role"] == "user" and isinstance(out[-1]["content"], list) and out[-1]["content"][0].get("type") == "tool_result":
                out[-1]["content"].append(blk)
            else: out.append({"role": "user", "content": [blk]})
        elif m["role"] == "assistant":
            c = [{"type": "text", "text": m["content"]}] if m.get("content") else []
            for tc in m.get("tool_calls") or []:
                c.append({"type": "tool_use", "id": tc["id"], "name": tc["function"]["name"], "input": json.loads(tc["function"]["arguments"] or "{}") if tc.get("_valid", True) else {}})
            out.append({"role": "assistant", "content": c or [{"type": "text", "text": "."}]})
        else: out.append({"role": "user", "content": m["content"]})
    return system, out

def chat_anthropic(model, messages, tool):
    system, msgs = to_anthropic(messages)
    body = {"model": model.split("/", 1)[1], "max_tokens": 8192, "temperature": 0.2,
            "system": [{"type": "text", "text": "You are Claude Code, Anthropic's official CLI for Claude."},
                       {"type": "text", "text": system}],
            "messages": msgs, "tools": [{"name": tool["name"], "description": tool["description"], "input_schema": tool["parameters"]}]}
    err = None
    for attempt in range(8):
        tok = json.load(open(os.path.expanduser('~/.pi/agent/auth.json')))["anthropic"]["access"]
        try:
            req = urllib.request.Request("https://api.anthropic.com/v1/messages", data=json.dumps(body).encode(), headers={
                "Authorization": "Bearer " + tok, "anthropic-version": "2023-06-01", "anthropic-beta": "oauth-2025-04-20",
                "content-type": "application/json"})
            r = json.load(urllib.request.urlopen(req, timeout=240)); break
        except urllib.error.HTTPError as e:
            err = RuntimeError("HTTP %d %s" % (e.code, e.read()[:300])); time.sleep(min(120, 10 * 2 ** attempt))
        except Exception as e:
            err = e; time.sleep(min(120, 10 * 2 ** attempt))
    else:
        raise err
    text = "".join(b.get("text", "") for b in r["content"] if b["type"] == "text")
    tcs = [{"id": b["id"], "type": "function", "function": {"name": b["name"], "arguments": json.dumps(b["input"], ensure_ascii=False)}}
           for b in r["content"] if b["type"] == "tool_use"]
    msg = {"role": "assistant", "content": text}
    if tcs: msg["tool_calls"] = tcs
    return {"choices": [{"message": msg}], "usage": {"completion_tokens": r["usage"]["output_tokens"]}}

def chat(model, messages, tool):
    if model.startswith("anthropic/"): return chat_anthropic(model, messages, tool)
    if model.startswith("openai-codex/"):
        payload = {"model": model.split("/", 1)[1], "messages": messages, "tool": tool}
        err = None
        for attempt in range(4):
            p = subprocess.run(["node", os.path.join(HERE, "codex_call.mjs")], input=json.dumps(payload),
                               capture_output=True, text=True, timeout=300)
            if p.returncode == 0:
                return json.loads(p.stdout)
            err = RuntimeError(p.stderr[-1000:])
            time.sleep(5 * (attempt + 1))
        raise err
    body = {"model": model, "stream": False, "messages": messages, "temperature": 0.2,
            "tools": [{"type": "function", "function": tool}]}
    for attempt in range(8):
        try:
            req = urllib.request.Request(PROV['baseUrl'] + '/chat/completions', data=json.dumps(body).encode(),
                  headers={'Authorization': 'Bearer ' + PROV['apiKey'], 'Content-Type': 'application/json'})
            return json.load(urllib.request.urlopen(req, timeout=240))
        except Exception as e:
            err = e; time.sleep(min(120, 10 * 2 ** attempt))
    raise err

def run_one(model, arm, task, rep):
    d = tempfile.mkdtemp(); mp = os.path.join(d, 'model.json')
    shutil.copy(os.path.join(ROOT, 'seed.json'), mp)
    tool = TOOLS[arm]; sysmsg = open(os.path.join(HERE, 'docs-%s.md' % arm)).read()
    msgs = [{"role": "system", "content": sysmsg}, {"role": "user", "content": task["prompt"]}]
    T0 = time.time()
    rec = dict(model=model, arm=arm, task=task["id"], rep=rep, calls=0, mut=0, rejected=0, mut_rejected=0,
               bad_json=0, bad_input=0, ops=0, llm_s=0.0, tool_s=0.0, wall_s=0.0, first_mut_ok=None, out_tokens=0, arg_chars=0, turns=0, log=[], error=None)
    try:
        for turn in range(MAX_TURNS):
            t0 = time.time(); r = chat(model, msgs, tool); rec["llm_s"] += time.time() - t0; rec["turns"] += 1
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
                    t0 = time.time()
                    try:
                        if arm == "T4":
                            ops = a.get("ops")
                            if not isinstance(ops, list) or not ops: raise BadInput("ops must be a non-empty array")
                            argvs = [argv_for("T1", o if isinstance(o, dict) else {}) for o in ops]
                        else:
                            argvs = [argv_for(arm, a)]
                    except BadInput as e:
                        rec["bad_input"] += 1; out = "error %s" % e; ent["res"] = "BADINPUT"
                    else:
                        shutil.copy(mp, mp + ".bak"); outs = []; code = 0; mut = False
                        for i, argv in enumerate(argvs):
                            p = subprocess.run([sys.executable, os.path.join(ROOT, 'mockcli'), '-m', mp] + argv,
                                               capture_output=True, text=True, timeout=30)
                            mut = mut or is_mutation("T1" if arm == "T4" else arm, argv)
                            pre = ("op %d: " % i) if arm == "T4" else ""
                            outs.append(pre + p.stdout + p.stderr)
                            if p.returncode:
                                code = p.returncode
                                if arm == "T4":
                                    shutil.copy(mp + ".bak", mp); outs.append("rolled back: no op applied")
                                break
                        out = "exit %d\n%s" % (code, "".join(outs)); ent["res"] = code; ent["nops"] = len(argvs)
                        rec["ops"] += len(argvs) if code == 0 else 0
                        if code != 0:
                            rec["rejected"] += 1; ent["err"] = outs[-2 if arm == "T4" else -1].strip()[:200]
                            if mut: rec["mut_rejected"] += 1
                        if mut:
                            rec["mut"] += 1
                            if rec["first_mut_ok"] is None: rec["first_mut_ok"] = code == 0
                    rec["tool_s"] += time.time() - t0
                rec["log"].append(ent)
                msgs.append({"role": "tool", "tool_call_id": tc["id"], "content": out[:4000]})
    except Exception as e:
        rec["error"] = repr(e)[:300]
    rec["wall_s"] = time.time() - T0
    c = subprocess.run([sys.executable, os.path.join(ROOT, 'check.py'), task["id"], mp], capture_output=True, text=True)
    rec["pass"] = c.stdout.startswith("PASS"); rec["check"] = c.stdout[:400]
    shutil.rmtree(d, ignore_errors=True)
    return rec

if __name__ == "__main__":
    out, models, arms, reps = sys.argv[1], sys.argv[2].split(','), sys.argv[3].split(','), int(sys.argv[4])
    ids = sys.argv[5].split(',') if len(sys.argv) > 5 else None
    tasks = [t for t in TASKS if not ids or t["id"] in ids]
    import random
    jobs = [(m, a, t, r) for r in range(reps) for m in models for a in arms for t in tasks]
    random.Random(7).shuffle(jobs)
    done = set()
    if os.path.exists(out):
        keep = [l for l in open(out) if not json.loads(l)["error"]]
        open(out, "w").writelines(keep)
        done = {(r["model"], r["arm"], r["task"], r["rep"]) for r in map(json.loads, keep)}
    jobs = [j for j in jobs if (j[0], j[1], j[2]["id"], j[3]) not in done]
    print("todo", len(jobs), "done", len(done), flush=True)
    with ThreadPoolExecutor(int(os.environ.get("CONC", "8"))) as ex, open(out, "a") as fh:
        for rec in ex.map(lambda j: run_one(*j), jobs):
            fh.write(json.dumps(rec) + "\n"); fh.flush()
            print(rec["model"], rec["arm"], rec["task"], rec["rep"], "PASS" if rec["pass"] else "FAIL",
                  "calls=%d rej=%d bad=%d %.0fs" % (rec["calls"], rec["rejected"], rec["bad_json"] + rec["bad_input"], rec["wall_s"]),
                  rec["error"] or "", flush=True)
