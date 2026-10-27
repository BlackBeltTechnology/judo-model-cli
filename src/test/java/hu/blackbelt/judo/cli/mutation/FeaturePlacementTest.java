package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.find;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.ok;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
import hu.blackbelt.judo.meta.esm.ui.DataField;
import hu.blackbelt.judo.meta.esm.ui.DataFilter;
import hu.blackbelt.judo.meta.esm.ui.TableOperation;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;

/** Slice 2: place a feature; the CLI picks the widget EClass (DECISIONS [39]). */
class FeaturePlacementTest {

    static final String PLACE = "mutation($fqn: String!, $features: [String]!, $as: String) { place(fqn: $fqn, "
        + "features: $features, as: $as) { success message } }";

    private static JsonNode place(MutationFixture f, EObject container, List<String> features, String as) throws Exception {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("fqn", "id:" + container.eResource().getURIFragment(container));
        v.put("features", features);
        v.put("as", as);
        return f.run(PLACE, v);
    }

    /** Mapped TO with two attributes and an operation, empty pages (addAllPages only via fill --pages). */
    private static TransferObjectType emptyPages(MutationFixture f) throws Exception {
        create(f, "EntityType", in("container", "M::entities", "name", "User"));
        create(f, "DataMember", in("container", "User", "name", "email"));
        create(f, "DataMember", in("container", "User", "name", "phone"));
        create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
        // row/bulk actions need an INSTANCE operation (EsmPlacement.roles via availableOperationsForTableRow /
        // availableBulkOperationsForTable, the Designer's queries); createOperation makes a STATIC one
        create(f, "Operation", in("container", "UserView", "name", "archive", "operationType", "INSTANCE"));
        TransferObjectType to = find(f, TransferObjectType.class, "UserView");
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addAllPages(to); // pages without widgets
        return to;
    }

    @Test
    void sameAttributeBecomesDataFieldInViewAndDataColumnInTable() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType to = emptyPages(f);
            assertTrue(ok(place(f, to.getView(), List.of("email", "phone"), null), "place"));
            assertTrue(ok(place(f, to.getTable(), List.of("email"), null), "place"));
            assertEquals(2, to.getView().getComponents().stream().filter(DataField.class::isInstance).count(),
                "a list of features in one call");
            assertEquals(1, to.getTable().getColumns().stream().filter(DataColumn.class::isInstance).count());
        }
    }

    @Test
    void asFilterAndTableActionRoles() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType to = emptyPages(f);
            assertTrue(ok(place(f, to.getTable(), List.of("email"), "filter"), "place"));
            assertEquals(1, to.getTable().getFilters().stream().filter(DataFilter.class::isInstance).count());
            JsonNode bulk = place(f, to.getTable(), List.of("archive"), "bulkAction");
            assertTrue(ok(bulk, "place"), bulk.toString());
            TableOperation op = to.getTable().getTableOperations().get(0);
            assertTrue(op.isIsBulk());
            JsonNode row = place(f, to.getTable(), List.of("archive"), "rowAction");
            assertTrue(ok(row, "place"), row.toString());
            assertEquals(1, to.getTable().getRowOperations().size());
        }
    }

    @Test
    void badFeatureOrRoleIsRejectedAndNothingIsWritten() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType to = emptyPages(f);
            byte[] before = f.bytes();
            JsonNode r = place(f, to.getView(), List.of("email", "nope"), null);
            assertFalse(ok(r, "place"));
            String msg = r.path("data").path("place").path("message").asText();
            assertTrue(msg.contains("'nope' is not a feature of UserView") && msg.contains("valid "), msg);
            assertArrayEquals(before, f.bytes(), "email is not placed either (one step)");

            r = place(f, to.getView(), List.of("email"), "filter");
            assertFalse(ok(r, "place"), "--as on a view attribute: " + r);
            r = place(f, to.getTable(), List.of("email"), "bulkAction");
            assertFalse(ok(r, "place"));
            assertTrue(r.path("data").path("place").path("message").asText().contains("valid column \u00b7 filter"), r.toString());
            assertArrayEquals(before, f.bytes());
        }
    }
}
