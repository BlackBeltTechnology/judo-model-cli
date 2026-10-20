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
}
