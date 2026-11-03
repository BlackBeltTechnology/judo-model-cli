# Handoff: judo-model-cli → judo-meta-esm — page-owner operations as relation-table actions

- **From:** judo-model-cli, branch `feature/JNG-6380_cli_guidance` (rackinspect reconstruction, issue R18; user finding "0019 — A relation table's table action cannot use an operation of the view's own transfer object")
- **To:** judo-meta-esm (authoring / placement API)
- **Status:** implemented in judo-meta-esm (`place-owner-operations-as-table-actions`); verified 2026-11-01 against 1.2.0-SNAPSHOT: all 29 cases placed, R18 312 → 0 lines.
- **Kind:** missing feature. The CLI needs no change; it places whatever the API offers.
- **Impact:** 29 table actions in rackinspect (312 canonical lines, 26% of what is left after the rebuild) can only be made in the JUDO Designer.

## Missing feature, in one sentence

Placing a feature on a **relation table** (a table on a page that shows a relation of the page's transfer object) only offers features of the table's **row** type. It must also offer the **operations of the page's own transfer object** (the "owner"), so they can be placed as **table actions** (the table's toolbar buttons).

## Background

A view or form of transfer object `X` can contain a table that lists `X.someRelation` (rows of type `Y`). The table has two kinds of buttons:

| Button | Runs | On | Offered by the API today |
|---|---|---|---|
| row action / bulk action on `Y` | an operation of `Y` | the selected row(s) | **yes** |
| table action (toolbar) | an operation of `X`, the page owner | the page's object | **no** |

The Designer supports both. Typical owner table actions are "create a new row" (`Offer.createOfferItem` above the `offerItems` table), "import" (`Configuration.importCitiesAndPostalCodes` above `cities`), "add a picture" (`Rack.addPicture` above `pictures`) and "generate rows" (`Offer.generateErrorItems` above `errorItems`). The row exists only through the owner's operation, so the button belongs on the table and not elsewhere on the page.

## What currently happens

The two authoring routes send the user back and forth:

1. Creating the table action directly is refused: *"TableOperation is placed from a transfer-object feature, not created unbound"*. The message tells the user to place it from a feature.
2. Placing from a feature only knows the row type: *"'createOfferItem' is not a feature of OfferItem placeable here — valid …"*. The list of valid features and roles shows only `OfferItem`'s attributes, relations and operations. The owner's operations are missing in every form: simple name, qualified name, and in the role/feature listings.

The API also contradicts itself: its own operation-candidate rules describe a relation table's actions as "operations of the page TO", but the placement listing never offers them.

## Expected behaviour

For a relation table on a page of transfer object `X`, showing relation `X.r` (rows `Y`):

1. **Offered features.** The placeable features of the table also include the operations of `X`, offered in the role **table action** only. They are not offered as columns, filters or row actions.
2. **Naming.** An owner operation can be given by simple name (`createOfferItem`) or qualified name (`…::Offer::createOfferItem`). If `X` and `Y` both have an operation with the same simple name, the simple name for the table-action role means the owner's operation, matching what the Designer shows. The qualified name always disambiguates.
3. **Result of placing.** Same shape the Designer makes (from the reference model):
   ```
   tableOperations[<op>TableOperation]
     operation = X.<op>                      (the owner's operation)
     label     = "<op>(<InputType>[1..1])"    (Designer default, e.g. importCitiesAndPostalCodes(CityPostalCodeImportInput[1..1]))
     operationForm[<op>]
       operation = <op>
       label     = <Op>   (capitalised)
       iconName  = default operation icon
   ```
   The new entry is appended to the table's action order.
4. **Conditions on the button.** The table action's `operationForm.hiddenBy` / `enabledBy` must accept boolean members of the **owner** `X`, as in the reference (`Offer.isDone`, `Offer.isNotLastVersion`, `Offer.lastVersion`, `DefectTicket.addMediaAttachmentHidden`, `FaultRegistry.modifyHidden`, `JobSheet.completionCertificateIsDefined`, …: 17 distinct cases, all owner members). Today these lines are lost along with the button (21 `hiddenBy` and 6 `enabledBy` lines in the rebuild diff).
5. **Which operations.** All of `X`'s operations as the Designer offers them (instance and static, with or without input). Rackinspect uses owner operations with and without an input form. No filtering by return type is needed for parity: `createOfferItem` returns a row type, `importCitiesAndPostalCodes` and `recalculateExpectedQuantities` don't.
6. **Unchanged.** Operations of the row type `Y` stay placeable exactly as today (row and bulk actions). Six reference cases already work: `ElementFault.removeFaultElement`, `JobSheetItem.statusToDone/WontFix/WontStart`, `MediaAttachment.removeMediaAttachment` ×2.
7. **Validation.** A model holding such a table action validates without errors (already true: the Designer-made reference validates).

## Acceptance check (from the CLI, once the snapshot is installed)

```bash
T=rackinspect::services::configuration_service::Configuration::Configuration_View_Edit::tabBar::cityGroup::cities
judo-cli update $T --schema feature            # lists importCitiesAndPostalCodes for role tableAction
judo-cli update $T --add feature --feature importCitiesAndPostalCodes --as tableAction
judo-cli update $T::importCitiesAndPostalCodesTableOperation::importCitiesAndPostalCodes \
  --set hiddenBy=<boolean member of Configuration>
```

Then the rackinspect rebuild (`.pi/skills/model-reconstruction/rebuild.py`) should bring all 29 table actions below in, and the R18 group in `results/rackinspect-reconstruction.md` drops from 312 lines to 0.

Also the user's original case: `JobSheetItem_View_Edit::picturesGroup::repairMediaAttachments` must accept `JobSheetItem.addRepairPicture` as a table action.

## All cases in the reference model (rackinspect, 29)

| Page (view) | Table | Owner operation |
|---|---|---|
| Configuration | cities | importCitiesAndPostalCodes |
| FaultRegistryPanel | myFaultRegisters | createFaultRegistry |
| FaultRegistry | faultHeaders | addRegistryHeader, copyRack, createFaultElementOnRegistry, createRackForFaultRegistry, createWarehouse |
| MyTaskPanel | myFaultRegisters | createFaultRegistry |
| RegistryHeader | elementFaults | createFaultElement |
| RegistryHeader | errorQualificationInstances | addErrorQualificationInstance, generateErrorQualificationsInstances |
| Item | costPrices | createCostPrice |
| JobSheet | subcontractorBids | createSubcontractorBid |
| WorkReport | jobSheetItem | assignJobSheetItem |
| Offer | errorItems | generateErrorItems |
| Offer | offeringItems | createOfferItem, deleteMaterialOfferItems, recalculateExpectedQuantities |
| PriceModifierOfferContainer | priceModifierInstance | createPriceModifier |
| PriceModifierOfferItemContainer | priceModifierInstance | createPriceModifier |
| ExternalSafetyOfficerPanel | myFaultRegistries | createFaultRegistry |
| Partner | defectTicketsOfFaultRecorder | createDefectTicket |
| Partner | myFaultRegistries | createFaultRegistry |
| Partner | proposedPreliminaryElementFaults | createPreliminaryElementFault |
| Partner | validatedPreliminaryElementFaults | createFaultRegistryFromPreliminaryFaults |
| Rack | pictures | addPicture |
| Rack | priceModifierInstances | createPriceModifier |
| DefectTicket | mediaAttachments | addMediaAttachment |
| PreliminaryElementFault | mediaAttachments | addMediaAttachment |

Of the reference's 35 table actions, 29 are owner operations and 6 are row-type operations. The owner case is the common one.

## Out of scope

- No CLI change. `update <table> --add feature … --as tableAction`, `--schema feature` and the error listings are driven by the API's placeable features and roles, so they pick up the feature automatically.
- Columns and filters bound to an inherited reference (R24, 745 lines) are a separate topic: they are leftovers from an older Designer.
