package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.XMLResource;

/** Serializes ESM model states and loads them as independent resources (stable xmi:ids). */
public final class ModelSnapshots {

    private static final Map<Object, Object> SAVE_OPTIONS = Map.of(
        XMLResource.OPTION_KEEP_DEFAULT_CONTENT, Boolean.TRUE,
        XMLResource.OPTION_ENCODING, "UTF-8"
    );

    private ModelSnapshots() {}

    public static byte[] bytes(Resource resource) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            resource.save(out, SAVE_OPTIONS);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not serialize ESM model", e);
        }
    }

    /** Loads the bytes into a fresh ESM ResourceSet under {@code uri}. */
    public static Resource load(byte[] bytes, URI uri) {
        EsmModel copy = EsmModel.buildEsmModel().uri(uri).build();
        Resource resource = copy.getResource();
        try {
            resource.load(new ByteArrayInputStream(bytes), null);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load ESM model state", e);
        }
        return resource;
    }

    public static Resource copy(Resource resource) {
        return load(bytes(resource), resource.getURI());
    }

    public static Map<Object, Object> saveOptions() {
        return SAVE_OPTIONS;
    }
}
