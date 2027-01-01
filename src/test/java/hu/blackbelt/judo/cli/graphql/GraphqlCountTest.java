package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.eclipse.emf.common.util.TreeIterator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** JNG-6557: {@code count} gives the number of elements in the model, not of those looked up so far. */
class GraphqlCountTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");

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

    private String run(String line) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        server.executeInProcess(line, out);
        return out.toString(StandardCharsets.UTF_8).lines()
            .filter(l -> !l.startsWith("LOG:")).collect(Collectors.joining("\n"));
    }

    private JsonNode query(String query) throws Exception {
        String out = run("graphql '" + query + "'");
        JsonNode result = new ObjectMapper().readTree(out);
        assertTrue(result.path("errors").isMissingNode(), query + "\n" + out);
        return result.path("data");
    }

    /** The count of a type is the totalCount of its list, on a fresh server and for the examples of the documentation. */
    private void assertCount(String model, String type, String list) throws Exception {
        int count = query("{ " + model + " { count(type: \"" + type + "\") } }").at("/" + model + "/count").asInt();
        int total = query("{ " + model + " { " + list + " { totalCount } } }").at("/" + model + "/" + list + "/totalCount").asInt();
        assertTrue(total > 0, model + " " + list);
        assertEquals(total, count, model + " " + type);
    }

    @Test
    void countOfATypeIsTheTotalOfItsList() throws Exception {
        assertCount("esm", "EntityType", "entitytypes");
        assertCount("esm", "TransferObjectType", "transferobjecttypes"); // EntityType is a subtype
        run("transform");
        assertCount("psm", "EntityType", "entitytypes");
        assertCount("asm", "EClass", "eclasses");
        assertCount("rdbms", "RdbmsTable", "rdbmstables");
        assertCount("ui", "PageDefinition", "pagedefinitions");
    }

    @Test
    void countWithoutATypeIsEveryElement() throws Exception {
        TreeIterator<?> all = server.getModelSchemaRegistry().get("esm").orElseThrow().getResource().getAllContents();
        int expected = 0;
        for (; all.hasNext(); all.next()) {
            expected++;
        }
        assertEquals(expected, query("{ esm { count } }").at("/esm/count").asInt());
    }

    @Test
    void unknownTypeIsAnError() {
        String out = run("graphql '{ esm { count(type: \"EntityTyp\") } }'");
        assertTrue(out.contains("Unknown type 'EntityTyp' in the esm model"), out);
    }
}
