package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.structure.TwoWayRelationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;

/**
 * End-to-end mutation layer: GraphQL documents (as built by the flat commands, values as
 * variables) through CrossModelSchema → EsmMutations → EsmMutator → EsmUtils, inside one
 * EsmEditingSession step per document.
 */
class MutationLayerTest {

    static final String CREATE = "mutation($in: %sCreateInput!) { create(input: { %s: $in }) "
        + "{ success fqn type message } }";
    static final String UPDATE = "mutation($fqn: String!, $in: %sUpdateInput!) { update(fqn: $fqn, "
        + "input: { %s: $in }) { success fqn type message } }";
    static final String DELETE = "mutation($fqn: String!, $cascade: Boolean) { delete(fqn: $fqn, "
        + "cascade: $cascade) { success deletedFqn message } }";

    static JsonNode create(MutationFixture f, String type, Map<String, Object> in) throws Exception {
        return f.run(String.format(CREATE, type, camel(type)), Map.of("in", in));
    }

    static JsonNode update(MutationFixture f, String type, String fqn, Map<String, Object> in) throws Exception {
        return f.run(String.format(UPDATE, type, camel(type)), Map.of("fqn", fqn, "in", in));
    }

    static Map<String, Object> in(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static String camel(String s) {
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    static boolean ok(JsonNode r, String field) {
        return !r.has("errors") && r.path("data").path(field).path("success").asBoolean(false);
    }

    @SuppressWarnings("unchecked")
    static <T extends EObject> T find(MutationFixture f, Class<T> type, String name) {
        Iterable<EObject> all = () -> f.esm.getResource().getAllContents();
        return (T) StreamSupport.stream(all.spliterator(), false)
            .filter(type::isInstance)
            .filter(o -> o.eClass().getEStructuralFeature("name") != null
                && name.equals(o.eGet(o.eClass().getEStructuralFeature("name"))))
            .findFirst().orElse(null);
    }

    @Test
    void entityCreateUsesEsmUtilsAndReportsAutoChildren() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            JsonNode r = create(f, "EntityType", in("container", "M::entities", "name", "Partner"));
            assertTrue(ok(r, "create"), r.toString());
            EntityType partner = find(f, EntityType.class, "Partner");
            assertNotNull(partner.getMapping(), "EsmUtils.createEntity adds the self-Mapping");
            assertEquals(partner, partner.getMapping().getTarget());
            assertFalse(partner.isCreateable(), "Designer default: CRUD off");
            JsonNode created = r.path("changes").path("created");
            assertEquals(1, created.size(), r.toString());
            assertEquals("EntityType", created.get(0).path("eClass").asText());
            assertTrue(created.get(0).path("detail").asText().startsWith("+"), "auto children folded: " + r);
            assertTrue(f.tx.isDirty());
        }
    }

    @Test
    void twoWayRelationGetsItsPartnerAndOperationItsOutput() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            create(f, "EntityType", in("container", "M::entities", "name", "B"));
            JsonNode r = create(f, "TwoWayRelationMember", in("container", "M::entities::A", "name", "bs",
                "target", "M::entities::B"));
            assertTrue(ok(r, "create"), r.toString());
            TwoWayRelationMember bs = find(f, TwoWayRelationMember.class, "bs");
            assertNotNull(bs.getPartner(), "reverse member created by EsmUtils.createTwoWayRelation");
            assertEquals(bs, bs.getPartner().getPartner());

            r = create(f, "Operation", in("container", "A", "name", "calc", "output", "B"));
            assertTrue(ok(r, "create"), r.toString());
            Operation calc = find(f, Operation.class, "calc");
            assertNotNull(calc.getOutput(), "output Parameter");
            assertNotNull(calc.getInherited(), "InheritedOperationReference");
        }
    }

    @Test
    void enumMembersGetOrdinalsAndMappedToBindsAttributes() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EnumerationType", in("container", "M::types", "name", "Color"));
            create(f, "EnumerationMember", in("container", "Color", "name", "RED"));
            create(f, "EnumerationMember", in("container", "Color", "name", "GREEN"));
            EnumerationType color = find(f, EnumerationType.class, "Color");
            List<Integer> ordinals = color.getMembers().stream().map(EnumerationMember::getOrdinal).toList();
            assertEquals(2, ordinals.stream().distinct().count(), "unique ordinals: " + ordinals);

            create(f, "EntityType", in("container", "M::entities", "name", "User"));
            create(f, "DataMember", in("container", "User", "name", "email"));
            JsonNode r = create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView",
                "mapping", "User"));
            assertTrue(ok(r, "create"), r.toString());
            TransferObjectType view = find(f, TransferObjectType.class, "UserView");
            assertEquals("User", ((EntityType) view.getMapping().getTarget()).getName());
            assertEquals(1, view.getAttributes().size(), "AttributeBinding per entity attribute");
        }
    }

    @Test
    void failedFieldRollsBackTheWholeUpdate() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "Order"));
            byte[] before = f.bytes();
            int commits = f.afterMutationCalls;
            JsonNode r = update(f, "EntityType", "Order", in("name", "Sale", "_unset", List.of("noSuchField")));
            assertFalse(ok(r, "update"), r.toString());
            assertTrue(r.path("data").path("update").path("message").asText().contains("error noSuchField"), r.toString());
            assertArrayEquals(before, f.bytes(), "name must not change when another field fails");
            assertEquals(commits, f.afterMutationCalls, "no dirty mark for a rejected step");
        }
    }

    @Test
    void multiMutationGraphqlDocumentIsAtomic() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            byte[] before = f.bytes();
            JsonNode r = f.run("mutation { a: create(input: { entityType: { container: \"M::entities\", name: \"A\" } })"
                + " { success } b: update(fqn: \"M::entities::NoSuch\", input: { entityType: { name: \"X\" } })"
                + " { success message } }");
            assertFalse(r.path("data").path("a").path("success").asBoolean(), r.toString());
            assertArrayEquals(before, f.bytes());
        }
    }

    @Test
    void dryRunLeavesNoTrace() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            byte[] before = f.bytes();
            JsonNode r = f.dryRun(String.format(CREATE, "EntityType", "entityType"),
                Map.of("in", in("container", "M::entities", "name", "Ghost")));
            assertTrue(ok(r, "create"), r.toString());
            assertEquals(1, r.path("changes").path("created").size(), r.toString());
            assertTrue(r.path("changes").path("dryRun").asBoolean());
            assertArrayEquals(before, f.bytes());
            assertFalse(f.tx.isDirty());
            assertTrue(f.tx.comments().isEmpty());
        }
    }

    @Test
    void nullIsNotEmptyAndListsAreEditable() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "Base"));
            create(f, "EntityType", in("container", "M::entities", "name", "Child"));
            JsonNode r = update(f, "EntityType", "Child", in("_add", Map.of("superTypes", List.of("Base"))));
            assertTrue(ok(r, "update"), r.toString());
            EntityType child = find(f, EntityType.class, "Child");
            assertEquals(1, child.getGeneralizations().size());

            r = update(f, "EntityType", "Base", in("_add", Map.of("superTypes", List.of("Child"))));
            assertFalse(ok(r, "update"), "cycle rejected: " + r);
            // the API's superTypes candidates exclude cycles (delta spec "Null, empty and cycles")
            assertTrue(r.path("data").path("update").path("message").asText().startsWith("error superTypes: 'Child'"), r.toString());

            r = update(f, "EntityType", "Child", in("_clear", List.of("superTypes")));
            assertTrue(ok(r, "update"), r.toString());
            assertEquals(0, child.getGeneralizations().size());
        }
    }

    @Test
    void autoTypesAreNotCreateTargets() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "E"));
            JsonNode r = create(f, "Mapping", in("container", "E"));
            assertFalse(ok(r, "create"));
            String msg = r.path("data").path("create").path("message").asText();
            assertTrue(msg.contains("created automatically") && msg.contains("\nfix "), msg);
        }
    }

    @Test
    void deleteRefusesWhenReferencedAndCascadeCleansUp() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            create(f, "EntityType", in("container", "M::entities", "name", "B"));
            create(f, "OneWayRelationMember", in("container", "A", "name", "b", "target", "B"));
            byte[] before = f.bytes();
            JsonNode r = f.run(DELETE, in("fqn", "M::entities::B", "cascade", false));
            assertFalse(ok(r, "delete"), r.toString());
            assertTrue(r.path("data").path("delete").path("message").asText().contains("\nfix delete --cascade"));
            assertArrayEquals(before, f.bytes());

            r = f.run(DELETE, in("fqn", "M::entities::B", "cascade", true));
            assertTrue(ok(r, "delete"), r.toString());
            f.bytes(); // must serialize: no dangling reference left
            assertEquals(null, find(f, EntityType.class, "B"));
        }
    }

    @Test
    void fillIsIdempotentAndRelocateKeepsIdentity() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "User"));
            create(f, "DataMember", in("container", "User", "name", "email"));
            create(f, "TransferObjectType", in("container", "M::entities", "name", "UserView", "mapping", "User"));
            String fill = "mutation($fqn: String!) { fill(fqn: $fqn) { success fqn message } }";
            JsonNode r = f.run(fill, Map.of("fqn", "UserView"));
            assertTrue(ok(r, "fill"), r.toString());
            byte[] filled = f.bytes();
            r = f.run(fill, Map.of("fqn", "UserView"));
            assertTrue(ok(r, "fill"), r.toString());
            assertArrayEquals(filled, f.bytes(), "second fill adds nothing");

            TransferObjectType view = find(f, TransferObjectType.class, "UserView");
            String id = view.eResource().getURIFragment(view);
            r = f.run("mutation($fqn: String!, $in: RelocateInput!) { relocate(fqn: $fqn, input: $in) "
                + "{ success fqn message } }", Map.of("fqn", "UserView", "in", Map.of("parent", "M::types")));
            assertTrue(ok(r, "relocate"), r.toString());
            assertEquals("M::types::UserView", r.path("data").path("relocate").path("fqn").asText());
            assertEquals(id, view.eResource().getURIFragment(view), "xmi:id kept");
            assertEquals(view, f.esm.getResource().getEObject(id));
        }
    }
}
