package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** aird-merge spec: finding each copy's .aird and splitting aird keys from model keys. */
class AirdMergeTest {

    static final Path NORTHWIND = Path.of("src/test/resources/aird/northwind");
    static final String MODEL = "model/northwind-esm.model";

    @TempDir
    Path dir;

    @Test
    void airdLinkingToTheModelIsFound() throws Exception {
        Path project = AirdMergeCommandTest.copyProject(dir, "p");
        Path aird = AirdMerge.find(project.resolve(MODEL), null, "--mine-aird");
        assertEquals(project.resolve("representations.aird").toRealPath(), aird.toRealPath());
    }

    @Test
    void explicitPathWins() throws Exception {
        Path project = AirdMergeCommandTest.copyProject(dir, "p");
        Path other = Files.copy(project.resolve("representations.aird"), dir.resolve("other.aird"));
        assertEquals(other.toAbsolutePath().normalize(),
            AirdMerge.find(project.resolve(MODEL), other.toString(), "--mine-aird"));
    }

    @Test
    void missingAirdIsRejectedNamingTheOption() throws Exception {
        Path model = Files.createDirectories(dir.resolve("bare/model")).resolve("northwind-esm.model");
        Files.copy(NORTHWIND.resolve(MODEL), model);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> AirdMerge.find(model, null, "--theirs-aird"));
        assertTrue(e.getMessage().startsWith("error no .aird links to " + model.toAbsolutePath().normalize()), e.getMessage());
        assertTrue(e.getMessage().contains("\nfix pass it with --theirs-aird <file.aird>"), e.getMessage());
    }

    @Test
    void twoCandidatesAreRejected() throws Exception {
        Path project = AirdMergeCommandTest.copyProject(dir, "p");
        Files.copy(project.resolve("representations.aird"), project.resolve("copy.aird"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> AirdMerge.find(project.resolve(MODEL), null, "--mine-aird"));
        assertTrue(e.getMessage().contains("more than one .aird links to"), e.getMessage());
    }

    @Test
    void missingExplicitFileIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> AirdMerge.find(dir.resolve("m.model"), dir.resolve("nope.aird").toString(), "--base-aird"));
        assertTrue(e.getMessage().startsWith("error " + dir.resolve("nope.aird") + " does not exist"), e.getMessage());
    }

    @Test
    void airdKeysAreSplitFromModelKeys() {
        Set<String> take = Set.of("aird:_b.x", "_m.name", "aird:_c");
        assertEquals(Set.of("_b.x", "_c"), AirdMerge.airdKeys(take));
        assertEquals(Set.of("_m.name"), AirdMerge.modelKeys(take));
    }
}
