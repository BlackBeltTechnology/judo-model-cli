import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.Package;
import hu.blackbelt.judo.meta.esm.structure.*;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.edapt.history.recorder.ChangeRecorder;
import org.eclipse.emf.edapt.spi.history.CompositeChange;
import org.eclipse.emf.edapt.spi.history.HistoryPackage;
import org.eclipse.emf.transaction.*;
import org.eclipse.core.runtime.OperationCanceledException;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** EMF Transaction: multi-step command atomicity on rackinspect, together with the Edapt recorder. */
public class Spike2 {
    static final Path SRC = Path.of("/Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model");
    static final File MODEL = new File("/tmp/edapt-spike/rack2.model");
    static EsmModel esm; static Model model; static TransactionalEditingDomain domain;

    public static void main(String[] a) throws Exception {
        HistoryPackage.eINSTANCE.eClass();
        Files.copy(SRC, MODEL.toPath(), StandardCopyOption.REPLACE_EXISTING);
        long t = System.nanoTime();
        esm = EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder().file(MODEL).validateModel(false));
        model = (Model) esm.getResource().getContents().get(0);
        p("load " + ms(t) + " ms");
        t = System.nanoTime();
        domain = TransactionalEditingDomain.Factory.INSTANCE.createEditingDomain(esm.getResourceSet());
        p("createEditingDomain " + ms(t) + " ms (" + domain.getClass().getSimpleName() + ")");
        Package pkg = pkg("entities");

        p("\n== X1 change outside a transaction");
        try { EsmUtils.createEntity(pkg); p("  allowed (no guard)"); }
        catch (Exception e) { p("  rejected: " + e.getClass().getSimpleName() + ": " + e.getMessage()); }

        p("\n== X2 multi-step command fails at step 2 (create, then addSuperType cycle) -> rollback");
        run("create -t EntityType --add superTypes=<self>", () -> { EntityType e = EsmUtils.createEntity(pkg); e.setName("Broken"); EsmUtils.addSuperType(e, e); });

        p("\n== X3 delete --cascade Address (38 referrers) then failure -> rollback");
        EntityType address = entity(pkg, "Address");
        run("delete Address --cascade [fail]", () -> { EsmUtils.delete(address); throw new RuntimeException("simulated failure after delete"); });

        p("\n== X4 reorder then failure -> rollback");
        EObject last = pkg.getElements().get(pkg.getElements().size() - 1);
        run("move last 0 [fail]", () -> { EsmUtils.move(last, 0); throw new RuntimeException("simulated failure after move"); });

        p("\n== X5 successful delete --cascade Brand, then --dry-run style undo via command stack");
        byte[] before = bytes();
        long t1 = System.nanoTime();
        RuntimeException[] err = new RuntimeException[1];
        EntityType brand = entity(pkg, "Brand");
        CompositeChange cc = exec("delete Brand --cascade", () -> EsmUtils.delete(brand), err);
        p("  executed " + ms(t1) + " ms, error: " + err[0] + ", Edapt recorded " + (cc == null ? 0 : cc.getChanges().size()) + " changes, Brand in model resource: " + (brand.eResource() == model.eResource()) + ", container: " + brand.eContainer().eClass().getName());
        long t2 = System.nanoTime();
        domain.getCommandStack().undo();
        p("  commandStack.undo " + ms(t2) + " ms, byte-identical to before: " + Arrays.equals(before, bytes()) + ", Brand in model: " + (brand.eResource() == model.eResource()));
        long t3 = System.nanoTime();
        domain.getCommandStack().redo();
        p("  commandStack.redo " + ms(t3) + " ms, Brand in model: " + (brand.eResource() == model.eResource()));

        p("\n== X6 successful multi-step create committed (transaction + Edapt history)");
        RuntimeException[] err6 = new RuntimeException[1];
        CompositeChange c6 = exec("create -t TransferObjectType --set mapping=Item", () -> EsmUtils.createMappedTransferObject(pkg, entity(pkg, "Item")), err6);
        p("  error: " + err6[0] + ", Edapt recorded " + (c6 == null ? 0 : c6.getChanges().size()) + " changes");
    }

    /** One CLI command = one write transaction; Edapt recorder lives inside it; original error kept. */
    static CompositeChange exec(String cli, Runnable body, RuntimeException[] err) throws Exception {
        CompositeChange[] out = new CompositeChange[1];
        try {
            ((TransactionalCommandStack) domain.getCommandStack()).execute(new RecordingCommand(domain, cli) {
                protected void doExecute() {
                    ChangeRecorder rec = new ChangeRecorder(List.of(model));
                    try { body.run(); }
                    catch (RuntimeException e) { err[0] = e; }
                    finally { rec.endRecording(); }
                    if (err[0] != null) throw new OperationCanceledException();   // aborts + rolls back
                    out[0] = rec.getChanges();
                }
            }, Map.of());
        } catch (RollbackException | OperationCanceledException e) { /* rolled back */ }
        return out[0];
    }

    static void run(String cli, Runnable body) throws Exception {
        byte[] before = bytes();
        long t = System.nanoTime();
        RuntimeException[] err = new RuntimeException[1];
        CompositeChange cc = exec(cli, body, err);
        long run = ms(t);
        byte[] after = bytes();
        p("$ " + cli);
        p("  " + run + " ms, error: " + (err[0] == null ? "none" : err[0].getClass().getSimpleName() + ": " + err[0].getMessage()));
        p("  model byte-identical to before: " + Arrays.equals(before, after) + (Arrays.equals(before, after) ? "" : "  (len " + before.length + " vs " + after.length + ")"));
        p("  Edapt history entry: " + (cc == null ? "none (rolled back)" : cc.getChanges().size() + " changes"));
        p("  command stack canUndo: " + domain.getCommandStack().canUndo());
    }

    static Package pkg(String n) { return (Package) model.getElements().stream().filter(e -> e instanceof Package p && n.equals(p.getName())).findFirst().get(); }
    static EntityType entity(Package p, String n) { return (EntityType) p.getElements().stream().filter(e -> e instanceof EntityType x && n.equals(x.getName())).findFirst().get(); }
    static byte[] bytes() throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); model.eResource().save(o, Map.of()); return o.toByteArray(); }
    static long ms(long t) { return (System.nanoTime() - t) / 1_000_000; }
    static void p(String s) { System.out.println(s); }
}
