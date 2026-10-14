package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.XMLParserPoolImpl;

/** Serializes ESM model states and loads them as independent resources (stable xmi:ids). */
public final class ModelSnapshots {

    private static final Map<Object, Object> SAVE_OPTIONS = Map.of(
        XMLResource.OPTION_KEEP_DEFAULT_CONTENT, Boolean.TRUE,
        XMLResource.OPTION_ENCODING, "UTF-8"
    );

    /**
     * Load options for snapshots: deferred IDREF resolution, a shared parser pool and name map.
     * With EMF defaults a 2.8 MB model takes ~2.2 s to load; with these ~50 ms.
     * Every edit takes a snapshot, so this is on the hot path.
     */
    private static final XMLParserPoolImpl PARSER_POOL = new XMLParserPoolImpl();
    private static final Map<Object, Object> NAME_TO_FEATURE = new ConcurrentHashMap<>();

    private static Map<Object, Object> loadOptions() {
        Map<Object, Object> options = new HashMap<>();
        options.put(XMLResource.OPTION_DEFER_IDREF_RESOLUTION, Boolean.TRUE);
        options.put(XMLResource.OPTION_USE_PARSER_POOL, PARSER_POOL);
        options.put(XMLResource.OPTION_USE_XML_NAME_TO_FEATURE_MAP, NAME_TO_FEATURE);
        options.put(XMLResource.OPTION_USE_DEPRECATED_METHODS, Boolean.FALSE);
        return options;
    }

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
            resource.load(new ByteArrayInputStream(bytes), loadOptions());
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
