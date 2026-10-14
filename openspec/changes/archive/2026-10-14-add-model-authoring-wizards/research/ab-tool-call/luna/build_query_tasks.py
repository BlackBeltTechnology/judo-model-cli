#!/usr/bin/env python3
import json, subprocess, sys
ROOT='/tmp/abmock'; M=ROOT+'/rich-seed.json'
def q(args):
 p=subprocess.run([sys.executable,ROOT+'/mockcli','-m',M,'query']+args,capture_output=True,text=True,check=True)
 return json.loads(p.stdout)
def only(rows, keys): return [{k:r.get(k) for k in keys} for r in rows]
tasks=[]
def add(id,prompt,args,post=lambda x:x): tasks.append({'id':id,'prompt':prompt+' Return exactly `ANSWER <JSON>` with no explanation.','expected':post(q(args))})
add('qq_string_entity_members','Find every DataMember below `app::entities` whose type is `app::types::String`. Return a sorted JSON array of FQNs.',
 ['--type','DataMember','--ns','app::entities','--where','type=app::types::String','--select','fqn','--order-by','fqn'], lambda r:[x['fqn'] for x in r])
add('qq_refs_partner','Find every model node that directly references `app::entities::Partner`. Return a sorted JSON array of objects with `fqn` and `eClass`.',
 ['--refs-to','app::entities::Partner','--select','fqn,eClass','--order-by','fqn'])
add('qq_invoice_counts','Count nodes below `app::svc::Invoice`, grouped by eClass. Return one JSON object mapping eClass to count.',
 ['--ns','app::svc::Invoice','--group-by','eClass'])
add('qq_ambiguous_name','Find every node whose simple name is `name`. Return a sorted JSON array with `fqn`, `eClass`, and `parent`.',
 ['--where','name=name','--select','fqn,eClass,parent','--order-by','fqn'])
add('qq_access_permissions','Find every Access and report only those whose update permission is not NONE. Return a sorted JSON array with `fqn`, `target`, and `update`.',
 ['--type','Access','--select','fqn,target,update','--order-by','fqn'], lambda r:[x for x in r if x['update']!='NONE'])
add('qq_operation_io','Find every Operation. Return a sorted JSON array with `fqn`, `input`, `output`, and `implementation`; use JSON null for unset fields.',
 ['--type','Operation','--select','fqn,input,output,implementation','--order-by','fqn'])
add('qq_status_references','Find every node that directly references enumeration `app::types::Status`. Return a sorted JSON array with `fqn` and `eClass`.',
 ['--refs-to','app::types::Status','--select','fqn,eClass','--order-by','fqn'])
add('qq_invoice_columns','List the DataColumns below `app::svc::Invoice::Invoice_Table`. Return a sorted JSON array with `fqn`, `type`, `nullable`, and `label`; use JSON null for unset fields.',
 ['--type','DataColumn','--ns','app::svc::Invoice::Invoice_Table','--select','fqn,type,nullable,label','--order-by','fqn'])
json.dump({'tasks':tasks},open(ROOT+'/query-tasks.json','w'),indent=1)
for t in tasks: print(t['id'],json.dumps(t['expected'],ensure_ascii=False))
