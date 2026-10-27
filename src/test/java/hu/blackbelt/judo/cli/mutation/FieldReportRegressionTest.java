package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.find;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.ok;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
import hu.blackbelt.judo.meta.esm.ui.OperationForm;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Field-report regression cases, with fixtures shaped like a real application model. */
class FieldReportRegressionTest {

    /** User entity with email; mapped view with recalculate() and filled pages. */
    private static TransferObjectType userView(MutationFixture f) throws Exception {
        create(f, "EntityType", in("container", "M::entities", "name", "User"));
        create(f, "DataMember", in("container", "User", "name", "email"));
        create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
        JsonNode op = create(f, "Operation", in("container", "UserView", "name", "recalculate"));
        assertTrue(ok(op, "create"), op.toString());
        JsonNode r = f.run("mutation($fqn: String!) { fill(fqn: $fqn) { success message } }",
            java.util.Map.of("fqn", "UserView"));
        assertTrue(ok(r, "fill"), r.toString());
        return find(f, TransferObjectType.class, "UserView");
    }

    private static <T> T first(MutationFixture f, Class<T> type) {
        Iterable<org.eclipse.emf.ecore.EObject> all = () -> f.esm.getResource().getAllContents();
        for (var o : all) if (type.isInstance(o)) return type.cast(o);
        return null;
    }

    private static String fqnOf(MutationFixture f, org.eclipse.emf.ecore.EObject o) {
        return "id:" + o.eResource().getURIFragment(o);
    }

    @Test
    void operationFormAcceptsFqnAndStoresSimpleName_0005() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            userView(f);
            OperationForm form = first(f, OperationForm.class);
            assertNotNull(form, "fill creates an OperationForm per operation");
            String id = fqnOf(f, form);

            JsonNode r = update(f, "OperationForm", id, in("operation", "M::entities::UserView.recalculate"));
            assertTrue(ok(r, "update"), r.toString());
            assertEquals("recalculate", form.getOperation(), "simple name stored");
            assertNotNull(form.getOperationReference(), "binding resolves");

            byte[] before = f.bytes();
            r = update(f, "OperationForm", id, in("operation", "M::entities::UserView.nope"));
            assertFalse(ok(r, "update"));
            String msg = r.path("data").path("update").path("message").asText();
            // D2: a value outside the API's candidates names the field and value and lists the candidates
            assertTrue(msg.startsWith("error operation: 'M::entities::UserView.nope'") && msg.contains("\nvalid recalculate"), msg);
            assertArrayEquals(before, f.bytes(), "rejected value leaves the form unchanged");
        }
    }

    @Test
    void fallbackNameWidgetsCanBeRenamedComputedOnesCannot_0008() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            userView(f);
            OperationForm form = first(f, OperationForm.class);
            JsonNode r = update(f, "OperationForm", fqnOf(f, form), in("name", "recalcButton"));
            assertTrue(ok(r, "update"), r.toString());
            assertEquals("recalcButton", form.getName());

            DataColumn column = first(f, DataColumn.class);
            assertNotNull(column, "fill creates a DataColumn in the table");
            r = update(f, "DataColumn", fqnOf(f, column), in("name", "x"));
            assertFalse(ok(r, "update"), "computed name: rejected or not even an input field: " + r);
            String text = r.toString();
            assertTrue(text.contains("rename the bound member") || text.contains("name"), text);
        }
    }

    @Test
    void nullAndEmptyAreDifferent_0011() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            userView(f);
            OperationForm form = first(f, OperationForm.class);
            String id = fqnOf(f, form);
            JsonNode r = update(f, "OperationForm", id, in("label", ""));
            assertTrue(ok(r, "update"), r.toString());
            assertEquals("", form.getLabel());
            r = update(f, "OperationForm", id, in("_unset", List.of("label")));
            assertTrue(ok(r, "update"), r.toString());
            assertFalse(form.eIsSet(form.eClass().getEStructuralFeature("label")));

            // EMF Compare sees null == "": the result must still report the change
            create(f, "EntityType", in("container", "M::entities", "name", "Doc"));
            r = update(f, "EntityType", "Doc", in("documentation", ""));
            assertTrue(r.path("changes").path("changed").toString().contains("documentation"),
                "null -> empty is reported as a change: " + r);
        }
    }
}
