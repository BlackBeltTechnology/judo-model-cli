import json, subprocess, sys, tempfile, shutil, os
ROOT='/tmp/abmock'
S='app::svc::Partner'; E='app::entities::Partner'
T=[
("cx_order_domain","Create an entity `app::entities::Order` with: a required String attribute `orderNo`; an Integer attribute `total`; an attribute `status` of the enumeration `app::types::Status` with default `OPEN`; a required one-way relation `customer` to `app::entities::Partner`; and an operation `cancel`.",
 [["create","-t","EntityType","--ns","app::entities","-n","Order"],
  ["create","-t","DataMember","--ns","app::entities::Order","-n","orderNo","--set","type=String","--set","required=true"],
  ["create","-t","DataMember","--ns","app::entities::Order","-n","total","--set","type=Integer"],
  ["create","-t","DataMember","--ns","app::entities::Order","-n","status","--set","type=app::types::Status","--set","default=OPEN"],
  ["create","-t","OneWayRelationMember","--ns","app::entities::Order","-n","customer","--set","type=app::entities::Partner","--set","required=true"],
  ["create","-t","Operation","--ns","app::entities::Order","-n","cancel"]],[]),
("cx_invoice_page","Build an invoice feature: (1) entity `app::entities::Invoice` with String attribute `number` and Boolean attribute `paid`, plus an operation `markPaid`; (2) transfer object `app::svc::Invoice` mapped to that entity; (3) in its table add columns `number` (String) and `paid` (Boolean, not nullable); (4) in its edit view add field `number` (String, label `Invoice number`) and field `paid` (Boolean, widget CHECKBOX); (5) give the transfer object its own operation `markPaid` and expose it on the table as a ROW table operation named `markPaid` with label `Mark paid`; (6) on actor `app::actors::GenericUser` add an access `invoices` targeting `app::svc::Invoice` with create ALL and update OWNER.",
 [["create","-t","EntityType","--ns","app::entities","-n","Invoice"],
  ["create","-t","DataMember","--ns","app::entities::Invoice","-n","number","--set","type=String"],
  ["create","-t","DataMember","--ns","app::entities::Invoice","-n","paid","--set","type=Boolean"],
  ["create","-t","Operation","--ns","app::entities::Invoice","-n","markPaid"],
  ["create","-t","TransferObjectType","--ns","app::svc","-n","Invoice","--set","entity=app::entities::Invoice"],
  ["create","-t","DataColumn","--ns","app::svc::Invoice::Invoice_Table","-n","number","--set","type=String"],
  ["create","-t","DataColumn","--ns","app::svc::Invoice::Invoice_Table","-n","paid","--set","type=Boolean","--set","nullable=false"],
  ["create","-t","DataField","--ns","app::svc::Invoice::Invoice_View_Edit","-n","number","--set","type=String","--set","label=Invoice number"],
  ["create","-t","DataField","--ns","app::svc::Invoice::Invoice_View_Edit","-n","paid","--set","type=Boolean","--set","widget=CHECKBOX"],
  ["create","-t","Operation","--ns","app::svc::Invoice","-n","markPaid"],
  ["create","-t","TableOperation","--ns","app::svc::Invoice::Invoice_Table","-n","markPaid","--set","operation=app::svc::Invoice::markPaid","--set","type=ROW","--set","label=Mark paid"],
  ["create","-t","Access","--ns","app::actors::GenericUser","-n","invoices","--set","target=app::svc::Invoice","--set","create=ALL","--set","update=OWNER"]],[]),
("cx_refactor_vat","Refactor the VAT id: rename attribute `app::entities::Partner::vatId` to `taxId`; rename the table column `app::svc::Partner::Partner_Table::vatId` to `taxId`, give it label `Tax ID`, and make it the first column of the table; then add a String field `taxId` with label `Tax ID` to `app::svc::Partner::Partner_View_Edit`.",
 [["update",E+"::vatId","--set","name=taxId"],
  ["update",S+"::Partner_Table::vatId","--set","name=taxId","--set","label=Tax ID"],
  ["move",S+"::Partner_Table::taxId","--index","0"],
  ["create","-t","DataField","--ns",S+"::Partner_View_Edit","-n","taxId","--set","type=String","--set","label=Tax ID"]],
 [S+"::Partner_Table"]),
("cx_priority_enum","Introduce priorities: create enumeration `app::types::Priority` with members LOW, MEDIUM, HIGH (in this order, ordinals 0,1,2); add attribute `priority` of that type with default `MEDIUM` to entity `app::entities::Partner`; add a table column `priority` of that type with label `Priority` to `app::svc::Partner::Partner_Table`; add a field `priority` of that type with widget SELECT to `app::svc::Partner::Partner_View_Edit`.",
 [["create","-t","EnumerationType","--ns","app::types","-n","Priority"],
  ["create","-t","EnumerationMember","--ns","app::types::Priority","-n","LOW","--set","ordinal=0"],
  ["create","-t","EnumerationMember","--ns","app::types::Priority","-n","MEDIUM","--set","ordinal=1"],
  ["create","-t","EnumerationMember","--ns","app::types::Priority","-n","HIGH","--set","ordinal=2"],
  ["create","-t","DataMember","--ns",E,"-n","priority","--set","type=app::types::Priority","--set","default=MEDIUM"],
  ["create","-t","DataColumn","--ns",S+"::Partner_Table","-n","priority","--set","type=app::types::Priority","--set","label=Priority"],
  ["create","-t","DataField","--ns",S+"::Partner_View_Edit","-n","priority","--set","type=app::types::Priority","--set","widget=SELECT"]],
 ["app::types::Priority"]),
("cx_view_groups","Lay out `app::svc::Partner::Partner_View_Edit`: add a String field `vatId` with label `VAT`, and a Boolean field `active` with widget CHECKBOX; then create a group `main` (label `Main`) whose members are the fields `name` and `vatId` of that view, and a group `flags` (label `Flags`) whose only member is the field `active`.",
 [["create","-t","DataField","--ns",S+"::Partner_View_Edit","-n","vatId","--set","type=String","--set","label=VAT"],
  ["create","-t","DataField","--ns",S+"::Partner_View_Edit","-n","active","--set","type=Boolean","--set","widget=CHECKBOX"],
  ["create","-t","Group","--ns",S+"::Partner_View_Edit","-n","main","--set","label=Main","--set","members="+S+"::Partner_View_Edit::name,"+S+"::Partner_View_Edit::vatId"],
  ["create","-t","Group","--ns",S+"::Partner_View_Edit","-n","flags","--set","label=Flags","--set","members="+S+"::Partner_View_Edit::active"]],[]),
("cx_cleanup","Clean up: delete the column `name` from `app::svc::Partner::Partner_Table`; delete the entity `app::entities::Address`; make `app::entities::Partner::active` required with default `true`; and set the description of `app::entities::Partner::name` to exactly: Legal name, e.g. \"ACME, Inc.\" (with the double quotes and commas).",
 [["delete",S+"::Partner_Table::name"],["delete","app::entities::Address","--cascade"],
  ["update",E+"::active","--set","required=true","--set","default=true"],
  ["update",E+"::name","--set",'description=Legal name, e.g. "ACME, Inc."']],[]),
("cx_admin_portal","Set up an admin portal: create actor `app::actors::Admin`; create transfer object `app::svc::AdminPartner` mapped to `app::entities::Partner`; give Admin an access `partners` targeting AdminPartner with create, update and delete all set to ALL; and give actor `app::actors::GenericUser` an access `self` targeting `app::svc::Partner` with lower 1, upper 1 and update SELF.",
 [["create","-t","ActorType","--ns","app::actors","-n","Admin"],
  ["create","-t","TransferObjectType","--ns","app::svc","-n","AdminPartner","--set","entity=app::entities::Partner"],
  ["create","-t","Access","--ns","app::actors::Admin","-n","partners","--set","target=app::svc::AdminPartner","--set","create=ALL","--set","update=ALL","--set","delete=ALL"],
  ["create","-t","Access","--ns","app::actors::GenericUser","-n","self","--set","target=app::svc::Partner","--set","lower=1","--set","upper=1","--set","update=SELF"]],[]),
("cx_archive_operation","Wire an archive operation: create transfer object `app::svc::ArchiveInput` mapped to `app::entities::Partner` with a required String attribute `reason`; create transfer object `app::svc::ArchiveResult` mapped to `app::entities::Partner` with a String attribute `archivedAt`; add operation `archive` to `app::svc::Partner` with input ArchiveInput, output ArchiveResult and implementation `custom`; expose it on `app::svc::Partner::Partner_Table` as a TOOLBAR table operation named `archive` with label `Archive…` (with the ellipsis character).",
 [["create","-t","TransferObjectType","--ns","app::svc","-n","ArchiveInput","--set","entity=app::entities::Partner"],
  ["create","-t","DataMember","--ns","app::svc::ArchiveInput","-n","reason","--set","type=String","--set","required=true"],
  ["create","-t","TransferObjectType","--ns","app::svc","-n","ArchiveResult","--set","entity=app::entities::Partner"],
  ["create","-t","DataMember","--ns","app::svc::ArchiveResult","-n","archivedAt","--set","type=String"],
  ["create","-t","Operation","--ns",S,"-n","archive","--set","input=app::svc::ArchiveInput","--set","output=app::svc::ArchiveResult","--set","implementation=custom"],
  ["create","-t","TableOperation","--ns",S+"::Partner_Table","-n","archive","--set","operation="+S+"::archive","--set","type=TOOLBAR","--set","label=Archive…"]],[]),
]
seed=json.load(open(ROOT+'/seed.json'))['nodes']
tasks=json.load(open(ROOT+'/tasks.simple.bak.json'))
for tid,prompt,steps,order in T:
    d=tempfile.mkdtemp(); mp=d+'/m.json'; shutil.copy(ROOT+'/seed.json',mp)
    for s in steps:
        p=subprocess.run([sys.executable,ROOT+'/mockcli','-m',mp]+s,capture_output=True,text=True)
        if p.returncode: sys.exit('%s step %s failed: %s'%(tid,s,p.stderr))
    m=json.load(open(mp))['nodes']; A=[]
    for k in seed:
        if k not in m: A.append({"op":"not_exists","fqn":k})
    for k,n in m.items():
        if k in seed and n['fields']==seed[k]['fields'] and n['eClass']==seed[k]['eClass']: continue
        A+= [{"op":"exists","fqn":k},{"op":"eclass","fqn":k,"eq":n['eClass']},{"op":"parent","fqn":k,"eq":n['parent']}]
        A+= [{"op":"field","fqn":k,"key":f,"eq":v} for f,v in n['fields'].items() if f!='name']
    for k in order: A.append({"op":"child_names","fqn":k,"eq":[m[c]['name'] for c in m[k]['children']]})
    tasks['tasks'].append({"id":tid,"prompt":prompt,"assertions":A,"reference_steps":len(steps)})
    print(tid,len(steps),'steps',len(A),'assertions')
json.dump(tasks,open(ROOT+'/tasks.json','w'),indent=1)
