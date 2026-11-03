package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.create;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.cli.commands.MergeCommand;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** model-merge spec: the `merge` command's output contract, modes and input errors. */
class MergeCommandTest {

    @TempDir
    Path dir;

    MutationFixture mine;
    MutationFixture theirs;
    Path baseFile;
    Path theirsFile;
    final StringWriter out = new StringWriter();
    final StringWriter err = new StringWriter();

    @BeforeEach
    void copies() throws Exception {
        byte[] base;
        try (MutationFixture origin = new MutationFixture()) {
            create(origin, "EntityType", in("container", "M::entities", "name", "Address"));
            base = origin.bytes();
        }
        baseFile = Files.write(dir.resolve("base.model"), base);
        theirsFile = dir.resolve("theirs.model");
        theirs = MutationFixture.of(base);
        mine = MutationFixture.of(base);
    }

    @AfterEach
    void close() {
        mine.close();
        theirs.close();
    }

    @Test
    void cleanMergePrintsChangesMergedLineAndZeroConflicts() throws Exception {
        create(theirs, "EntityType", in("container", "M::entities", "name", "Beta"));

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        List<String> lines = lines();
        assertEquals(0, exit, all());
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("created EntityType M::entities::Beta")), all());
        assertTrue(lines.stream().anyMatch(l -> l.matches("merged [1-9][0-9]* changes from " + java.util.regex.Pattern.quote(theirsFile.toString()))), all());
        assertEquals("conflicts 0", lines.get(lines.size() - 1), all());
    }

    @Test
    void conflictBlockAndExit4() throws Exception {
        renameBoth();

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(4, exit, all());
        String o = out.toString();
        assertTrue(o.contains("conflict 1 change-change M::entities::PostalAddress name\n"), o);
        assertTrue(o.contains("  base   Address\n  mine   PostalAddress\n  theirs Location\n"), o);
        assertTrue(o.contains("  fix    keep mine:   nothing to do\n"), o);
        assertTrue(o.contains("  fix    take theirs: update M::entities::PostalAddress --set name=Location\n"), o);
        assertTrue(o.contains("  fix    take theirs: merge " + theirsFile + " --base " + baseFile + " --take "), o);
        assertTrue(o.endsWith("conflicts 1\n"), o);
    }

    @Test
    void preferTheirsListsResolvedAndExits0() throws Exception {
        renameBoth();

        int exit = run(MergeCommand.Mode.THEIRS, Set.of(), false, false);

        assertEquals(0, exit, all());
        assertTrue(out.toString().contains("resolved theirs 1 change-change"), all());
        assertTrue(out.toString().endsWith("conflicts 0\n"), all());
    }

    @Test
    void dryRunSameReportAndExitButNothingChanges() throws Exception {
        renameBoth();
        create(theirs, "EntityType", in("container", "M::entities", "name", "Beta"));
        int steps = mine.tx.comments().size();

        int exit = run(MergeCommand.Mode.MINE, Set.of(), true, false);

        assertEquals(4, exit, all());
        assertTrue(lines().stream().anyMatch(l -> l.startsWith("dry-run created EntityType M::entities::Beta")), all());
        assertEquals(steps, mine.tx.comments().size());
    }

    @Test
    void jsonReport() throws Exception {
        renameBoth();

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, true);

        assertEquals(4, exit);
        JsonNode json = MutationFixture.MAPPER.readTree(out.toString());
        JsonNode c = json.path("conflicts").get(0);
        assertEquals("change-change", c.path("kind").asText());
        assertEquals("Location", c.path("theirs").asText());
        assertEquals("update M::entities::PostalAddress --set name=Location", c.path("fixTakeTheirs").get(0).asText());
        assertTrue(c.has("key") && c.has("fixKeepMine") && c.has("fqn") && c.has("base") && c.has("mine"), c.toString());
        assertTrue(json.has("merged") && json.has("changes"), json.toString());
    }

    @Test
    void missingBaseIsRejected() throws Exception {
        Files.write(theirsFile, theirs.bytes());

        int exit = MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true),
            mine.tx, theirsFile.toString(), null, MergeCommand.Mode.MINE, Set.of(), false, false, fqn(), List::of);

        assertEquals(2, exit);
        assertTrue(err.toString().startsWith("error --base is required (the common ancestor of both copies)\nfix "), err.toString());
        assertFalse(mine.tx.isDirty());
    }

    @Test
    void missingFileIsRejected() throws Exception {
        int exit = MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true),
            mine.tx, dir.resolve("nope.model").toString(), baseFile.toString(), MergeCommand.Mode.MINE,
            Set.of(), false, false, fqn(), List::of);

        assertEquals(2, exit);
        assertTrue(err.toString().contains("error " + dir.resolve("nope.model") + " does not exist"), err.toString());
        assertTrue(err.toString().contains("\nfix "), err.toString());
    }

    @Test
    void unrelatedModelIsRejected() throws Exception {
        try (MutationFixture other = new MutationFixture()) {
            Files.write(theirsFile, other.bytes());
        }

        int exit = MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true),
            mine.tx, theirsFile.toString(), baseFile.toString(), MergeCommand.Mode.MINE,
            Set.of(), false, false, fqn(), List::of);

        assertEquals(2, exit, all());
        assertTrue(err.toString().contains("is not a copy of the loaded model (root xmi:id differs)"), err.toString());
        assertFalse(mine.tx.isDirty());
    }

    @Test
    void notAnEsmModelIsRejected() throws Exception {
        Files.writeString(theirsFile, "this is not xml");

        int exit = MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true),
            mine.tx, theirsFile.toString(), baseFile.toString(), MergeCommand.Mode.MINE,
            Set.of(), false, false, fqn(), List::of);

        assertEquals(2, exit);
        assertTrue(err.toString().startsWith("error cannot load " + theirsFile), err.toString());
    }

    // --- helpers -------------------------------------------------------------------------

    private void renameBoth() throws Exception {
        update(mine, "EntityType", "M::entities::Address", in("name", "PostalAddress"));
        update(theirs, "EntityType", "M::entities::Address", in("name", "Location"));
    }

    private int run(MergeCommand.Mode mode, Set<String> take, boolean dryRun, boolean json) throws Exception {
        Files.write(theirsFile, theirs.bytes());
        return MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true), mine.tx,
            theirsFile.toString(), baseFile.toString(), mode, take, dryRun, json, fqn(), List::of);
    }

    private java.util.function.Function<org.eclipse.emf.ecore.EObject, String> fqn() {
        return o -> mine.esmSchema.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
    }

    private List<String> lines() {
        return List.of(out.toString().split("\n"));
    }

    private String all() {
        return out + "\n--- err ---\n" + err;
    }
}
