import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.Package;
import hu.blackbelt.judo.meta.esm.structure.*;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import org.eclipse.emf.ecore.*;
import org.eclipse.emf.edapt.history.recorder.ChangeRecorder;
import org.eclipse.emf.edapt.spi.history.HistoryPackage;
import org.eclipse.emf.transaction.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Isolate the dangling reference after a successful delete --cascade of Address. */
public class Spike3 {
    static final Path SRC = Path.of("/Users/bmiller/Projects/Rackinspect/rackinspect/model/rackinspect.model");
    public static void main(String[] a) throws Exception {
        HistoryPackage.eINSTANCE.eClass();
        for (String mode : List.of("plain", "edapt", "tx", "tx+edapt")) {
            File f = new File("/tmp/edapt-spike/rack3-" + mode + ".model");
            Files.copy(SRC, f.toPath(), StandardCopyOption.REPLACE_EXISTING);
            EsmModel esm = EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder().file(f).validateModel(false));
            Model model = (Model) esm.getResource().getContents().get(0);
            Package pkg = (Package) model.getElements().stream().filter(e -> e instanceof Package p && "entities".equals(p.getName())).findFirst().get();
            EntityType address = (EntityType) pkg.getElements().stream().filter(e -> e instanceof EntityType x && "Address".equals(x.getName())).findFirst().get();
            Runnable del = () -> {
                ChangeRecorder rec = mode.contains("edapt") ? new ChangeRecorder(List.of(model)) : null;
                EsmUtils.delete(address);
                if (rec != null) { rec.endRecording(); rec.getChanges(); }
            };
            if (mode.startsWith("tx")) {
                TransactionalEditingDomain d = TransactionalEditingDomain.Factory.INSTANCE.createEditingDomain(esm.getResourceSet());
                d.getCommandStack().execute(new RecordingCommand(d, "delete") { protected void doExecute() { del.run(); } });
            } else del.run();
            List<String> dangling = new ArrayList<>();
            for (Iterator<EObject> it = model.eAllContents(); it.hasNext(); ) {
                EObject o = it.next();
                for (EReference r : o.eClass().getEAllReferences()) {
                    if (r.isContainment() || r.isContainer() || r.isDerived() || r.isTransient()) continue;
                    Object v = o.eGet(r, false);
                    for (Object x : v instanceof List<?> l ? l : Collections.singletonList(v))
                        if (x instanceof EObject eo && !eo.eIsProxy() && eo.eResource() != model.eResource())
                            dangling.add(o.eClass().getName() + "." + r.getName() + " -> " + eo.eClass().getName() + " " + nm(eo) + " (container " + (eo.eContainer() == null ? "none" : eo.eContainer().eClass().getName() + " " + nm(eo.eContainer())) + ")");
                }
            }
            System.out.println(mode + ": dangling refs = " + dangling.size());
            dangling.stream().limit(5).forEach(s -> System.out.println("   " + s));
        }
    }
    static String nm(EObject o) { return o instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement n ? n.getName() : ""; }
}
