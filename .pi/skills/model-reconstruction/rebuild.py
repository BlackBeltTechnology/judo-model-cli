#!/usr/bin/env python3
"""Wave runner: plan (recon.sh plan) -> run every command through the CLI -> save -> compare, until
nothing is left to do or a wave makes no progress.
usage: rebuild.py <reference.model> <work.model> <outdir> [--waves N] [--scope p]...
Writes <outdir>/calls.jsonl (every command, exit, output), waves.log, plan-<n>.jsonl, diff.txt."""
import json, os, subprocess, sys, time
here = os.path.dirname(os.path.abspath(__file__))
repo = os.path.abspath(os.path.join(here, '../../..'))
jar = [os.path.join(repo, 'target', f) for f in os.listdir(os.path.join(repo, 'target')) if f.endswith('-standalone.jar')][0]
recon = os.path.join(here, 'recon.sh')
ref, work, outdir = sys.argv[1:4]
rest = sys.argv[4:]; waves = 30; scopes = []
i = 0
while i < len(rest):
    if rest[i] == '--waves': waves = int(rest[i + 1]); i += 2
    elif rest[i] == '--scope': scopes += ['--scope', rest[i + 1]]; i += 2
    else: sys.exit('unknown option ' + rest[i])
os.makedirs(outdir, exist_ok=True)
calls = open(os.path.join(outdir, 'calls.jsonl'), 'a')
log = open(os.path.join(outdir, 'waves.log'), 'a')
def say(s):
    print(s, flush=True); log.write(s + '\n'); log.flush()
EDITS = {'create', 'update', 'delete', 'move', 'fill', 'relocate', 'split'}
def cli(args):
    t = time.time()
    p = subprocess.run(['java', '-jar', jar, '-q', '-m', work] + args + (['--no-check'] if args and args[0] in EDITS else []), capture_output=True, text=True)
    return p.returncode, (p.stdout + p.stderr).strip(), time.time() - t
def score():
    p = subprocess.run([recon, 'compare', ref, work, '--limit', '0'] + scopes, capture_output=True, text=True)
    open(os.path.join(outdir, 'diff.txt'), 'w').write(p.stdout)
    return p.stdout.splitlines()[0] if p.stdout else p.stderr[-300:]
last = None
for w in range(1, waves + 1):
    p = subprocess.run([recon, 'plan', ref, work] + scopes, capture_output=True, text=True)
    if p.returncode != 0: say('plan failed: ' + p.stderr[-2000:]); break
    lines = [json.loads(l) for l in p.stdout.splitlines() if l.strip()]
    open(os.path.join(outdir, f'plan-{w}.jsonl'), 'w').write(p.stdout)
    cmds = [l for l in lines if 'args' in l and l['kind'] != 'skip']
    sig = json.dumps(cmds)
    say(f'wave {w}: {lines[-1].get("summary")}')
    if not cmds: say('nothing left to do'); break
    if sig == last: say('no progress: same plan as the previous wave'); break
    last = sig
    fails = 0; t0 = time.time()
    for n, c in enumerate(cmds, 1):
        code, out, dt = cli(c['args'])
        if code != 0: fails += 1
        calls.write(json.dumps({'wave': w, 'kind': c['kind'], 'path': c['path'], 'args': c['args'], 'exit': code, 'out': out if len(out) <= 2500 else out[:1200] + ' […] ' + out[-1200:], 'sec': round(dt, 2)}) + '\n'); calls.flush()
        ops = [(c['args'][i], c['args'][i + 1]) for i in range(2, len(c['args']) - 1, 2) if c['args'][i] in ('--set', '--unset')]
        if code != 0 and c['kind'] == 'update' and len(ops) > 1:
            # one rejected field rolls the whole update back: retry the fields one by one
            for op in ops:
                a = c['args'][:2] + list(op)
                code3, out3, dt3 = cli(a)
                calls.write(json.dumps({'wave': w, 'kind': 'update-split', 'path': c['path'], 'args': a, 'exit': code3, 'out': out3[:1500], 'sec': round(dt3, 2)}) + '\n'); calls.flush()
        if n % 200 == 0:
            code2, out2, _ = cli(['save'])
            say(f'  {n}/{len(cmds)} done, {fails} failed, {time.time() - t0:.0f}s' + ('' if code2 == 0 else ' save failed: ' + out2[-300:]))
    code2, out2, _ = cli(['save'])
    say(f'  wave {w}: {len(cmds)} commands, {fails} failed, {time.time() - t0:.0f}s; save exit {code2}')
    say('  ' + score())
say('final ' + score())
