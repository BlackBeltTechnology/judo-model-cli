# Handoff: judo-model-cli → judo-meta-esm (esm-authoring-api-migration 8.4)

Pinned: `judo-meta-esm 1.2.0.20261027_080318_8ffad7f9_feature_JNG_6380_cli_guidance` (CI build of 8ffad7f9 = 58f4b250 + README).

## Agreed additive change: landed and used by the CLI

| Item | ESM | CLI use |
|---|---|---|
| Binding creators for mapped members | `getCreators(DataMember/OneWayRelationMember/Operation)` names `createAttributeBinding` / `createRelationBinding` / `createOperationBinding` | `create … --set binding=` (0030) |
| Pages on create | `create(ns, EntityType\|TransferObjectType)` runs `fixTransferUi` | `create -t EntityType/TransferObjectType` (0032) |
| Pages follow a rename | `setValue(to, "name")` runs `fixTransferUi` | every TO rename (0032) |
| Creator field, query creators | `getCreators`: `createQuery` / `createComplexQuery`; DEDICATED `designerCall` texts (Claim, MenuItemOperation + OperationForm) | `--set isQuery=true` (0024), D5 dispatch |
| Getter-computed fields | `isFeatureEditable=false` for DataColumn/DataFilter/RelationColumn `name`, TwoWayRelationMember `memberType` | parity test: 0 `readonly` mismatches |

`EsmApiParityTest` (CLI `--schema` vs API) passes with zero mismatches on DebateTest and OperationParametersTest.

## Open on the ESM side (found during migration and reconstruction)

1. **0038 annotation labels.** `getCandidateLabels(to, "appliedAnnotations")` returns `AnnotationImpl@…`. Label annotations by name.
2. **memberType=DERIVED keeps `binding`.** `setValue(mappedMember, "memberType", DERIVED)` leaves the binding; `binding` then does not apply and cannot be cleared (SimpleOrderManagement `CountryDTO.code`). Please confirm what the Designer's MemberType edit does with the binding and copy it.
3. **`getMissingRequiredFeatures`** counts empty lists such as `EnumerationType.members` as missing; the CLI keeps an attribute-only filter.
4. **Relocation** of non-namespace elements has no route (`getRelocationTargets` covers namespace elements only).
5. **ActionGroupTest** (judo-tatami-tests) does not load with this metamodel (`PerformableAction` unknown). Model or metamodel out of step.

Reference history (not ESM defects, no action): `rangeExpression=""`, `filter=""`, `representationComponent`, `customImplementation`, `layout` defaults, page names `Entity_*`/`TransferObject_*`, icon names `format_size`.
