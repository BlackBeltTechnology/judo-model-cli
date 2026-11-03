package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Unsaved changes: EMF Compare of the saved model file against the in-memory model.
 * No version control — the CLI never runs git; committing is the user's job.
 */
public final class ModelChanges {

    private ModelChanges() {}

    /** Folded summary of what {@code save} would write into {@code modelFile}. */
    public static List<String> sinceSaved(Path modelFile, Resource working) throws IOException {
        if (!Files.exists(modelFile)) {
            return List.of("created model " + modelFile.getFileName());
        }
        Resource saved = ModelSnapshots.load(Files.readAllBytes(modelFile), working.getURI());
        return EsmModelCompare.summarize(EsmModelCompare.diff(saved, working));
    }
}
