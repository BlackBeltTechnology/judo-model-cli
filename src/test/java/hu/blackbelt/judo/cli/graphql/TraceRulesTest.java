package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Argument rules for trace forward/backward: names, direction, chain trimming, filtering. */
class TraceRulesTest {

    @Test
    void modelNamesAreCaseInsensitiveAndValidated() {
        assertEquals("psm", TraceRules.model("PSM"));
        assertEquals("rdbms", TraceRules.model(" Rdbms "));
        TraceRules.TraceException e = assertThrows(TraceRules.TraceException.class, () -> TraceRules.model("foo"));
        assertEquals("unknown model 'foo' (valid: esm, psm, asm, rdbms, ui)", e.getMessage());
    }

    @Test
    void pipelineToEachModel() {
        assertEquals(List.of("esm", "psm", "asm", "rdbms"), TraceRules.pipeline("rdbms"));
        assertEquals(List.of("esm", "psm"), TraceRules.pipeline("psm"));
        assertEquals(List.of("esm", "ui"), TraceRules.pipeline("ui"));
        assertEquals(List.of("esm"), TraceRules.pipeline("esm"));
    }

    @Test
    void forwardOnlyGoesDownstream() {
        TraceRules.checkForward("esm", "rdbms");
        TraceRules.checkForward("psm", "asm");
        TraceRules.checkForward("esm", "ui");
        String up = assertThrows(TraceRules.TraceException.class, () -> TraceRules.checkForward("psm", "esm")).getMessage();
        assertTrue(up.startsWith("forward goes from a model to one derived from it"), up);
        assertTrue(up.contains("backward(fqn: ..., sourceModel: \"psm\", targetModel: \"esm\")"), up);
        assertThrows(TraceRules.TraceException.class, () -> TraceRules.checkForward("psm", "ui"));
        assertThrows(TraceRules.TraceException.class, () -> TraceRules.checkForward("esm", "esm"));
    }

    @Test
    void backwardOnlyGoesUpstream() {
        TraceRules.checkBackward("rdbms", "esm");
        TraceRules.checkBackward("rdbms", "psm");
        TraceRules.checkBackward("ui", "esm");
        TraceRules.checkBackward("asm", "asm");
        String down = assertThrows(TraceRules.TraceException.class, () -> TraceRules.checkBackward("psm", "rdbms")).getMessage();
        assertTrue(down.contains("forward(fqn: ..., sourceModel: \"psm\", targetModel: \"rdbms\")"), down);
        assertThrows(TraceRules.TraceException.class, () -> TraceRules.checkBackward("ui", "psm"));
    }

    @Test
    void hopsFromTargetToSource() {
        assertEquals(List.of("psm", "asm", "rdbms"), TraceRules.hopModels("rdbms", "psm"));
        assertEquals(List.of("esm", "psm", "asm", "rdbms"), TraceRules.hopModels("rdbms", "esm"));
        assertEquals(List.of("esm", "ui"), TraceRules.hopModels("ui", "esm"));
    }

    @Test
    void internalElementsAreFilteredByDefault() {
        assertTrue(TraceRules.internal("EAnnotation"));
        assertTrue(TraceRules.internal("EStringToStringMapEntry"));
        assertTrue(TraceRules.internal("Cardinality"));
        assertFalse(TraceRules.internal("EClass"));
        assertFalse(TraceRules.internal("RdbmsTable"));
    }

    @Test
    void lastSegmentOfEveryFqnStyle() {
        assertEquals("Address", TraceRules.simpleName("demo::entities::Address"));
        assertEquals("city", TraceRules.simpleName("demo::entities::Address.city"));
        assertEquals("city", TraceRules.simpleName("demo.entities.Address#city"));
        assertEquals("Address", TraceRules.simpleName("demo.entities.Address"));
        assertEquals("Address", TraceRules.simpleName("Address"));
    }
}
