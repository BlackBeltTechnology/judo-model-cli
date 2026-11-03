package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.NamespaceFactory;
import hu.blackbelt.judo.meta.esm.runtime.EsmEditingSession;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;

/** Proves the ESM editing APIs run inside the plain-Maven CLI classpath. */
class EsmEditingSessionSmokeTest {

    static EsmModel newModel() {
        EsmModel esm = EsmModel.buildEsmModel().uri(URI.createURI("urn:test.model")).build();
        Model model = NamespaceFactory.eINSTANCE.createModel();
        model.setName("M");
        esm.addContent(model);
        return esm;
    }

    static byte[] bytes(Resource r) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        r.save(out, null);
        return out.toByteArray();
    }

    @Test
    void failedStepRollsBackExactly() throws Exception {
        EsmModel esm = newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        EsmEditingSession session = EsmEditingSession.create(esm);
        try {
            byte[] before = bytes(esm.getResource());
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> session.execute("create broken entity", () -> {
                    EntityType entity = EsmUtils.createEntity(model);
                    entity.setName("Broken");
                    EsmUtils.addSuperType(entity, entity);
                }));
            assertTrue(e.getMessage().contains("cycle"), e.getMessage());
            assertArrayEquals(before, bytes(esm.getResource()));
            assertFalse(session.isDirty());
        } finally {
            session.dispose();
        }
    }

    @Test
    void compareReportsCreatedEntity() throws Exception {
        EsmModel esm = newModel();
        Model model = (Model) esm.getResource().getContents().get(0);
        Resource before = ModelSnapshots.copy(esm.getResource());
        EsmEditingSession session = EsmEditingSession.create(esm);
        try {
            session.execute("create Partner", () -> EsmUtils.createEntity(model).setName("Partner"));
            List<String> summary = EsmModelCompare.summarize(EsmModelCompare.diff(before, esm.getResource()));
            assertEquals(1, summary.stream().filter(l -> l.startsWith("created EntityType")).count(), summary.toString());
            session.undo();
            assertEquals(0, EsmModelCompare.summarize(EsmModelCompare.diff(before, esm.getResource())).size());
        } finally {
            session.dispose();
        }
    }
}
