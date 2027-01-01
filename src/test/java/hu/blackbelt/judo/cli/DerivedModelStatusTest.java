package hu.blackbelt.judo.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** JNG-6544: a missing or broken derived model is not loaded, and is found as soon as it exists. */
class DerivedModelStatusTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");
    private static final String PSM_QUERY = "graphql '{ psm { count } }'";

    @TempDir
    Path project;
    private JudoModelServer server;

    @BeforeEach
    void open() throws Exception {
        Path model = Files.createDirectories(project.resolve("model")).resolve("DebateTest.model");
        Files.copy(REFERENCE, model);
        server = JudoModelServer.openInProcess(model);
    }

    @AfterEach
    void close() {
        server.closeInProcess();
    }

    private String ok(String line) {
        String out = run(line);
        assertFalse(out.contains("error"), line + "\n" + out);
        return out;
    }

    private String run(String line) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        server.executeInProcess(line, out);
        return out.toString(StandardCharsets.UTF_8).lines()
            .filter(l -> !l.startsWith("LOG:")).collect(Collectors.joining("\n"));
    }

    private JsonNode status() throws Exception {
        return new ObjectMapper().readTree(run("server status --json"));
    }

    private ModelSchemaRegistry registry() {
        return server.getModelSchemaRegistry();
    }

    private boolean psmIsBound() {
        return registry().get("psm").orElseThrow().isBound();
    }

    private Path brokenPsm() throws Exception {
        Path dir = Files.createDirectories(project.resolve("application/model/target/cli-generated"));
        return Files.writeString(dir.resolve("DebateTest-psm.model"), "<broken");
    }

    @Test
    void missingModelIsNotLoadedAndIsFoundAfterTransform() throws Exception {
        run(PSM_QUERY);
        assertFalse(registry().isLoaded("psm"));
        JsonNode missing = status();
        assertEquals("missing", missing.at("/models/psm").asText(), missing.toString());
        assertTrue(missing.at("/modelProblems/psm").asText().contains("-psm.model"), missing.toString());
        assertEquals("loaded", missing.at("/models/esm").asText());
        String text = run("server status");
        assertTrue(text.contains("PSM (missing): no *-psm.model"), text);

        String transformed = run("transform");
        JsonNode available = status();
        assertEquals("pending", available.at("/models/psm").asText(), transformed + available);
        assertTrue(available.at("/modelProblems/psm").isMissingNode(), available.toString());

        String count = run(PSM_QUERY);
        assertTrue(psmIsBound(), count);
        assertEquals("loaded", status().at("/models/psm").asText());
    }

    @Test
    void brokenModelIsReportedAndReadAgainOnlyAfterItChanged() throws Exception {
        Path file = brokenPsm();
        run(PSM_QUERY);
        JsonNode broken = status();
        assertEquals("failed", broken.at("/models/psm").asText(), broken.toString());
        assertTrue(broken.at("/modelProblems/psm").asText().startsWith("failed to load " + file), broken.toString());

        // not read again: the message object is the one of the first load
        String first = server.derivedModelProblem("psm");
        registry().ensureLoaded("psm");
        assertSame(first, server.derivedModelProblem("psm"));

        Files.delete(file);
        assertEquals("missing", status().at("/models/psm").asText());
        run("transform");
        registry().ensureLoaded("psm");
        assertTrue(psmIsBound());
        assertNull(server.derivedModelProblemKind("psm"));
    }

    @Test
    void whereAcceptsAValueWithLineBreaks() {
        ok("create -t EntityType --ns DebateTest -n Documented --set \"documentation=first line\\nsecond\"");
        String out = ok("query esm EntityType -s name -w \"documentation=first line\\nsecond\"");
        assertTrue(out.contains("Documented"), out);
    }
}
