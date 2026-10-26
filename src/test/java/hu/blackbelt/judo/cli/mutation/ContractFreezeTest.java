package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Freezes the user-visible CLI contract that the EsmUtils authoring-API migration must keep
 * (change esm-authoring-api-migration, task 1.4), end to end through the daemon command path on a
 * northwind copy. Only behaviour that is correct today is frozen; known drift from the spec is listed
 * in {@code .pi/skills/cli-tester/findings/0028-contract-drift.md}, not asserted here.
 * Position-resolution strings are frozen by {@code PositionErrorMessagesTest}.
 */
class ContractFreezeTest {

    private static final Path REFERENCE = Path.of("src/test/resources/aird/northwind/model/northwind-esm.model");
    private static final String COLUMN = "northwind::services::CategoryInfo::CategoryInfoForm::Content::products::unitPrice";
    private static final String FIELD = "northwind::services::CategoryInfo::CategoryInfoForm::Content::categoryName";

    @TempDir
    Path dir;
    private JudoModelServer server;
    private Path model;

    private record Result(int exit, List<String> lines) {
        String text() {
            return String.join("\n", lines);
        }
    }

    @BeforeEach
    void open() throws Exception {
        model = dir.resolve("northwind.model");
        Files.copy(REFERENCE, model);
        server = JudoModelServer.openInProcess(model);
    }

    @AfterEach
    void close() {
        server.closeInProcess();
    }

    private Result run(String line) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exit = server.executeInProcess(line, out);
        return result(exit, out);
    }

    private Result run(String line, String trailing) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exit = server.executeInProcess(line, trailing, out);
        return result(exit, out);
    }

    private static Result result(int exit, ByteArrayOutputStream out) {
        return new Result(exit, out.toString(StandardCharsets.UTF_8).lines()
            .filter(l -> !l.startsWith("LOG:")).collect(Collectors.toList()));
    }

    private void assertRejectedWithValid(Result r, String errorPrefix) {
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.lines().get(0).startsWith(errorPrefix), r.text());
        assertTrue(r.lines().size() > 1 && r.lines().get(1).startsWith("valid "), r.text());
    }

    @Test
    void unresolvedReferenceIsRejectedWithFieldValueAndValidLine() throws Exception {
        byte[] before = Files.readAllBytes(model);
        String statusBefore = run("status").text();
        Result r = run("update " + COLUMN + " --set dataFeature=nonexistent::oops");
        assertRejectedWithValid(r, "error dataFeature: 'nonexistent::oops' ");
        assertTrue(run("update " + COLUMN + " --schema dataFeature").exit() == 0);
        assertArrayEquals(before, Files.readAllBytes(model), "rejected write leaves the model file untouched");
        // load already reports two spurious unsaved entries (finding 0028); the rejected write adds none
        assertEquals(statusBefore, run("status").text(), "rejected write leaves the session state unchanged");
    }

    @Test
    void incompatibleReferenceIsRejectedWithFieldValueAndValidLine() {
        Result r = run("update " + COLUMN + " --set dataFeature=northwind::services::CategoryInfo");
        assertRejectedWithValid(r, "error dataFeature: 'northwind::services::CategoryInfo' ");
    }

    @Test
    void nullLiteralIsAnErrorWithAFix() {
        Result r = run("update " + FIELD + " --set label=null");
        assertEquals(2, r.exit());
        assertEquals(List.of("error label: null is not a value", "fix --unset label"), r.lines());
        assertEquals(r.lines(), run("update " + FIELD + " --set label=null --json").lines(), "same lines in --json mode");
    }

    @Test
    void changeIsReportedAndAnUnchangedValueIsNot() {
        Result first = run("update " + FIELD + " --set label=Name");
        assertEquals(0, first.exit(), first.text());
        assertTrue(first.lines().contains("changed " + FIELD + ".label"), first.text());
        Result again = run("update " + FIELD + " --set label=Name");
        assertEquals(0, again.exit(), again.text());
        assertTrue(again.lines().stream().noneMatch(l -> l.startsWith("changed ")), again.text());
        assertEquals(0, run("update " + FIELD + " --unset hiddenBy").exit());
    }

    @Test
    void jsonResultShape() throws Exception {
        Result r = run("update " + FIELD + " --set label=X --json");
        assertEquals(0, r.exit(), r.text());
        JsonNode json = new ObjectMapper().readTree(r.text());
        JsonNode changes = json.path("changes");
        for (String key : List.of("comment", "dryRun", "created", "changed", "removed", "summary")) {
            assertTrue(changes.has(key), "changes." + key + " in " + r.text());
        }
        assertEquals(FIELD + ".label", changes.path("changed").get(0).path("fqn").asText());
        JsonNode update = json.path("data").path("update");
        for (String key : List.of("success", "fqn", "type", "message", "index")) {
            assertTrue(update.has(key), "data.update." + key + " in " + r.text());
        }
        assertEquals("DataField", update.path("type").asText());
    }

    @Test
    void schemaUsesTheCliFieldNames() {
        assertFieldNames(run("update northwind::services::CategoryInfo --schema"), "mapping", "superTypes");
        assertFieldNames(run("update northwind::entities::InternationalOrder.ship --schema"), "input", "output", "faults");
        assertFieldNames(run("update northwind::InternalUser --schema"), "principal");
    }

    private static void assertFieldNames(Result r, String... names) {
        assertEquals(0, r.exit(), r.text());
        for (String name : names) {
            assertTrue(r.lines().stream().anyMatch(l -> l.startsWith("  " + name + " ")), name + " in\n" + r.text());
        }
    }

    @Test
    void flatAndGraphqlEditsGiveTheSameModel() throws Exception {
        assertEquals(0, run("update " + FIELD + " --set label=Same").exit());
        assertEquals(0, run("save").exit());
        byte[] flat = Files.readAllBytes(model);

        server.closeInProcess();
        Files.copy(REFERENCE, model, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        server = JudoModelServer.openInProcess(model);
        Result g = run("graphql", "mutation { update(fqn: \"" + FIELD + "\", input: { dataField: { label: \"Same\" } }) { success message } }");
        assertEquals(0, g.exit(), g.text());
        assertEquals(0, run("save").exit());
        assertArrayEquals(flat, Files.readAllBytes(model), "flat --set and the GraphQL update save the same model");
    }
}
