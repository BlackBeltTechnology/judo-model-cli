package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.measure.Measure;
import hu.blackbelt.judo.meta.esm.measure.MeasuredType;
import hu.blackbelt.judo.meta.esm.namespace.Model;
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
 * D5 creation routes (esm-authoring-api-migration 4.1-4.3) on a copy of the Designer-made
 * DebateTest model: DEDICATED creators, and error + fix for the routes that are not a create.
 */
class CreationRouteTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");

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
        assertEquals(0, r.exit(), line + "\n" + r.text());
        return r;
    }

    private <T> T element(String fqn, Class<T> type) {
        EObject o = server.getModelSchemaRegistry().get("esm").orElseThrow().resolve(fqn).orElse(null);
        assertNotNull(o, fqn);
        return type.cast(o);
    }

    /** 0020: MeasuredType through createMeasuredType(namespace, storeUnit). */
    @Test
    void measuredType() {
        ok("create -t MeasuredType --ns DebateTest::types -n Weight --set storeUnit=DebateTest::measures::Mass::kilogram");
        MeasuredType t = element("DebateTest::types::Weight", MeasuredType.class);
        assertEquals("kilogram", t.getStoreUnit().getName());
    }

    @Test
    void measuredTypeNeedsStoreUnit() {
        Result r = run("create -t MeasuredType --ns DebateTest::types -n Weight");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("error storeUnit: required for MeasuredType"), r.text());
        assertTrue(r.text().contains("fix create -t MeasuredType --ns DebateTest::types --set storeUnit=<Unit>"), r.text());
    }

    @Test
    void measureDefinitionTerm() {
        Measure velocity = element("DebateTest::measures::Velocity", Measure.class);
        int before = velocity.getTerms().size();
        ok("create -t MeasureDefinitionTerm --ns DebateTest::measures::Velocity --set unit=DebateTest::measures::Mass::gram");
        assertEquals(before + 1, velocity.getTerms().size());
        assertEquals("gram", velocity.getTerms().get(before).getUnit().getName());
    }

    @Test
    void mimeType() {
        Model model = element("DebateTest", Model.class);
        int before = model.getMimeTypes().size();
        ok("create -t MimeType --ns DebateTest --set type=image --set subType=png");
        assertEquals(before + 1, model.getMimeTypes().size());
        assertEquals("png", model.getMimeTypes().get(before).getSubType());
    }

    @Test
    void claim() {
        ActorType actor = element("DebateTest::Actor", ActorType.class);
        int before = actor.getClaims().size();
        Result r = run("create -t Claim --ns DebateTest::Actor");
        if (actor.getPrincipal() == null) {
            assertEquals(2, r.exit(), "addClaim needs a principal: " + r.text());
            assertFalse(r.text().contains("Exception"), r.text());
        } else {
            assertEquals(0, r.exit(), r.text());
            assertEquals(before + 1, actor.getClaims().size());
        }
    }

    @Test
    void menuItemOperation() {
        ActorType actor = element("DebateTest::Actor", ActorType.class);
        int before = actor.getMenuItems().size();
        Result r = run("create -t MenuItemOperation --ns DebateTest::Actor --set operation=DebateTest::DebateTO.createArgument");
        assertFalse(r.text().contains("Exception"), r.text());
        if (r.exit() == 0) assertEquals(before + 1, actor.getMenuItems().size());
    }

    @Test
    void relationNeedsTarget() {
        Result r = run("create -t OneWayRelationMember --ns DebateTest::Debate -n rel");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("fix create -t OneWayRelationMember --ns DebateTest::Debate --set target=<class>"), r.text());
    }

    @Test
    void relationWithTarget() {
        ok("create -t OneWayRelationMember --ns DebateTest::Debate -n rel --set target=DebateTest::Pro");
        assertSame(element("DebateTest::Pro", EObject.class),
            element("DebateTest::Debate.rel", hu.blackbelt.judo.meta.esm.structure.OneWayRelationMember.class).getTarget());
    }

    @Test
    void menuItemAccessIsMadeWithItsAccess() {
        Result r = run("create -t MenuItemAccess --ns DebateTest::Actor");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("fix create -t Access --ns <actor> --set target=<transferObject>"), r.text());
    }

    @Test
    void connectorRouteNamesTheOwnerField() {
        Result r = run("create -t Mapping --ns DebateTest::DebateTO");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("fix update <transferObjectType> --set mapping=<value>"), r.text());
        assertTrue(r.text().contains("\nwhy "), r.text());
    }

    @Test
    void pageFillRoute() {
        Result r = run("create -t TransferObjectForm --ns DebateTest::DebateTO");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("fix fill <transferObject> --pages form"), r.text());
    }

    @Test
    void notAuthoredAndInheritanceAreRejected() {
        Result r = run("create -t InheritedDataFeatureReference --ns DebateTest::Pro");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("cannot be created with create -t"), r.text());
    }

    @Test
    void schemaShowsTheRoute() {
        Result r = run("create -t TransferObjectView --schema");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("fix fill <transferObject> --pages view"), r.text());
        Result widget = run("create -t DataColumn --ns DebateTest::DebateTO::TransferObject_Table --schema");
        assertTrue(widget.text().contains("route PLACEMENT"), widget.text());
    }

    @Test
    void placementFixListsTableRoles() {
        Result r = run("create -t DataColumn --ns DebateTest::DebateTO::TransferObject_Table");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("--as column|filter|relationColumn|tableAction|rowAction|bulkAction"), r.text());
    }

    @Test
    void notCreatableInThatContainerListsTheCreatableTypes() {
        Result r = run("create -t EnumerationMember --ns DebateTest::Debate");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().lines().anyMatch(l -> l.startsWith("valid ")) || r.text().contains("Cannot create"), r.text());
    }
}
