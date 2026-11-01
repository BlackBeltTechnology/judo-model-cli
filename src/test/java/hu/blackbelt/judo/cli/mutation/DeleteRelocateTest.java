package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.find;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.ok;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.DataField;
import hu.blackbelt.judo.meta.esm.ui.Group;
import java.util.Map;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;

/** Slice 5d: reference-aware delete, dry-run, empty pages, relocate guards. */
class DeleteRelocateTest {

    static final String DELETE = "mutation($fqn: String!, $cascade: Boolean, $emptyPages: Boolean) { delete(fqn: $fqn, "
        + "cascade: $cascade, emptyPages: $emptyPages) { success deletedFqn message } }";
    static final String RELOCATE = "mutation($fqn: String!, $in: RelocateInput!) { relocate(fqn: $fqn, input: $in) "
        + "{ success fqn message } }";

    private static String id(EObject o) {
        return "id:" + o.eResource().getURIFragment(o);
    }

    private static TransferObjectType filled(MutationFixture f) throws Exception {
        create(f, "EntityType", in("container", "M::entities", "name", "User"));
        create(f, "DataMember", in("container", "User", "name", "email"));
        create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
        assertTrue(ok(f.run("mutation { fill(fqn: \"UserView\") { success } }"), "fill"));
        return find(f, TransferObjectType.class, "UserView");
    }

    @Test
    void dryRunReportsAndChangesNothing() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "Lonely"));
            byte[] before = f.bytes();
            JsonNode r = f.dryRun(DELETE, in("fqn", "Lonely", "cascade", false, "emptyPages", false));
            assertTrue(ok(r, "delete"), r.toString());
            assertEquals(1, r.path("changes").path("removed").size(), r.toString());
            assertArrayEquals(before, f.bytes());
        }
    }

    @Test
    void emptyPagesRemovesOnlyEmptyPagesAndKeepsTheTo() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "TransferObjectType", in("container", "M::entities", "name", "Bare"));
            assertTrue(ok(f.run("mutation { fill(fqn: \"Bare\") { success } }"), "fill"));
            TransferObjectType bare = find(f, TransferObjectType.class, "Bare");
            assertNotNull(bare.getView(), "fill created pages for a TO without members");
            TransferObjectType full = filled(f);

            JsonNode r = f.run(DELETE, in("fqn", "M::entities", "cascade", false, "emptyPages", true));
            assertTrue(ok(r, "delete"), r.toString());
            assertNull(bare.getView(), "empty view removed");
            assertNotNull(find(f, TransferObjectType.class, "Bare"), "the TO itself is kept");
            assertNotNull(full.getView(), "non-empty view kept");

            r = f.run(DELETE, in("fqn", "M::entities::User.email", "cascade", false, "emptyPages", true));
            assertFalse(ok(r, "delete"));
        }
    }

    @Test
    void relocateIntoGroupKeepsIdentity() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectView view = new TransferObjectView(filled(f));
            assertTrue(ok(f.run(MutationLayerTest.CREATE.formatted("Group", "group"),
                Map.of("in", in("container", id(view.page()), "name", "box"))), "create"));
            Group box = find(f, Group.class, "box");
            DataField field = view.page().getComponents().stream().filter(DataField.class::isInstance)
                .map(DataField.class::cast).findFirst().orElseThrow();
            String fieldId = id(field);
            JsonNode r = f.run(RELOCATE, Map.of("fqn", fieldId, "in", Map.of("parent", id(box))));
            assertTrue(ok(r, "relocate"), r.toString());
            assertTrue(box.getComponents().contains(field));
            assertEquals(fieldId, id(field), "xmi:id kept");
        }
    }

    @Test
    void relocateRejectsIncompatibleAndDescendantTargets() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectView view = new TransferObjectView(filled(f));
            assertTrue(ok(f.run(MutationLayerTest.CREATE.formatted("Group", "group"),
                Map.of("in", in("container", id(view.page()), "name", "outer"))), "create"));
            Group outer = find(f, Group.class, "outer");
            assertTrue(ok(f.run(MutationLayerTest.CREATE.formatted("Group", "group"),
                Map.of("in", in("container", id(outer), "name", "inner"))), "create"));
            Group inner = find(f, Group.class, "inner");
            byte[] before = f.bytes();

            JsonNode r = f.run(RELOCATE, Map.of("fqn", id(outer), "in", Map.of("parent", id(inner))));
            assertFalse(ok(r, "relocate"), "into its own descendant: " + r);
            r = f.run(RELOCATE, Map.of("fqn", id(outer), "in", Map.of("parent", "M::entities::User")));
            assertFalse(ok(r, "relocate"), "a Group cannot live in an entity: " + r);
            assertArrayEquals(before, f.bytes(), "rejections change nothing");
        }
    }

    /** View page of a filled TO. */
    private record TransferObjectView(TransferObjectType to) {
        hu.blackbelt.judo.meta.esm.ui.TransferObjectView page() {
            return to.getView();
        }
    }
}
