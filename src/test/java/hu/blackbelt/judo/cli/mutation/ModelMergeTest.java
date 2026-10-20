package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.meta.esm.namespace.NamespaceElement;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** model-merge spec: three-way merge of a worktree copy (theirs) into the loaded model (mine). */
class ModelMergeTest {

    private static final String DELETE = "mutation($fqn: String!) { delete(fqn: $fqn) { success deletedFqn message } }";

    MutationFixture mine;
    MutationFixture theirs;
    byte[] base;

    @BeforeEach
    void copies() throws Exception {
        try (MutationFixture origin = new MutationFixture()) {
            ok(create(origin, "EntityType", in("container", "M::entities", "name", "Address")));
            ok(create(origin, "EntityType", in("container", "M::entities", "name", "Order")));
            base = origin.bytes();
        }
        theirs = MutationFixture.of(base);
        // Created last: mine's resolver is the "current" one invalidated after edits, as in the daemon.
        mine = MutationFixture.of(base);
    }

    @AfterEach
    void close() {
        mine.close();
        theirs.close();
    }

    @Test
    void disjointChangesMergeCleanly() throws Exception {
        ok(create(mine, "EntityType", in("container", "M::entities", "name", "Alpha")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Beta")));
        ok(update(theirs, "EntityType", "M::entities::Order", in("abstract", true)));

        ModelMerge.Report r = merge(opts());

        assertTrue(r.conflicts().isEmpty(), r.conflicts().toString());
        assertTrue(r.merged() > 0);
        assertTrue(r.result().getCreated().stream().anyMatch(c -> c.fqn().equals("M::entities::Beta")), r.result().getSummary().toString());
        assertNotNull(entity(mine, "Alpha"));
        assertNotNull(entity(mine, "Beta"));
        assertTrue(entity(mine, "Order").isAbstract());
        assertTrue(mine.tx.isDirty(), "merged state is unsaved");
        assertTrue(mine.tx.comments().contains("merge B.model"), mine.tx.comments().toString());
    }

    @Test
    void unsavedEditsOfMineTakePart() throws Exception {
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Beta")));

        ModelMerge.Report r = merge(opts());

        assertTrue(r.conflicts().isEmpty(), r.conflicts().toString());
        assertNotNull(entity(mine, "PostalAddress"));
        assertNotNull(entity(mine, "Beta"));
    }

    @Test
    void nothingToMergeAddsNoStep() throws Exception {
        ModelMerge.Report r = merge(opts());

        assertEquals(0, r.merged());
        assertTrue(r.conflicts().isEmpty());
        assertTrue(r.result().isEmpty());
        assertFalse(mine.tx.isDirty());
    }

    @Test
    void changeChangeReportsValuesAndFixes() throws Exception {
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress")));
        ok(update(theirs, "EntityType", "M::entities::Address", in("name", "Location")));

        ModelMerge.Report r = merge(opts());

        assertEquals(1, r.conflicts().size(), r.conflicts().toString());
        ModelMerge.Conflict c = r.conflicts().get(0);
        assertEquals("change-change", c.kind());
        assertEquals("M::entities::PostalAddress", c.fqn());
        assertEquals("name", c.feature());
        assertEquals("Address", c.base());
        assertEquals("PostalAddress", c.mine());
        assertEquals("Location", c.theirs());
        assertEquals(List.of("nothing to do"), c.fixKeepMine());
        assertEquals("update M::entities::PostalAddress --set name=Location", c.fixTakeTheirs().get(0));
        assertEquals("merge B.model --base M.model --take " + c.key(), c.fixTakeTheirs().get(1));
        assertFalse(c.resolvedTheirs());
        assertNotNull(entity(mine, "PostalAddress"), "mine keeps its value");

        ok(update(mine, "EntityType", "M::entities::PostalAddress", in("name", "Location")));
        ModelMerge.Report again = merge(opts().dryRun(true));
        assertTrue(again.conflicts().isEmpty(), "the printed fix resolves it: " + again.conflicts());
    }

    @Test
    void takeKeyResolvesOneConflictForTheirs() throws Exception {
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress")));
        ok(update(theirs, "EntityType", "M::entities::Address", in("name", "Location")));
        ok(update(mine, "EntityType", "M::entities::Order", in("name", "MineOrder")));
        ok(update(theirs, "EntityType", "M::entities::Order", in("name", "TheirOrder")));
        String key = merge(opts().dryRun(true)).conflicts().stream()
            .filter(c -> "Address".equals(c.base())).findFirst().orElseThrow().key();

        ModelMerge.Report r = merge(opts().take(Set.of(key)));

        assertNotNull(entity(mine, "Location"));
        assertNotNull(entity(mine, "MineOrder"));
        assertEquals(1, r.conflicts().stream().filter(ModelMerge.Conflict::resolvedTheirs).count());
        assertEquals(1, r.open());
    }

    @Test
    void preferTheirsResolvesAll() throws Exception {
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress")));
        ok(update(theirs, "EntityType", "M::entities::Address", in("name", "Location")));

        ModelMerge.Report r = merge(opts().preferTheirs(true));

        assertEquals(0, r.open());
        assertTrue(r.conflicts().get(0).resolvedTheirs());
        assertNotNull(entity(mine, "Location"));
    }

    @Test
    void deleteChangeIsResolvedByTake() throws Exception {
        ok(mine.run(DELETE, Map.of("fqn", "M::entities::Address")), "delete");
        ok(update(theirs, "EntityType", "M::entities::Address", in("abstract", true)));

        ModelMerge.Report r = merge(opts());

        assertEquals(1, r.open(), r.conflicts().toString());
        ModelMerge.Conflict c = r.conflicts().get(0);
        assertEquals("delete-change", c.kind());
        assertEquals("M::entities::Address", c.fqn());
        assertEquals("absent", c.mine());
        assertEquals(List.of("nothing to do"), c.fixKeepMine());
        assertEquals(List.of("merge B.model --base M.model --take " + c.key()), c.fixTakeTheirs());
        assertNull(entity(mine, "Address"));

        merge(opts().take(Set.of(c.key())));
        assertTrue(entity(mine, "Address").isAbstract(), "restored with theirs' state");
    }

    @Test
    void cascadeDeletedAttributeVersusChangeToDefaultIsDeleteChange() throws Exception {
        try (MutationFixture origin = MutationFixture.of(base)) {
            ok(create(origin, "DataMember", in("container", "M::entities::Address", "name", "label",
                "dataType", "M::types::String", "required", true)));
            base = origin.bytes();
        }
        mine.close();
        theirs.close();
        theirs = MutationFixture.of(base);
        mine = MutationFixture.of(base);
        ok(mine.run("mutation($fqn: String!) { delete(fqn: $fqn, cascade: true) { success deletedFqn message } }",
            Map.of("fqn", "M::entities::Address.label")), "delete");
        ok(update(theirs, "DataMember", "M::entities::Address.label", in("required", false)));

        ModelMerge.Report r = merge(opts());

        assertEquals(1, r.open(), r.conflicts() + " merged=" + r.merged());
        assertEquals("delete-change", r.conflicts().get(0).kind());
        assertEquals("required", r.conflicts().get(0).feature());
    }

    @Test
    void changeDeleteFixDeletes() throws Exception {
        ok(update(mine, "EntityType", "M::entities::Address", in("abstract", true)));
        ok(theirs.run(DELETE, Map.of("fqn", "M::entities::Address")), "delete");

        ModelMerge.Report r = merge(opts());

        assertEquals(1, r.open(), r.conflicts().toString());
        ModelMerge.Conflict c = r.conflicts().get(0);
        assertEquals("change-delete", c.kind());
        assertEquals("absent", c.theirs());
        assertEquals("delete M::entities::Address", c.fixTakeTheirs().get(0));
        assertNotNull(entity(mine, "Address"));
    }

    @Test
    void changeDeleteOfAttributeTakeTheirsDeletesIt() throws Exception {
        try (MutationFixture origin = MutationFixture.of(base)) {
            ok(create(origin, "DataMember", in("container", "M::entities::Address", "name", "label",
                "dataType", "M::types::String")));
            base = origin.bytes();
        }
        mine.close();
        theirs.close();
        theirs = MutationFixture.of(base);
        mine = MutationFixture.of(base);
        ok(update(mine, "DataMember", "M::entities::Address.label", in("required", true)));
        ok(theirs.run(DELETE, Map.of("fqn", "M::entities::Address.label")), "delete");
        ModelMerge.Conflict open = merge(opts()).conflicts().get(0);
        assertEquals("change-delete", open.kind());

        ModelMerge.Report r = merge(opts().take(Set.of(open.key())));

        assertEquals(0, r.open(), r.conflicts().toString());
        assertTrue(r.conflicts().get(0).resolvedTheirs());
        assertEquals("M::entities::Address.label", r.conflicts().get(0).fqn());
        assertTrue(entity(mine, "Address").getAttributes().isEmpty(), "deleted as in theirs");
    }

    @Test
    void addAddKeepsBothUnderDistinctNames() throws Exception {
        ok(create(mine, "EntityType", in("container", "M::entities", "name", "Gamma")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Gamma")));

        ModelMerge.Report r = merge(opts());

        assertEquals(1, r.open(), r.conflicts().toString());
        ModelMerge.Conflict c = r.conflicts().get(0);
        assertEquals("add-add", c.kind());
        assertEquals("M::entities::Gamma", c.fqn());
        assertNotNull(entity(mine, "Gamma"));
        assertNotNull(entity(mine, "Gamma_theirs"));
        assertEquals(List.of("delete M::entities::Gamma_theirs"), c.fixKeepMine());
        assertEquals(List.of(
            "delete M::entities::Gamma",
            "update M::entities::Gamma_theirs --set name=Gamma",
            "merge B.model --base M.model --take " + c.key()), c.fixTakeTheirs());
    }

    @Test
    void addAddTakeTheirsKeepsTheirElement() throws Exception {
        ok(create(mine, "EntityType", in("container", "M::entities", "name", "Gamma")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Gamma")));
        String theirsId = id(entity(theirs, "Gamma"));
        String key = merge(opts().dryRun(true)).conflicts().get(0).key();

        ModelMerge.Report r = merge(opts().take(Set.of(key)));

        assertEquals(0, r.open(), r.conflicts().toString());
        assertEquals(theirsId, id(entity(mine, "Gamma")));
        assertNull(entity(mine, "Gamma_theirs"));
    }

    @Test
    void addAddTakeAfterAFirstMergeStillResolves() throws Exception {
        ok(create(mine, "EntityType", in("container", "M::entities", "name", "Gamma")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Gamma")));
        String theirsId = id(entity(theirs, "Gamma"));
        ModelMerge.Conflict first = merge(opts()).conflicts().get(0); // Gamma_theirs now in mine

        ModelMerge.Report again = merge(opts().dryRun(true));
        assertEquals(1, again.open(), "still pending after the first merge: " + again.conflicts());
        assertEquals(first.key(), again.conflicts().get(0).key());

        ModelMerge.Report taken = merge(opts().take(Set.of(first.key())));

        assertEquals(0, taken.open(), taken.conflicts().toString());
        assertTrue(taken.conflicts().get(0).resolvedTheirs());
        assertEquals(theirsId, id(entity(mine, "Gamma")));
        assertNull(entity(mine, "Gamma_theirs"));
    }

    @Test
    void newValidationFindingsAreConflicts() throws Exception {
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Beta")));
        Supplier<List<String>> validator = () -> entity(mine, "Beta") == null
            ? List.of("old finding")
            : List.of("old finding", "Beta: new finding");

        ModelMerge.Report r = ModelMerge.run(mine.tx, resource(base), resource(theirs.bytes()), opts(), fqn(), validator);

        assertEquals(1, r.open(), r.conflicts().toString());
        ModelMerge.Conflict c = r.conflicts().get(0);
        assertEquals("validation", c.kind());
        assertEquals("Beta: new finding", c.mine());
        assertNotNull(entity(mine, "Beta"), "a validation conflict keeps the merge");
    }

    @Test
    void dryRunReportsAndUndoes() throws Exception {
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Beta")));
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress")));
        ok(update(theirs, "EntityType", "M::entities::Address", in("name", "Location")));
        int steps = mine.tx.comments().size();

        ModelMerge.Report dry = merge(opts().dryRun(true));

        assertEquals(1, dry.open());
        assertTrue(dry.result().isDryRun());
        assertNull(entity(mine, "Beta"));
        assertEquals(steps, mine.tx.comments().size());
    }

    @Test
    void everyTakeTheirsFixResolvesItsConflict() throws Exception {
        manyConflicts();
        ModelMerge.Report first = merge(opts());
        assertEquals(4, first.open(), first.conflicts().toString());

        for (ModelMerge.Conflict c : first.conflicts()) {
            for (String fix : c.fixTakeTheirs()) {
                if (fix.startsWith("merge ")) continue; // the --take alternative; flat fixes first
                execute(fix);
            }
            if (c.fixTakeTheirs().stream().allMatch(f -> f.startsWith("merge "))) {
                merge(opts().take(Set.of(c.key()))); // only --take can resolve it (delete-change)
            }
        }

        ModelMerge.Report again = merge(opts().dryRun(true));
        assertEquals(0, again.open(), "all resolved by the printed fixes: " + again.conflicts());
        assertNotNull(entity(mine, "TheirAddress"));
        assertTrue(entity(mine, "Order").isAbstract());
        assertNull(entity(mine, "Invoice"));
        assertNull(entity(mine, "Gamma_theirs"));
        assertNotNull(entity(mine, "Gamma"));
    }

    @Test
    void keepMineConflictsReappearUnchanged() throws Exception {
        manyConflicts();
        ModelMerge.Report first = merge(opts());
        for (ModelMerge.Conflict c : first.conflicts()) {
            for (String fix : c.fixKeepMine()) {
                if (!ModelMerge.NOTHING.equals(fix)) execute(fix);
            }
        }

        ModelMerge.Report again = merge(opts().dryRun(true));
        assertEquals(first.open(), again.open(), again.conflicts().toString());
        assertNotNull(entity(mine, "MineAddress"), "mine kept");
        assertNull(entity(mine, "Order"), "mine's delete kept");
    }

    /** rename/rename, delete-change, change-delete and add-add in one merge. */
    private void manyConflicts() throws Exception {
        try (MutationFixture origin = MutationFixture.of(base)) {
            ok(create(origin, "EntityType", in("container", "M::entities", "name", "Invoice")));
            base = origin.bytes();
        }
        mine.close();
        theirs.close();
        theirs = MutationFixture.of(base);
        mine = MutationFixture.of(base);
        ok(update(mine, "EntityType", "M::entities::Address", in("name", "MineAddress")));
        ok(update(theirs, "EntityType", "M::entities::Address", in("name", "TheirAddress")));
        ok(mine.run(DELETE, Map.of("fqn", "M::entities::Order")), "delete");
        ok(update(theirs, "EntityType", "M::entities::Order", in("abstract", true)));
        ok(update(mine, "EntityType", "M::entities::Invoice", in("abstract", true)));
        ok(theirs.run(DELETE, Map.of("fqn", "M::entities::Invoice")), "delete");
        ok(create(mine, "EntityType", in("container", "M::entities", "name", "Gamma")));
        ok(create(theirs, "EntityType", in("container", "M::entities", "name", "Gamma")));
    }

    /** Runs a printed flat fix ({@code update <fqn> --set f=v} or {@code delete <fqn>}) on mine. */
    private void execute(String fix) throws Exception {
        String[] p = fix.split(" ");
        switch (p[0]) {
            case "delete" -> ok(mine.run(DELETE, Map.of("fqn", p[1])), "delete");
            case "update" -> {
                assertEquals("--set", p[2], fix);
                String[] kv = p[3].split("=", 2);
                ok(update(mine, "EntityType", p[1], in(kv[0], kv[1])));
            }
            default -> throw new AssertionError("unexpected fix " + fix);
        }
    }

    // --- helpers -------------------------------------------------------------------------

    private ModelMerge.Options opts() {
        return ModelMerge.Options.of("B.model", "M.model");
    }

    private ModelMerge.Report merge(ModelMerge.Options options) {
        return ModelMerge.run(mine.tx, resource(base), resource(theirs.bytes()), options, fqn(), List::of);
    }

    private Function<EObject, String> fqn() {
        return o -> mine.esmSchema.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
    }

    private static Resource resource(byte[] state) {
        return ModelSnapshots.load(state, org.eclipse.emf.common.util.URI.createURI("urn:merge.input"));
    }

    private static EntityType entity(MutationFixture f, String name) {
        List<EntityType> found = new ArrayList<>();
        f.esm.getResource().getAllContents().forEachRemaining(o -> {
            if (o instanceof EntityType e && name.equals(e.getName())) found.add(e);
        });
        assertTrue(found.size() <= 1, "unique " + name);
        return found.isEmpty() ? null : found.get(0);
    }

    private static String id(NamespaceElement e) {
        return e.eResource().getURIFragment(e);
    }

    private static void ok(JsonNode r) {
        ok(r, null);
    }

    private static void ok(JsonNode r, String field) {
        JsonNode payload = field != null ? r.path("data").path(field) : r.path("data").elements().next();
        assertTrue(!r.has("errors") && payload.path("success").asBoolean(), r.toString());
    }
}
