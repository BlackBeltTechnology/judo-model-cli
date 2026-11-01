package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.in;
import static hu.blackbelt.judo.cli.mutation.MutationLayerTest.update;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import hu.blackbelt.judo.cli.commands.MergeCommand;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** aird-merge spec: `merge --aird` on three copies of the Designer-made DebateTest project (model + representations.aird). */
class AirdMergeCommandTest {

    static final String MODEL = "model/DebateTest.model";
    static final String AIRD = "representations.aird";
    /** Bounds of the Con entity node (model element {@link #CON}) and of the Debate node in the same diagram. */
    static final String CON_BOUNDS = "_ceVkXYj0Ee2u0fVmwtP5bA";
    static final String OTHER_BOUNDS = "_ceU9Qoj0Ee2u0fVmwtP5bA";
    static final String CON = "_ceEekIj0Ee2u0fVmwtP5bA";
    /** "TransferObject View/Edit Page" representation descriptor. */
    static final String TREE_DESCRIPTOR = "_PVwSkIj2Ee2u0fVmwtP5bA";
    /** Bounds of the Actor node and the Actor (deleted on theirs' side). */
    static final String ACTOR_BOUNDS = "_gmrgcoj5Ee2u0fVmwtP5bA";
    static final String ACTOR = "_gCcK8Ij5Ee2u0fVmwtP5bA";

    @TempDir
    Path dir;

    Path base;
    Path mine;
    Path theirs;
    MutationFixture session;
    final StringWriter out = new StringWriter();
    final StringWriter err = new StringWriter();

    @AfterEach
    void close() {
        if (session != null) session.close();
    }

    @Test
    void parallelLayoutChangesMergeCleanly() throws Exception {
        copies(s -> setX(s, CON_BOUNDS, 2700), s -> setX(s, OTHER_BOUNDS, 1600));

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(0, exit, all());
        assertEquals("2700", x(mine, CON_BOUNDS));
        assertEquals("1600", x(mine, OTHER_BOUNDS));
        assertTrue(out.toString().contains("\nmerged 1 aird changes (noise 0, generated 0, user 1)\n"), all());
        assertTrue(out.toString().contains("\nconflicts 0\n"), all());
        assertTrue(out.toString().contains("aird saved " + mine.resolve(AIRD) + " (discard does not revert it)"), all());
        assertTrue(out.toString().endsWith("aird conflicts 0\n"), all());
        // DebateTest has no stale links: nothing dangles before or after the merge
        assertFalse(out.toString().contains("dangling "), all());
    }

    @Test
    void layoutConflictKeepsMinePrintsFixAndExits4() throws Exception {
        conflict();

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(4, exit, all());
        assertEquals("100", x(mine, CON_BOUNDS));
        String o = out.toString();
        assertTrue(o.contains("conflict 1 change-change "), o);
        assertTrue(o.contains("  base   492\n  mine   100\n  theirs 200\n"), o);
        assertTrue(o.contains("  model  " + CON + "\n"), o);
        assertTrue(o.contains("  key    aird:" + CON_BOUNDS + ".x\n"), o);
        assertTrue(o.contains("  fix    keep mine:   nothing to do\n"), o);
        assertTrue(o.contains("  fix    take theirs: merge " + theirs.resolve(MODEL) + " --base " + base.resolve(MODEL)
            + " --aird --take aird:" + CON_BOUNDS + ".x\n"), o);
        assertTrue(o.endsWith("aird conflicts 1\n"), o);
    }

    @Test
    void takeAirdKeyResolvesTheConflict() throws Exception {
        conflict();
        run(MergeCommand.Mode.MINE, Set.of(), false, false);
        out.getBuffer().setLength(0);

        int exit = run(MergeCommand.Mode.MINE, Set.of("aird:" + CON_BOUNDS + ".x"), false, false);

        assertEquals(0, exit, all());
        assertEquals("200", x(mine, CON_BOUNDS));
        assertTrue(out.toString().contains("resolved theirs 1 change-change "), all());
        assertTrue(out.toString().endsWith("aird conflicts 0\n"), all());
    }

    @Test
    void preferTheirsResolvesAirdConflicts() throws Exception {
        conflict();

        int exit = run(MergeCommand.Mode.THEIRS, Set.of(), false, false);

        assertEquals(0, exit, all());
        assertEquals("200", x(mine, CON_BOUNDS));
    }

    @Test
    void dryRunWritesNoFile() throws Exception {
        conflict();
        byte[] before = Files.readAllBytes(mine.resolve(AIRD));

        int exit = run(MergeCommand.Mode.MINE, Set.of(), true, false);

        assertEquals(4, exit, all());
        assertArrayEquals(before, Files.readAllBytes(mine.resolve(AIRD)));
        assertTrue(out.toString().contains("dry-run merged 1 aird changes"), all());
        assertTrue(out.toString().contains("aird not written (dry run)"), all());
    }

    @Test
    void baseTheirsAndModelFilesStayUnchanged() throws Exception {
        conflict();
        byte[] baseAird = Files.readAllBytes(base.resolve(AIRD));
        byte[] theirsAird = Files.readAllBytes(theirs.resolve(AIRD));
        byte[] mineModel = Files.readAllBytes(mine.resolve(MODEL));

        run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertArrayEquals(baseAird, Files.readAllBytes(base.resolve(AIRD)));
        assertArrayEquals(theirsAird, Files.readAllBytes(theirs.resolve(AIRD)));
        assertArrayEquals(mineModel, Files.readAllBytes(mine.resolve(MODEL)));
    }

    @Test
    void secondRunMergesNothingAndReportsTheSameKey() throws Exception {
        conflict();
        run(MergeCommand.Mode.MINE, Set.of(), false, false);
        out.getBuffer().setLength(0);

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(4, exit, all());
        assertTrue(out.toString().contains("\nmerged 0 aird changes"), all());
        assertTrue(out.toString().contains("  key    aird:" + CON_BOUNDS + ".x\n"), all());
    }

    @Test
    void changeIdOnBothSidesIsNoConflict() throws Exception {
        copies(s -> changeId(s, TREE_DESCRIPTOR, "1800000000001"), s -> changeId(s, TREE_DESCRIPTOR, "1800000000009"));

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(0, exit, all());
        assertTrue(out.toString().contains("(noise 1, generated 0, user 0)"), all());
        assertTrue(read(mine.resolve(AIRD)).contains("changeId=\"1800000000009\""));
    }

    @Test
    void conflictCarriesTheModelCauseFromUnsavedEdits() throws Exception {
        conflict();
        Files.writeString(theirs.resolve(MODEL), read(theirs.resolve(MODEL)).replace("name=\"Con\"", "name=\"ConTheirs\""));
        session();
        update(session, "EntityType", "DebateTest::Con", in("name", "ConMine"));

        int exit = execute(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(4, exit, all());
        assertTrue(out.toString().matches("(?s).*  cause  [^\n]*CHANGE_CHANGE.*"), all());
    }

    @Test
    void nodeOfADeletedElementIsDangling() throws Exception {
        copies(s -> setX(s, ACTOR_BOUNDS, 2700), UnaryOperator.identity());
        Files.writeString(theirs.resolve(MODEL), deleteElement(read(theirs.resolve(MODEL)), ACTOR));

        run(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertTrue(out.toString().matches("(?s).*\ndangling [^\n]* -> " + ACTOR + "\n.*"), all());
    }

    @Test
    void jsonHasAnAirdObject() throws Exception {
        conflict();

        int exit = run(MergeCommand.Mode.MINE, Set.of(), false, true);

        assertEquals(4, exit, all());
        JsonNode aird = MutationFixture.MAPPER.readTree(out.toString()).path("aird");
        assertEquals(1, aird.path("merged").asInt());
        assertTrue(aird.path("saved").asBoolean());
        JsonNode c = aird.path("conflicts").get(0);
        assertEquals("aird:" + CON_BOUNDS + ".x", c.path("key").asText());
        assertEquals("200", c.path("theirs").asText());
        assertTrue(c.path("fixTakeTheirs").get(0).asText().endsWith("--aird --take aird:" + CON_BOUNDS + ".x"), c.toString());
        assertEquals(1, aird.path("open").asInt());
        assertTrue(aird.has("refresh") && aird.has("dangling") && aird.has("mergedByOrigin"), aird.toString());
    }

    @Test
    void missingAirdIsRejectedBeforeAnythingChanges() throws Exception {
        conflict();
        Files.delete(theirs.resolve(AIRD));
        session();

        int exit = execute(MergeCommand.Mode.MINE, Set.of(), false, false);

        assertEquals(2, exit, all());
        assertTrue(err.toString().startsWith("error no .aird links to " + theirs.resolve(MODEL).toAbsolutePath().normalize()), all());
        assertFalse(session.tx.isDirty());
    }

    @Test
    void withoutAirdNoAirdIsTouched() throws Exception {
        conflict();
        byte[] before = Files.readAllBytes(mine.resolve(AIRD));
        session();

        int exit = MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true), session.tx,
            theirs.resolve(MODEL).toString(), base.resolve(MODEL).toString(), MergeCommand.Mode.MINE, Set.of(),
            false, false, fqn(), List::of);

        assertEquals(0, exit, all());
        assertFalse(out.toString().contains("aird"), all());
        assertArrayEquals(before, Files.readAllBytes(mine.resolve(AIRD)));
    }

    // --- helpers -------------------------------------------------------------------------

    static Path copyProject(Path into, String name) throws IOException {
        Path source = AirdMergeTest.PROJECT;
        Path project = Files.createDirectories(into.resolve(name).resolve("model"))
            .getParent();
        Files.copy(source.resolve(AIRD), project.resolve(AIRD));
        Files.copy(source.resolve(MODEL), project.resolve(MODEL));
        return project;
    }

    private void copies(UnaryOperator<String> mineEdit, UnaryOperator<String> theirsEdit) throws IOException {
        base = copyProject(dir, "base");
        mine = copyProject(dir, "mine");
        theirs = copyProject(dir, "theirs");
        Files.writeString(mine.resolve(AIRD), mineEdit.apply(read(mine.resolve(AIRD))), StandardCharsets.UTF_8);
        Files.writeString(theirs.resolve(AIRD), theirsEdit.apply(read(theirs.resolve(AIRD))), StandardCharsets.UTF_8);
    }

    private void conflict() throws IOException {
        copies(s -> setX(s, CON_BOUNDS, 100), s -> setX(setX(s, CON_BOUNDS, 200), OTHER_BOUNDS, 1600));
    }

    private void session() throws IOException {
        if (session == null) {
            session = MutationFixture.of(Files.readAllBytes(mine.resolve(MODEL)));
        }
    }

    private int run(MergeCommand.Mode mode, Set<String> take, boolean dryRun, boolean json) throws Exception {
        session();
        return execute(mode, take, dryRun, json);
    }

    private int execute(MergeCommand.Mode mode, Set<String> take, boolean dryRun, boolean json) {
        return MergeCommand.execute(new PrintWriter(out, true), new PrintWriter(err, true), session.tx,
            theirs.resolve(MODEL).toString(), base.resolve(MODEL).toString(), mode, take, dryRun, json, fqn(), List::of,
            new AirdMerge.Args(mine.resolve(MODEL), null, null, null));
    }

    private java.util.function.Function<org.eclipse.emf.ecore.EObject, String> fqn() {
        return o -> session.esmSchema.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
    }

    static String setX(String content, String boundsId, int x) {
        Matcher matcher = Pattern.compile("(xmi:id=\"" + boundsId + "\" x=\")[0-9-]+\"").matcher(content);
        assertTrue(matcher.find(), boundsId);
        return matcher.replaceFirst("$1" + x + "\"");
    }

    static String x(Path project, String boundsId) throws IOException {
        Matcher matcher = Pattern.compile("xmi:id=\"" + boundsId + "\" x=\"([0-9-]+)\"").matcher(read(project.resolve(AIRD)));
        assertTrue(matcher.find(), boundsId);
        return matcher.group(1);
    }

    static String changeId(String content, String descriptorUid, String value) {
        return content.replaceFirst("(uid=\"" + descriptorUid + "\"[^>]*changeId=\")[0-9]+\"", "$1" + value + "\"");
    }

    /** Removes the element with {@code id} (self-closing or with children) from a model file. */
    static String deleteElement(String model, String id) {
        int idAt = model.indexOf("xmi:id=\"" + id + "\"");
        int start = model.lastIndexOf('<', idAt);
        String tag = model.substring(start + 1, model.indexOf(' ', start));
        int openEnd = model.indexOf('>', idAt);
        if (model.charAt(openEnd - 1) == '/') {
            return model.substring(0, start) + model.substring(openEnd + 1);
        }
        int close = model.indexOf("</" + tag + ">", openEnd);
        return model.substring(0, start) + model.substring(close + tag.length() + 3);
    }

    static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private String all() {
        return out + "\n--- err ---\n" + err;
    }
}
