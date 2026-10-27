package recon;

import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import java.nio.file.Path;
import org.eclipse.emf.ecore.resource.Resource;

/** Loads an ESM model file without validation. */
final class Load {
    private Load() {
    }

    static Resource load(Path file) throws Exception {
        return EsmModel.loadEsmModel(EsmModel.LoadArguments.esmLoadArgumentsBuilder()
            .file(file.toFile()).validateModel(false).build()).getResource();
    }
}
