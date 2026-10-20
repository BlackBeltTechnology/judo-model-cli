## By arm
| arm | pass | 1st mutation ok | clean runs | calls/run | rejected | rej. mutations | bad tool input | out tok/run | arg chars/call | API err |
|---|---|---|---|---|---|---|---|---|---|---|
| T1 | 160/160 (100%) | 151/160 | 88 | 5.79 | 103 | 27 | 1 | 693 | 68 | 0 |
| T2 | 158/160 (99%) | 147/159 | 88 | 6.22 | 104 | 26 | 0 | 593 | 54 | 0 |
| T3 | 160/160 (100%) | 149/160 | 89 | 5.73 | 101 | 21 | 0 | 698 | 83 | 0 |

## By model x arm
| model/arm | pass | 1st mutation ok | clean runs | calls/run | rejected | rej. mutations | bad tool input | out tok/run | arg chars/call | API err |
|---|---|---|---|---|---|---|---|---|---|---|
| deepseek-v4.1-flash T1 | 32/32 (100%) | 30/32 | 18 | 6.50 | 24 | 6 | 0 | 839 | 67 | 0 |
| deepseek-v4.1-flash T2 | 32/32 (100%) | 30/32 | 16 | 6.72 | 23 | 6 | 0 | 583 | 53 | 0 |
| deepseek-v4.1-flash T3 | 32/32 (100%) | 30/32 | 13 | 7.25 | 35 | 5 | 0 | 861 | 80 | 0 |
| glm-5.3 T1 | 32/32 (100%) | 30/32 | 19 | 5.34 | 16 | 6 | 0 | 574 | 69 | 0 |
| glm-5.3 T2 | 31/32 (97%) | 28/31 | 20 | 6.00 | 15 | 5 | 0 | 461 | 55 | 0 |
| glm-5.3 T3 | 32/32 (100%) | 27/32 | 20 | 5.53 | 19 | 10 | 0 | 636 | 86 | 0 |
| kimi-k2.6 T1 | 32/32 (100%) | 30/32 | 16 | 3.81 | 20 | 6 | 0 | 509 | 74 | 0 |
| kimi-k2.6 T2 | 32/32 (100%) | 29/32 | 16 | 4.12 | 19 | 5 | 0 | 569 | 57 | 0 |
| kimi-k2.6 T3 | 32/32 (100%) | 31/32 | 19 | 3.34 | 14 | 2 | 0 | 623 | 94 | 0 |
| qwen3.8-flash T1 | 32/32 (100%) | 30/32 | 17 | 6.91 | 21 | 4 | 0 | 845 | 66 | 0 |
| qwen3.8-flash T2 | 31/32 (97%) | 31/32 | 21 | 6.88 | 18 | 4 | 0 | 644 | 53 | 0 |
| qwen3.8-flash T3 | 32/32 (100%) | 29/32 | 18 | 6.62 | 19 | 4 | 0 | 761 | 81 | 0 |
| qwen3.8-max T1 | 32/32 (100%) | 31/32 | 18 | 6.38 | 22 | 5 | 1 | 697 | 66 | 0 |
| qwen3.8-max T2 | 32/32 (100%) | 29/32 | 15 | 7.38 | 29 | 6 | 0 | 710 | 53 | 0 |
| qwen3.8-max T3 | 32/32 (100%) | 32/32 | 19 | 5.91 | 14 | 0 | 0 | 609 | 81 | 0 |

## Pass by task (T1/T2/T3, out of n each)
- access_generic_user: 10/10 / 10/10 / 10/10
- add_attribute: 10/10 / 10/10 / 10/10
- data_column_active: 10/10 / 10/10 / 10/10
- datafield_label: 10/10 / 10/10 / 10/10
- delete_column_cascade: 10/10 / 10/10 / 10/10
- enum_with_members: 10/10 / 10/10 / 10/10
- group_with_datafield: 10/10 / 10/10 / 10/10
- multi_step: 10/10 / 10/10 / 10/10
- one_way_relation: 10/10 / 9/10 / 10/10
- operation_with_input: 10/10 / 10/10 / 10/10
- quoted_value: 10/10 / 10/10 / 10/10
- rename_attribute: 10/10 / 10/10 / 10/10
- reorder_column: 10/10 / 10/10 / 10/10
- table_operation_row: 10/10 / 9/10 / 10/10
- to_for_address: 10/10 / 10/10 / 10/10
- unset_default: 10/10 / 10/10 / 10/10

## Failures
- qwen3.8-flash T2 one_way_relation r0:  FAIL one_way_relation   - expected {"eq": "OneWayRelationMember", "fqn": "app::entities::Partner::address", "op": "eclass"}     got      eclass=DataMember 
- glm-5.3 T2 table_operation_row r1:  FAIL table_operation_row   - expected {"fqn": "app::svc::Partner::Partner_Table::ToggleActive", "op": "exists"}     got      absent   - expected {"eq": "TableOperation", "fqn": "app::svc::Partner::Partner_Table::ToggleAc

## Rejection / bad-input messages by arm
### T1
- 13x error unknown type or node 'TransferObject'
- 11x error unknown type or node 'Entity'
- 9x error unknown type 'Table'
- 9x error unknown type 'View'
- 9x error unknown type or node 'Relation'
- 8x error unknown type or node 'app'
- 8x error ambiguous reference 'name': app::entities::Partner::name, app::s
- 6x error unknown type or node 'Enumeration'
- 5x error unknown type or node 'Enum'
- 4x error unknown type or node 'EnumMember'
- 4x error unknown type or node 'Column'
- 4x error unknown type or node 'AccessEntry'
### T2
- 12x error unknown type or node 'TransferObject'
- 8x error unknown type or node 'Enumeration'
- 8x error unknown type 'Table'
- 7x error ambiguous reference 'name': app::entities::Partner::name, app::s
- 7x error unknown type or node 'Entity'
- 6x error unknown type or node 'Relation'
- 5x error unknown type or node 'app'
- 4x error unknown type 'View'
- 4x error unknown type or node 'app::entities::Address::name'
- 3x error unknown type or node 'AccessEntry'
- 3x error unknown type or node 'app::entities::Address::street'
- 2x error unknown type or node 'Package'
### T3
- 15x error graphql: expected field name, got 'document'
- 7x error unknown type 'Relation'
- 6x error unknown type 'Column'
- 6x error unknown node 'app'
- 5x error unknown type 'TransferObject'
- 5x error unknown type 'Table'
- 5x error unknown type 'AccessEntry'
- 4x error unknown type 'OperationType'
- 4x error ambiguous reference 'name': app::entities::Partner::name, app::s
- 4x error unknown type 'EnumType'
- 4x error unknown type 'Enumeration'
- 3x error graphql: unexpected character '\'
