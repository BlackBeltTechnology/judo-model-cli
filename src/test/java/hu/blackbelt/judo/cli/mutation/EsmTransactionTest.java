package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Contract of one CLI mutation step (DECISIONS [51], spec "Every mutation uses an EsmEditingSession transaction"). */
class EsmTransactionTest {

    @Test
    void failedMultiStepCommandLeavesModelByteIdentical() {
        EsmModel esm = EsmEditingSessionSmokeTest.newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        EsmTransaction tx = EsmTransaction.open(esm);
        try {
            byte[] before = ModelSnapshots.bytes(esm.getResource());
            EsmTransaction.Outcome<Object> o = tx.run("create Broken superTypes=Broken", false, () -> {
                EntityType e = EsmUtils.createEntity(model);
                e.setName("Broken");
                EsmUtils.addSuperType(e, e);
                return e;
            });
            assertTrue(o.failed());
            assertTrue(o.failure().getMessage().contains("cycle"), o.failure().getMessage());
            assertArrayEquals(before, ModelSnapshots.bytes(esm.getResource()));
            assertFalse(tx.isDirty());
            assertTrue(tx.comments().isEmpty());
        } finally {
            tx.dispose();
        }
    }

    @Test
    void rejectedStepRollsBackLikeAnException() {
        EsmModel esm = EsmEditingSessionSmokeTest.newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        EsmTransaction tx = EsmTransaction.open(esm);
        try {
            byte[] before = ModelSnapshots.bytes(esm.getResource());
            EsmTransaction.Outcome<Object> o = tx.run("two mutations, second fails", false, () -> {
                EsmUtils.createEntity(model).setName("First");
                throw new EsmTransaction.Rejected("second failed", "payload");
            });
            assertTrue(o.failure() instanceof EsmTransaction.Rejected);
            assertArrayEquals(before, ModelSnapshots.bytes(esm.getResource()));
        } finally {
            tx.dispose();
        }
    }

    @Test
    void dryRunReportsThenUndoes() {
        EsmModel esm = EsmEditingSessionSmokeTest.newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        EsmTransaction tx = EsmTransaction.open(esm);
        try {
            byte[] before = ModelSnapshots.bytes(esm.getResource());
            EsmTransaction.Outcome<Object> o = tx.run("create Partner", true, () -> {
                EntityType e = EsmUtils.createEntity(model);
                e.setName("Partner");
                return e;
            });
            assertFalse(o.failed());
            assertEquals(1, o.result().getCreated().size(), o.result().getSummary().toString());
            assertEquals("EntityType", o.result().getCreated().get(0).eClass());
            assertEquals("M::Partner", o.result().getCreated().get(0).fqn());
            assertArrayEquals(before, ModelSnapshots.bytes(esm.getResource()));
            assertFalse(tx.isDirty());
            assertTrue(tx.comments().isEmpty());
        } finally {
            tx.dispose();
        }
    }

    @Test
    void successfulStepIsDirtyCommentedAndAutoChildrenAreFolded() {
        EsmModel esm = EsmEditingSessionSmokeTest.newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        EsmTransaction tx = EsmTransaction.open(esm);
        try {
            EsmTransaction.Outcome<Object> o = tx.run("create Partner", false, () -> {
                EntityType e = EsmUtils.createEntity(model);
                e.setName("Partner");
                return e;
            });
            assertTrue(tx.isDirty());
            assertEquals(List.of("create Partner"), tx.comments());
            // the auto-created self-Mapping is folded into the created entity line
            assertTrue(o.result().getCreated().get(0).detail().startsWith("+"), o.result().getSummary().toString());
            tx.flush();
            assertTrue(tx.comments().isEmpty());
        } finally {
            tx.dispose();
        }
    }

    @Test
    void commitMessageHasIntentAndChangeSections() {
        String msg = ModelVersioning.commitMessage(
            List.of("create Partner", "update Partner name=Customer"),
            List.of("created EntityType M::Customer (+1 contained)"));
        assertEquals(
            "create Partner (+1 more)\n\nIntent:\n- create Partner\n- update Partner name=Customer\n\n"
                + "Changes:\n- created EntityType M::Customer (+1 contained)\n",
            msg);
    }
}
