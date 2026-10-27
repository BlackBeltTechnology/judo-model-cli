package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.find;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.ok;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.StructurePackage;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
import hu.blackbelt.judo.meta.esm.ui.UiPackage;
import java.util.List;
import java.util.function.Function;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;

/** Slice 0b: three --schema levels and one valid-set function shared with --set. */
class SchemaDescriberTest {

    private static Function<EObject, String> fqn(MutationFixture f) {
        return o -> "id:" + o.eResource().getURIFragment(o);
    }

    private static SchemaDescriber.Field field(List<SchemaDescriber.Field> fields, String name) {
        return fields.stream().filter(x -> x.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    private static TransferObjectType userView(MutationFixture f) throws Exception {
        create(f, "EntityType", in("container", "M::entities", "name", "User"));
        create(f, "DataMember", in("container", "User", "name", "email"));
        create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
        assertTrue(ok(f.run("mutation { fill(fqn: \"UserView\") { success } }"), "fill"));
        return find(f, TransferObjectType.class, "UserView");
    }

    @Test
    void typeLevelShowsEnumsInlineAndConditionals() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            var fields = SchemaDescriber.describe(StructurePackage.Literals.DATA_MEMBER, null, null, fqn(f));
            assertTrue(field(fields, "memberType").type().matches("enum\\(.*STORED.*DERIVED.*\\)"));
            assertEquals("memberType=DERIVED", field(fields, "getterExpression").conditional());
            assertTrue(field(fields, "dataType").required());
            assertEquals(null, field(fields, "dataType").valid(), "no context: no reference lists");
        }
    }

    @Test
    void placementTypeHasNoContextListTheApiPlacesInstead() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType view = userView(f);
            var fields = SchemaDescriber.describe(UiPackage.Literals.DATA_COLUMN, view.getTable(), null, fqn(f));
            // D3: DataColumn has no create (PLACEMENT route); what the table can place comes from the API
            assertEquals(null, field(fields, "dataFeature").valid());
            assertTrue(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getPlaceableFeatures(view.getTable()).stream()
                .anyMatch(o -> o instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement n && "email".equals(n.getName())));
            assertFalse(field(fields, "name").required(), "computed name is not input");
        }
    }

    @Test
    void elementLevelShowsValuesAndOpsAndChangesNothing() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType view = userView(f);
            DataColumn column = (DataColumn) view.getTable().getColumns().get(0);
            byte[] before = f.bytes();
            var fields = SchemaDescriber.describe(column.eClass(), null, column, fqn(f));
            assertEquals("email", field(fields, "dataFeature").value());
            assertEquals("email", field(fields, "name").value());
            List<String> ops = SchemaDescriber.ops(column.eClass(), fields);
            assertTrue(ops.containsAll(List.of("--set", "--unset", "move", "delete")), ops.toString());
            assertFalse(ops.contains("fill"));
            assertArrayEquals(before, f.bytes(), "--schema is read-only");
        }
    }

    @Test
    void setUsesTheSameValidSet() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectType view = userView(f);
            DataColumn column = (DataColumn) view.getTable().getColumns().get(0);
            String id = "id:" + column.eResource().getURIFragment(column);
            byte[] before = f.bytes();
            JsonNode r = update(f, "DataColumn", id, in("dataFeature", "foo"));
            assertFalse(ok(r, "update"));
            String msg = r.path("data").path("update").path("message").asText();
            var schemaValid = field(SchemaDescriber.describe(column.eClass(), null, column, fqn(f)), "dataFeature").valid();
            assertTrue(msg.contains("valid " + String.join(" \u00b7 ", schemaValid)), msg + " vs " + schemaValid);
            assertArrayEquals(before, f.bytes(), "nothing written");
        }
    }

    @Test
    void superTypesExcludeCycles() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "Base"));
            create(f, "EntityType", in("container", "M::entities", "name", "Child"));
            update(f, "EntityType", "Child", in("_add", java.util.Map.of("superTypes", List.of("Base"))));
            EntityType base = find(f, EntityType.class, "Base");
            EntityType child = find(f, EntityType.class, "Child");
            var valid = field(SchemaDescriber.describe(base.eClass(), null, base, fqn(f)), "superTypes").valid();
            assertFalse(valid.contains(fqn(f).apply(child)), "a subclass is not a valid supertype");
            assertFalse(valid.contains(fqn(f).apply(base)), "nor is the element itself");
        }
    }
}
