package hu.blackbelt.judo.cli.graphql;

import static graphql.Scalars.*;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLObjectType.newObject;

// GraphQL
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

    // =========================================================================
    // Constructor
    // =========================================================================

    /**
     * Creates a new ModelTransformationTracer.
     *
     * @param schemaRegistry the registry for accessing model schemas
     */
    public ModelTransformationTracer(ModelSchemaRegistry schemaRegistry) {
        this.schemaRegistry = Objects.requireNonNull(
            schemaRegistry,
            "schemaRegistry must not be null"
        );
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
            (DataFetcher<ChainResult>) env -> {
                String fqn = env.getArgument("fqn");
                String sourceModel = env.getArgument("sourceModel");
                String targetModel = env.getArgument("targetModel");
                return getBackwardTrace(fqn, sourceModel, targetModel);
            }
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
                .build()
        );

        codeRegistry.dataFetcher(
            coordinates("TraceQuery", "forward"),
            (DataFetcher<ForwardTraceResult>) env -> {
                String fqn = env.getArgument("fqn");
                String sourceModel = env.getArgument("sourceModel");
                String targetModel = env.getArgument("targetModel");
                return getForwardTraceFromModel(fqn, sourceModel, targetModel);
            }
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
        return newObject()
            .name("ChainResult")
            .description("Transformation chain extracted from composite xmi:id")
            .field(
                newFieldDefinition()
                    .name("targetFqn")
                    .type(GraphQLString)
                    .description("FQN of the queried element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("targetModelType")
                    .type(GraphQLString)
                    .description("Model type of the queried element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("targetXmiId")
                    .type(GraphQLString)
                    .description("Raw xmi:id of the queried element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("hops")
                    .type(GraphQLList.list(traceHopType))
                    .description(
                        "Transformation chain from ESM (first) to target (last)"
                    )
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
    // Transformation Chain Extraction
    // =========================================================================

    /**
     * Extracts the transformation chain from an element's composite xmi:id.
     * <p>
     * This method parses the composite xmi:id string to extract the transformation
     * chain without loading trace files or traversing ResourceSets.
     * </p>
     *
     * <h3>Example</h3>
     * <pre>{@code
     * // Query: chain(fqn: "rackinspect.entities.Country", modelType: "rdbms")
     * // Returns:
     * {
     *   "targetFqn": "rackinspect.entities.Country",
     *   "targetModelType": "rdbms",
     *   "targetXmiId": "(asm/(psm/(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType)/EntityClass)/Table",
     *   "hops": [
     *     { "modelType": "esm", "xmiId": "_8PafIHHSEe-ioL1NC0oO1A", "fqn": null, "rule": null },
     *     { "modelType": "psm", "xmiId": "(esm/_8PafIHHSEe-ioL1NC0oO1A)/EntityType", "fqn": null, "rule": "EntityType" },
     *     { "modelType": "asm", "xmiId": "(psm/...)/EntityClass", "fqn": null, "rule": "EntityClass" },
     *     { "modelType": "rdbms", "xmiId": "(asm/...)/Table", "fqn": "rackinspect.entities.Country", "rule": "Table" }
     *   ]
     * }
     * }</pre>
     *
     * @param fqn       the FQN to trace
     * @param modelType the model type (esm, psm, asm, rdbms, ui)
     * @return ChainResult with full transformation chain, or null if element not found
     */
    private ChainResult getTransformationChain(String fqn, String modelType) {
        String normalizedModelType = modelType.toLowerCase(Locale.ROOT);

        // 1. Resolve the FQN to get the EObject
        Optional<GenericModelSchema> schema = schemaRegistry.get(
            normalizedModelType
        );
        if (schema.isEmpty() || !schema.get().isBound()) {
            LOG.debug("Model {} not available", modelType);
            return null;
        }

        Optional<EObject> element = schema.get().resolve(fqn);
        if (element.isEmpty()) {
            LOG.debug("Could not resolve FQN {} in model {}", fqn, modelType);
            return null;
        }

        // 2. Get the xmi:id from the EObject
        String xmiId = element.get().eResource().getURIFragment(element.get());
        if (xmiId == null || xmiId.isEmpty()) {
            LOG.debug("Could not get xmi:id for element");
            return null;
        }

        // 3. Parse the composite xmi:id to extract the chain
        List<XmiIdTracer.TraceHop> parsedHops = XmiIdTracer.parseCompositeId(
            xmiId
        );
        if (parsedHops.isEmpty()) {
            LOG.debug("Could not parse xmi:id: {}", xmiId);
            return null;
        }

        // 4. Convert parsed hops to GraphQL TraceHop objects
        // Resolve FQN for each hop using EMF's Resource.getEObject() which uses an internal
        // ID index for O(1) lookup - no iteration required
        List<TraceHop> hops = new ArrayList<>();
        for (XmiIdTracer.TraceHop parsedHop : parsedHops) {
            String hopFqn = resolveHopFqn(parsedHop);

            hops.add(
                new TraceHop(
                    parsedHop.getModelType(),
                    parsedHop.getXmiId(),
                    hopFqn,
                    parsedHop.getRule()
                )
            );
        }

        return new ChainResult(fqn, normalizedModelType, xmiId, hops);
    }

    /**
     * Resolves the FQN for a trace hop by looking up the EObject in the appropriate model.
     * <p>
     * Uses EMF's Resource.getEObject() which maintains an internal ID-to-EObject index,
     * providing O(1) lookup without iterating through all elements.
     *
     * @param hop the trace hop containing model type and xmi:id
     * @return the resolved FQN, or null if not resolvable
     */
    private String resolveHopFqn(XmiIdTracer.TraceHop hop) {
        Optional<GenericModelSchema> hopSchema = schemaRegistry.get(
            hop.getModelType()
        );
        if (hopSchema.isEmpty() || !hopSchema.get().isBound()) {
            LOG.debug(
                "Model {} not available for hop resolution",
                hop.getModelType()
            );
            return null;
        }

        org.eclipse.emf.ecore.resource.Resource resource = hopSchema
            .get()
            .getResource();
        if (resource == null) {
            LOG.debug("No resource available for model {}", hop.getModelType());
            return null;
        }

        // EMF's getEObject uses internal ID index - O(1) lookup
        EObject hopElement = resource.getEObject(hop.getXmiId());
        if (hopElement == null) {
            LOG.debug(
                "Could not find element with xmi:id {} in model {}",
                hop.getXmiId(),
                hop.getModelType()
            );
            return null;
        }

        return hopSchema.get().getFqn(hopElement).orElse(null);
    }

    // =========================================================================
    // Forward Tracing (Any Model -> Derived Models)
    // =========================================================================

    /**
     * Finds all elements in a target model that were derived from a given source element.
     * <p>
     * This method iterates through all elements in the target model and checks if their
     * composite xmi:id contains the source element's xmi:id. This is useful for
     * finding all generated artifacts (tables, fields, UI components) from a source
     * entity or member in any model (ESM, PSM, or ASM).
     *
     * <h3>Examples</h3>
     * <pre>{@code
     * // Query: forward(fqn: "rackinspect::entities::Country", sourceModel: "esm", targetModel: "rdbms")
     * // Returns all RDBMS elements (tables, fields, join tables) derived from ESM Country entity
     *
     * // Query: forward(fqn: "rackinspect::entities::Country", sourceModel: "psm", targetModel: "rdbms")
     * // Returns all RDBMS elements derived from PSM Country entity
     *
     * // Query: forward(fqn: "rackinspect.entities.Country", sourceModel: "asm", targetModel: "rdbms")
     * // Returns all RDBMS elements derived from ASM Country class
     * }</pre>
     *
     * @param fqn         the FQN of the source element in its native format
     * @param sourceModel the source model type (esm, psm, asm)
     * @param targetModel the target model to search (psm, asm, rdbms, ui)
     * @return ForwardTraceResult with all derived elements, or null if source not found
     */
    private ForwardTraceResult getForwardTraceFromModel(
        String fqn,
        String sourceModel,
        String targetModel
    ) {
        String normalizedSource = sourceModel.toLowerCase(Locale.ROOT);
        String normalizedTarget = targetModel.toLowerCase(Locale.ROOT);

        // 1. Resolve the source FQN to get the source element's xmi:id
        Optional<GenericModelSchema> sourceSchema = schemaRegistry.get(
            normalizedSource
        );
        if (sourceSchema.isEmpty() || !sourceSchema.get().isBound()) {
            LOG.debug("Source model {} not available", sourceModel);
            return null;
        }

        Optional<EObject> sourceElement = sourceSchema.get().resolve(fqn);
        if (sourceElement.isEmpty()) {
            LOG.debug(
                "Could not resolve FQN {} in source model {}",
                fqn,
                sourceModel
            );
            return null;
        }

        String sourceXmiId = sourceElement
            .get()
            .eResource()
            .getURIFragment(sourceElement.get());
        if (sourceXmiId == null || sourceXmiId.isEmpty()) {
            LOG.debug("Could not get xmi:id for source element");
            return null;
        }

        // 2. Get the target model's resource
        Optional<GenericModelSchema> targetSchema = schemaRegistry.get(
            normalizedTarget
        );
        if (targetSchema.isEmpty() || !targetSchema.get().isBound()) {
            LOG.debug("Target model {} not available", targetModel);
            return null;
        }

        org.eclipse.emf.ecore.resource.Resource targetResource = targetSchema
            .get()
            .getResource();
        if (targetResource == null) {
            LOG.debug("No resource available for target model {}", targetModel);
            return null;
        }

        // 3. Iterate through all elements in target model and find those derived from source
        List<DerivedElement> derivedElements = new ArrayList<>();

        // Use TreeIterator to iterate all contents
        var iterator = targetResource.getAllContents();
        while (iterator.hasNext()) {
            EObject element = iterator.next();
            String xmiId = targetResource.getURIFragment(element);

            if (xmiId == null || xmiId.isEmpty()) {
                continue;
            }

            // Extract the intermediate model's ID from the composite xmi:id
            String extractedId = XmiIdTracer.extractIdForModel(
                xmiId,
                normalizedSource
            );
            if (extractedId != null && extractedId.equals(sourceXmiId)) {
                // This element is derived from our source
                String targetFqn = targetSchema
                    .get()
                    .getFqn(element)
                    .orElse(null);

                // Skip elements without proper FQN (those that fall back to URI contain # or file paths)
                // These are internal elements not meant to be queried directly
                if (
                    targetFqn == null ||
                    targetFqn.contains(".model#") ||
                    targetFqn.startsWith("file:")
                ) {
                    continue;
                }

                String type = element.eClass().getName();

                // Extract the final transformation rule from the composite ID
                List<XmiIdTracer.TraceHop> hops = XmiIdTracer.parseCompositeId(
                    xmiId
                );
                String rule = hops.isEmpty()
                    ? null
                    : hops.get(hops.size() - 1).getRule();

                derivedElements.add(
                    new DerivedElement(targetFqn, xmiId, type, rule)
                );
            }
        }

        return new ForwardTraceResult(
            fqn,
            sourceXmiId,
            normalizedSource,
            normalizedTarget,
            derivedElements
        );
    }

    // =========================================================================
    // Backward Tracing (Derived Model -> Source Model)
    // =========================================================================

    /**
     * Traces from a derived element back to its source through the transformation chain.
     * <p>
     * This is similar to getTransformationChain but with more explicit source/target semantics
     * that match the forward trace API.
     *
     * @param fqn         FQN of the element to trace back from
     * @param sourceModel model type where the element exists (e.g., rdbms)
     * @param targetModel target model to trace back to (e.g., esm)
     * @return ChainResult with the transformation chain, or null if not found
     */
    private ChainResult getBackwardTrace(String fqn, String sourceModel, String targetModel) {
        // The backward trace is essentially the same as getTransformationChain,
        // we just filter/order the results based on targetModel
        return getTransformationChain(fqn, sourceModel);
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
