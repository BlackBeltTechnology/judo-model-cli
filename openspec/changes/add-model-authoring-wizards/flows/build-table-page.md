# Desired-goal flows — the full agent pipeline (new formula)

How a coding agent, over bash, authors a model with the redesigned CLI: read the
**grammar once**, then ride the **`next:` returns** (each is a runnable command with
fields pre-filled and small candidate sets inline). `--schema`/`--candidates` are
**bootstrap + on-demand fallbacks**, never polled.

Conventions:
- `$ ` = what the agent runs; `next:` lines = what the CLI prints (one parseable
  record each: `<MUST|OPT|PICK>  <why>  <runnable command>`).
- `goal:` line = the minimal always-on drift guard (`open-mandatory` gates "done").
- All output is plain ASCII; every element is created the same flat way
  (`create -t <Type> --ns <parentFqn> --set <field>=<value>`); containment = parent FQN.

```
M=app.model        # shown as $M
```

---

## The agent loop (the whole pipeline in one picture)
```
1. judo-cli --help            # ONCE: learn the command grammar + output contract
2. goal push "<intent>"       # set the north-star (drift guard anchors to it)
3. loop:
     run the top `MUST` command from the last `next:` block
     (the command is already runnable; fields + small candidates are inline)
     on error -> run its `fix` line, retry           # 2-part, fail-fast
     when a field needs detail -> --schema <T> / --candidates <field>   # rare fallback
   until `open-mandatory: 0`
4. show --format status        # verify done
5. save
```
After step 1, the agent does **not** call `--schema` again on the guided path — the
returns carry everything needed.

---

## Flow A — Partner list page with operations

### Phase 0 — orient (the only upfront reads)
```
$ judo-cli --help
commands: create -t <Type> --ns <parent> --set <field>=<value> | update <fqn> … | delete | move | relocate
          | fill <toFqn> | show [--type T|--format tree|json|members|status] | apply --file | save | discard
output:   each result prints `next:` with runnable MUST/OPT/PICK commands; errors are `error`/`fix`/`why` on stderr
discover: <cmd> --schema (a type's full properties form) · <cmd> --candidates <field> (a field's valid entries)

$ judo-cli -m $M goal push "Partner list page with row + table actions"
ok  goal set                       goal:"Partner list page with row + table actions"  open-mandatory:0
```

### Phase 1 — domain entity (returns guide every step)
```
$ judo-cli -m $M create -t EntityType --ns app::entities -n Partner --set createable=true --set updateable=true
ok  created  app::entities::Partner   (self-Mapping auto-created -> already a default mapped TO)
next:
  OPT   add attributes                             judo-cli -m $M update app::entities::Partner --add attribute --set name=<id> --set dataType=<String|Boolean|Integer|Email>
  OPT   expose the entity itself (self-mapped)     judo-cli -m $M fill app::entities::Partner
  OPT   scoped projection (filter/subset/actor)    judo-cli -m $M create -t TransferObjectType --ns app::svc -n Partner --set mapping.target=app::entities::Partner
goal:"Partner list page…"  open-mandatory:0
```
The `OPT` line already lists the dataType options inline, so no `--schema` needed:
```
$ judo-cli -m $M update app::entities::Partner --add attribute --set name=name   --set dataType=app::types::String --set required=true
$ judo-cli -m $M update app::entities::Partner --add attribute --set name=vatId  --set dataType=app::types::String
$ judo-cli -m $M update app::entities::Partner --add attribute --set name=active --set dataType=app::types::Boolean --set defaultExpression=true
$ judo-cli -m $M update app::entities::Partner --add operation --set name=toggleActive
ok  4 changes applied to app::entities::Partner
```

### Phase 2 — service TO (mapped) + pages auto-filled

> Optional, not mandatory: the entity is already a self-mapped TO and could be
> filled + exposed directly. We add a separate `app::svc::Partner` here because a
> *service-scoped* projection is the convention for an actor-facing page — it can
> carry its own `mapping.filter`, a member subset, and per-actor CRUD flags without
> touching the domain entity.

```
$ judo-cli -m $M create -t TransferObjectType --ns app::svc -n Partner --set mapping.target=app::entities::Partner --set pages=ALL
ok  created  app::svc::Partner   (TransferObjectType, mapped)
ok  auto      Partner_View_Edit · Partner_Form · Partner_Table   (addAllPages)
ok  auto      filled from members: DataField[name,vatId,active] DataColumn[name,vatId,active] DataFilter[name,vatId,active]
next:
  MUST  surface the page on an actor   judo-cli -m $M create -t Access --ns app::svc::GenericUser --set target=app::svc::Partner --set upper=-1
  PICK  add a row/table action          judo-cli -m $M update app::svc::Partner::Partner_Table --add rowOperation --set operation=<toggleActive>
  OPT   add a mapped operation          judo-cli -m $M update app::svc::Partner --add operation --set operationType=MAPPED --set binding=<toggleActive>
goal:"Partner list page…"  open-mandatory:1
```

### Phase 3 — mapped operation, placed as a row action
```
$ judo-cli -m $M update app::svc::Partner --add operation --set name=toggleActive --set operationType=MAPPED --set binding=toggleActive
ok  created  app::svc::Partner::toggleActive   (MAPPED -> entity toggleActive)
$ judo-cli -m $M update app::svc::Partner::Partner_Table --add rowOperation --set operation=app::svc::Partner::toggleActive --set isBulk=false
ok  created  Partner_Table::toggleActive   (TableOperation, row; OperationForm child auto-created)
goal:"Partner list page…"  open-mandatory:1
```

### Phase 4 — a create operation with an input dialog (error -> fix -> retry)
```
$ judo-cli -m $M update app::svc::Partner --add operation --set name=createWarehouse --set operationType=INSTANCE --set input.target=app::svc::WarehouseInput
error  app::svc::WarehouseInput does not exist; input.target must reference an existing TO
fix    judo-cli -m $M create -t TransferObjectType --ns app::svc -n WarehouseInput
why    operation.md (Parameter.target must reference a TransferObjectType)

$ judo-cli -m $M create -t TransferObjectType --ns app::svc -n WarehouseInput
$ judo-cli -m $M update app::svc::WarehouseInput --add attribute --set name=name --set dataType=app::types::String --set required=true
$ judo-cli -m $M update app::svc::Partner --add operation --set name=createWarehouse --set operationType=INSTANCE --set input.target=app::svc::WarehouseInput
ok  created  app::svc::Partner::createWarehouse   (INSTANCE, input=WarehouseInput)
next:
  MUST  input TO needs a form (the dialog)   judo-cli -m $M fill app::svc::WarehouseInput --pages form
  PICK  surface the op                        judo-cli -m $M create -t OperationForm --ns app::svc::Partner::Partner_View_Edit --set operation=createWarehouse
goal:"Partner list page…"  open-mandatory:2

$ judo-cli -m $M fill app::svc::WarehouseInput --pages form
ok  filled  WarehouseInput_Form  (DataField[name])
$ judo-cli -m $M create -t OperationForm --ns app::svc::Partner::Partner_View_Edit --set operation=createWarehouse
ok  created  …Partner_View_Edit::createWarehouse  (renders WarehouseInput_Form as dialog)
goal:"Partner list page…"  open-mandatory:1
```

### Phase 5 — surface on the actor (here the agent uses a fallback picker)
```
$ judo-cli -m $M create -t ActorType --ns app::svc -n GenericUser --set principal=app::svc::User
ok  created  app::svc::GenericUser

# the next-step listed only `target=app::svc::Partner`; the agent wants to confirm options -> on-demand picker:
$ judo-cli -m $M create -t Access --candidates target
target candidates (TransferObjectTypes): app::svc::Partner · app::svc::User · app::svc::WarehouseInput

$ judo-cli -m $M create -t Access --ns app::svc::GenericUser --set target=app::svc::Partner --set accessType=DERIVED --set upper=-1 --set createable=true
ok  created  app::svc::GenericUser.partners   (Access, list 0..-1)
ok  auto      GenericUser::Menu  (MenuItemAccess -> partners)
goal:"Partner list page…"  open-mandatory:0
```

### Phase 6 — verify + persist
```
$ judo-cli -m $M show --format status
goal:"Partner list page with row + table actions"
open-mandatory: 0   (done)
built: app::svc::Partner table=Partner_Table(cols:3,row-action:toggleActive) create-dialog=createWarehouse(WarehouseInput.form) view=Partner_View_Edit access=GenericUser.partners(list) menu=GenericUser::Menu
$ judo-cli -m $M save
ok  saved  app.model  (18 elements created/changed)
```

---

## Flow B — a derived attribute with JQL (similar shape; shows --schema fallback)

When the agent hits a type/field it hasn't used, it falls back to `--schema` ONCE,
then returns to the guided loop.
```
$ judo-cli -m $M create -t DataMember --schema          # first time with a DERIVED member; learn the form
DataMember: name(text,req) · dataType(ref Type) · memberType(enum STORED|MAPPED|DERIVED|TRANSIENT)
            required(bool) · identifier(bool) · defaultExpression(JQL) · getterExpression(JQL, when memberType=DERIVED)

$ judo-cli -m $M update app::entities::Partner --add attribute \
     --set name=label --set dataType=app::types::String --set memberType=DERIVED \
     --set getterExpression='self.name + " (" + self.vatId + ")"'
ok  created  app::entities::Partner::label   (DERIVED)
next:
  OPT   show the derived value in the table   judo-cli -m $M create -t DataColumn --ns app::svc::Partner::Partner_Table --set dataFeature=<label>
goal:"…"  open-mandatory:0
```

---

## Why this is the desired end state
- **Read the grammar once, then ride the returns.** `--schema`/`--candidates` are
  bootstrap + on-demand fallbacks, not a per-step poll — the `next:` commands are
  self-sufficient (fields pre-filled, small candidate sets inline).
- **One uniform flat create** for every element; containment = parent FQN (mirrors
  the Designer: New child + properties window).
- **`MUST` gates completion** — the agent runs the top `MUST` until `open-mandatory: 0`.
- **Auto-apply** matches the Designer (self-Mapping, page triplet + fill, paired
  MenuItemAccess, OperationForm child of the TableOperation).
- **Self-correcting:** a 2-part `error`/`fix`, fail-fast, fixed in one move.
- Plain ASCII, minimal by default.
