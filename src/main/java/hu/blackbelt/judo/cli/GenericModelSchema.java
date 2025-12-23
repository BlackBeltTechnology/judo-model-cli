package hu.blackbelt.judo.cli;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.slf4j.Logger;

import hu.blackbelt.judo.cli.api.FqnResolver;
import hu.blackbelt.judo.cli.api.ModelSchema;
import hu.blackbelt.judo.cli.api.ModelValidator;

/**
 * Generic model schema implementation that replaces generated ModelSchema classes.
 * <p>
 * This class provides a single implementation of {@link ModelSchema} that works
 * for all JUDO metamodels (ESM, PSM, ASM, RDBMS, UI) through constructor injection
 * of model-specific components.
 * <p>
 * Two package discovery modes are supported:
 * <ul>
 *   <li><b>Namespace discovery</b>: Discovers EPackages at runtime from
 *       {@link EPackage.Registry} using a namespace URI prefix. Used for ESM, PSM, UI.</li>
 *   <li><b>Explicit packages</b>: Uses a provided list of EPackages. Used for RDBMS
 *       (to exclude sub-models) and ASM (to include Ecore).</li>
 * </ul>
 */
public class GenericModelSchema implements ModelSchema {

    private final String modelType;
    private final String namespaceUriPrefix;  // null if using explicit packages
    private final List<EPackage> explicitPackages;  // null if using discovery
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
                throw new IllegalStateException("Either namespaceUriPrefix or packages must be set");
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
    // ModelSchema interface implementation
    // =========================================================================

    @Override
    public String getModelType() {
        return modelType;
    }

    @Override
    public boolean isAvailable() {
        if (availabilityChecker != null) {
            return availabilityChecker.isAvailable();
        }
        return sharedModel != null;
    }

    @Override
    public boolean supportsMutations() {
        return supportsMutations;
    }

    @Override
    public void bind(ResourceSet resourceSet) {
        this.boundResourceSet = resourceSet;
        fqnResolver.bind(resourceSet);
    }

    @Override
    public void unbind() {
        this.boundResourceSet = null;
        fqnResolver.unbind();
    }

    @Override
    public boolean isBound() {
        return fqnResolver.isBound();
    }

    @Override
    public ResourceSet getResourceSet() {
        return boundResourceSet;
    }

    @Override
    public Stream<EPackage> getEPackages() {
        if (explicitPackages != null) {
            return explicitPackages.stream();
        }
        if (cachedPackages == null) {
            cachedPackages = discoverPackages();
        }
        return cachedPackages.stream();
    }

    /**
     * Discovers EPackages from the registry using namespace URI prefix.
     */
    private List<EPackage> discoverPackages() {
        return EPackage.Registry.INSTANCE.keySet().stream()
            .map(Object::toString)
            .filter(uri -> uri.startsWith(namespaceUriPrefix))
            .map(EPackage.Registry.INSTANCE::getEPackage)
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
    }

    @Override
    public Optional<EObject> resolve(String fqn) {
        return fqnResolver.resolve(fqn);
    }

    @Override
    public Optional<String> getFqn(EObject eObject) {
        return fqnResolver.getFqn(eObject);
    }

    @Override
    public Stream<String> getFqnCollection() {
        return fqnResolver.getFqnCollection();
    }

    @Override
    public ValidationResult validate(Logger logger) {
        if (validator == null) {
            return ValidationResult.success(modelType);
        }
        try {
            validator.validate(logger, sharedModel);
            return ValidationResult.success(modelType);
        } catch (Exception e) {
            return ValidationResult.failure(modelType, e.getMessage(), e);
        }
    }
}
