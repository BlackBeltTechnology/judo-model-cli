# Evidence — end-to-end page workflows traced from rackinspect

**Method**: read-only GraphQL queries against the real human-built model
`~/BB/rackinspect/model/rackinspect.model` via
`java -jar judo-model-cli-*-standalone.jar -m <model> graphql '<query>'`.
Every FQN below was returned by a query — these are NOT invented. This file is the
grounding for design.md §1.6 (the generalized recipe) and the
"end-to-end page-building workflows" spec requirement.

The point the workflows prove: a "page" is not one element — it is a **connected
graph** of entity → mapped TO → table/form/view → widgets → operations →
input/output/fault TOs → their forms → actor Access → menu, all wired through
**reference features** (the right-hand column of the wiring map).

---

## Workflow 1 — Partner management (table + row op + multi-tab view with operation dialogs)

### Parts (real FQNs)
- Entity `rackinspect::entities::Partner`
- Service TO `rackinspect::services::partner_service::Partner`
- Table `…::Partner::Partner_Table`; View `…::Partner::Partner_View_Edit`; Form `…::Partner::Partner_Form`
- Row op `Partner.toggleActive` (MAPPED, binding="toggleActive")
- View operations (widgets): `…createWarehouse`, `…createRack`, `…copyRack`
- Input TOs `WarehouseInput`, `RackInput`, `CopyRackInput` (each with a `*_Form`)
- Output TO `rack_service::Rack` (createRack output); Fault TO `error_services::BusinessError`
- Actor `services::GenericUser`; principal TO `user_service::User`
- Access `GenericUser.partners` (create=T,update=T,delete=F, 0..-1); MenuItemAccess in `rackinspectGroup`
- Table columns → DataMembers: name, headquartersFullAddress, vatId, vatIdEu, vatIdGroup, customerSAPCode, vendorSAPCode, active

### Build order (mandatory unless marked)
1. Create entity `entities::Partner`; 2. entity op `Partner.toggleActive`;
3. mapped TO `partner_service::Partner` (mapping.target=entity);
4. DataMembers on TO (binding→entity members);
5. MAPPED op `Partner.toggleActive` (binding="toggleActive");
6. INSTANCE ops `createWarehouse/createRack/copyRack`;
7. input TOs `WarehouseInput/RackInput/CopyRackInput` + members;
8. wire `op.input.target`/`op.output.target`;
9. **[AUTO]** `Partner_Table` created;
10. DataColumns (`dataFeature`→DataMember);
11. row `TableOperation`→`toggleActive` (**[AUTO]** child OperationForm, `operation="toggleActive"`);
12. **[AUTO]** Form+View;
13. fill `Partner_Form` (DataFields, TabularReferenceFields, Groups);
14–17. build `Partner_View_Edit`: tabs with TabularReferenceFields (`relationFeature`→relation), OperationForm widgets (`operation="createWarehouse"` etc.), ActionGroup of createRack/copyRack;
18. build input-TO forms;
19. Access `GenericUser.partners`;
20. MenuItemAccess (`access`→Access, `menuGroup`→rackinspectGroup).

---

## Workflow 2 — User management (table + two row ops, one with a fault)

### Parts
- Entity `entities::User`; TO `user_service::User`; Table/View/Form `User_Table`/`User_View_Edit`/`User_Form`
- Row op 1 `User.toggleActive` (MAPPED); Row op 2 `User.resendInvitation` (INSTANCE, fault=BusinessError)
- Access `GenericUser.users` (C/U/D all T, 0..-1); MenuItemAccess in `SettingsGroup`
- Columns: name, email, primaryPhone, primaryAddress, rolesString, notes, active
- View: top-level `resendInvitation` OperationForm + MainDataGroup + TabBar (userAddresses/userPhones/userEmails/roles), each a TabularReferenceField with rowOperations

### Build order
entity(+ops) → mapped TO(+bound members) → MAPPED op toggleActive → INSTANCE op resendInvitation(+fault) → **[AUTO]** Table → DataColumns → two row TableOperations(+**[AUTO]** OperationForm children) → **[AUTO]** Form/View → fill Form (DataFields + roles TabularReferenceField) → build View (top-level OperationForm, MainDataGroup, TabBar of relation tabs with rowOperations) → Access `GenericUser.users` → MenuItemAccess(`SettingsGroup`).

---

## Workflow 3 — ItemsPanel (singleton panel + derived relation table + create & bulk ops)

### Parts
- Panel TO `item_service::ItemsPanel` (mapping.target=`entities::User` — per-user singleton)
- Item TO `item_service::Item` (mapping.target=`entities::Item`) + `Item_Table`
- Derived relation `ItemsPanel.items` (OneWayRelationMember, DERIVED, 0..-1 → Item, via getterExpression)
- Ops `ItemsPanel.createItem` (input ItemInput), `ItemsPanel.modifyMarkup` (input ModifyMarkupInput); both fault=BusinessError
- Input TOs `ItemInput`, `ModifyMarkupInput` (+ `*_Form`)
- View `ItemsPanel_View_Edit`: createItem + modifyMarkup OperationForms + `items` TabularReferenceField (`relationFeature`→ItemsPanel.items); its columns use **InheritedDataFeatureReference** (`Item.name.inherited`) — column proxies a DataMember from the relation's target TO
- Access `GenericUser.items` (C/U/D all F, **0..1 singleton**); MenuItemAccess in `rackinspectGroup`

### Build order
entity Item → mapped TO Item(+members) → `Item_Table`(+columns) → Panel TO ItemsPanel(mapping=User) → DERIVED relation `ItemsPanel.items`(+getterExpression) → input TOs → INSTANCE ops createItem/modifyMarkup(input/fault wired) → **[AUTO]** Panel Table/View → build View (2 OperationForms + TabularReferenceField with inherited-feature columns) → input-TO forms → Access `GenericUser.items`(0..1) → MenuItemAccess.

---

## Generalized recipe — "build a table page with operations" (8 layers)

```
L1 DOMAIN        EntityType → DataMembers/RelationMembers → entity INSTANCE ops
L2 SERVICE TO    TransferObjectType (mapping.target→entity)
                 → DataMembers (binding→entity / DERIVED getterExpression)
                 → RelationMembers (→ target TO, must exist first)
                 → MAPPED ops (binding=entity op name) + INSTANCE ops
L3 I/O TOs       per dialog op: unmapped input TO (+members); wire
                 op.input.target / op.output.target / op.faults→error TO
L4 TABLE         [AUTO] Table → DataColumns (dataFeature→DataMember)
                 → row TableOperation (operation→Op; [AUTO] OperationForm child)
                 → bulk TableOperation (isBulk=true) [OPTIONAL] → filters [OPTIONAL]
L5 CREATE FORM   [AUTO] Form → DataFields (dataFeature→DataMember)
                 → TabularReferenceFields (relationFeature→RelationMember) → Groups
L6 DETAIL VIEW   [AUTO] View → DataFields/Groups/TabBars
                 → OperationForm widgets (operation="name"; postCallAccessNavigation→Access) [OPT]
                 → per related-collection tab: TabularReferenceField + inner columns + rowOperations
L7 INPUT FORMS   [AUTO] Form per input TO → DataFields/TabularReferenceFields wired to input-TO members
L8 ACTOR ACCESS  Access (target→page TO; C/U/D; list 0..-1 or singleton 0..1)
                 → MenuItemAccess (access→Access; menuGroup→MenuItemGroup)
```

## Reference-wiring map (how parts connect "through features")

| reference | from | to | role |
|---|---|---|---|
| `Mapping.target` | TransferObjectType | EntityType | bind TO to entity |
| `DataMember.binding` | DataMember (TO) | DataMember (entity) | bind attribute |
| `Operation.binding` (MAPPED) | Operation (TO) | entity op name (string) | delegate to entity |
| `DataColumn.dataFeature` | DataColumn (Table) | DataMember | render attribute as column |
| `OperationForm.operation` (String) | OperationForm widget | Operation by name on owning TO | wire button → op |
| `TableOperation.operation` | TableOperation | Operation on TO (or relation target TO) | wire table/row button → op |
| `Operation.input.target` | Operation | TransferObjectType | dialog input data |
| `Operation.output.target` | Operation | TransferObjectType | navigate-on-success target |
| `Operation.faults[].target` | Operation | TransferObjectType | error payload |
| `OperationForm.postCallAccessNavigation` | OperationForm | Access | navigate after call |
| `TabularReferenceField.relationFeature` | TabularReferenceField | RelationMember | embed a relation as a table |
| `DataColumn.dataFeature` (inherited) | inner column | InheritedDataFeatureReference | proxy a target-TO DataMember |
| `Access.target` | Access (ActorType) | TransferObjectType | expose TO as a page |
| `MenuItemAccess.access` | MenuItemAccess | Access | put page in the menu |
| `ActorType.principal` | ActorType | TransferObjectType | logged-in user's TO |

**Cross-cutting facts observed**: list pages use Access `0..-1`; singleton panels use
`0..1`; a panel TO can map an *unrelated* entity (User) and expose data via a
**DERIVED relation + getterExpression**; row operations inside a
TabularReferenceField bind to operations on the **relation's target TO**, not the
page TO; many leaf nodes (Table/Form/View) are platform **[AUTO]**-created and
only the children must be authored.
