package hu.blackbelt.judo.cli.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** validate/transform name the failing tatami stage (DECISIONS [44]). */
class TransformStageMessageTest {

    @Test
    void stageIsTheTatamiWorkClassClosestToTheFailure() {
        RuntimeException root = new RuntimeException("Entity type Broken has no identifier\nmore detail");
        root.setStackTrace(new StackTraceElement[] {
            new StackTraceElement("org.eclipse.epsilon.etl.EtlModule", "execute", "EtlModule.java", 1),
            new StackTraceElement("hu.blackbelt.judo.tatami.esm2psm.Esm2PsmWork", "execute", "Esm2PsmWork.java", 1),
            new StackTraceElement("hu.blackbelt.judo.tatami.core.workflow.work.AbstractTransformationWork", "call", "x", 1)
        });
        IllegalStateException wrapped = new IllegalStateException("Transformation failed", root);
        wrapped.setStackTrace(new StackTraceElement[0]);
        assertEquals("transform esm2psm: Entity type Broken has no identifier",
            TransformCommand.stageMessage(wrapped));
    }

    @Test
    void unknownStageFallsBackToPipeline() {
        assertEquals("transform pipeline: boom", TransformCommand.stageMessage(new RuntimeException("boom")));
    }
}
