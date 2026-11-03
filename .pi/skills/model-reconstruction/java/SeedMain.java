package recon;

import java.nio.file.Path;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;

/** {@code seed <reference> <out.model>}: writes the reference root (attributes only, no content) as the start model. */
public final class SeedMain {
    private SeedMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.out.println("usage: seed <reference.model> <out.model>");
            System.exit(2);
        }
        Resource ref = Load.load(Path.of(args[0]));
        EObject root = ref.getContents().get(0);
        EObject seed = EcoreUtil.create(root.eClass());
        for (EAttribute a : root.eClass().getEAllAttributes()) {
            if (a.isChangeable() && !a.isDerived() && root.eIsSet(a)) seed.eSet(a, root.eGet(a));
        }
        Resource out = ref.getResourceSet().createResource(URI.createFileURI(Path.of(args[1]).toAbsolutePath().toString()));
        out.getContents().add(seed);
        out.save(null);
        System.out.println("seed " + args[1]);
    }
}
