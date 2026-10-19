package hu.blackbelt.judo.cli;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Directory arguments are made absolute before they reach the daemon (its cwd differs). */
class ClientArgsTest {

    @Test
    void fromDirectoryBecomesAbsolute() {
        String abs = Path.of("out/gen").toAbsolutePath().normalize().toString();
        assertEquals(List.of("discard", "--derived", "--from", abs),
            JudoModelClient.absoluteDirArgs(List.of("discard", "--derived", "--from", "out/gen")));
        assertEquals(List.of("discard", "--from=" + abs),
            JudoModelClient.absoluteDirArgs(List.of("discard", "--from=out/gen")));
        assertEquals(List.of("query", "esm", "X"), JudoModelClient.absoluteDirArgs(List.of("query", "esm", "X")));
    }

    @Test
    void mergeFilesBecomeAbsolute() {
        String theirs = Path.of("../b/model/demo.model").toAbsolutePath().normalize().toString();
        String base = Path.of("base.model").toAbsolutePath().normalize().toString();
        assertEquals(List.of("merge", theirs, "--base", base, "--take", "_x.name"),
            JudoModelClient.absoluteDirArgs(List.of("merge", "../b/model/demo.model", "--base", "base.model", "--take", "_x.name")));
        assertEquals(List.of("merge", "--dry-run", theirs, "--base=" + base),
            JudoModelClient.absoluteDirArgs(List.of("merge", "--dry-run", "../b/model/demo.model", "--base=base.model")));
    }

    @Test
    void transformOutputDirsBecomeAbsoluteButOtherCommandsKeepDashO() {
        String abs = Path.of("out/gen").toAbsolutePath().normalize().toString();
        assertEquals(List.of("transform", "-o", abs, "--model-dir=" + abs),
            JudoModelClient.absoluteDirArgs(List.of("transform", "-o", "out/gen", "--model-dir=out/gen")));
        assertEquals(List.of("query", "esm", "X", "-o", "5"),
            JudoModelClient.absoluteDirArgs(List.of("query", "esm", "X", "-o", "5")));
    }
}
