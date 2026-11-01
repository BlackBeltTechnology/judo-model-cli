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
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.Group;
import hu.blackbelt.judo.meta.esm.ui.TransferObjectView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;

/** Slice 5b split + atomic GraphQL batch; Slice 5 FQN round-trip. */
class SplitBatchRoundTripTest {

    private static TransferObjectView filledView(MutationFixture f) throws Exception {
        create(f, "EntityType", in("container", "M::entities", "name", "User"));
        create(f, "DataMember", in("container", "User", "name", "email"));
        create(f, "DataMember", in("container", "User", "name", "phone"));
        create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
        JsonNode r = f.run("mutation { fill(fqn: \"UserView\") { success message } }");
        assertTrue(ok(r, "fill"), r.toString());
        return find(f, TransferObjectType.class, "UserView").getView();
    }

    @Test
    void splitCreatesTwoGroupsAndMovesTheExistingComponents() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            TransferObjectView view = filledView(f);
            int before = view.getComponents().size();
            assertTrue(before > 0);
            JsonNode r = f.run("mutation($fqn: String!) { split(fqn: $fqn, layout: \"VERTICAL\") { success message } }",
                Map.of("fqn", "id:" + view.eResource().getURIFragment(view)));
            assertTrue(ok(r, "split"), r.toString());
            assertEquals(2, view.getComponents().size(), "Top + Bottom");
            Group top = (Group) view.getComponents().get(0);
            assertEquals(before, top.getComponents().size(), "existing components moved into the first group");
            assertTrue(r.path("changes").path("created").size() >= 2, r.toString());

            r = f.run("mutation { split(fqn: \"UserView\", layout: \"DIAGONAL\") { success message } }");
            assertFalse(ok(r, "split"));
        }
    }

    @Test
    void graphqlBatchOfCreateMoveUpdateIsAtomic() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            String ok = "mutation { c: create(input: { entityType: { container: \"M::entities\", name: \"B\" } }) { success }"
                + " m: move(fqn: \"M::entities::B\", input: { index: 0 }) { success }"
                + " u: update(fqn: \"M::entities::B\", input: { entityType: { abstract: true } }) { success } }";
            JsonNode r = f.run(ok);
            assertTrue(r.path("data").path("u").path("success").asBoolean(), r.toString());
            EntityType b = find(f, EntityType.class, "B");
            assertTrue(b.isAbstract());
            assertEquals(0, ((List<?>) b.eContainer().eGet(b.eContainingFeature())).indexOf(b));

            byte[] before = f.bytes();
            String bad = "mutation { c: create(input: { entityType: { container: \"M::entities\", name: \"C\" } }) { success }"
                + " m: move(fqn: \"M::entities::C\", input: { index: 0 }) { success }"
                + " u: update(fqn: \"M::entities::C\", input: { entityType: { _unset: [\"noSuchField\"] } }) { success } }";
            r = f.run(bad);
            assertFalse(r.path("data").path("u").path("success").asBoolean(), r.toString());
            assertArrayEquals(before, f.bytes(), "create and move rolled back with the failing update");
        }
    }

    @Test
    void canonicalFqnsAreStableAcrossSaveAndReload() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            filledView(f);
            List<String> fqns = fqns(f, f.esm.getResource());
            Resource reloaded = ModelSnapshots.load(f.bytes(), URI.createURI("urn:reload.model"));
            assertEquals(fqns, fqns(f, reloaded), "save -> reload keeps every canonical FQN");
            assertEquals(fqns.size(), fqns.stream().distinct().count(), "FQNs are unique");
        }
    }

    @Test
    void resolveAllListsEveryMatchInModelOrder() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            create(f, "EntityType", in("container", "M::entities", "name", "B"));
            create(f, "DataMember", in("container", "A", "name", "code"));
            create(f, "DataMember", in("container", "B", "name", "code"));
            var schema = f.esmSchema;
            var all = schema.resolveAll("code");
            assertEquals(2, all.size());
            assertEquals("M::entities::A.code", schema.getFqn(all.get(0)).orElseThrow(), "model order");
            assertEquals(1, schema.resolveAll("M::entities::B.code").size(), "exact FQN");
            EObject first = all.get(0);
            assertEquals(List.of(first), schema.resolveAll("id:" + first.eResource().getURIFragment(first)));
            assertTrue(schema.resolveAll("nope").isEmpty());

            JsonNode r = MutationLayerTest.update(f, "DataMember", "code", in("required", true));
            String msg = r.path("data").path("update").path("message").asText() + r;
            assertTrue(msg.contains("ambiguous") && msg.contains("M::entities::A.code") && msg.contains("M::entities::B.code"), msg);
        }
    }

    private static List<String> fqns(MutationFixture f, Resource r) {
        List<String> out = new ArrayList<>();
        Iterable<EObject> all = r::getAllContents;
        for (EObject o : all) {
            var name = o.eClass().getEStructuralFeature("name");
            if (name == null || o.eGet(name) == null) continue;
            out.add(path(o));
        }
        return out;
    }

    /** Name-path FQN as printed by the CLI ({@code a::b::c}). */
    private static String path(EObject o) {
        StringBuilder sb = new StringBuilder();
        for (EObject c = o; c != null; c = c.eContainer()) {
            var name = c.eClass().getEStructuralFeature("name");
            Object n = name == null ? null : c.eGet(name);
            if (n == null) continue;
            sb.insert(0, sb.length() == 0 ? n.toString() : n + "::");
        }
        return sb.toString();
    }
}
