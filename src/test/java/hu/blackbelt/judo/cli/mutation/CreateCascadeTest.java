package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.find;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.ok;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.type.EnumerationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Slices 0a/1: Designer cascades through EsmUtils, ordering, parent rules. */
class CreateCascadeTest {

    @Test
    void enumOrdinalsAreAutoAssignedAndExplicitIsHonored() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EnumerationType", in("container", "M::types", "name", "Prio"));
            create(f, "EnumerationMember", in("container", "Prio", "name", "LOW"));
            create(f, "EnumerationMember", in("container", "Prio", "name", "MID"));
            create(f, "EnumerationMember", in("container", "Prio", "name", "TOP"));
            JsonNode r = create(f, "EnumerationMember", in("container", "Prio", "name", "MAX", "ordinal", 10));
            assertTrue(ok(r, "create"), r.toString());
            EnumerationType prio = find(f, EnumerationType.class, "Prio");
            List<Integer> ordinals = prio.getMembers().stream().map(EnumerationMember::getOrdinal).toList();
            // EsmUtils.getNextOrdinal (Designer) starts at 1 and picks the next free ordinal
            assertEquals(List.of(1, 2, 3, 10), ordinals);
        }
    }

    @Test
    void operationParametersAndInheritedReference() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "Order"));
            create(f, "TransferObjectType", in("container", "M::entities", "name", "OrderIn"));
            create(f, "TransferObjectType", in("container", "M::entities", "name", "Problem"));
            JsonNode r = create(f, "Operation", in("container", "Order", "name", "place"));
            assertTrue(ok(r, "create"), r.toString());
            r = update(f, "Operation", "Order.place", in("input", "OrderIn",
                "_add", Map.of("faults", List.of("Problem"))));
            assertTrue(ok(r, "update"), r.toString());
            Operation place = find(f, Operation.class, "place");
            assertNotNull(place.getInherited(), "InheritedOperationReference");
            assertEquals("OrderIn", ((TransferObjectType) place.getInput().getTarget()).getName());
            assertEquals(1, place.getFaults().size());
            assertEquals("Problem", ((TransferObjectType) place.getFaults().get(0).getTarget()).getName());
        }
    }

    @Test
    void actorPrincipalIsWiredOnBothEnds() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "TransferObjectType", in("container", "M::entities", "name", "UserPrincipal"));
            JsonNode r = create(f, "ActorType", in("container", "M", "name", "Staff"));
            assertTrue(ok(r, "create"), r.toString());
            r = update(f, "ActorType", "Staff", in("principal", "UserPrincipal"));
            assertTrue(ok(r, "update"), r.toString());
            ActorType staff = find(f, ActorType.class, "Staff");
            TransferObjectType p = find(f, TransferObjectType.class, "UserPrincipal");
            assertSame(p, staff.getPrincipal());
            assertSame(staff, p.getActorType(), "eOpposite set");
        }
    }

    @Test
    void nestedTypeWithoutValidParentIsRejected() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            JsonNode r = create(f, "DataMember", in("container", "M::types", "name", "x"));
            assertFalse(ok(r, "create"), "a member needs a class parent: " + r);
            r = create(f, "EntityType", in("container", "M::entities", "name", "E"));
            r = create(f, "EntityType", in("container", "E", "name", "Inner"));
            assertFalse(ok(r, "create"), "an entity cannot contain an entity: " + r);
        }
    }

    @Test
    void createAppendsAndMoveReordersInPlace() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            create(f, "EntityType", in("container", "M::entities", "name", "A"));
            create(f, "EntityType", in("container", "M::entities", "name", "B"));
            create(f, "EntityType", in("container", "M::entities", "name", "C"));
            Model model = (Model) f.esm.getResource().getContents().get(0);
            var entities = find(f, EntityType.class, "A").eContainer();
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) entities.eGet(find(f, EntityType.class, "A").eContainingFeature());
            EntityType c = find(f, EntityType.class, "C");
            assertEquals(list.size() - 1, list.indexOf(c), "create appends to the end");
            String id = c.eResource().getURIFragment(c);

            JsonNode r = f.run("mutation { move(fqn: \"M::entities::C\", input: { index: 0 }) { success index } }");
            assertTrue(r.path("data").path("move").path("success").asBoolean(), r.toString());
            assertEquals(0, list.indexOf(c), "reordered, not appended");
            assertEquals(id, c.eResource().getURIFragment(c), "xmi:id kept");
            assertTrue(model.eResource() != null);
        }
    }
}
