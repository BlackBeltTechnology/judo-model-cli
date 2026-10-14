package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** JSON → classDiagram fixes (change add-mermaid-model-diagrams, task 3.1). */
class MermaidFormatterTest {

    static String esm(String items) {
        return "{\"data\":{\"esm\":{\"entitytypes\":{\"items\":[" + items + "]}}}}";
    }

    @Test
    void errorsAreReportedNotDrawn() {
        String json = "{\"data\":null,\"errors\":[{\"message\":\"Field 'nope' is undefined\"},{\"message\":\"second\"}]}";
        assertEquals(List.of("Field 'nope' is undefined", "second"), MermaidFormatter.errors(json));
        assertEquals(List.of(), MermaidFormatter.errors(esm("{\"name\":\"A\"}")));
        assertEquals(List.of("no data"), MermaidFormatter.errors("{\"data\":null}"));
    }

    @Test
    void abstractIsAStereotypeNotAnAttribute() {
        String d = MermaidFormatter.toMermaid(esm("{\"name\":\"Person\",\"_type\":\"EntityType\",\"abstract\":true}"));
        assertTrue(d.contains("<<Abstract EntityType>>"), d);
        assertFalse(d.contains("abstract"), d);
        String plain = MermaidFormatter.toMermaid(esm("{\"name\":\"P\",\"_type\":\"EntityType\",\"abstract\":false}"));
        assertTrue(plain.contains("<<EntityType>>") && !plain.contains("abstract"), plain);
    }

    @Test
    void stubIsUpgradedWhenDefinedLater() {
        String d = MermaidFormatter.toMermaid(esm(
            "{\"name\":\"A\",\"_type\":\"EntityType\",\"relations\":{\"items\":[{\"name\":\"b\",\"target\":{\"name\":\"B\"}}]}},"
                + "{\"name\":\"B\",\"_type\":\"EntityType\",\"attributes\":{\"items\":[{\"name\":\"x\",\"dataType\":{\"name\":\"String\"}}]}}"));
        assertTrue(d.contains("class B {\n        <<EntityType>>\n        +String x"), d);
    }

    @Test
    void relationItemsCarryCardinalityAndKind() {
        String d = MermaidFormatter.toMermaid(esm("{\"name\":\"Order\",\"relations\":{\"items\":["
            + "{\"name\":\"lines\",\"lower\":0,\"upper\":-1,\"relationKind\":\"COMPOSITION\",\"target\":{\"name\":\"Line\"}},"
            + "{\"name\":\"tags\",\"lower\":0,\"upper\":-1,\"relationKind\":\"AGGREGATION\",\"target\":{\"name\":\"Tag\"}},"
            + "{\"name\":\"shipTo\",\"lower\":0,\"upper\":1,\"target\":{\"name\":\"Country\"}},"
            + "{\"name\":\"plain\",\"target\":{\"name\":\"Other\"}}]}}"));
        assertTrue(d.contains("Order *-- \"*\" Line : lines"), d);
        assertTrue(d.contains("Order o-- \"*\" Tag : tags"), d);
        assertTrue(d.contains("Order --> \"0..1\" Country : shipTo"), d);
        assertTrue(d.contains("Order --> Other : plain"), d);
    }

    @Test
    void twoWayRelationDrawnOnce() {
        String d = MermaidFormatter.toMermaid(esm(
            "{\"name\":\"Customer\",\"relations\":{\"items\":[{\"name\":\"orders\",\"lower\":0,\"upper\":-1,"
                + "\"_type\":\"TwoWayRelationMember\",\"target\":{\"name\":\"Order\"},\"partner\":{\"name\":\"customer\",\"lower\":1,\"upper\":1}}]}},"
                + "{\"name\":\"Order\",\"relations\":{\"items\":[{\"name\":\"customer\",\"lower\":1,\"upper\":1,"
                + "\"_type\":\"TwoWayRelationMember\",\"target\":{\"name\":\"Customer\"},\"partner\":{\"name\":\"orders\",\"lower\":0,\"upper\":-1}}]}}"));
        assertEquals(1, d.lines().filter(l -> l.contains(" -- ")).count(), d);
        assertTrue(d.contains("Customer \"1\" -- \"*\" Order : orders / customer"), d);
    }

    @Test
    void esmGeneralizationItemsDrawInheritance() {
        String d = MermaidFormatter.toMermaid(esm(
            "{\"name\":\"Customer\",\"generalizations\":{\"items\":[{\"target\":{\"name\":\"Person\"}}]}}"));
        assertTrue(d.contains("Person <|-- Customer"), d);
    }

    @Test
    void relationMemberUsesTargetEndCardinality() {
        String json = "{\"data\":{\"esm\":{\"onewayrelationmembers\":{\"items\":[{\"fqn\":\"M::e::Address.country\","
            + "\"name\":\"country\",\"lower\":1,\"upper\":1,\"target\":{\"name\":\"Country\"}}]}}}}";
        String d = MermaidFormatter.toMermaid(json);
        assertTrue(d.contains("Address --> \"1\" Country : country"), d);
    }
}
