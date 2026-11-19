package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * CLI-owned items of the judo-ng field report (judo-blueprint reports/judo-ng-issues/CLI.md,
 * change fix-cli-field-report-issues), end to end through the daemon command path on a copy of
 * the DebateTest model.
 */
class CliFieldReportTest {

    private static final Path REFERENCE = Path.of("src/test/resources/models/DebateTest/model/DebateTest.model");

    @TempDir
    Path dir;
    private JudoModelServer server;

    record Result(int exit, String text) {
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

    Result run(String line) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exit = server.executeInProcess(line, out);
        return new Result(exit, out.toString(StandardCharsets.UTF_8).lines()
            .filter(l -> !l.startsWith("LOG:")).collect(Collectors.joining("\n")));
    }

    Result ok(String line) {
        Result r = run(line);
        assertEquals(0, r.exit(), "setup command failed: " + line + "\n" + r.text());
        return r;
    }

    EObject element(String ref) {
        var esm = server.getModelSchemaRegistry().get("esm").orElseThrow();
        if (ref.startsWith("id:")) return esm.getResource().getEObject(ref.substring(3));
        return esm.resolve(ref).orElse(null);
    }

    long named(String containerFqn, String name) {
        EObject container = element(containerFqn);
        assertNotNull(container, containerFqn);
        return container.eContents().stream()
            .filter(o -> o instanceof NamedElement n && name.equalsIgnoreCase(n.getName())).count();
    }

    byte[] state() {
        return ModelSnapshots.bytes(server.getModelSchemaRegistry().get("esm").orElseThrow().getResource());
    }

    void scratchWithCode() {
        ok("create -t EntityType --ns DebateTest -n Scratch");
        ok("create -t DataMember --ns DebateTest::Scratch -n code --set dataType=DebateTest::types::String");
    }

    // ---- item 4: duplicate names are refused at create, rename and relocate ------------------

    @Test
    void secondCreateWithTheSameNameIsRefused() {
        scratchWithCode();
        byte[] before = state();
        Result r = run("create -t DataMember --ns DebateTest::Scratch -n code --set dataType=DebateTest::types::String");
        assertEquals(2, r.exit(), r.text());
        assertTrue(r.text().contains("'code'") && r.text().contains("DebateTest::Scratch"), r.text());
        assertArrayEquals(before, state(), "model unchanged");
    }

    @Test
    void nameClashIsCaseInsensitive() {
        scratchWithCode();
        Result r = run("create -t DataMember --ns DebateTest::Scratch -n Code --set dataType=DebateTest::types::String");
        assertEquals(2, r.exit(), r.text());
        assertEquals(1, named("DebateTest::Scratch", "code"));
    }

    @Test
    void renameOntoAnExistingNameIsRefused() {
        scratchWithCode();
        ok("create -t DataMember --ns DebateTest::Scratch -n label --set dataType=DebateTest::types::String");
        Result r = run("update DebateTest::Scratch.label --set name=code");
        assertEquals(2, r.exit(), r.text());
        assertNotNull(element("DebateTest::Scratch.label"), "rename rolled back");
    }

    @Test
    void relocateOntoAnExistingNameIsRefused() {
        scratchWithCode();
        ok("create -t EntityType --ns DebateTest -n Other");
        ok("create -t DataMember --ns DebateTest::Other -n code --set dataType=DebateTest::types::String");
        Result r = run("relocate DebateTest::Other.code --to DebateTest::Scratch");
        assertEquals(2, r.exit(), r.text());
        assertEquals(1, named("DebateTest::Scratch", "code"));
        assertEquals(1, named("DebateTest::Other", "code"));
    }

    @Test
    void mappedMemberCreatedTwiceIsRefused() {
        ok("create -t TransferObjectType --ns DebateTest -n ArgInfo --set mapping=DebateTest::Argument");
        assertEquals(1, named("DebateTest::ArgInfo", "title"), "mapped TO creates its members");
        Result r = run("create -t DataMember --ns DebateTest::ArgInfo -n title --set memberType=MAPPED --set binding=title");
        assertEquals(2, r.exit(), r.text());
        assertEquals(1, named("DebateTest::ArgInfo", "title"));
    }

    @Test
    void renamingToTheSameNameAndOtherUpdatesStillWork() {
        scratchWithCode();
        ok("update DebateTest::Scratch.code --set name=code");
        ok("update DebateTest::Scratch.code --set required=true");
    }

    // ---- item 5: an exact FQN that matches several elements is ambiguous --------------------

    /** Two members named code in Scratch, made outside the CLI (an older model); returns their ids. */
    String[] duplicateMembers() {
        scratchWithCode();
        DataMember first = (DataMember) element("DebateTest::Scratch.code");
        DataMember[] copy = new DataMember[1];
        server.getModelLock().lock();
        try {
            server.getEsmTransaction().runUnrecorded(() -> {
                copy[0] = EcoreUtil.copy(first);
                ((EntityType) first.eContainer()).getAttributes().add(copy[0]);
            });
        } finally {
            server.getModelLock().unlock();
        }
        hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl.invalidateCurrentCache();
        return new String[] { "id:" + first.eResource().getURIFragment(first), "id:" + copy[0].eResource().getURIFragment(copy[0]) };
    }

    @Test
    void ambiguousExactFqnIsRefusedForEveryWrite() {
        String[] ids = duplicateMembers();
        for (String cmd : new String[] {
            "update DebateTest::Scratch.code --set required=true",
            "delete DebateTest::Scratch.code",
            "move DebateTest::Scratch.code --index 0",
            "relocate DebateTest::Scratch.code --to DebateTest::Debate" }) {
            Result r = run(cmd);
            assertEquals(2, r.exit(), cmd + "\n" + r.text());
            assertTrue(r.text().contains("ambiguous") && r.text().contains(ids[0]) && r.text().contains(ids[1]),
                cmd + "\n" + r.text());
        }
        assertEquals(2, named("DebateTest::Scratch", "code"), "nothing deleted or moved");
    }

    @Test
    void idSelectorPicksOneOfTheDuplicates() {
        String[] ids = duplicateMembers();
        ok("update " + ids[1] + " --set required=true");
        assertFalse(((DataMember) element(ids[0])).isRequired());
        assertTrue(((DataMember) element(ids[1])).isRequired());
    }

    // ---- item 7: move reports the moved element ----------------------------------------------

    @Test
    void moveReportsTheMovedElementWithBothIndexes() {
        ok("create -t EntityType --ns DebateTest -n Scratch");
        for (String n : new String[] { "c1", "c2", "c3" }) {
            ok("create -t DataMember --ns DebateTest::Scratch -n " + n + " --set dataType=DebateTest::types::String");
        }
        Result r = ok("move DebateTest::Scratch.c3 --index 0");
        assertTrue(r.text().contains("moved DebateTest::Scratch.c3 index 2 -> 0"), r.text());
        assertFalse(r.text().contains("c1") || r.text().contains("c2"), r.text());
        Result same = ok("move DebateTest::Scratch.c3 --index 0");
        assertTrue(same.text().contains("unchanged DebateTest::Scratch.c3 (index 0)"), same.text());
    }

    // ---- item 16: --strict is deprecated ----------------------------------------------------

    @Test
    void strictPrintsADeprecationWarning() {
        Result plain = run("validate --skip esm2ui,transform");
        Result strict = run("validate --skip esm2ui,transform --strict");
        assertTrue(strict.text().contains("warn --strict is deprecated"), strict.text());
        assertFalse(plain.text().contains("deprecated"), plain.text());
        assertEquals(plain.exit(), strict.exit());
        assertNotEquals(-1, strict.exit());
    }
}
