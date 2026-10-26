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
import hu.blackbelt.judo.meta.esm.runtime.PlacementRole;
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
 * esm-authoring-api-migration, task 1.5), end to end through the daemon command path on a northwind
 * copy. The expected behaviour comes from the API (asserted as a precondition where it matters), never
 * from today's CLI output.
 */
class ApiMigrationRegressionTest {

    private static final Path REFERENCE = Path.of("src/test/resources/aird/northwind/model/northwind-esm.model");
    private static final String ORDER_ITEM = "northwind::services::OrderItem";
    private static final String ITEMS = "northwind::services::OrderInfo::OrderInfoView::items";
    private static final String ORDER_TABLE = "northwind::services::OrderInfo::OrderInfoTable";

    @TempDir
    Path dir;
    private JudoModelServer server;

    private record Result(int exit, String text) {
    }

    @BeforeEach
    void open() throws Exception {
        Path model = dir.resolve("northwind.model");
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
            + " --set dataType=northwind::types::Boolean --set memberType=TRANSIENT");
    }

    /** 0017: hiddenBy of an embedded table's row action may name a boolean member of the row TO. */
    @Test
    void rowActionHiddenByAcceptsARowToBoolean() {
        booleanMember(ORDER_ITEM, "isLocked");
        ok("create -t Operation --ns " + ORDER_ITEM + " -n lock --set operationType=INSTANCE --set customImplementation=true");
        ok("update " + ITEMS + " --add feature --feature lock --as rowAction");
        String form = ITEMS + "::lockTableOperation::lock";
        OperationForm operationForm = element(form, OperationForm.class);
        assertTrue(EsmUtils.getCandidateLabels(operationForm, "hiddenBy").contains("isLocked"),
            "precondition: the API offers the row-TO boolean");

        Result r = run("update " + form + " --set hiddenBy=isLocked");

        assertEquals(0, r.exit(), r.text());
        assertSame(element(ORDER_ITEM + ".isLocked", DataMember.class), operationForm.getHiddenBy().getMember());
    }

    /** 0019: a flat --set value is typed by the field, not guessed from its text. */
    @Test
    void flatValuesAreTypedByTheField() {
        Result unit = run("create -t Unit --ns northwind::measures::Mass -n microgram"
            + " --set rateDividend=0.000000001 --set rateDivisor=1 --set symbol=1");
        assertEquals(0, unit.exit(), unit.text());
        EObject microgram = element("northwind::measures::Mass::microgram", EObject.class);
        assertEquals(1.0e-9, ((Number) microgram.eGet(microgram.eClass().getEStructuralFeature("rateDividend"))).doubleValue());
        assertEquals("1", microgram.eGet(microgram.eClass().getEStructuralFeature("symbol")), "digits on a string field stay text");

        String member = "northwind::services::InternationalOrderInfo.exciseTax";
        Result r = run("update " + member + " --set defaultExpression=0");

        assertEquals(0, r.exit(), r.text());
        assertEquals("0", element(member, DataMember.class).getDefaultExpression());
    }

    /** 0018: a feature-bound widget is placed, not created unbound; the CLI says so instead of an NPE. */
    @Test
    void createDataFieldGivesAPlacementFix() {
        String group = "northwind::services::OrderInfo::OrderInfoForm::Content";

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

        Result r = run("create -t TabularReferenceField --ns " + view + " -n items --set relationFeature=items");

        assertEquals(0, r.exit(), r.text());
        TabularReferenceField field = element(ITEMS, TabularReferenceField.class);
        assertNotNull(field.getRelationFeature(), "relationFeature set");
        assertEquals("items", field.getRelationFeature().getMember().getName());
        assertFalse(field.getColumns().isEmpty(), "Designer creator adds the columns");
    }

    /** 0030: a mapped member created with its binding uses the Designer creator (createAttributeBinding). */
    @Test
    void mappedMemberCreatedWithBindingCopiesRequired() {
        ok("create -t TransferObjectType --ns northwind::services -n CategoryDraft");
        ok("update northwind::services::CategoryDraft --set mapping=northwind::entities::Category");

        Result r = run("create -t DataMember --ns northwind::services::CategoryDraft -n title"
            + " --set memberType=MAPPED --set binding=northwind::entities::Category.categoryName");

        assertEquals(0, r.exit(), r.text());
        DataMember member = element("northwind::services::CategoryDraft.title", DataMember.class);
        assertTrue(member.isRequired(), "required copied from the binding");
        assertEquals("categoryName", member.getBinding().getName());
        assertEquals("", member.getGetterExpression());
    }

    /** A column re-bound to an inherited member stores the member's InheritedDataFeatureReference. */
    @Test
    void columnRebindsToAnInheritedMember() {
        String table = "northwind::services::InternationalOrderInfo::InternationalOrderInfoTable";
        ok("delete " + table + "::orderDate");
        DataColumn column = element(table + "::shipperName", DataColumn.class);
        assertTrue(EsmUtils.getCandidateLabels(column, "dataFeature").contains("orderDate"),
            "precondition: the API offers the unplaced inherited member");

        Result r = run("update " + table + "::shipperName --set dataFeature=orderDate");
        assertEquals(0, r.exit(), r.text());

        assertTrue(column.getDataFeature() instanceof InheritedDataFeatureReference, String.valueOf(column.getDataFeature()));
        assertEquals("orderDate", column.getDataFeature().getMember().getName());
    }

    /** fill --pages form on a TO without pages creates and fills only the form. */
    @Test
    void fillFormOnlyCreatesOnlyTheForm() {
        // separate steps: create with --set mapping runs the derived-mapped-TO path, which adds all pages
        ok("create -t TransferObjectType --ns northwind::services -n CategoryDraft");
        ok("update northwind::services::CategoryDraft --set mapping=northwind::entities::Category");
        ok("create -t DataMember --ns northwind::services::CategoryDraft -n note --set dataType=northwind::types::Boolean --set memberType=TRANSIENT");

        TransferObjectType to = element("northwind::services::CategoryDraft", TransferObjectType.class);
        assertTrue(to.getView() == null && to.getForm() == null && to.getTable() == null, "precondition: no pages");

        ok("fill northwind::services::CategoryDraft --pages form");

        assertNotNull(to.getForm());
        assertTrue(to.getForm().includesFeature(to.getAllAttributes().get(0)), "form is filled");
        assertNull(to.getView(), "no view");
        assertNull(to.getTable(), "no table");
    }

    /** An attribute placed in a table defaults to a column; --as filter makes a filter. */
    @Test
    void tableAttributeDefaultsToColumnAndAsFilterMakesAFilter() {
        booleanMember("northwind::services::OrderInfo", "flagged");
        TransferObjectTable table = element(ORDER_TABLE, TransferObjectTable.class);
        DataMember flagged = element("northwind::services::OrderInfo.flagged", DataMember.class);
        assertEquals(PlacementRole.COLUMN, EsmUtils.getPlacementRoles(table, flagged).get(0), "precondition: API default");

        ok("update " + ORDER_TABLE + " --add feature --feature flagged");
        ok("update " + ORDER_TABLE + " --add feature --feature flagged --as filter");

        assertTrue(table.getColumns().stream().anyMatch(c -> c instanceof DataColumn d && d.getDataFeature().getMember() == flagged));
        assertTrue(table.getFilters().stream().anyMatch(f -> f instanceof DataFilter d && d.getDataFeature().getMember() == flagged));
    }

    /** An operation the table offers in several roles needs --as; the error lists the roles. */
    @Test
    void operationWithSeveralTableRolesNeedsAs() {
        ok("create -t Operation --ns northwind::services::OrderInfo -n archive --set operationType=INSTANCE --set customImplementation=true");
        TransferObjectTable table = element(ORDER_TABLE, TransferObjectTable.class);
        Operation archive = element("northwind::services::OrderInfo.archive", Operation.class);
        List<PlacementRole> roles = EsmUtils.getPlacementRoles(table, archive);
        assertTrue(roles.size() > 1, "precondition: the API offers several roles, got " + roles);

        Result r = run("update " + ORDER_TABLE + " --add feature --feature archive");

        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().lines().anyMatch(l -> l.startsWith("valid ") && l.contains("rowAction") && l.contains("bulkAction")), r.text());
        assertTrue(table.getRowOperations().isEmpty() && table.getTableOperations().isEmpty(), "nothing placed");
    }
}
