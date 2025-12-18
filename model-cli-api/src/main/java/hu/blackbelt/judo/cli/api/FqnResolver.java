package hu.blackbelt.judo.cli.api;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;

import java.util.Optional;
import java.util.stream.Stream;

/**
 * Interface for FQN (Fully Qualified Name) resolution.
 * <p>
 * Implementations provide model-specific FQN resolution capabilities.
 * Each metamodel (ESM, PSM, ASM, RDBMS, UI) has its own resolver
 * that understands the model's naming conventions.
 * <p>
 * This interface is in model-cli-api to avoid circular dependencies.
 * Model modules implement this interface, and model-cli-core uses it.
 */
public interface FqnResolver {

    /**
     * Binds this resolver to a ResourceSet.
     *
     * @param resourceSet the resource set containing model resources
     */
    void bind(ResourceSet resourceSet);

    /**
     * Unbinds this resolver from the current ResourceSet.
     */
    void unbind();

    /**
     * Checks if this resolver is bound to a ResourceSet.
     *
     * @return true if bound, false otherwise
     */
    boolean isBound();

    /**
     * Returns the model type identifier.
     *
     * @return the model type (e.g., "esm", "psm", "asm")
     */
    String getModelType();

    /**
     * Resolves an FQN to an EObject.
     *
     * @param fqn the fully qualified name
     * @return an Optional containing the resolved EObject, or empty if not found
     */
    Optional<EObject> resolve(String fqn);

    /**
     * Gets the FQN for an EObject.
     *
     * @param eObject the object
     * @return an Optional containing the FQN, or empty if not available
     */
    Optional<String> getFqn(EObject eObject);

    /**
     * Returns all FQNs in the bound model.
     *
     * @return stream of FQN strings
     */
    Stream<String> getFqnCollection();

    /**
     * Finds FQNs matching a regex pattern.
     *
     * @param pattern the regex pattern to match (e.g., ".*Customer.*" for any FQN containing "Customer")
     * @return stream of matching FQN strings
     */
    default Stream<String> findByPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return getFqnCollection();
        }
        return getFqnCollection().filter(fqn -> fqn.matches(pattern));
    }

    /**
     * Resolves an XMI ID to an EObject.
     * <p>
     * This is useful for transformation tracing where elements are identified
     * by their composite XMI IDs rather than FQNs.
     *
     * @param xmiId the XMI ID (URI fragment) to resolve
     * @return an Optional containing the resolved EObject, or empty if not found
     */
    Optional<EObject> resolveByXmiId(String xmiId);
}
