#!/usr/bin/env python3
import json, os, shlex, shutil, subprocess, sys, tempfile, time, random
from concurrent.futures import ThreadPoolExecutor
from harness import chat
HERE=os.path.dirname(os.path.abspath(__file__)); ROOT=os.path.dirname(HERE)
TASKS=json.load(open(os.path.join(ROOT,'query-tasks.json')))['tasks']; MAX_TURNS=12
BASE={"type":"object","properties":{"type":{"type":"string"},"ns":{"type":"string"},"where":{"type":"object","additionalProperties":{"type":"string"}},"select":{"type":"array","items":{"type":"string"}},"orderBy":{"type":"string"},"refsTo":{"type":"string"},"groupBy":{"type":"string"},"count":{"type":"boolean"}},"additionalProperties":False}
TOOLS={
 'Q1':{'name':'model_query','description':'Query model nodes with structured filters.','parameters':BASE},
 'Q2':{'name':'judo_query','description':'Run one flat model query command.','parameters':{'type':'object','properties':{'args':{'type':'string'}},'required':['args'],'additionalProperties':False}},
 'Q3':{'name':'judo_graphql','description':'Run one GraphQL model query.','parameters':{'type':'object','properties':{'document':{'type':'string'}},'required':['document'],'additionalProperties':False}},
}
RULES='''\nExact semantics:\n- `type` is one exact EClass. Omit it to query all classes; NEVER use `*`.\n- `ns` means the named node and every recursive descendant by FQN prefix. Use it for "below" or "under".\n- `where` supports exact equality only. It has no `!=`, `startsWith`, wildcard, or nested operators. For non-equality, query the broader set and filter the returned JSON yourself.\n- `refsTo` finds any node with a direct field/reference equal to that FQN.\n- `select` is a list of fqn/eClass/name/parent and/or model field names. Missing model fields return JSON null.\n- `groupBy` is one string field and returns `{value: count}`. `count` without groupBy returns `{"count":N}`.\nTool output is JSON. Finish exactly as requested by the user.\n'''
DOC={
'Q1':'''You answer read-only model questions using model_query. Input fields: type (EClass), ns (FQN prefix), where (exact field/name/parent/eClass matches), select (fqn/eClass/name/parent or model field names), orderBy, refsTo (direct reference search), groupBy, count. Omit unused fields.'''+RULES,
'Q2':'''You answer read-only model questions using judo_query. The JSON input is {"args":"query ..."}. Syntax: query [--type EClass] [--ns FQN] [--where k=v]... [--select fqn,eClass,name,parent,field] [--order-by key] [--refs-to FQN] [--group-by key] [--count]. Quote shell values when needed.'''+RULES,
'Q3':'''You answer read-only model questions using judo_graphql. Input is {"document":"query { nodes(...) }"}. nodes arguments: type, ns, where (object), select (string array), orderBy, refsTo, groupBy, count. Example: query { nodes(type: "DataMember", where: {type: "app::types::String"}, select: ["fqn", "eClass"], orderBy: "fqn") }.'''+RULES}
def argv(arm,a):
 if arm=='Q1':
  v=['query']
  for k,flag in [('type','--type'),('ns','--ns')]:
   if a.get(k): v += [flag,a[k]]
  for k,x in (a.get('where') or {}).items(): v += ['--where',f'{k}={x}']
  if a.get('select'): v += ['--select',','.join(a['select'])]
  for k,flag in [('orderBy','--order-by'),('refsTo','--refs-to'),('groupBy','--group-by')]:
   if a.get(k): v += [flag,a[k]]
  if a.get('count'): v += ['--count']
  return v
 if arm=='Q2': return shlex.split(a['args'])
 return ['graphql',a['document']]
def answer(text):
 i=text.rfind('ANSWER')
 if i<0: raise ValueError('missing ANSWER')
 s=text[i+6:].strip().strip('`').strip()
 if s.startswith('json'): s=s[4:].strip()
 return json.loads(s)
def one(model,arm,t,rep):
 d=tempfile.mkdtemp(); model_path=os.path.join(d,'model.json'); shutil.copy(os.path.join(ROOT,'rich-seed.json'),model_path)
 msgs=[{'role':'system','content':DOC[arm]},{'role':'user','content':t['prompt']}]
 r={'model':model,'arm':arm,'task':t['id'],'rep':rep,'pass':False,'wall_s':0,'llm_s':0,'turns':0,'calls':0,'rejected':0,'bad':0,'tokens':0,'arg_chars':0,'error':None,'log':[]}; T=time.time(); final=''
 try:
  for _ in range(MAX_TURNS):
   z=time.time(); x=chat(model,msgs,TOOLS[arm]); r['llm_s']+=time.time()-z; r['turns']+=1; r['tokens']+=(x.get('usage') or {}).get('completion_tokens',0)
   m=x['choices'][0]['message']; tcs=m.get('tool_calls') or []; final=m.get('content') or ''
   msgs.append({k:v for k,v in m.items() if k in ('role','content','tool_calls')}|{'content':final})
   if not tcs: break
   for tc in tcs:
    raw=tc['function']['arguments']; r['calls']+=1; r['arg_chars']+=len(raw)
    try: a=json.loads(raw); av=argv(arm,a); p=subprocess.run([sys.executable,os.path.join(ROOT,'mockcli'),'-m',model_path]+av,capture_output=True,text=True,timeout=30); out=f'exit {p.returncode}\n{p.stdout}{p.stderr}'; r['rejected']+=p.returncode!=0; r['log'].append({'args':raw,'exit':p.returncode,'error':p.stderr[:200]})
    except Exception as e: r['bad']+=1; out='error '+str(e); r['log'].append({'args':raw,'bad':str(e)})
    msgs.append({'role':'tool','tool_call_id':tc['id'],'content':out[:12000]})
  got=answer(final); r['got']=got; r['pass']=got==t['expected']; r['expected']=t['expected']
 except Exception as e: r['error']=repr(e)[:500]
 r['wall_s']=time.time()-T; shutil.rmtree(d,ignore_errors=True); return r
if __name__=='__main__':
 out,model,reps=sys.argv[1],sys.argv[2],int(sys.argv[3]); jobs=[(model,a,t,n) for n in range(reps) for a in TOOLS for t in TASKS]; random.Random(17).shuffle(jobs)
 with ThreadPoolExecutor(int(os.environ.get('CONC','4'))) as ex,open(out,'w') as f:
  for r in ex.map(lambda j:one(*j),jobs): f.write(json.dumps(r)+'\n');f.flush();print(r['arm'],r['task'],r['rep'],'PASS' if r['pass'] else 'FAIL',f"{r['wall_s']:.0f}s calls={r['calls']} rej={r['rejected']}",r['error'] or '',flush=True)
