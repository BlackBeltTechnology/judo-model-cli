package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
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
 * D4 (esm-authoring-api-migration 6.2): validation failures and write rejections are reported per
 * field, and every edit EsmUtils makes (including the Designer's follow-on changes) is visible in
 * the mutation result. On a copy of the Designer-made DebateTest model.
 */
class WriteReportingTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");

    @TempDir
    Path dir;
    private Path model;
    private JudoModelServer server;

    private record Result(int exit, String text) {
    }

    @BeforeEach
    void open() throws Exception {
        model = dir.resolve("DebateTest.model");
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

    /** memberType=DERIVED clears required (Designer follow-on); both changes are reported. */
    @Test
    void followOnRequiredOnDerivedIsReported() {
        String member = "DebateTest::Debate.title";
        Result r = run("update " + member + " --set memberType=DERIVED");

        assertEquals(0, r.exit(), r.text());
        assertFalse(element(member, DataMember.class).isRequired(), "follow-on applied");
        assertTrue(r.text().contains("changed " + member + ".memberType"), r.text());
        assertTrue(r.text().contains("changed " + member + ".required"), r.text());
    }

    /** Every EditResult.changes entry of the API (computed on an independent copy) appears in the CLI result. */
    @Test
    void everyApiChangeAppearsInTheResult() throws Exception {
        String member = "DebateTest::Debate.title";
        var copy = hu.blackbelt.judo.meta.esm.runtime.EsmModel.loadEsmModel(
            hu.blackbelt.judo.meta.esm.runtime.EsmModel.LoadArguments.esmLoadArgumentsBuilder()
                .file(REFERENCE.toFile()).validateModel(false).build());
        EObject title = copy.getResource().getEObject(element(member, EObject.class).eResource().getURIFragment(element(member, EObject.class)));
        var result = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.setValue(title, "memberType",
            hu.blackbelt.judo.meta.esm.structure.MemberType.DERIVED);
        assertTrue(result.applied() && !result.changes().isEmpty(), "precondition: API reports changes");

        Result r = run("update " + member + " --set memberType=DERIVED");

        for (var change : result.changes()) {
            assertTrue(r.text().contains("changed " + member + "." + change.feature()), change + "\n" + r.text());
        }
    }

    /** A field that applies only after another field of the same command is accepted (fields apply in order). */
    @Test
    void dependentFieldsInOneCommand() {
        Result r = run("create -t Access --ns DebateTest::Actor -n allDebates --set target=DebateTest::DebateTO"
            + " --set accessType=DERIVED --set getterExpression=DebateTest::Debate.all()");

        assertEquals(0, r.exit(), r.text());
        var access = element("DebateTest::Actor.allDebates", hu.blackbelt.judo.meta.esm.accesspoint.Access.class);
        assertEquals("DebateTest::Debate.all()", access.getGetterExpression());
    }

    /** Two rejected fields: both reported, nothing written. */
    @Test
    void twoRejectedFieldsAreBothReportedAndNothingIsWritten() throws Exception {
        String member = "DebateTest::Debate.title";
        Result r = run("update " + member + " --set memberType=COMPUTED --set dataType=nope");

        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("error memberType: 'COMPUTED'"), r.text());
        assertTrue(r.text().contains("error dataType: 'nope'"), r.text());
        assertFalse(server.getEsmTransaction().isDirty(), "nothing written");
    }

    /** Inherited references are edited on their owner; the API rejects the write. */
    @Test
    void inheritedReferenceWriteIsRejected() {
        Result r = run("update DebateTest::Pro.voteUp::(inherited) --set name=x");
        assertEquals(2, r.exit(), r.text());
        assertFalse(server.getEsmTransaction().isDirty(), "nothing written");
    }

    /** --unset iconName stores "" (Services.updateIconName) and the result says so. */
    @Test
    void unsetIconNameStoresEmptyString() {
        String column = "DebateTest::DebateTO::TransferObject_Table::title";
        Result r = run("update " + column + " --unset iconName");

        assertEquals(0, r.exit(), r.text());
        assertEquals("", element(column, DataColumn.class).getIconName());
        assertTrue(r.text().contains("changed " + column + ".iconName"), r.text());
    }

    /** cardinality 0..* clears reverseCascadeDelete on an entity relation; both visible in the result. */
    @Test
    void cardinalityFollowOnIsReported() {
        String rel = "DebateTest::Debate.arguments";
        // phase 1 checks editability in the current state: reverseCascadeDelete is editable only at 0..1
        assertEquals(0, run("update " + rel + " --set cardinality=0..1").exit());
        Result setup = run("update " + rel + " --set reverseCascadeDelete=true");
        assertEquals(0, setup.exit(), setup.text());
        Result r = run("update " + rel + " --set cardinality=0..*");

        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().contains("changed " + rel + ".reverseCascadeDelete"), r.text());
    }

    /** A rejection the API finds only while writing rolls the step back: file and state unchanged. */
    @Test
    void writeRejectionRollsBack() throws Exception {
        byte[] before = Files.readAllBytes(model);
        Result r = run("update DebateTest::Debate.title --set dataType=DebateTest::Debate");
        assertEquals(2, r.exit(), r.text());
        assertFalse(server.getEsmTransaction().isDirty());
        assertArrayEquals(before, Files.readAllBytes(model));
    }
}
