package hu.blackbelt.judo.cli.graphql;

import static graphql.Scalars.*;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLObjectType.newObject;

// GraphQL
import graphql.execution.DataFetcherResult;
import graphql.schema.*;
// (No tatami dependencies - using XmiIdTracer for lightweight parsing)

// CLI
import hu.blackbelt.judo.cli.GenericModelSchema;
// CLI Utils
import hu.blackbelt.judo.cli.util.XmiIdTracer;
import java.util.*;
import java.util.Locale;
// EMF
import org.eclipse.emf.ecore.EObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides transformation tracing between JUDO models using XMI ID parsing.
 * <p>
 * This implementation uses lightweight string parsing of composite xmi:ids to extract
 * transformation chains, avoiding the need to load trace files or traverse ResourceSets.
 *
 * <h2>XMI ID Parsing Approach</h2>
 * <p>
 * Composite xmi:ids encode the full transformation chain:
 * <pre>
 * (asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table
 * </pre>
 *
 * <h2>FQN Formats by Model Type</h2>
 * <table border="1">
 *   <tr><th>Model</th><th>Namespace Sep</th><th>Feature Sep</th><th>Example</th></tr>
 *   <tr><td>ESM</td><td>{@code ::}</td><td>{@code .}</td><td>{@code demo::entities::Customer.name}</td></tr>
 *   <tr><td>PSM</td><td>{@code ::}</td><td>{@code .}</td><td>{@code demo::entities::Customer.name}</td></tr>
 *   <tr><td>ASM</td><td>{@code .}</td><td>{@code #}</td><td>{@code demo.entities.Customer#name}</td></tr>
 *   <tr><td>RDBMS</td><td>(fullName)</td><td>{@code #}</td><td>{@code T_CUSTOMER#ID}</td></tr>
 *   <tr><td>UI</td><td>(fqName)</td><td>-</td><td>{@code Application.PageName}</td></tr>
 * </table>
 *
 * @see hu.blackbelt.judo.cli.api.FqnResolver
 * @see hu.blackbelt.judo.cli.util.XmiIdTracer
 */
public class ModelTransformationTracer {

    private static final Logger LOG = LoggerFactory.getLogger(
        ModelTransformationTracer.class
    );

    // =========================================================================
    // Fields
    // =========================================================================

    /**
     * Registry for accessing model schemas and their FQN resolution capabilities.
     */
    private final ModelSchemaRegistry schemaRegistry;

    private final java.util.function.Function<String, String> unavailableReason;

    // =========================================================================
    // Constructor
    // =========================================================================

    /**
     * Creates a new ModelTransformationTracer.
     *
     * @param schemaRegistry the registry for accessing model schemas
     */
    public ModelTransformationTracer(ModelSchemaRegistry schemaRegistry) {
        this(schemaRegistry, model -> "no " + model + " model is loaded");
    }

    /**
     * @param unavailableReason why a model could not be loaded (searched directories, load error),
     *                          used in the error of a trace that needs it
     */
    public ModelTransformationTracer(
        ModelSchemaRegistry schemaRegistry,
        java.util.function.Function<String, String> unavailableReason
    ) {
        this.schemaRegistry = Objects.requireNonNull(schemaRegistry, "schemaRegistry must not be null");
        this.unavailableReason = Objects.requireNonNull(unavailableReason, "unavailableReason must not be null");
    }

    // =========================================================================
    // Data Types
    // =========================================================================

    /**
     * Result of extracting transformation chain from composite xmi:id.
     *
     * @param targetFqn      FQN of the queried element
     * @param targetModelType model type of the queried element
     * @param targetXmiId    raw xmi:id of the queried element
     * @param hops           transformation chain from ESM (first) to target (last)
     */
    public record ChainResult(
        String sourceFqn,
        String sourceModelType,
        String sourceXmiId,
        String targetFqn,
        String targetModelType,
        String targetXmiId,
        List<TraceHop> hops
    ) {}

    /**
     * Single hop in the transformation chain.
     *
     * @param modelType model type (esm, psm, asm, rdbms, ui)
     * @param xmiId     raw xmi:id (composite or simple)
     * @param fqn       resolved FQN in that model's native format (null if not resolvable)
     * @param rule      transformation rule that produced this element (null for ESM source)
     */
    public record TraceHop(
        String modelType,
        String xmiId,
        String fqn,
        String rule
    ) {}

    /**
     * Result of forward tracing from a source element to derived models.
     *
     * @param sourceFqn       FQN of the source element
     * @param sourceXmiId     xmi:id of the source element
     * @param sourceModelType the model type of the source element (esm, psm, asm)
     * @param targetModelType the target model that was searched
     * @param derivedElements list of elements derived from the source
     */
    public record ForwardTraceResult(
        String sourceFqn,
        String sourceXmiId,
        String sourceModelType,
        String targetModelType,
        List<DerivedElement> derivedElements
    ) {}

    /**
     * An element derived from a source element.
     *
     * @param fqn       FQN in the target model's native format
     * @param xmiId     composite xmi:id
     * @param type      EClass type name (e.g., RdbmsTable, RdbmsField)
     * @param rule      the final transformation rule that created this element
     */
    public record DerivedElement(
        String fqn,
        String xmiId,
        String type,
        String rule
    ) {}

    /**
     * Context wrapper for a trace element that includes the EObject and model type.
     * Used by the element data fetcher in TraceHop and DerivedElement.
     *
     * @param eObject   the resolved EMF object
     * @param modelType the model type (esm, psm, asm, rdbms, ui)
     * @param schema    the model schema for FQN resolution
     */
    public record TraceElementContext(
        EObject eObject,
        String modelType,
        GenericModelSchema schema
    ) {
        /**
         * Gets the FQN of the wrapped EObject.
         */
        public String getFqn() {
            return schema.getFqn(eObject).orElse(null);
        }

        /**
         * Gets the EClass type name.
         */
        public String getType() {
            return eObject.eClass().getName();
        }
    }

    // =========================================================================
    // GraphQL Schema Building
    // =========================================================================

    /**
     * Builds the GraphQL query type for transformation tracing.
     * <p>
     * Creates a "trace" namespace with queries for tracing elements between models:
     * <ul>
     *   <li>{@code backward} - Trace from derived element back to source</li>
     *   <li>{@code forward} - Trace from source element to all derived elements</li>
     * </ul>
     * <p>
     * Call this from CrossModelSchema to integrate tracing into the unified schema.
     *
     * @param codeRegistry the code registry builder to register data fetchers
     * @return the TraceQuery GraphQL object type
     */
    public GraphQLObjectType buildTraceQueryType(
        GraphQLCodeRegistry.Builder codeRegistry
    ) {
        GraphQLObjectType traceHopType = buildTraceHopType(codeRegistry);
        GraphQLObjectType chainResultType = buildChainResultType(traceHopType);
        GraphQLObjectType derivedElementType = buildDerivedElementType(codeRegistry);
        GraphQLObjectType forwardTraceResultType = buildForwardTraceResultType(
            derivedElementType
        );

        GraphQLObjectType.Builder builder = newObject()
            .name("TraceQuery")
            .description(
                "Cross-model transformation tracing via XMI ID parsing"
            );

        // backward(fqn, sourceModel, targetModel) -> ChainResult (backward trace)
        builder.field(
            newFieldDefinition()
                .name("backward")
                .description(
                    "Trace from derived element back to source through transformation chain"
                )
                .type(chainResultType)
                .argument(
                    GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("FQN of the element to trace back from")
                        .build()
                )
                .argument(
                    GraphQLArgument.newArgument()
                        .name("sourceModel")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("Model type where the element exists (e.g., rdbms, asm)")
                        .build()
                )
                .argument(
                    GraphQLArgument.newArgument()
                        .name("targetModel")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("Target model to trace back to (e.g., esm, psm)")
                        .build()
                )
                .build()
        );

        codeRegistry.dataFetcher(
            coordinates("TraceQuery", "backward"),
            (DataFetcher<DataFetcherResult<ChainResult>>) env -> traced(env, () -> getBackwardTrace(
                env.getArgument("fqn"), env.getArgument("sourceModel"), env.getArgument("targetModel")))
        );

        // forward(fqn, sourceModel, targetModel) -> ForwardTraceResult (forward trace)
        builder.field(
            newFieldDefinition()
                .name("forward")
                .description(
                    "Find all elements derived from a source element in any model"
                )
                .type(forwardTraceResultType)
                .argument(
                    GraphQLArgument.newArgument()
                        .name("fqn")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description(
                            "FQN of the source element in its native format"
                        )
                        .build()
                )
                .argument(
                    GraphQLArgument.newArgument()
                        .name("sourceModel")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("Source model type (esm, psm, asm)")
                        .build()
                )
                .argument(
                    GraphQLArgument.newArgument()
                        .name("targetModel")
                        .type(GraphQLNonNull.nonNull(GraphQLString))
                        .description(
                            "Target model to search (psm, asm, rdbms, ui)"
                        )
                        .build()
                )
                .argument(
                    GraphQLArgument.newArgument()
                        .name("includeInternal")
                        .type(GraphQLBoolean)
                        .defaultValueProgrammatic(false)
                        .description("Also return bookkeeping elements (EAnnotation, map entries, Cardinality)")
                        .build()
                )
                .build()
        );

        codeRegistry.dataFetcher(
            coordinates("TraceQuery", "forward"),
            (DataFetcher<DataFetcherResult<ForwardTraceResult>>) env -> traced(env, () -> getForwardTraceFromModel(
                env.getArgument("fqn"), env.getArgument("sourceModel"), env.getArgument("targetModel"),
                Boolean.TRUE.equals(env.getArgument("includeInternal"))))
        );

        return builder.build();
    }

    private GraphQLObjectType buildTraceHopType(GraphQLCodeRegistry.Builder codeRegistry) {
        String typeName = "TraceHop";

        GraphQLObjectType type = newObject()
            .name(typeName)
            .description("Single step in the transformation chain")
            .field(
                newFieldDefinition()
                    .name("modelType")
                    .type(GraphQLString)
                    .description("Model type (esm, psm, asm, rdbms, ui)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("xmiId")
                    .type(GraphQLString)
                    .description("Raw xmi:id (composite or simple)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("fqn")
                    .type(GraphQLString)
                    .description(
                        "Resolved FQN in that model's native format (if resolvable)"
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("rule")
                    .type(GraphQLString)
                    .description(
                        "Transformation rule that produced this element"
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("element")
                    .type(GraphQLTypeReference.typeRef("TraceElement"))
                    .description(
                        "The resolved model element with basic info (fqn, _type, modelType)"
                    )
                    .build()
            )
            .build();

        // Register data fetcher for element field
        codeRegistry.dataFetcher(
            coordinates(typeName, "element"),
            (DataFetcher<TraceElementContext>) env -> {
                TraceHop hop = env.getSource();
                return resolveTraceElement(hop.modelType(), hop.xmiId());
            }
        );

        return type;
    }

    private GraphQLObjectType buildChainResultType(
        GraphQLObjectType traceHopType
    ) {
        String[][] fields = {
            {"sourceFqn", "FQN of the queried (derived) element"},
            {"sourceModelType", "Model of the queried element"},
            {"sourceXmiId", "Composite xmi:id of the queried element"},
            {"targetFqn", "FQN of the origin element in targetModel"},
            {"targetModelType", "The model traced back to"},
            {"targetXmiId", "xmi:id of the origin element in targetModel"},
        };
        GraphQLObjectType.Builder type = newObject()
            .name("ChainResult")
            .description("Backward trace: the queried element's origin in targetModel and the hops in between");
        for (String[] f : fields) {
            type.field(newFieldDefinition().name(f[0]).type(GraphQLString).description(f[1]).build());
        }
        return type
            .field(
                newFieldDefinition()
                    .name("hops")
                    .type(GraphQLList.list(traceHopType))
                    .description("Chain from targetModel (first) to the queried element (last)")
                    .build()
            )
            .build();
    }

    private GraphQLObjectType buildDerivedElementType(GraphQLCodeRegistry.Builder codeRegistry) {
        String typeName = "DerivedElement";

        GraphQLObjectType type = newObject()
            .name(typeName)
            .description("An element derived from a source element")
            .field(
                newFieldDefinition()
                    .name("fqn")
                    .type(GraphQLString)
                    .description("FQN in the target model's native format")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("xmiId")
                    .type(GraphQLString)
                    .description("Composite xmi:id")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("type")
                    .type(GraphQLString)
                    .description(
                        "EClass type name (e.g., RdbmsTable, RdbmsField)"
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("rule")
                    .type(GraphQLString)
                    .description(
                        "The final transformation rule that created this element"
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("element")
                    .type(GraphQLTypeReference.typeRef("TraceElement"))
                    .description(
                        "The resolved model element with basic info (fqn, _type, modelType)"
                    )
                    .build()
            )
            .build();

        // Register data fetcher for element field
        codeRegistry.dataFetcher(
            coordinates(typeName, "element"),
            (DataFetcher<TraceElementContext>) env -> {
                DerivedElement derived = env.getSource();
                // Extract the model type from the derived element's composite xmi:id
                List<XmiIdTracer.TraceHop> hops = XmiIdTracer.parseCompositeId(derived.xmiId());
                if (hops.isEmpty()) {
                    return null;
                }
                String modelType = hops.get(hops.size() - 1).getModelType();
                return resolveTraceElement(modelType, derived.xmiId());
            }
        );

        return type;
    }

    private GraphQLObjectType buildForwardTraceResultType(
        GraphQLObjectType derivedElementType
    ) {
        return newObject()
            .name("ForwardTraceResult")
            .description(
                "Result of forward tracing from a source element to derived models"
            )
            .field(
                newFieldDefinition()
                    .name("sourceFqn")
                    .type(GraphQLString)
                    .description("FQN of the source element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("sourceXmiId")
                    .type(GraphQLString)
                    .description("xmi:id of the source element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("sourceModelType")
                    .type(GraphQLString)
                    .description(
                        "Model type of the source element (esm, psm, asm)"
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("targetModelType")
                    .type(GraphQLString)
                    .description("The target model that was searched")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("derivedElements")
                    .type(GraphQLList.list(derivedElementType))
                    .description("List of elements derived from the source")
                    .build()
            )
            .build();
    }

    // =========================================================================
    // Model access: load on demand, explain what is missing
    // =========================================================================

    /** The bound schema of {@code model}, loading it first; fails with the reason it is unavailable. */
    private GenericModelSchema available(String model) {
        schemaRegistry.ensureLoaded(model);
        Optional<GenericModelSchema> schema = schemaRegistry.get(model);
        if (schema.isEmpty() || !schema.get().isBound() || schema.get().getResource() == null) {
            throw new TraceRules.TraceException("model '" + model + "' is not available: "
                + unavailableReason.apply(model));
        }
        return schema.get();
    }

    /**
     * Resolves an FQN, or a unique short name, in {@code model}. Unknown names list close matches;
     * ambiguous short names list every match.
     */
    private EObject element(GenericModelSchema schema, String model, String fqn) {
        Optional<EObject> exact = schema.resolve(fqn);
        if (exact.isPresent()) {
            return exact.get();
        }
        String wanted = TraceRules.simpleName(fqn);
        List<EObject> same = new ArrayList<>();
        List<String> near = new ArrayList<>();
        var it = schema.getResource().getAllContents();
        while (it.hasNext()) {
            EObject e = it.next();
            String name = schema.getFqn(e).orElse(null);
            if (name == null || name.contains(".model#") || TraceRules.internal(e.eClass().getName())) {
                continue;
            }
            String simple = TraceRules.simpleName(name);
            if (simple.equals(wanted)) {
                same.add(e);
            } else if (near.size() < 5 && simple.equalsIgnoreCase(wanted)) {
                near.add(name);
            }
        }
        if (same.size() == 1) {
            return same.get(0);
        }
        if (same.size() > 1) {
            List<String> names = same.stream().map(e -> schema.getFqn(e).orElse("?"))
                .sorted(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder())).toList();
            throw new TraceRules.TraceException("'" + fqn + "' is ambiguous in " + model + "; use one of: "
                + String.join(", ", names.subList(0, Math.min(10, names.size())))
                + (names.size() > 10 ? " (+" + (names.size() - 10) + " more)" : ""));
        }
        throw new TraceRules.TraceException("'" + fqn + "' not found in " + model
            + (near.isEmpty() ? "" : "; did you mean: " + String.join(", ", near))
            + " (" + model + " FQN style: " + FQN_STYLE.get(model) + ")");
    }

    private static final Map<String, String> FQN_STYLE = Map.of(
        "esm", "demo::entities::Customer.email",
        "psm", "demo::entities::Customer.email",
        "asm", "demo.entities.Customer#email",
        "rdbms", "demo.entities.Customer#demo.entities.Customer#email",
        "ui", "demo::Application::...");

    private static String xmiId(EObject e) {
        return e.eResource().getURIFragment(e);
    }

    // =========================================================================
    // Backward Tracing (Derived Model -> Source Model)
    // =========================================================================

    /**
     * Traces a derived element back to {@code targetModel} by parsing its composite xmi:id. The
     * chain runs from the target model (first) to the queried element (last); every hop's model
     * is loaded so each hop has an FQN.
     */
    private ChainResult getBackwardTrace(String fqn, String sourceModel, String targetModel) {
        String source = TraceRules.model(sourceModel);
        String target = TraceRules.model(targetModel);
        TraceRules.checkBackward(source, target);
        GenericModelSchema schema = available(source);
        EObject start = element(schema, source, fqn);
        String startFqn = schema.getFqn(start).orElse(fqn);
        String startId = xmiId(start);

        List<String> wanted = TraceRules.hopModels(source, target);
        wanted.forEach(this::available);
        List<TraceHop> hops = new ArrayList<>();
        for (XmiIdTracer.TraceHop parsed : XmiIdTracer.parseCompositeId(startId)) {
            if (wanted.contains(parsed.getModelType())) {
                hops.add(new TraceHop(parsed.getModelType(), parsed.getXmiId(), resolveHopFqn(parsed), parsed.getRule()));
            }
        }
        if (hops.isEmpty() || !hops.get(0).modelType().equals(target)) {
            throw new TraceRules.TraceException("'" + startFqn + "' in " + source + " has no " + target
                + " origin (xmi:id " + startId + "); it was created by the transformation itself");
        }
        TraceHop first = hops.get(0);
        return new ChainResult(startFqn, source, startId, first.fqn(), target, first.xmiId(), hops);
    }

    /**
     * Resolves the FQN for a trace hop via EMF's ID index ({@code Resource.getEObject}).
     *
     * @param hop the trace hop containing model type and xmi:id
     * @return the resolved FQN, or null if not resolvable
     */
    private String resolveHopFqn(XmiIdTracer.TraceHop hop) {
        Optional<GenericModelSchema> hopSchema = schemaRegistry.get(hop.getModelType());
        if (hopSchema.isEmpty() || !hopSchema.get().isBound() || hopSchema.get().getResource() == null) {
            return null;
        }
        EObject hopElement = hopSchema.get().getResource().getEObject(hop.getXmiId());
        return hopElement == null ? null : hopSchema.get().getFqn(hopElement).orElse(null);
    }

    // =========================================================================
    // Forward Tracing (Any Model -> Derived Models)
    // =========================================================================

    /**
     * Finds every element of {@code targetModel} whose composite xmi:id contains the source
     * element's xmi:id. Bookkeeping elements (annotations, map entries, cardinality holders) are
     * skipped unless {@code includeInternal}.
     *
     * <pre>{@code
     * forward(fqn: "demo::entities::Country", sourceModel: "esm", targetModel: "rdbms")
     * // table, id/type/version fields, value fields, foreign keys derived from Country
     * }</pre>
     */
    private ForwardTraceResult getForwardTraceFromModel(
        String fqn,
        String sourceModel,
        String targetModel,
        boolean includeInternal
    ) {
        String source = TraceRules.model(sourceModel);
        String target = TraceRules.model(targetModel);
        TraceRules.checkForward(source, target);
        GenericModelSchema sourceSchema = available(source);
        EObject sourceElement = element(sourceSchema, source, fqn);
        String sourceFqn = sourceSchema.getFqn(sourceElement).orElse(fqn);
        String sourceXmiId = xmiId(sourceElement);
        GenericModelSchema targetSchema = available(target);
        org.eclipse.emf.ecore.resource.Resource targetResource = targetSchema.getResource();

        List<DerivedElement> derivedElements = new ArrayList<>();
        var iterator = targetResource.getAllContents();
        while (iterator.hasNext()) {
            EObject element = iterator.next();
            String xmiId = targetResource.getURIFragment(element);
            if (xmiId == null || xmiId.isEmpty()
                || !sourceXmiId.equals(XmiIdTracer.extractIdForModel(xmiId, source))) {
                continue;
            }
            String type = element.eClass().getName();
            if (!includeInternal && TraceRules.internal(type)) {
                continue;
            }
            String targetFqn = targetSchema.getFqn(element).orElse(null);
            // Elements without a real FQN (URI fallbacks) are not addressable
            if (targetFqn == null || targetFqn.contains(".model#") || targetFqn.startsWith("file:")) {
                continue;
            }
            List<XmiIdTracer.TraceHop> hops = XmiIdTracer.parseCompositeId(xmiId);
            String rule = hops.isEmpty() ? null : hops.get(hops.size() - 1).getRule();
            derivedElements.add(new DerivedElement(targetFqn, xmiId, type, rule));
        }
        return new ForwardTraceResult(sourceFqn, sourceXmiId, source, target, derivedElements);
    }

    /** Runs a trace fetcher; argument and availability problems become GraphQL errors. */
    private static <T> DataFetcherResult<T> traced(DataFetchingEnvironment env, java.util.function.Supplier<T> fetch) {
        try {
            return DataFetcherResult.<T>newResult().data(fetch.get()).build();
        } catch (TraceRules.TraceException e) {
            return DataFetcherResult.<T>newResult()
                .error(graphql.GraphqlErrorBuilder.newError(env).message(e.getMessage()).build())
                .build();
        }
    }

    // =========================================================================
    // Element Resolution (for trace element field)
    // =========================================================================

    /**
     * Resolves a trace element from its model type and xmi:id.
     *
     * @param modelType the model type (esm, psm, asm, rdbms, ui)
     * @param xmiId     the xmi:id (simple or composite)
     * @return TraceElementContext if resolved, null otherwise
     */
    private TraceElementContext resolveTraceElement(String modelType, String xmiId) {
        if (modelType == null || xmiId == null) {
            return null;
        }

        String normalizedModelType = modelType.toLowerCase(Locale.ROOT);
        Optional<GenericModelSchema> schemaOpt = schemaRegistry.get(normalizedModelType);
        if (schemaOpt.isEmpty() || !schemaOpt.get().isBound()) {
            LOG.debug("Model {} not available for element resolution", modelType);
            return null;
        }

        GenericModelSchema schema = schemaOpt.get();
        org.eclipse.emf.ecore.resource.Resource resource = schema.getResource();
        if (resource == null) {
            LOG.debug("No resource available for model {}", modelType);
            return null;
        }

        // EMF's getEObject uses internal ID index - O(1) lookup
        EObject element = resource.getEObject(xmiId);
        if (element == null) {
            LOG.debug("Could not find element with xmi:id {} in model {}", xmiId, modelType);
            return null;
        }

        return new TraceElementContext(element, normalizedModelType, schema);
    }

    /**
     * Builds the TraceElement object type for use with trace element fields.
     * <p>
     * This type provides basic element info (fqn, type, modelType) from traced elements.
     * For full model-specific fields, use the model queries directly with the FQN.
     *
     * @param codeRegistry the code registry builder to register data fetchers
     * @return the TraceElement object type
     */
    public GraphQLObjectType buildTraceElementType(
        GraphQLCodeRegistry.Builder codeRegistry
    ) {
        String typeName = "TraceElement";

        GraphQLObjectType type = newObject()
            .name(typeName)
            .description("A traced model element with basic info")
            .field(
                newFieldDefinition()
                    .name("fqn")
                    .type(GraphQLString)
                    .description("Fully qualified name")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("_type")
                    .type(GraphQLString)
                    .description("Element type name (EClass)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("modelType")
                    .type(GraphQLString)
                    .description("Model type (esm, psm, asm, rdbms, ui)")
                    .build()
            )
            .build();

        // Register data fetchers
        codeRegistry.dataFetcher(
            coordinates(typeName, "fqn"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof TraceElementContext ctx) {
                    return ctx.getFqn();
                }
                return null;
            }
        );
        codeRegistry.dataFetcher(
            coordinates(typeName, "_type"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof TraceElementContext ctx) {
                    return ctx.getType();
                }
                return null;
            }
        );
        codeRegistry.dataFetcher(
            coordinates(typeName, "modelType"),
            (DataFetcher<String>) env -> {
                Object source = env.getSource();
                if (source instanceof TraceElementContext ctx) {
                    return ctx.modelType();
                }
                return null;
            }
        );

        return type;
    }
}
