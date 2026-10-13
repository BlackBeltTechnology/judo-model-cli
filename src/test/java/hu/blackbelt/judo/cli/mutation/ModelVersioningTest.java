package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import hu.blackbelt.judo.cli.commands.MergeDriverCommand;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/** Git-backed versions and the EMF Compare merge driver (DECISIONS [51], tasks Slice 0c). */
class ModelVersioningTest {

    @TempDir
    Path dir;

    private static boolean gitAvailable() {
        return ModelVersioning.git(Path.of("."), "--version").ok();
    }

    private void git(String... args) {
        ModelVersioning.GitResult r = ModelVersioning.git(dir, args);
        assertTrue(r.ok(), String.join(" ", args) + ": " + r.out());
    }

    private Path writeModel(EsmModel esm) throws Exception {
        Path file = dir.resolve("app.model");
        Files.write(file, ModelSnapshots.bytes(esm.getResource()));
        return file;
    }

    @Test
    void changesSinceHeadUseEmfCompareAndCommitCarriesBothSections() throws Exception {
        assumeTrue(gitAvailable());
        git("init", "-q", "-b", "main");
        git("config", "user.email", "t@t");
        git("config", "user.name", "t");

        EsmModel esm = EsmEditingSessionSmokeTest.newModel();
        Path file = writeModel(esm);
        assertEquals(List.of("created model app.model"), ModelVersioning.changesSinceHead(file, esm.getResource()));
        git("add", "app.model");
        git("commit", "-qm", "init");

        EsmTransaction tx = EsmTransaction.open(esm);
        Model model = (Model) esm.getResource().getContents().get(0);
        tx.run("create Partner", false, () -> {
            EntityType e = EsmUtils.createEntity(model);
            e.setName("Partner");
            return e;
        });
        List<String> changes = ModelVersioning.changesSinceHead(file, esm.getResource());
        assertEquals(1, changes.size(), changes.toString());
        assertTrue(changes.get(0).startsWith("created EntityType M::Partner"), changes.toString());

        Files.write(file, ModelSnapshots.bytes(esm.getResource()));
        ModelVersioning.GitResult r = ModelVersioning.commit(file,
            ModelVersioning.commitMessage(tx.comments(), changes));
        assertTrue(r.ok(), r.out());
        String log = ModelVersioning.git(dir, "log", "-1", "--format=%B").out();
        assertTrue(log.contains("Intent:\n- create Partner"), log);
        assertTrue(log.contains("Changes:\n- created EntityType M::Partner"), log);
        tx.dispose();
    }

    @Test
    void mergeDriverMergesParallelChangesAndPreservesRealConflicts() throws Exception {
        EsmModel base = EsmEditingSessionSmokeTest.newModel();
        Model baseModel = (Model) base.getResource().getContents().get(0);
        EntityType rack = EsmUtils.createEntity(baseModel);
        rack.setName("Rack");
        Path basePath = dir.resolve("base.model");
        Files.write(basePath, ModelSnapshots.bytes(base.getResource()));

        // ours: rename Rack -> RackUnit; theirs: rename Rack -> Shelf and add Vendor
        Path ours = dir.resolve("ours.model");
        Path theirs = dir.resolve("theirs.model");
        Resource o = ModelSnapshots.load(Files.readAllBytes(basePath), URI.createURI("urn:x.model"));
        named(o, "Rack").eSet(nameFeature(o), "RackUnit");
        Files.write(ours, ModelSnapshots.bytes(o));
        Resource t = ModelSnapshots.load(Files.readAllBytes(basePath), URI.createURI("urn:x.model"));
        named(t, "Rack").eSet(nameFeature(t), "Shelf");
        EntityType vendor = EsmUtils.createEntity((Model) t.getContents().get(0));
        vendor.setName("Vendor");
        Files.write(theirs, ModelSnapshots.bytes(t));

        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int exit = new CommandLine(new MergeDriverCommand())
            .setOut(new PrintWriter(out)).setErr(new PrintWriter(err))
            .execute(basePath.toString(), ours.toString(), theirs.toString());

        assertEquals(1, exit, "REAL conflict → non-zero exit: " + err);
        assertTrue(err.toString().contains("conflict "), err.toString());
        Resource merged = ModelSnapshots.load(Files.readAllBytes(ours), URI.createURI("urn:x.model"));
        assertNotNull(named(merged, "RackUnit"), "conflicting mine value is kept");
        assertNotNull(named(merged, "Vendor"), "non-conflicting theirs change is merged");
        assertFalse(EcoreUtil.UnresolvedProxyCrossReferencer.find(merged).size() > 0, "no unresolved proxies");
    }

    private static org.eclipse.emf.ecore.EStructuralFeature nameFeature(Resource r) {
        return ((EObject) r.getContents().get(0)).eClass().getEStructuralFeature("name");
    }

    private static EObject named(Resource r, String name) {
        Iterable<EObject> all = r::getAllContents;
        for (EObject o : all) {
            var f = o.eClass().getEStructuralFeature("name");
            if (o instanceof EntityType && f != null && name.equals(o.eGet(f))) return o;
        }
        return null;
    }
}
