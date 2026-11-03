#!/usr/bin/env python3
"""Classify the CLI calls of one usability-benchmark run .

usage: usability-analyze.py <calls.jsonl> [--reference <reference.canonical>] [--json]

Each failed call (exit != 0) is classified with fixed rules:
  environment   no jar / daemon cannot start / connection problems
  cli-defect    stack trace or internal exception text, OR the call sets a value (`--set f=v`,
                `-n name`) that occurs for that feature in the reference canonical form
                (`--reference`, written by `model-reconstruction/recon.sh compare ... --dump-reference`),
                the error is about that field or value, and it is not a usage/syntax error
  agent-mistake everything else (usage errors, unknown names/types, `valid`/`fix` rejections)
A failed call is *recovered* when a later call with the same command and target succeeds; the
aid is `valid-fix` (a token from the failed call's `valid`/`fix` lines appears in the recovering
call), else `help` / `schema` / `query` (such a call between the two), else `retry`.
Prints a summary (or JSON with --json).
"""
import json, re, sys, collections

ENV = re.compile(r"no standalone jar|Connection refused|Failed to start|server not initialized|Address already in use|could not start", re.I)
DEFECT = re.compile(r"Exception|\n\s+at [\w.$]+\(|Cannot invoke|NullPointer|IllegalState|ClassCast|Create failed:|internal error", re.I)
USAGE = re.compile(r"Unknown option|Missing required|Usage:|Unmatched argument|Invalid value for option|not an ESM element type|Unknown type|does not resolve|Element not found|Container not found|is ambiguous|not defined for input object|expected key=value|Failed to parse|Invalid syntax", re.I)


def load(path):
    return [json.loads(l) for l in open(path) if l.strip()]


def cmd_and_target(args):
    a = list(args)
    if '-m' in a:
        i = a.index('-m'); del a[i:i + 2]
    if not a:
        return None, None
    verb = a[0]
    rest = [x for x in a[1:] if not x.startswith('-')]
    target = None
    for opt in ('--ns', '-n', '--name', '-t', '--type'):
        if opt in a and a.index(opt) + 1 < len(a):
            target = (target or '') + opt + '=' + a[a.index(opt) + 1] + ' '
    if target is None and rest:
        target = rest[0]
    return verb, (target or '').strip()


def reference_values(path):
    vals = collections.defaultdict(set)
    for l in open(path):
        k, _, v = l.rstrip('\n').partition('=')
        feat = k.rpartition('|')[2]
        vals[feat].add(v)
    return vals


def set_pairs(args):
    out = []
    for i, x in enumerate(args):
        if x in ('--set', '-s') and i + 1 < len(args) and '=' in args[i + 1]:
            out.append(tuple(args[i + 1].split('=', 1)))
        elif x.startswith('--set='):
            out.append(tuple(x[6:].split('=', 1)))
        elif x in ('-n', '--name') and i + 1 < len(args):
            out.append(('name', args[i + 1]))
    return out


def classify(call, refvals):
    text = call.get('out', '') + '\n' + call.get('err', '')
    if ENV.search(text):
        return 'environment'
    if DEFECT.search(text):
        return 'cli-defect'
    if refvals and not USAGE.search(text):
        for f, v in set_pairs(call['args']):
            about_value = re.search(r"\b" + re.escape(f) + r"\b", text) or 'invalid value' in text
            if v in refvals.get(f, ()) and about_value:
                return 'cli-defect'
    return 'agent-mistake'


def hint_tokens(call):
    toks = set()
    for l in (call.get('out', '') + '\n' + call.get('err', '')).splitlines():
        l = l.strip()
        if l.startswith('valid ') or l.startswith('fix '):
            toks.update(t for t in re.split(r"[\s\u00b7,=]+", l[4:] if l.startswith('fix ') else l[6:]) if len(t) > 2)
    return toks


def analyze(calls, refvals=None):
    rows = []
    for i, c in enumerate(calls):
        if c['exit'] == 0:
            continue
        verb, target = cmd_and_target(c['args'])
        cls = classify(c, refvals)
        recovered, aid = False, None
        for j in range(i + 1, len(calls)):
            v2, t2 = cmd_and_target(calls[j]['args'])
            if v2 == verb and calls[j]['exit'] == 0 and (t2 == target or (target and t2 and (target in t2 or t2 in target))):
                recovered = True
                toks = hint_tokens(c)
                if toks and any(t in ' '.join(calls[j]['args']) for t in toks):
                    aid = 'valid-fix'
                else:
                    between = [' '.join(calls[k]['args']) for k in range(i + 1, j)]
                    aid = ('help' if any('--help' in b for b in between) else
                           'schema' if any('--schema' in b for b in between) else
                           'query' if any(re.search(r'\b(query|graphql)\b', b) for b in between) else 'retry')
                break
        rows.append({'index': i, 'command': verb, 'target': target, 'class': cls, 'recovered': recovered, 'aid': aid,
                     'message': (c.get('out', '') + c.get('err', '')).strip().splitlines()[:1]})
    summary = {
        'calls': len(calls),
        'failed': len(rows),
        'by_class': dict(collections.Counter(r['class'] for r in rows)),
        'recovered': sum(1 for r in rows if r['recovered']),
        'aids': dict(collections.Counter(r['aid'] for r in rows if r['recovered'])),
        'help_calls': sum(1 for c in calls if '--help' in c['args']),
        'schema_calls': sum(1 for c in calls if '--schema' in c['args']),
        'total_ms': sum(c.get('ms', 0) for c in calls),
        'top_mistakes': collections.Counter((r['command'], (r['message'] or [''])[0][:90]) for r in rows
                                            if r['class'] == 'agent-mistake').most_common(5),
        'defects': [r for r in rows if r['class'] == 'cli-defect'],
    }
    return rows, summary


def main():
    a = sys.argv[1:]
    if not a:
        print(__doc__); sys.exit(2)
    refvals = reference_values(a[a.index('--reference') + 1]) if '--reference' in a else None
    rows, summary = analyze(load(a[0]), refvals)
    if '--json' in a:
        print(json.dumps({'summary': summary, 'failed': rows}, ensure_ascii=False, indent=1, default=str))
        return
    s = summary
    print(f"calls {s['calls']} failed {s['failed']} by-class {s['by_class']} recovered {s['recovered']} aids {s['aids']}")
    print(f"help-calls {s['help_calls']} schema-calls {s['schema_calls']} cli-time {s['total_ms'] / 1000:.0f}s")
    for (cmd, msg), n in s['top_mistakes']:
        print(f"mistake x{n} {cmd}: {msg}")
    for d in s['defects']:
        print(f"defect #{d['index']} {d['command']} {d['target']}: {(d['message'] or [''])[0]}")


if __name__ == '__main__':
    main()
