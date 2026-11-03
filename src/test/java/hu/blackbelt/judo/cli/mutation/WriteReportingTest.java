package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

    /** 0040: field order does not matter — a field enabled by a later field of the same command is retried. */
    @Test
    void enablingFieldMayComeLast() {
        Result r = run("create -t DataMember --ns DebateTest::Debate -n titleCopy --set dataType=DebateTest::types::String"
            + " --set getterExpression=self.title --set memberType=DERIVED");

        assertEquals(0, r.exit(), r.text());
        var member = element("DebateTest::Debate.titleCopy", hu.blackbelt.judo.meta.esm.structure.DataMember.class);
        assertEquals("self.title", member.getGetterExpression());
    }

    /** 0041: an edit prints only the validation findings it introduced, not the whole model's. */
    @Test
    void editPrintsOnlyNewValidationFindings() {
        // a static operation without body is an ESM validation error ("must have implementation")
        Result first = run("create -t Operation --ns DebateTest::Debate -n broken1 --set operationType=STATIC --set customImplementation=false");
        assertEquals(0, first.exit(), first.text());
        Result second = run("create -t Operation --ns DebateTest::Debate -n broken2 --set operationType=STATIC --set customImplementation=false");
        Result third = run("update DebateTest::Debate.title --set documentation=x");

        assertTrue(second.text().contains("broken2"), second.text());
        assertFalse(second.text().contains("broken1 must"), "old finding not repeated:\n" + second.text());
        assertFalse(third.text().lines().anyMatch(l -> l.startsWith("warn") && l.contains("must have implementation")),
            "unrelated edit repeats no finding:\n" + third.text());
    }

    /**
     * 0033/R11: an edit transaction only runs while its thread holds the model lock, so the
     * persistence thread (which serializes the model under that lock) never reads a model that an
     * open transaction is changing. Commands take the lock; a bare call without it is refused.
     */
    @Test
    void editTransactionRequiresTheModelLock() {
        var tx = server.getEsmTransaction();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> tx.run("x", false, () -> null));
        assertTrue(e.getMessage().contains("model lock"), e.getMessage());

        Result r = run("update DebateTest::Debate.title --set documentation=locked");
        assertEquals(0, r.exit(), r.text());
    }

    /**
     * R15: setting a read-only / not-applicable field to the value it already has is a no-op, not an
     * error (a mapped member's required follows its binding; a reference model lists that value).
     */
    @Test
    void settingAReadOnlyFieldToItsValueIsANoOp() {
        String member = "DebateTest::DebateTO.title";
        Result same = run("update " + member + " --set required=true");
        assertEquals(0, same.exit(), same.text());

        Result other = run("update " + member + " --set required=false");
        assertEquals(2, other.exit(), other.text());
    }

    /** R3: --no-check skips the post-edit validation (bulk edits); the next checked edit reports what it missed. */
    @Test
    void noCheckSkipsThePostEditValidation() {
        run("update DebateTest::Debate.title --set documentation=first");   // baseline validation
        Result skipped = run("create -t Operation --ns DebateTest::Debate -n broken3 --set operationType=STATIC"
            + " --set customImplementation=false --no-check");
        assertEquals(0, skipped.exit(), skipped.text());
        assertFalse(skipped.text().contains("must have implementation"), skipped.text());

        Result checked = run("update DebateTest::Debate.title --set documentation=second");
        assertTrue(checked.text().contains("broken3 must have implementation"), checked.text());
    }

    /** R20: boxed numeric fields (EIntegerObject rowsPerPage) take a number, not a GraphQL String. */
    @Test
    void boxedIntegerFieldTakesANumber() {
        String table = "DebateTest::ConTO::TransferObject_Form::cons";
        Result r = run("update " + table + " --set rowsPerPage=15");
        assertEquals(0, r.exit(), r.text());
        assertEquals(Integer.valueOf(15), element(table, hu.blackbelt.judo.meta.esm.ui.TabularReferenceField.class).getRowsPerPage());
    }

    /** R37: a value of exactly "" (as --help documents) is the empty string, not two quote characters. */
    @Test
    void quotedEmptyValueIsTheEmptyString() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // raw argument, as a client that does not go through a shell sends it
        int exit = server.executeInProcess("update DebateTest::Debate.title --set", "documentation=\"\"", out);
        assertEquals(0, exit, out.toString(StandardCharsets.UTF_8));
        assertEquals("", element("DebateTest::Debate.title", hu.blackbelt.judo.meta.esm.structure.DataMember.class).getDocumentation());
    }

    /** R38: --set on a list field gives exactly the requested list, in the requested order. */
    @Test
    void settingAListKeepsTheRequestedOrder() {
        String to = "DebateTest::Actor.debates";
        Result first = run("update " + to + " --set appliedAnnotations=dashboard,profile");
        assertEquals(0, first.exit(), first.text());
        Result r = run("update " + to + " --set appliedAnnotations=profile,dashboard");
        assertEquals(0, r.exit(), r.text());
        var names = element(to, hu.blackbelt.judo.meta.esm.accesspoint.Access.class).getAppliedAnnotations()
            .stream().map(hu.blackbelt.judo.meta.esm.namespace.Annotation::getName).toList();
        assertEquals(java.util.List.of("profile", "dashboard"), names);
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

    /** An unknown icon name is written (iconName is free text) but warned, with similar known icons. */
    @Test
    void unknownIconNameIsWrittenWithAWarning() {
        String column = "DebateTest::DebateTO::TransferObject_Table::title";
        Result r = run("update " + column + " --set iconName=warehose");

        assertEquals(0, r.exit(), r.text());
        assertEquals("warehose", element(column, DataColumn.class).getIconName());
        assertTrue(r.text().contains("warn iconName: 'warehose' is not a known icon"), r.text());
        assertTrue(r.text().contains("warehouse"), "suggests similar icons: " + r.text());
    }

    /** Known icon names (MDI and the legacy underscore names) are not warned. */
    @Test
    void knownIconNameIsNotWarned() {
        String column = "DebateTest::DebateTO::TransferObject_Table::title";
        for (String icon : List.of("warehouse", "chevron_right")) {
            Result r = run("update " + column + " --set iconName=" + icon);
            assertEquals(0, r.exit(), r.text());
            assertFalse(r.text().contains("warn iconName"), r.text());
        }
    }

    /** applicationIcon is checked like iconName. */
    @Test
    void unknownApplicationIconIsWarned() {
        Result r = run("update DebateTest::Actor --set applicationIcon=no-such-icon-at-all");
        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().contains("warn applicationIcon: 'no-such-icon-at-all' is not a known icon"), r.text());
    }

    /** create --set iconName=... is checked too. */
    @Test
    void createWithUnknownIconIsWarned() {
        Result r = run("create -t Divider --ns DebateTest::DebateTO::TransferObject_View::group -n line --set iconName=warehose");
        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().contains("warn iconName: 'warehose' is not a known icon"), r.text());
    }

    /** --json output stays the raw response: no warn lines mixed in. */
    @Test
    void jsonOutputHasNoIconWarning() {
        String column = "DebateTest::DebateTO::TransferObject_Table::title";
        Result r = run("update " + column + " --set iconName=warehose --json");
        assertEquals(0, r.exit(), r.text());
        assertFalse(r.text().contains("warn iconName"), r.text());
    }

    /** icons with a query nothing matches: exit 2 with similar names. */
    @Test
    void iconsWithoutMatchFailsWithSuggestions() {
        Result r = run("icons warehose");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("no icon matches 'warehose'") && r.text().contains("warehouse"), r.text());
    }

    /** icons <query> lists matching icon names (name, alias or tag), as the Designer's icon browser. */
    @Test
    void iconsCommandSearchesTheCatalog() {
        Result r = run("icons warehouse");
        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().lines().anyMatch("warehouse"::equals), r.text());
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
