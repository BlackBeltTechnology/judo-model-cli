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
    void transformOutputDirsBecomeAbsoluteButOtherCommandsKeepDashO() {
        String abs = Path.of("out/gen").toAbsolutePath().normalize().toString();
        assertEquals(List.of("transform", "-o", abs, "--model-dir=" + abs),
            JudoModelClient.absoluteDirArgs(List.of("transform", "-o", "out/gen", "--model-dir=out/gen")));
        assertEquals(List.of("query", "esm", "X", "-o", "5"),
            JudoModelClient.absoluteDirArgs(List.of("query", "esm", "X", "-o", "5")));
    }
}
