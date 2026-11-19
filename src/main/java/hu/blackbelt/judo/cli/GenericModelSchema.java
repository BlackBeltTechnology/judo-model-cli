package hu.blackbelt.judo.cli;

import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.api.FqnResolver;
import hu.blackbelt.judo.cli.api.ModelValidator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

/**
 * Generic model schema for all JUDO metamodels.
 * <p>
 * This class provides a unified schema implementation that works for all JUDO
 * metamodels (ESM, PSM, ASM, RDBMS, UI) through constructor injection of
 * model-specific components.
 * <p>
 * Two package discovery modes are supported:
 * <ul>
 *   <li><b>Namespace discovery</b>: Discovers EPackages at runtime from
 *       {@link EPackage.Registry} using a namespace URI prefix. Used for ESM, PSM, UI.</li>
 *   <li><b>Explicit packages</b>: Uses a provided list of EPackages. Used for RDBMS
 *       (to exclude sub-models) and ASM (to include Ecore).</li>
 * </ul>
 */
public class GenericModelSchema {

    private final String modelType;
    private final String namespaceUriPrefix; // null if using explicit packages
    private final List<EPackage> explicitPackages; // null if using discovery
    private final FqnResolver fqnResolver;
    private final ModelValidator validator;
    private final boolean supportsMutations;
    private final ModelAvailabilityChecker availabilityChecker;

    private List<EPackage> cachedPackages;
    private ResourceSet boundResourceSet;
    private Object sharedModel;

    /**
     * Functional interface for checking if a model is available.
     */
    @FunctionalInterface
    public interface ModelAvailabilityChecker {
        boolean isAvailable();
    }

    /**
     * Builder for creating GenericModelSchema instances.
     */
    public static class Builder {

        private String modelType;
        private String namespaceUriPrefix;
        private List<EPackage> explicitPackages;
        private FqnResolver fqnResolver;
        private ModelValidator validator;
        private boolean supportsMutations = false;
        private ModelAvailabilityChecker availabilityChecker;

        public Builder modelType(String modelType) {
            this.modelType = modelType;
            return this;
        }

        /**
         * Sets the namespace URI prefix for runtime EPackage discovery.
         * <p>
         * When set, packages are discovered from {@link EPackage.Registry} by matching
         * namespace URIs that start with this prefix.
         * <p>
         * Example: "http://blackbelt.hu/judo/meta/esm" discovers all ESM packages.
         */
        public Builder namespaceUriPrefix(String prefix) {
            this.namespaceUriPrefix = prefix;
            return this;
        }

        /**
         * Sets explicit EPackages to use instead of discovery.
         * <p>
         * Use this when:
         * <ul>
         *   <li>You want to include only specific packages (e.g., RDBMS main package,
         *       excluding datatypes/namemapping/rules sub-models)</li>
         *   <li>The model wraps another metamodel (e.g., ASM wraps Ecore)</li>
         * </ul>
         */
        public Builder packages(List<EPackage> packages) {
            this.explicitPackages = packages;
            return this;
        }

        /**
         * Sets explicit EPackages using varargs.
         */
        public Builder packages(EPackage... packages) {
            this.explicitPackages = List.of(packages);
            return this;
        }

        public Builder fqnResolver(FqnResolver resolver) {
            this.fqnResolver = resolver;
            return this;
        }

        public Builder validator(ModelValidator validator) {
            this.validator = validator;
            return this;
        }

        public Builder supportsMutations(boolean supportsMutations) {
            this.supportsMutations = supportsMutations;
            return this;
        }

        /**
         * Sets a callback to check if the model is available.
         * <p>
         * This is called by {@link #isAvailable()} to determine if the model
         * has been loaded (typically checks if sharedModel != null).
         */
        public Builder availabilityChecker(ModelAvailabilityChecker checker) {
            this.availabilityChecker = checker;
            return this;
        }

        public GenericModelSchema build() {
            Objects.requireNonNull(modelType, "modelType is required");
            Objects.requireNonNull(fqnResolver, "fqnResolver is required");
            if (namespaceUriPrefix == null && explicitPackages == null) {
                throw new IllegalStateException(
                    "Either namespaceUriPrefix or packages must be set"
                );
            }
            return new GenericModelSchema(this);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    private GenericModelSchema(Builder builder) {
        this.modelType = builder.modelType;
        this.namespaceUriPrefix = builder.namespaceUriPrefix;
        this.explicitPackages = builder.explicitPackages;
        this.fqnResolver = builder.fqnResolver;
        this.validator = builder.validator;
        this.supportsMutations = builder.supportsMutations;
        this.availabilityChecker = builder.availabilityChecker;
    }

    /**
     * Sets the shared model instance for validation.
     * <p>
     * The model type depends on the metamodel (EsmModel, PsmModel, etc.).
     */
    public void setSharedModel(Object model) {
        this.sharedModel = model;
    }

    /**
     * Gets the shared model instance.
     */
    public Object getSharedModel() {
        return sharedModel;
    }

    // =========================================================================
    // Identity
    // =========================================================================

    /**
     * Returns the model type identifier (e.g., "esm", "psm", "asm").
     */
    public String getModelType() {
        return modelType;
    }

    /**
     * Returns true if the model is currently available for queries.
     */
    public boolean isAvailable() {
        if (availabilityChecker != null) {
            return availabilityChecker.isAvailable();
        }
        return sharedModel != null;
    }

    /**
     * Returns true if this model supports mutations (only ESM).
     */
    public boolean supportsMutations() {
        return supportsMutations;
    }

    // =========================================================================
    // Resource Binding
    // =========================================================================

    /**
     * Binds this schema to a ResourceSet containing the model.
     */
    public void bind(ResourceSet resourceSet) {
        this.boundResourceSet = resourceSet;
        fqnResolver.bind(resourceSet);
    }

    /**
     * Unbinds this schema from its ResourceSet.
     */
    public void unbind() {
        this.boundResourceSet = null;
        fqnResolver.unbind();
    }

    /**
     * Checks if this schema is currently bound to a ResourceSet.
     */
    public boolean isBound() {
        return fqnResolver.isBound();
    }

    /**
     * Returns the bound ResourceSet.
     */
    public ResourceSet getResourceSet() {
        return boundResourceSet;
    }

    /**
     * Returns the primary Resource containing the model.
     */
    public Resource getResource() {
        ResourceSet rs = getResourceSet();
        if (rs == null || rs.getResources().isEmpty()) {
            return null;
        }
        return rs.getResources().get(0);
    }

    // =========================================================================
    // EPackage and EClass Access
    // =========================================================================

    /**
     * Returns the EPackages for this model's metamodel.
     */
    public Stream<EPackage> getEPackages() {
        if (explicitPackages != null) {
            // Force initialization of subpackages by accessing them
            // EMF packages use lazy initialization, and subpackages may not be
            // fully initialized until accessed
            for (EPackage pkg : explicitPackages) {
                forceSubpackageInit(pkg);
            }
            return explicitPackages.stream();
        }
        if (cachedPackages == null) {
            cachedPackages = discoverPackages();
        }
        return cachedPackages.stream();
    }

    /**
     * Returns all concrete (non-abstract) EClasses from this model's EPackages.
     * Recursively scans all subpackages to find all EClasses.
     */
    public Stream<EClass> getConcreteEClasses() {
        return getEPackages()
            .flatMap(GenericModelSchema::getAllEClassesRecursive)
            .filter(ec -> !ec.isAbstract() && !ec.isInterface());
    }

    /**
     * Recursively collects all EClasses from a package and its subpackages.
     */
    private static Stream<EClass> getAllEClassesRecursive(EPackage pkg) {
        Stream<EClass> directClasses = pkg
            .getEClassifiers()
            .stream()
            .filter(EClass.class::isInstance)
            .map(EClass.class::cast);

        Stream<EClass> subpackageClasses = pkg
            .getESubpackages()
            .stream()
            .flatMap(GenericModelSchema::getAllEClassesRecursive);

        return Stream.concat(directClasses, subpackageClasses);
    }

    /**
     * Streams all instances of a given EClass in the model.
     */
    public Stream<EObject> streamInstances(EClass eClass) {
        Resource resource = getResource();
        if (resource == null) {
            return Stream.empty();
        }
        Iterable<EObject> iterable = resource::getAllContents;
        return StreamSupport.stream(iterable.spliterator(), false).filter(
            eClass::isInstance
        );
    }

    /**
     * Forces initialization of all subpackages by accessing them.
     * EMF packages have lazy initialization, and getESubpackages() may return
     * uninitialized packages unless we touch each one.
     */
    private void forceSubpackageInit(EPackage pkg) {
        for (EPackage sub : pkg.getESubpackages()) {
            // Accessing the subpackage triggers its initialization
            sub.getEClassifiers(); // Force classifiers to load
            forceSubpackageInit(sub); // Recurse into nested subpackages
        }
    }

    /**
     * Discovers EPackages from the registry using namespace URI prefix.
     */
    private List<EPackage> discoverPackages() {
        return EPackage.Registry.INSTANCE.keySet()
            .stream()
            .map(Object::toString)
            .filter(uri -> uri.startsWith(namespaceUriPrefix))
            .map(EPackage.Registry.INSTANCE::getEPackage)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
    }

    // =========================================================================
    // FQN Resolution
    // =========================================================================

    /**
     * Resolves a Fully Qualified Name to an EObject.
     */
    public Optional<EObject> resolve(String fqn) {
        Optional<EObject> found = fqnResolver.resolve(fqn);
        if (found.isPresent() || fqn == null || !(fqn.contains("::") || fqn.contains("."))) return found;
        // An FQN given without the model-name prefix (measures::Mass, as describe prints it) (0035)
        String root = rootName();
        return root == null || fqn.startsWith(root + "::") ? found : fqnResolver.resolve(root + "::" + fqn);
    }

    private String rootName() {
        Resource resource = getResource();
        if (resource == null || resource.getContents().isEmpty()) return null;
        EObject root = resource.getContents().get(0);
        var name = root.eClass().getEStructuralFeature("name");
        return name == null ? null : (String) root.eGet(name);
    }

    /**
     * Every element {@code ref} can mean, in model (document) order: an exact FQN, an
     * {@code id:<xmi:id>}, or all elements with that simple name. Callers report more than
     * one match as ambiguous with the candidates (tasks Slice 5). judo-cli-api is unchanged;
     * this lives in the CLI.
     */
    public List<EObject> resolveAll(String ref) {
        if (ref == null || ref.isBlank()) return List.of();
        Resource resource = getResource();
        if (ref.startsWith("id:")) {
            EObject o = resource == null ? null : resource.getEObject(ref.substring(3));
            return o == null ? List.of() : List.of(o);
        }
        List<EObject> exact = sameFqn(ref);
        if (!exact.isEmpty()) return exact;
        if (ref.contains("::") || ref.contains(".")) return List.of();
        return streamInstances(org.eclipse.emf.ecore.EcorePackage.Literals.EOBJECT)
            .filter(o -> o.eClass().getEStructuralFeature("name") != null
                && ref.equals(o.eGet(o.eClass().getEStructuralFeature("name"))))
            .collect(Collectors.toList());
    }

    /**
     * Every element whose FQN is exactly {@code fqn}: the resolved element and the siblings in
     * its container that the FQN resolver gives the same FQN (duplicate names). Empty when the
     * FQN does not resolve.
     */
    public List<EObject> sameFqn(String fqn) {
        Optional<EObject> exact = resolve(fqn);
        if (exact.isEmpty()) return List.of();
        EObject found = exact.get();
        Optional<String> canonical = getFqn(found);
        if (found.eContainer() == null || canonical.isEmpty()) return List.of(found);
        return found.eContainer().eContents().stream()
            .filter(o -> o == found || canonical.equals(getFqn(o)))
            .collect(Collectors.toList());
    }

    /**
     * Resolves an exact FQN to the one element a write acts on (field report item 5). Throws
     * {@link IllegalArgumentException} listing each candidate's {@code id:} when several elements
     * share the FQN.
     */
    public Optional<EObject> resolveExact(String fqn) {
        List<EObject> all = sameFqn(fqn);
        if (all.size() > 1) {
            throw new IllegalArgumentException("'" + fqn + "' is ambiguous: " + all.size() + " elements"
                + all.stream().map(o -> "\nvalid id:" + o.eResource().getURIFragment(o) + " (" + o.eClass().getName() + ")")
                    .collect(Collectors.joining())
                + "\nfix use one of the id: values instead of the FQN");
        }
        return all.stream().findFirst();
    }

    /**
     * Resolves an FQN and casts to the expected type.
     */
    public <T extends EObject> Optional<T> resolve(String fqn, Class<T> type) {
        return resolve(fqn).filter(type::isInstance).map(type::cast);
    }

    /**
     * Gets the Fully Qualified Name for an EObject.
     */
    public Optional<String> getFqn(EObject eObject) {
        return fqnResolver.getFqn(eObject);
    }

    /**
     * Returns a stream of all FQNs in the bound model.
     */
    public Stream<String> getFqnCollection() {
        return fqnResolver.getFqnCollection();
    }

    /**
     * Returns a stream of FQNs matching a regex pattern.
     */
    public Stream<String> findByPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return getFqnCollection();
        }
        return getFqnCollection().filter(fqn -> fqn.matches(pattern));
    }

    // =========================================================================
    // Validation
    // =========================================================================

    /**
     * Validates the bound model using EVL validation.
     *
     * @param logger the logger to use for validation messages
     * @throws CliValidationException if validation fails
     */
    public void validate(Logger logger) throws CliValidationException {
        if (validator == null) {
            return; // No validator configured, assume valid
        }
        try {
            validator.validate(logger, sharedModel);
        } catch (CliValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new CliValidationException(
                modelType,
                "Validation failed: " + e.getMessage(),
                e
            );
        }
    }

    // Multi-type validation support removed - see JNG-6354
    // validate(Logger, ValidationType) removed
}
