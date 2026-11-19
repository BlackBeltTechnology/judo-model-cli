package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** esm2ui + UI EVL run on the in-memory model and never touch it (field report 0004). */
class UiCheckTest {

    @Test
    void runsOnInMemoryStateWithoutChangingIt() throws Exception {
        try (MutationFixture f = new MutationFixture()) {
            MutationLayerTest.create(f, "EntityType", MutationLayerTest.in("container", "M::entities", "name", "User"));
            byte[] before = f.bytes();
            List<UiCheck.Finding> findings = UiCheck.run(f.esm.getResource());
            assertArrayEquals(before, f.bytes(), "the check works on a snapshot");
            assertTrue(findings.stream().noneMatch(x -> x.stage().equals("esm2ui")), "esm2ui ran: " + findings);
            assertTrue(findings.stream().noneMatch(x -> x.message().contains("All constraints have been satisfied")),
                "the masking message is never reported: " + findings);
        }
    }

    /**
     * Field report item 13: esm2ui runs the build's Esm2UiWork, so judo.transformation.mode picks the engine.
     * ETL needs the optional judo-tatami-esm2ui-etl engine, exactly as in the build; the CLI does not ship it.
     */
    @Test
    void transformationModePropertySelectsTheEngineLikeTheBuild() throws Exception {
        String key = hu.blackbelt.judo.tatami.core.TransformationMode.SYSTEM_PROPERTY;
        String previous = System.getProperty(key);
        try (MutationFixture f = new MutationFixture()) {
            MutationLayerTest.create(f, "EntityType", MutationLayerTest.in("container", "M::entities", "name", "User"));
            System.setProperty(key, "ETL");
            List<UiCheck.Finding> etl = UiCheck.run(f.esm.getResource());
            assertTrue(etl.stream().anyMatch(x -> x.stage().equals("esm2ui") && x.message().contains("judo-tatami-esm2ui-etl")),
                "ETL mode asks for the ETL engine: " + etl);
            System.setProperty(key, "ZETA");
            List<UiCheck.Finding> zeta = UiCheck.run(f.esm.getResource());
            assertTrue(zeta.stream().noneMatch(x -> x.stage().equals("esm2ui")), "ZETA esm2ui runs: " + zeta);
        } finally {
            if (previous == null) System.clearProperty(key); else System.setProperty(key, previous);
        }
    }
}
