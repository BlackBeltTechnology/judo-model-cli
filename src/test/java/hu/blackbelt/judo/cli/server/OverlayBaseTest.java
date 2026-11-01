package hu.blackbelt.judo.cli.server;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The .dirty overlay records the model file it was based on (field report 0001). */
class OverlayBaseTest {

    @TempDir
    Path dir;

    @Test
    void overlayIsRefusedWhenTheModelFileChanged() throws Exception {
        Path model = dir.resolve("app.model");
        Files.writeString(model, "<base/>");
        Files.writeString(PersistenceThread.computeDirtyFilePath(model), "<edited/>");
        Files.writeString(PersistenceThread.computeBaseHashPath(model), PersistenceThread.sha256(model) + "\n");
        assertNull(PersistenceThread.checkOverlayBase(model), "same base: accepted");

        Files.writeString(model, "<changed elsewhere/>");
        String reason = PersistenceThread.checkOverlayBase(model);
        assertNotNull(reason);
        assertTrue(reason.contains("changed on disk"), reason);
    }

    @Test
    void legacyOverlayWithoutBaseRecordIsAccepted() throws Exception {
        Path model = dir.resolve("app.model");
        Files.writeString(model, "<base/>");
        Files.writeString(PersistenceThread.computeDirtyFilePath(model), "<edited/>");
        assertNull(PersistenceThread.checkOverlayBase(model));
    }
}
