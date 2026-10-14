## Summary by arm

### Simple tasks (16, 1 rep)
| arm | pass | clean (no rejection) | wall s median / p90 | LLM s/run | turns/run | tool calls/run | ops applied/run | rejected/run | runs w/ encoding err | out tok/run | arg chars/call |
|---|---|---|---|---|---|---|---|---|---|---|---|
| T1 structured, 1 op/call | 16/16 (100%) | 10 | 9 / 16 | 9 | 4.2 | 3.7 | 3.2 | 0.50 | 0 | 128 | 69 |
| T2 command string | 16/16 (100%) | 9 | 8 / 20 | 10 | 4.6 | 3.9 | 3.4 | 0.50 | 1 | 118 | 57 |
| T3 GraphQL string | 16/16 (100%) | 11 | 7 / 15 | 7 | 3.5 | 2.5 | 2.1 | 0.44 | 0 | 128 | 125 |
| T4 structured batch | 14/16 (88%) | 10 | 6 / 17 | 7 | 3.6 | 2.6 | 3.0 | 0.62 | 0 | 140 | 137 |

### Complex tasks (8, 3 reps)
| arm | pass | clean (no rejection) | wall s median / p90 | LLM s/run | turns/run | tool calls/run | ops applied/run | rejected/run | runs w/ encoding err | out tok/run | arg chars/call |
|---|---|---|---|---|---|---|---|---|---|---|---|
| T1 structured, 1 op/call | 20/24 (83%) | 3 | 15 / 30 | 17 | 6.2 | 13.2 | 11.1 | 2.04 | 0 | 476 | 77 |
| T2 command string | 24/24 (100%) | 6 | 23 / 36 | 24 | 8.9 | 15.8 | 13.4 | 2.38 | 3 | 511 | 65 |
| T3 GraphQL string | 22/24 (92%) | 4 | 10 / 29 | 14 | 5.4 | 4.9 | 3.5 | 1.38 | 3 | 601 | 377 |
| T4 structured batch | 16/24 (67%) | 5 | 8 / 35 | 14 | 4.8 | 4.3 | 9.9 | 1.42 | 0 | 634 | 490 |

## Complex: per model (pass, median wall s, turns/run)
| model | T1 | T2 | T3 | T4 |
|---|---|---|---|---|
| gpt-5.6-luna | 20/24 · 15s · 6.2 | 24/24 · 23s · 8.9 | 22/24 · 10s · 5.4 | 16/24 · 8s · 4.8 |

## Simple: per model (pass, median wall s, turns/run)
| model | T1 | T2 | T3 | T4 |
|---|---|---|---|---|
| gpt-5.6-luna | 16/16 · 9s · 4.2 | 16/16 · 8s · 4.6 | 16/16 · 7s · 3.5 | 14/16 · 6s · 3.6 |

## Complex: per task (pass · median wall s · median turns)
| task | ref steps | T1 | T2 | T3 | T4 |
|---|---|---|---|---|---|
| cx_admin_portal | 4 | 3/3 · 9 · 5 | 3/3 · 14 · 7 | 3/3 · 14 · 4 | 3/3 · 8 · 4 |
| cx_archive_operation | 6 | 3/3 · 15 · 6 | 3/3 · 30 · 10 | 3/3 · 13 · 6 | 3/3 · 8 · 4 |
| cx_cleanup | 4 | 3/3 · 7 · 2 | 3/3 · 7 · 3 | 3/3 · 6 · 4 | 3/3 · 5 · 3 |
| cx_invoice_page | 12 | 2/3 · 39 · 13 | 3/3 · 47 · 21 | 2/3 · 29 · 11 | 1/3 · 59 · 14 |
| cx_order_domain | 6 | 3/3 · 15 · 5 | 3/3 · 29 · 10 | 3/3 · 7 · 4 | 3/3 · 10 · 4 |
| cx_priority_enum | 7 | 3/3 · 12 · 6 | 3/3 · 23 · 10 | 3/3 · 10 · 4 | 3/3 · 8 · 4 |
| cx_refactor_vat | 4 | 3/3 · 15 · 4 | 3/3 · 21 · 7 | 2/3 · 10 · 4 | 0/3 · 4 · 2 |
| cx_view_groups | 4 | 0/3 · 27 · 8 | 3/3 · 25 · 7 | 3/3 · 13 · 6 | 0/3 · 14 · 5 |

## Failures
- gpt-5.6-luna T1 cx_invoice_page r0 (39s, 13 turns):  FAIL cx_invoice_page   - expected {"fqn": "app::svc::Invoice::Invoice_Table::markPaid", "op": "exists"}     got      absent   - expected {"eq": "TableOperation", "fqn": "app::svc::Invoice::Invoice_Tab
- gpt-5.6-luna T3 cx_invoice_page r1 (47s, 11 turns):  FAIL cx_invoice_page   - expected {"fqn": "app::svc::Invoice::Invoice_Table::markPaid", "op": "exists"}     got      absent   - expected {"eq": "TableOperation", "fqn": "app::svc::Invoice::Invoice_Tab
- gpt-5.6-luna T3 cx_refactor_vat r0 (11s, 3 turns):  FAIL cx_refactor_vat   - expected {"eq": "DataField", "fqn": "app::svc::Partner::Partner_View_Edit::taxId", "op": "eclass"}     got      eclass=DataMember   - expected {"eq": "TEXT", "fqn": "app::svc:
- gpt-5.6-luna T4 cx_invoice_page r0 (59s, 16 turns):  FAIL cx_invoice_page   - expected {"fqn": "app::actors::GenericUser::invoices", "op": "exists"}     got      absent   - expected {"eq": "Access", "fqn": "app::actors::GenericUser::invoices", "op": "ec
- gpt-5.6-luna T4 cx_invoice_page r1 (73s, 14 turns):  FAIL cx_invoice_page   - expected {"fqn": "app::svc::Invoice::Invoice_Table::markPaid", "op": "exists"}     got      absent   - expected {"eq": "TableOperation", "fqn": "app::svc::Invoice::Invoice_Tab
- gpt-5.6-luna T4 cx_view_groups r2 (16s, 5 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T4 cx_view_groups r1 (14s, 4 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T4 cx_refactor_vat r1 (8s, 2 turns):  FAIL cx_refactor_vat   - expected {"eq": "DataField", "fqn": "app::svc::Partner::Partner_View_Edit::taxId", "op": "eclass"}     got      eclass=DataMember   - expected {"eq": "TEXT", "fqn": "app::svc:
- gpt-5.6-luna T1 cx_view_groups r1 (28s, 9 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T4 cx_refactor_vat r2 (4s, 2 turns):  FAIL cx_refactor_vat   - expected {"eq": "DataField", "fqn": "app::svc::Partner::Partner_View_Edit::taxId", "op": "eclass"}     got      eclass=DataMember   - expected {"eq": "TEXT", "fqn": "app::svc:
- gpt-5.6-luna T4 cx_refactor_vat r0 (4s, 2 turns):  FAIL cx_refactor_vat   - expected {"eq": "DataField", "fqn": "app::svc::Partner::Partner_View_Edit::taxId", "op": "eclass"}     got      eclass=DataMember   - expected {"eq": "TEXT", "fqn": "app::svc:
- gpt-5.6-luna T4 cx_view_groups r0 (10s, 5 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T1 cx_view_groups r0 (27s, 8 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T1 cx_view_groups r2 (8s, 5 turns):  FAIL cx_view_groups   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name", "app::svc::Partner::Partner_View_Edit::vatId"], "fqn": "app::svc::Partner::Partner_View_Edit::main", "key": "memb
- gpt-5.6-luna T4 to_for_address r0 (25s, 10 turns):  FAIL to_for_address   - expected {"fqn": "app::svc::Address", "op": "exists"}     got      absent   - expected {"eq": "TransferObjectType", "fqn": "app::svc::Address", "op": "eclass"}     got      MIS
- gpt-5.6-luna T4 group_with_datafield r0 (7s, 4 turns):  FAIL group_with_datafield   - expected {"eq": ["app::svc::Partner::Partner_View_Edit::name"], "fqn": "app::svc::Partner::Partner_View_Edit::Main", "key": "members", "op": "field"}     got      field m

## Most common rejections per arm
### T1
- 9x error unknown type or node 'TransferObject'
- 6x error unknown type or node 'Entity'
- 6x error unknown type 'Table'
- 6x error unknown type 'View'
- 4x error unknown type or node 'Relation'
- 4x error unknown type or node 'Actor'
- 4x error unknown type or node 'Enumeration'
- 3x error unknown type or node 'Field'
### T2
- 11x error unknown type or node 'TransferObject'
- 7x error unknown type or node 'Entity'
- 6x error unknown type or node 'Actor'
- 5x error unexpected argument '--add'
- 4x error unknown type or node 'Field'
- 4x error unknown type or node 'Enumeration'
- 4x error unknown type 'Table'
- 3x error unknown type or node 'Attribute'
### T3
- 7x error unknown type 'Table'
- 3x error unknown type 'ViewField'
- 3x error unknown type 'EnumerationLiteral'
- 2x error unknown type 'AccessType'
- 2x error unknown type 'TableColumn'
- 2x error unknown type 'EditView'
- 2x error unknown node 'app::svc::Partner::Partner_Edit'
- 2x error unknown type 'ReferenceMember'
### T4
- 5x op 5: error unknown type 'Table'
- 4x op 6: error unknown type 'Table'
- 3x op 2: error unknown type or node 'Relation'
- 2x op 0: error unknown type or node 'Enumeration'
- 2x op 5: error unknown type 'Mapping'
- 2x op 0: error unknown type or node 'TransferObject'
- 2x op 2: error unknown type or node 'AccessType'
- 2x op 1: error unknown type 'Table'
