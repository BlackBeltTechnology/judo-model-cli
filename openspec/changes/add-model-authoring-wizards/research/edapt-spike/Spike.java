import hu.blackbelt.judo.meta.esm.namespace.*;
import hu.blackbelt.judo.meta.esm.namespace.Package;
import hu.blackbelt.judo.meta.esm.structure.*;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import org.eclipse.emf.common.util.*;
import org.eclipse.emf.ecore.*;
import org.eclipse.emf.ecore.resource.*;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.emf.edapt.history.recorder.ChangeRecorder;
import org.eclipse.emf.edapt.spi.history.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

public class Spike {
    static final File MODEL = new File("/tmp/edapt-spike/rack.model");
    static final File HISTORY = new File("/tmp/edapt-spike/rack.history");
    static EsmModel esm;
    static Model model;
    static History history;
    static Release release;

    public static void main(String[] a) throws Exception {
        HistoryPackage.eINSTANCE.eClass();
        p("== T1 load time (2.8 MB rackinspect.model)");
        for (int i = 0; i < 3; i++) { long t = System.nanoTime(); load(); p("load #" + (i + 1) + ": " + ms(t) + " ms, elements=" + count()); }

        history = HistoryFactory.eINSTANCE.createHistory();
        release = HistoryFactory.eINSTANCE.createRelease();
        release.setLabel("cli session");
        history.getReleases().add(release);
        Package pkg = (Package) model.getElements().stream().filter(e -> e instanceof Package && "entities".equals(((Package) e).getName())).findFirst().get();

        p("\n== T2..T4 record CLI commands with Edapt ChangeRecorder");
        EntityType[] holder = new EntityType[1];
        command("create -t EntityType --ns entities --set name=SpikeEntity", () -> {
            EntityType e = EsmUtils.createEntity(pkg); e.setName("SpikeEntity"); holder[0] = e;
            Object attr = EsmUtils.createAttribute((TransferObjectType) (Object) e);
            ((hu.blackbelt.judo.meta.esm.namespace.NamedElement) attr).setName("spikeName");
        }, true);
        command("create -t TransferObjectType --set mapping=SpikeEntity", () -> EsmUtils.createMappedTransferObject(pkg, holder[0]), true);
        command("move SpikeEntity 0", () -> EsmUtils.move(holder[0], 0), true);

        p("\n== T5 failing command (step 2 throws after step 1 changed the model) + undo");
        command("create -t EntityType --ns entities --add superTypes=<self> (cycle)", () -> {
            EntityType e2 = EsmUtils.createEntity(pkg); e2.setName("Broken");
            EsmUtils.addSuperType(e2, e2);
        }, true);

        p("\n== T6 relocate (other package) and delete --cascade, committed");
        Package other = (Package) model.getElements().stream().filter(e -> e instanceof Package && e != pkg).findFirst().get();
        command("relocate SpikeEntity --to " + other.getName(), () -> EsmUtils.relocate(holder[0], other, NamespacePackage.Literals.NAMESPACE__ELEMENTS, 0), true);
        EntityType brand = (EntityType) pkg.getElements().stream().filter(e -> e instanceof EntityType && "Brand".equals(((EntityType) e).getName())).findFirst().get();
        p("referrers of Brand: " + EsmUtils.findReferrers(brand).size());
        command("delete entities::Brand --cascade", () -> EsmUtils.delete(brand), true);
        p("\n== T7 persist history next to the model, reload both, check references");
        long t = System.nanoTime();
        esm.saveEsmModel(EsmModel.SaveArguments.esmSaveArgumentsBuilder().validateModel(false));
        ResourceSet rs = model.eResource().getResourceSet();
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("history", new XMIResourceFactoryImpl());
        Resource hr = rs.createResource(URI.createFileURI(HISTORY.getAbsolutePath()));
        hr.getContents().add(history);
        hr.save(Map.of());
        p("saved model+history: " + ms(t) + " ms, history file " + HISTORY.length() + " bytes");
        ResourceSet rs2 = new ResourceSetImpl();
        EsmModel esm2 = EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder().file(MODEL).validateModel(false));
        rs2 = esm2.getResourceSet();
        rs2.getResourceFactoryRegistry().getExtensionToFactoryMap().put("history", new XMIResourceFactoryImpl());
        Resource hr2 = rs2.getResource(URI.createFileURI(HISTORY.getAbsolutePath()), true);
        EcoreUtil.resolveAll(rs2);
        int refs = 0, proxies = 0;
        for (Iterator<EObject> it = hr2.getAllContents(); it.hasNext(); ) {
            EObject o = it.next();
            for (EReference r : o.eClass().getEAllReferences()) {
                if (r.isContainment() || r.isTransient()) continue;
                Object v = o.eGet(r, false);
                for (Object x : v instanceof List ? (List<?>) v : Collections.singletonList(v)) {
                    if (x instanceof EObject eo) { refs++; if (eo.eIsProxy()) proxies++; }
                }
            }
        }
        p("history reloaded: releases=" + ((History) hr2.getContents().get(0)).getReleases().size()
            + " changes=" + ((History) hr2.getContents().get(0)).getReleases().get(0).getChanges().size()
            + " refs=" + refs + " unresolved=" + proxies);

        p("\n== T8 undo of delete --cascade (fresh copy, order-sensitive)");
        Files.copy(Path.of("/Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model"), MODEL.toPath(), StandardCopyOption.REPLACE_EXISTING);
        load();
        Package pkg2 = (Package) model.getElements().stream().filter(e -> e instanceof Package && "entities".equals(((Package) e).getName())).findFirst().get();
        EntityType address = (EntityType) pkg2.getElements().stream().filter(e -> e instanceof EntityType && "Address".equals(((EntityType) e).getName())).findFirst().get();
        p("referrers of Address: " + EsmUtils.findReferrers(address).size());
        command("delete entities::Address --cascade [then fail]", () -> { EsmUtils.delete(address); throw new RuntimeException("simulated failure after delete"); }, true);

        p("\n== T9 reorder is recorded? (fresh copy)");
        load();
        Package pkg3 = (Package) model.getElements().stream().filter(e -> e instanceof Package && "entities".equals(((Package) e).getName())).findFirst().get();
        EObject last = pkg3.getElements().get(pkg3.getElements().size() - 1);
        command("move " + name(last) + " 0 [then fail]", () -> { EsmUtils.move(last, 0); throw new RuntimeException("simulated failure after move"); }, true);
    }

    static void command(String cli, Runnable body, boolean undoOnFail) throws Exception {
        byte[] before = bytes();
        long t0 = System.nanoTime();
        ChangeRecorder rec = new ChangeRecorder(List.of(model));
        long attach = ms(t0);
        Exception err = null;
        long t1 = System.nanoTime();
        try { body.run(); } catch (Exception e) { err = e; }
        long run = ms(t1);
        rec.endRecording();
        long t2 = System.nanoTime();
        CompositeChange cc = rec.getChanges();
        long consolidate = ms(t2);
        p("\n$ " + cli);
        p("  attach " + attach + " ms, run " + run + " ms, getChanges " + consolidate + " ms, primitive changes=" + cc.getChanges().size());
        p("  " + summary(cc));
        if (err != null) {
            p("  FAILED: " + err.getClass().getSimpleName() + ": " + err.getMessage());
            long t3 = System.nanoTime();
            String undoErr = null;
            try { undo(cc); } catch (Exception e) { undoErr = e.toString(); }
            long undo = ms(t3);
            byte[] after = bytes();
            boolean same = Arrays.equals(before, after);
            p("  undo from Edapt changes: " + undo + " ms, " + (undoErr != null ? "ERROR " + undoErr + ", " : "") + "model byte-identical to before: " + same);
            if (!same) { p("  first diff: " + firstDiff(before, after)); Files.write(Path.of("/tmp/edapt-spike/before-" + cli.replaceAll("\\W+","_") + ".xml"), before); Files.write(Path.of("/tmp/edapt-spike/after-" + cli.replaceAll("\\W+","_") + ".xml"), after); }
            if (!same) { long t4 = System.nanoTime(); EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder().file(MODEL).validateModel(false)); p("  reload from disk would take: " + ms(t4) + " ms"); }
            return;
        }
        cc.setDescription(message(cli, cc));
        release.getChanges().add(cc);
        p("  commit message:\n" + indent(cc.getDescription(), "    "));
    }

    // Inverse-apply Edapt primitive changes, newest first. Edapt itself has no instance-model undo.
    @SuppressWarnings("unchecked")
    static void undo(CompositeChange cc) {
        List<PrimitiveChange> list = new ArrayList<>(cc.getChanges());
        Collections.reverse(list);
        for (PrimitiveChange c : list) {
            if (c instanceof Create cr) {
                for (Change init : new ArrayList<>(cr.getChanges())) undoValue((ValueChange) init);
                EcoreUtil.remove(cr.getElement());
            } else if (c instanceof Delete d) {
                EObject el = d.getElement();
                List<Object> l; Object cur = d.getTarget().eGet(d.getReference());
                if (d.getReference().isMany()) ((List<Object>) cur).add(el); else d.getTarget().eSet(d.getReference(), el);
            } else if (c instanceof Move m) {
                EObject el = m.getElement(); EReference r = m.getReference();
                if (r.isMany()) ((List<Object>) m.getSource().eGet(r)).add(el); else m.getSource().eSet(r, el);
            } else if (c instanceof ValueChange v) undoValue(v);
        }
    }

    @SuppressWarnings("unchecked")
    static void undoValue(ValueChange v) {
        EStructuralFeature f = v.getFeature();
        if (v instanceof org.eclipse.emf.edapt.spi.history.Set s) v.getElement().eSet(f, s.getOldValue());
        else if (v instanceof Add) ((List<Object>) v.getElement().eGet(f)).remove(v.getValue());
        else if (v instanceof Remove) ((List<Object>) v.getElement().eGet(f)).add(v.getValue());
    }

    static String summary(CompositeChange cc) {
        Map<String, Integer> m = new TreeMap<>();
        for (PrimitiveChange c : cc.getChanges()) {
            m.merge(c.eClass().getName(), 1, Integer::sum);
            if (c instanceof Create cr) for (Change i : cr.getChanges()) m.merge("Create.init", 1, Integer::sum);
        }
        return m.toString();
    }

    static String message(String cli, CompositeChange cc) {
        StringBuilder sb = new StringBuilder(cli).append("\n");
        for (PrimitiveChange c : cc.getChanges()) {
            if (c instanceof Create cr) sb.append("created ").append(cr.getElement().eClass().getName()).append(" ").append(fqn(cr.getElement())).append("\n");
            else if (c instanceof Delete d) sb.append("removed ").append(d.getElement().eClass().getName()).append(" ").append(name(d.getElement())).append(" from ").append(fqn(d.getTarget())).append("\n");
            else if (c instanceof Move mv) sb.append("moved ").append(fqn(mv.getElement())).append("\n");
            else if (c instanceof ValueChange v && v.getElement().eResource() != null) sb.append("changed ").append(fqn(v.getElement())).append(".").append(v.getFeature().getName()).append("\n");
        }
        List<String> lines = new ArrayList<>(new LinkedHashSet<>(Arrays.asList(sb.toString().split("\n"))));
        return lines.size() > 12 ? String.join("\n", lines.subList(0, 12)) + "\n... +" + (lines.size() - 12) + " more" : String.join("\n", lines);
    }

    static String name(EObject o) { return o instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement n && n.getName() != null ? n.getName() : o.eClass().getName(); }
    static String fqn(EObject o) { Deque<String> d = new ArrayDeque<>(); for (EObject x = o; x != null && !(x instanceof Model); x = x.eContainer()) d.push(name(x)); return String.join("::", d); }

    static void load() throws Exception {
        if (!MODEL.exists()) Files.copy(Path.of("/Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model"), MODEL.toPath());
        esm = EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder().file(MODEL).validateModel(false));
        model = (Model) esm.getResource().getContents().get(0);
    }
    static int count() { int n = 0; for (Iterator<EObject> it = model.eAllContents(); it.hasNext(); it.next()) n++; return n; }
    static byte[] bytes() throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); model.eResource().save(o, Map.of()); return o.toByteArray(); }
    static String firstDiff(byte[] a, byte[] b) {
        String s1 = new String(a), s2 = new String(b); int i = 0; while (i < Math.min(s1.length(), s2.length()) && s1.charAt(i) == s2.charAt(i)) i++;
        int st = Math.max(0, s1.lastIndexOf('\n', i) + 1);
        return "len " + a.length + " vs " + b.length + "; at line " + s1.substring(0, i).split("\n").length + ":\n    before: " + s1.substring(st, Math.min(s1.length(), st + 200)).split("\n")[0].trim() + "\n    after:  " + s2.substring(st, Math.min(s2.length(), st + 200)).split("\n")[0].trim();
    }
    static long ms(long t) { return (System.nanoTime() - t) / 1_000_000; }
    static String indent(String s, String p) { return p + s.replace("\n", "\n" + p); }
    static void p(String s) { System.out.println(s); }
}
