package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.util.EsmClassDiagram.Diagram;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Kind;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Members;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Split;
import hu.blackbelt.judo.meta.esm.accesspoint.AccesspointFactory;
import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import hu.blackbelt.judo.meta.esm.namespace.NamespaceFactory;
import hu.blackbelt.judo.meta.esm.namespace.Package;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.MemberType;
import hu.blackbelt.judo.meta.esm.structure.OneWayRelationMember;
import hu.blackbelt.judo.meta.esm.structure.RelationKind;
import hu.blackbelt.judo.meta.esm.structure.StructureFactory;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.structure.TwoWayRelationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationType;
import hu.blackbelt.judo.meta.esm.type.Primitive;
import hu.blackbelt.judo.meta.esm.type.TypeFactory;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EsmClassDiagramTest {

    static final StructureFactory S = StructureFactory.eINSTANCE;
    static final TypeFactory T = TypeFactory.eINSTANCE;

    Model model;
    Package entities;
    Package other;
    Primitive string;
    Primitive integer;
    EnumerationType status;
    EntityType person;
    EntityType customer;
    EntityType order;
    EntityType line;
    EntityType country;
    EsmClassDiagram gen;

    static final Function<EObject, String> FQN = o -> {
        StringBuilder sb = new StringBuilder();
        for (EObject c = o; c != null; c = c.eContainer()) {
            if (c instanceof NamedElement n) sb.insert(0, sb.isEmpty() ? n.getName() : n.getName() + "::");
        }
        return sb.toString();
    };

    @BeforeEach
    void setUp() {
        model = NamespaceFactory.eINSTANCE.createModel();
        model.setName("M");
        Package types = pkg(model, "types");
        entities = pkg(model, "entities");
        other = pkg(model, "other");
        var s = T.createStringType();
        s.setName("String");
        s.setMaxLength(255);
        string = s;
        var i = T.createNumericType();
        i.setName("Integer");
        i.setPrecision(9);
        integer = i;
        status = T.createEnumerationType();
        status.setName("Status");
        for (String lit : List.of("OPEN", "PAID")) {
            var m = T.createEnumerationMember();
            m.setName(lit);
            status.getMembers().add(m);
        }
        types.getElements().addAll(List.of(string, integer, status));

        person = entity(entities, "Person");
        person.setAbstract(true);
        attr(person, "name", string, true, MemberType.STORED);
        attr(person, "age", integer, false, MemberType.DERIVED);
        customer = entity(entities, "Customer");
        var g = S.createGeneralization();
        g.setTarget(person);
        customer.getGeneralizations().add(g);
        order = entity(entities, "Order");
        attr(order, "state", status, true, MemberType.STORED);
        line = entity(entities, "OrderLine");
        country = entity(entities, "Country");
        one(order, "lines", line, 0, -1, RelationKind.COMPOSITION);
        one(order, "shipTo", country, 0, 1, RelationKind.ASSOCIATION);
        two(customer, "orders", 0, -1, order, "customer", 1, 1);
        gen = new EsmClassDiagram(FQN);
    }

    static Package pkg(hu.blackbelt.judo.meta.esm.namespace.Namespace parent, String name) {
        Package p = NamespaceFactory.eINSTANCE.createPackage();
        p.setName(name);
        parent.getElements().add(p);
        return p;
    }

    static EntityType entity(Package p, String name) {
        EntityType e = S.createEntityType();
        e.setName(name);
        p.getElements().add(e);
        return e;
    }

    static void attr(EntityType e, String name, Primitive type, boolean required, MemberType kind) {
        DataMember m = S.createDataMember();
        m.setName(name);
        m.setDataType(type);
        m.setRequired(required);
        m.setMemberType(kind);
        e.getAttributes().add(m);
    }

    static OneWayRelationMember one(EntityType from, String name, EntityType to, int lo, int up, RelationKind kind) {
        OneWayRelationMember r = S.createOneWayRelationMember();
        r.setName(name);
        r.setTarget(to);
        r.setLower(lo);
        r.setUpper(up);
        r.setRelationKind(kind);
        from.getRelations().add(r);
        return r;
    }

    static void two(EntityType a, String an, int alo, int aup, EntityType b, String bn, int blo, int bup) {
        TwoWayRelationMember ra = S.createTwoWayRelationMember();
        ra.setName(an);
        ra.setTarget(b);
        ra.setLower(alo);
        ra.setUpper(aup);
        TwoWayRelationMember rb = S.createTwoWayRelationMember();
        rb.setName(bn);
        rb.setTarget(a);
        rb.setLower(blo);
        rb.setUpper(bup);
        a.getRelations().add(ra);
        b.getRelations().add(rb);
        ra.setPartner(rb);
        rb.setPartner(ra);
    }

    String draw(Set<? extends EObject> only) {
        return gen.draw("t", only, EnumSet.of(Kind.ENTITY, Kind.ENUM), Members.TYPES).text();
    }

    @Test
    void abstractRequiredAndDerivedMembers() {
        String d = draw(Set.of(person));
        assertTrue(d.contains("<<Abstract Entity>>"), d);
        assertTrue(d.contains("+String name [1]"), d);
        assertTrue(d.contains("+Integer /age"), d);
        assertFalse(d.contains("abstract"), d);
    }

    @Test
    void compositionAssociationAndCardinality() {
        String d = draw(Set.of(order, line, country));
        assertTrue(d.contains("Order *-- \"*\" OrderLine : lines"), d);
        assertTrue(d.contains("Order --> \"0..1\" Country : shipTo"), d);
    }

    @Test
    void twoWayDrawnOnceWithBothEnds() {
        String d = draw(Set.of(customer, order));
        assertTrue(d.contains("Customer \"1\" -- \"*\" Order : orders / customer"), d);
        assertEquals(1, d.lines().filter(l -> l.contains(" -- ")).count(), d);
    }

    @Test
    void generalizationEnumAndExternalStubs() {
        String d = draw(Set.of(customer, order));
        assertTrue(d.contains("Person <|-- Customer"), d);
        assertTrue(d.contains("class Person {\n    <<external>>"), d);
        assertTrue(d.contains("<<Enumeration>>") && d.contains("    OPEN"), d);
        assertTrue(d.contains("Order ..> Status : state"), d);
        assertTrue(d.contains("class OrderLine {\n    <<external>>"), d);
    }

    @Test
    void membersNoneAndNames() {
        String none = gen.draw("t", Set.of(person), EnumSet.of(Kind.ENTITY), Members.NONE).text();
        assertFalse(none.contains("name"), none);
        String names = gen.draw("t", Set.of(person), EnumSet.of(Kind.ENTITY), Members.NAMES).text();
        assertTrue(names.contains("+name") && !names.contains("String"), names);
    }

    @Test
    void duplicateNamesGetFqnIdsAndLabels() {
        EntityType dup = entity(other, "Country");
        one(order, "origin", dup, 0, 1, RelationKind.ASSOCIATION);
        String d = draw(Set.of(order, country, dup));
        assertTrue(d.contains("class M_entities_Country[\"Country\"]"), d);
        assertTrue(d.contains("class M_other_Country[\"Country\"]"), d);
        assertTrue(d.contains("Order --> \"0..1\" M_other_Country : origin"), d);
    }

    @Test
    void transferMappingAndActorPrincipal() {
        TransferObjectType view = S.createTransferObjectType();
        view.setName("OrderView");
        var map = S.createMapping();
        map.setTarget(order);
        view.setMapping(map);
        entities.getElements().add(view);
        ActorType actor = AccesspointFactory.eINSTANCE.createActorType();
        actor.setName("Admin");
        actor.setPrincipal(view);
        entities.getElements().add(actor);
        String d = gen.draw("t", Set.of(view, actor, order), EnumSet.allOf(Kind.class), Members.TYPES).text();
        assertTrue(d.contains("<<Transfer>>"), d);
        assertTrue(d.contains("OrderView ..> Order : maps"), d);
        assertTrue(d.contains("<<Actor>>"), d);
        assertTrue(d.contains("Admin ..> OrderView : principal"), d);
    }

    @Test
    void scopeCollectsByKindAndDepth() {
        List<EObject> all = gen.collect(model, EnumSet.of(Kind.ENTITY));
        assertEquals(Set.of(person, customer, order, line, country), Set.copyOf(all));
        assertEquals(Set.of(order), gen.neighbourhood(model, order, 0, EnumSet.of(Kind.ENTITY)));
        assertEquals(Set.of(order, line, country, customer),
            gen.neighbourhood(model, order, 1, EnumSet.of(Kind.ENTITY)));
    }

    @Test
    void aggregateSplit() {
        List<Diagram> ds = gen.split(gen.collect(model, EnumSet.of(Kind.ENTITY)), Split.AGGREGATE,
            EnumSet.of(Kind.ENTITY, Kind.ENUM), Members.TYPES);
        Diagram orderAgg = ds.stream().filter(x -> x.title().equals("Order")).findFirst().orElseThrow();
        assertTrue(orderAgg.text().contains("Order *-- \"*\" OrderLine : lines"), orderAgg.text());
        Diagram standalone = ds.stream().filter(x -> x.title().equals("standalone")).findFirst().orElseThrow();
        assertTrue(standalone.text().contains("class Country {\n    <<Entity>>"), standalone.text());
        assertTrue(ds.get(0).classes() >= ds.get(ds.size() - 1).classes(), "largest first");
    }

    @Test
    void packageSplit() {
        entity(other, "Thing");
        List<Diagram> ds = gen.split(gen.collect(model, EnumSet.of(Kind.ENTITY)), Split.PACKAGE,
            EnumSet.of(Kind.ENTITY), Members.NONE);
        assertEquals(Set.of("M::entities", "M::other"), ds.stream().map(Diagram::title).collect(java.util.stream.Collectors.toSet()));
    }
}
