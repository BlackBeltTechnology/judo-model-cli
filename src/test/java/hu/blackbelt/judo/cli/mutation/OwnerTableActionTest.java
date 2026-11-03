package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.OperationForm;
import hu.blackbelt.judo.meta.esm.ui.TableOperation;
import hu.blackbelt.judo.meta.esm.ui.TabularReferenceField;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * R18 (rackinspect reconstruction; judo-meta-esm place-owner-operations-as-table-actions): an operation of the
 * page's own transfer object is placed as a table action of a relation table on that page, through the CLI.
 * DebateTO's view shows {@code pros} (rows ProTO); both DebateTO and ProTO have an operation {@code createArgument}.
 */
class OwnerTableActionTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");
    private static final String TABLE = "DebateTest::DebateTO::TransferObject_View::group::pros";

    @TempDir
    Path dir;
    private JudoModelServer server;

    private record Result(int exit, String text) {
    }

    @BeforeEach
    void open() throws Exception {
        Path model = dir.resolve("DebateTest.model");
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
        return new Result(exit, out.toString(StandardCharsets.UTF_8).lines()
            .filter(l -> !l.startsWith("LOG:")).collect(Collectors.joining("\n")));
    }

    private <T> T element(String fqn, Class<T> type) {
        EObject o = server.getModelSchemaRegistry().get("esm").orElseThrow().resolve(fqn).orElseThrow();
        return type.cast(o);
    }

    private TableOperation tableAction(String name) {
        return element(TABLE, TabularReferenceField.class).getTableOperations().stream()
            .filter(t -> name.equals(t.getName())).findFirst().orElse(null);
    }

    /** --schema feature offers the owner's operation as tableAction only; the row type's as row action. */
    @Test
    void schemaOffersTheOwnerOperationAsTableAction() {
        Result r = run("update " + TABLE + " --schema feature");
        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().lines().anyMatch(l -> l.trim().equals("createArgument operation tableAction")), r.text());
        assertTrue(r.text().lines().anyMatch(l -> l.trim().equals("createArgument operation rowAction")), r.text());
    }

    /** Placing by simple name as tableAction binds the OWNER's operation, with its operation form. */
    @Test
    void ownerOperationIsPlacedAsTableAction() {
        Result r = run("update " + TABLE + " --add feature --feature createArgument --as tableAction");
        assertEquals(0, r.exit(), r.text());

        TableOperation action = tableAction("createArgumentTableOperation");
        assertNotNull(action, r.text());
        Operation owner = element("DebateTest::DebateTO", TransferObjectType.class).getOperations().stream()
            .filter(o -> "createArgument".equals(o.getName())).findFirst().orElseThrow();
        assertSame(owner, action.getOperation(), "the page owner's operation, not the row type's");
        OperationForm form = action.getOperationForm();
        assertNotNull(form, "placed with its operation form");
        assertEquals("createArgument", form.getOperation());
        assertFalse(action.isIsBulk());
    }

    /** Once placed, the owner operation drops out of the offer, and placing it again is refused. */
    @Test
    void placedOwnerOperationIsNotOfferedAgain() {
        assertEquals(0, run("update " + TABLE + " --add feature --feature createArgument --as tableAction").exit());
        Result schema = run("update " + TABLE + " --schema feature");
        assertFalse(schema.text().lines().anyMatch(l -> l.trim().equals("createArgument operation tableAction")),
            schema.text());
        Result again = run("update " + TABLE + " --add feature --feature createArgument --as tableAction");
        assertEquals(2, again.exit(), again.text());
        assertEquals(1, element(TABLE, TabularReferenceField.class).getTableOperations().size());
    }

    /** The table action's form can be hidden by a boolean member of the owner (as in the reference model). */
    @Test
    void tableActionFormAcceptsAnOwnerBooleanAsHiddenBy() {
        Result member = run("create -t DataMember --ns DebateTest::DebateTO -n closed"
            + " --set dataType=DebateTest::types::Boolean --set memberType=DERIVED --set getterExpression=false");
        assertEquals(0, member.exit(), member.text());
        assertEquals(0, run("update " + TABLE + " --add feature --feature createArgument --as tableAction").exit());

        String form = TABLE + "::createArgumentTableOperation::createArgument";
        Result r = run("update " + form + " --set hiddenBy=DebateTest::DebateTO.closed");
        assertEquals(0, r.exit(), r.text());
        assertSame(element("DebateTest::DebateTO.closed", DataMember.class),
            tableAction("createArgumentTableOperation").getOperationForm().getHiddenBy());
    }

    /** A partly qualified name (Type.member) names the owner's operation as well. */
    @Test
    void partlyQualifiedOwnerOperationIsPlaced() {
        Result r = run("update " + TABLE + " --add feature --feature DebateTO.createArgument --as tableAction");
        assertEquals(0, r.exit(), r.text());
        assertNotNull(tableAction("createArgumentTableOperation"));
    }

    /** The row type's operation is not a table action of a relation table. */
    @Test
    void rowTypeOperationIsNotATableAction() {
        Result r = run("update " + TABLE + " --add feature --feature DebateTest::ProTO::createArgument --as tableAction");
        assertEquals(2, r.exit(), r.text());
        assertTrue(element(TABLE, TabularReferenceField.class).getTableOperations().isEmpty());
    }
}
