package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.structure.InheritedDataFeatureReference;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.ui.DataColumn;
import hu.blackbelt.judo.meta.esm.ui.TabularReferenceField;
import hu.blackbelt.judo.meta.esm.ui.DataFilter;
import hu.blackbelt.judo.meta.esm.ui.OperationForm;
import hu.blackbelt.judo.meta.esm.ui.TransferObjectTable;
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
 * Regression tests written before the EsmUtils authoring-API migration (change
 * esm-authoring-api-migration, task 1.5), end to end through the daemon command path on a copy of
 * the Designer-made DebateTest model (judo-tatami-tests). The expected behaviour comes from the API (asserted as a precondition where it matters), never
 * from today's CLI output.
 */
class ApiMigrationRegressionTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");
    private static final String ROW_TO = "DebateTest::ProTO";
    private static final String ITEMS = "DebateTest::DebateTO::TransferObject_View::group::pros";
    private static final String OWNER = "DebateTest::DebateTO";
    private static final String TABLE = OWNER + "::TransferObject_Table";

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

    private Result ok(String line) {
        Result r = run(line);
        assertEquals(0, r.exit(), "setup command failed: " + line + "\n" + r.text());
        return r;
    }

    private <T extends EObject> T element(String fqn, Class<T> type) {
        EObject o = server.getModelSchemaRegistry().get("esm").orElseThrow().resolve(fqn).orElse(null);
        assertNotNull(o, "element " + fqn);
        return type.cast(o);
    }

    private void booleanMember(String to, String name) {
        ok("create -t DataMember --ns " + to + " -n " + name
            + " --set dataType=DebateTest::types::Boolean --set memberType=TRANSIENT");
    }

    /** 0017: hiddenBy of an embedded table's row action may name a boolean member of the row TO. */
    @Test
    void rowActionHiddenByAcceptsARowToBoolean() {
        booleanMember(ROW_TO, "isLocked");
        ok("create -t Operation --ns " + ROW_TO + " -n lock --set operationType=INSTANCE --set customImplementation=true");
        ok("update " + ITEMS + " --add feature --feature lock --as rowAction");
        String form = ITEMS + "::lockTableOperation::lock";
        OperationForm operationForm = element(form, OperationForm.class);
        assertTrue(EsmUtils.getCandidateLabels(operationForm, "hiddenBy").contains("isLocked"),
            "precondition: the API offers the row-TO boolean");

        Result r = run("update " + form + " --set hiddenBy=isLocked");

        assertEquals(0, r.exit(), r.text());
        assertSame(element(ROW_TO + ".isLocked", DataMember.class), operationForm.getHiddenBy().getMember());
    }

    /** 0019: a flat --set value is typed by the field, not guessed from its text. */
    @Test
    void flatValuesAreTypedByTheField() {
        Result unit = run("create -t Unit --ns DebateTest::measures::Mass -n microgram"
            + " --set rateDividend=0.000000001 --set rateDivisor=1 --set symbol=1");
        assertEquals(0, unit.exit(), unit.text());
        EObject microgram = element("DebateTest::measures::Mass::microgram", EObject.class);
        assertEquals(1.0e-9, ((Number) microgram.eGet(microgram.eClass().getEStructuralFeature("rateDividend"))).doubleValue());
        assertEquals("1", microgram.eGet(microgram.eClass().getEStructuralFeature("symbol")), "digits on a string field stay text");

        String member = OWNER + ".title";
        Result r = run("update " + member + " --set defaultExpression=0");

        assertEquals(0, r.exit(), r.text());
        assertEquals("0", element(member, DataMember.class).getDefaultExpression());
    }

    /** 0018: a feature-bound widget is placed, not created unbound; the CLI says so instead of an NPE. */
    @Test
    void createDataFieldGivesAPlacementFix() {
        String group = OWNER + "::TransferObject_Form::group";

        Result r = run("create -t DataField --ns " + group);

        assertEquals(2, r.exit(), r.text());
        assertFalse(r.text().contains("Exception"), r.text());
        assertTrue(r.text().contains("fix update " + group + " --add feature --feature "), r.text());
    }

    /** 0029: create of a feature-bound widget with its feature places it like the Designer (placeFeature). */
    @Test
    void createTabularReferenceFieldWithRelationPlacesIt() {
        String view = ITEMS.substring(0, ITEMS.lastIndexOf("::"));
        ok("delete " + ITEMS);

        Result r = run("create -t TabularReferenceField --ns " + view + " -n pros --set relationFeature=pros");

        assertEquals(0, r.exit(), r.text());
        TabularReferenceField field = element(ITEMS, TabularReferenceField.class);
        assertNotNull(field.getRelationFeature(), "relationFeature set");
        assertEquals("pros", field.getRelationFeature().getMember().getName());
        assertFalse(field.getColumns().isEmpty(), "Designer creator adds the columns");
    }

    /** 0030: a mapped member created with its binding uses the Designer creator (createAttributeBinding). */
    @Test
    void mappedMemberCreatedWithBindingCopiesRequired() {
        ok("create -t TransferObjectType --ns DebateTest -n ArgumentDraft");
        ok("update DebateTest::ArgumentDraft --set mapping=DebateTest::Argument");

        Result r = run("create -t DataMember --ns DebateTest::ArgumentDraft -n title"
            + " --set memberType=MAPPED --set binding=DebateTest::Argument.title");

        assertEquals(0, r.exit(), r.text());
        DataMember member = element("DebateTest::ArgumentDraft.title", DataMember.class);
        assertTrue(member.isRequired(), "required copied from the binding");
        assertEquals("title", member.getBinding().getName());
        assertEquals("", member.getGetterExpression());
    }

    /** 0032: an entity is created with its pages, named after the entity, as the Designer does. */
    @Test
    void createEntityCreatesNamedPages() {
        ok("create -t EntityType --ns DebateTest -n Shipment");

        TransferObjectType entity = element("DebateTest::Shipment", TransferObjectType.class);
        assertNotNull(entity.getView(), "view");
        assertNotNull(entity.getForm(), "form");
        assertNotNull(entity.getTable(), "table");
        assertEquals("Shipment_View_Edit", entity.getView().getName());
        assertEquals("Shipment_Form", entity.getForm().getName());
        assertEquals("Shipment_Table", entity.getTable().getName());
    }

    /** 0032: renaming a transfer object renames its pages (Designer resource adapter). */
    @Test
    void renameTransferObjectRenamesPages() {
        ok("create -t TransferObjectType --ns DebateTest -n Draft");
        ok("update DebateTest::Draft --set name=Proposal");

        TransferObjectType to = element("DebateTest::Proposal", TransferObjectType.class);
        assertEquals("Proposal_View_Edit", to.getView().getName());
        assertEquals("Proposal_Form", to.getForm().getName());
        assertEquals("Proposal_Table", to.getTable().getName());
    }

    /** 0024: a query member goes through createQuery / createComplexQuery and is registered in queries. */
    @Test
    void queryMembersAreRegistered() {
        String owner = OWNER;
        ok("create -t DataMember --ns " + owner + " -n itemCount --set isQuery=true");
        ok("create -t OneWayRelationMember --ns " + owner + " -n related --set isQuery=true");

        TransferObjectType to = element(owner, TransferObjectType.class);
        assertTrue(to.getQueries().stream().anyMatch(q -> "itemCount".equals(q.getName())), "data query registered");
        assertTrue(to.getQueries().stream().anyMatch(q -> "related".equals(q.getName())), "relation query registered");
    }

    /** Getter-computed fields are not editable (EsmUtils.isFeatureEditable); the write is rejected. */
    @Test
    void getterComputedNameIsRejected() {
        String column = TABLE + "::title";
        Result r = run("update " + column + " --set name=renamed");

        assertEquals(2, r.exit(), r.text());
        assertNotNull(element(column, DataColumn.class), "model unchanged");
    }

    /** 0034: a binding given by short name resolves among the mapped entity's features. */
    @Test
    void bindingByShortNameResolvesInTheMappedEntity() {
        ok("create -t TransferObjectType --ns DebateTest -n ArgumentDraft");
        ok("update DebateTest::ArgumentDraft --set mapping=DebateTest::Argument");

        Result r = run("create -t DataMember --ns DebateTest::ArgumentDraft -n title"
            + " --set memberType=MAPPED --set binding=title");

        assertEquals(0, r.exit(), r.text());
        DataMember member = element("DebateTest::ArgumentDraft.title", DataMember.class);
        assertEquals("Argument", ((EObject) member.getBinding()).eContainer() instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement n ? n.getName() : null);
    }

    /** D3: create --schema asks the API on an element created in an aborted step; nothing remains. */
    @Test
    void createSchemaUsesApiCandidatesAndLeavesNoTrace() throws Exception {
        Path model = dir.resolve("DebateTest.model");
        byte[] before = Files.readAllBytes(model);
        List<String> expected = EsmUtils.getCandidateLabels(element(OWNER + ".title", DataMember.class), "dataType");

        Result r = run("create -t DataMember --ns " + OWNER + " --schema dataType");

        assertEquals(0, r.exit(), r.text());
        assertEquals(expected, r.text().lines().filter(l -> l.startsWith("  ")).map(String::trim).toList(), r.text());
        var tx = server.getEsmTransaction();
        assertFalse(tx.isDirty(), "not dirty");
        assertTrue(tx.comments().isEmpty(), "no step");
        assertFalse(tx.session().canUndo(), "no undo entry");
        assertFalse(tx.session().canRedo(), "no redo entry");
        assertTrue(java.util.Arrays.equals(before, Files.readAllBytes(model)), "file unchanged");
    }

    /**
     * 0022/0023: a column for an inherited member is placed by the Designer creator
     * (EsmUtils.placeFeature → addDataColumn, which binds {@code attrRef.getMember()}).
     */
    @Test
    void columnOfAnInheritedMemberIsPlacedByTheDesignerCreator() {
        String table = "DebateTest::Pro::Entity_Table"; // Pro extends Argument
        ok("update " + table + " --add feature --feature title");

        DataColumn column = element(table + "::title", DataColumn.class);
        assertSame(element("DebateTest::Argument.title", DataMember.class), column.getDataFeature().getMember());
    }

    /** 6.1: virtual features are writable through setValue with the Designer's follow-on changes. */
    @Test
    void virtualFeaturesCardinalityAndComposition() {
        String rel = "DebateTest::Debate.arguments";
        ok("update " + rel + " --set cardinality=0..*");
        var relation = element(rel, hu.blackbelt.judo.meta.esm.structure.OneWayRelationMember.class);
        assertEquals(0, relation.getLower());
        assertEquals(-1, relation.getUpper());
        assertFalse(relation.isReverseCascadeDelete(), "0..* on an entity relation clears reverseCascadeDelete");

        ok("update " + rel + " --set composition=true");
        assertEquals(hu.blackbelt.judo.meta.esm.structure.RelationKind.COMPOSITION, relation.getRelationKind());

        Result bad = run("update " + rel + " --set cardinality=2..3");
        assertEquals(2, bad.exit(), bad.text());
        assertTrue(bad.text().lines().anyMatch(l -> l.startsWith("valid ") && l.contains("0..*")), bad.text());
    }

    /** 6.1: --schema lists the virtual features that apply. */
    @Test
    void schemaListsVirtualFeatures() {
        Result r = run("update DebateTest::Debate.arguments --schema");
        assertEquals(0, r.exit(), r.text());
        assertTrue(r.text().contains("cardinality"), r.text());
        assertTrue(r.text().contains("composition"), r.text());
    }

    /** 0035: a nested FQN without the model-name prefix resolves like the full FQN (--ns and target). */
    @Test
    void fqnWithoutModelPrefixResolves() {
        ok("create -t Unit --ns measures::Mass -n microgram --set rateDividend=0.000000001 --set rateDivisor=1 --set symbol=ug");
        assertNotNull(element("DebateTest::measures::Mass::microgram", EObject.class));
        ok("update measures::Mass::microgram --set symbol=mcg");
        EObject unit = element("DebateTest::measures::Mass::microgram", EObject.class);
        assertEquals("mcg", unit.eGet(unit.eClass().getEStructuralFeature("symbol")));
    }

    /** A column re-bound to an unplaced inherited member (offered by the API) binds that member. */
    @Test
    void columnRebindsToAnInheritedMember() {
        String table = "DebateTest::Pro::Entity_Table"; // Pro extends Argument
        ok("update " + table + " --add feature --feature description");
        DataColumn column = element(table + "::description", DataColumn.class);
        assertTrue(EsmUtils.getCandidateLabels(column, "dataFeature").contains("title"),
            "precondition: the API offers the unplaced inherited member");

        Result r = run("update " + table + "::description --set dataFeature=title");
        assertEquals(0, r.exit(), r.text());

        // stored as the API maps the candidate (getFeatureValue), the same member addDataColumn binds
        assertSame(element("DebateTest::Argument.title", DataMember.class), column.getDataFeature().getMember());
    }

    /** fill --pages form on a TO without pages creates and fills only the form. */
    @Test
    void fillFormOnlyCreatesOnlyTheForm() {
        // separate steps: create with --set mapping runs the derived-mapped-TO path, which adds all pages
        ok("create -t TransferObjectType --ns DebateTest -n ArgumentDraft");
        ok("update DebateTest::ArgumentDraft --set mapping=DebateTest::Argument");
        ok("create -t DataMember --ns DebateTest::ArgumentDraft -n note --set dataType=DebateTest::types::Boolean --set memberType=TRANSIENT");
        // create makes the Designer pages (0032); a page-less TO occurs in older models
        TransferObjectType to = element("DebateTest::ArgumentDraft", TransferObjectType.class);
        for (var page : List.of(to.getView(), to.getForm(), to.getTable())) {
            ok("delete " + server.getModelSchemaRegistry().get("esm").orElseThrow().getFqn(page).orElseThrow());
        }

        assertTrue(to.getView() == null && to.getForm() == null && to.getTable() == null, "precondition: no pages");

        ok("fill DebateTest::ArgumentDraft --pages form");

        assertNotNull(to.getForm());
        assertTrue(to.getForm().includesFeature(to.getAllAttributes().get(0)), "form is filled");
        assertNull(to.getView(), "no view");
        assertNull(to.getTable(), "no table");
    }

    /** An attribute placed in a table defaults to a column; --as filter makes a filter. */
    @Test
    void tableAttributeDefaultsToColumnAndAsFilterMakesAFilter() {
        booleanMember(OWNER, "flagged");
        TransferObjectTable table = element(TABLE, TransferObjectTable.class);
        DataMember flagged = element(OWNER + ".flagged", DataMember.class);
        assertEquals(PlacementRole.COLUMN, EsmUtils.getPlacementRoles(table, flagged).get(0), "precondition: API default");

        ok("update " + TABLE + " --add feature --feature flagged");
        ok("update " + TABLE + " --add feature --feature flagged --as filter");

        assertTrue(table.getColumns().stream().anyMatch(c -> c instanceof DataColumn d && d.getDataFeature().getMember() == flagged));
        assertTrue(table.getFilters().stream().anyMatch(f -> f instanceof DataFilter d && d.getDataFeature().getMember() == flagged));
    }

    /** An operation the table offers in several roles needs --as; the error lists the roles. */
    @Test
    void operationWithSeveralTableRolesNeedsAs() {
        ok("create -t Operation --ns " + OWNER + " -n archive --set operationType=INSTANCE --set customImplementation=true");
        TransferObjectTable table = element(TABLE, TransferObjectTable.class);
        Operation archive = element(OWNER + ".archive", Operation.class);
        List<PlacementRole> roles = EsmUtils.getPlacementRoles(table, archive);
        assertTrue(roles.size() > 1, "precondition: the API offers several roles, got " + roles);

        Result r = run("update " + TABLE + " --add feature --feature archive");

        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().lines().anyMatch(l -> l.startsWith("valid ") && l.contains("rowAction") && l.contains("bulkAction")), r.text());
        assertTrue(table.getRowOperations().isEmpty() && table.getTableOperations().isEmpty(), "nothing placed");
    }
}
