package hu.blackbelt.judo.cli.graphql;

import static graphql.Scalars.*;
import static graphql.schema.FieldCoordinates.coordinates;
import static graphql.schema.GraphQLArgument.newArgument;
import static graphql.schema.GraphQLFieldDefinition.newFieldDefinition;
import static graphql.schema.GraphQLInputObjectField.newInputObjectField;
import static graphql.schema.GraphQLInputObjectType.newInputObject;
import static graphql.schema.GraphQLObjectType.newObject;

import com.fasterxml.jackson.databind.ObjectMapper;
import graphql.schema.*;
import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.api.CliValidationException;
import hu.blackbelt.judo.cli.mutation.EsmMutator;
import hu.blackbelt.judo.cli.mutation.ValidSets;
import hu.blackbelt.judo.cli.util.DerivedAttributes;
import hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.*;
import org.eclipse.emf.ecore.resource.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GraphQL mutations for ESM (Entity Schema Model) CRUD operations.
 * <p>
 * This class provides create, update, and delete mutations that operate
 * exclusively on the ESM model. Other models (PSM, ASM, RDBMS, UI) are
 * read-only derived artifacts and cannot be modified through these mutations.
 * <p>
 * <b>Unified Schema Design (Decision 26)</b>: This class uses the unified
 * {@link GenericModelSchema} class which combines FQN resolution and validation
 * in a single class.
 * <p>
 * All mutations use FQN-based addressing - users never interact with
 * xmi:id or XML internals.
 *
 * <h2>Supported Mutations</h2>
 * <ul>
 *   <li>{@code create(type, input)} - Create a new ESM element</li>
 *   <li>{@code update(fqn, input)} - Update an existing ESM element by FQN</li>
 *   <li>{@code delete(fqn)} - Delete an ESM element by FQN</li>
 * </ul>
 *
 * <h2>Example Usage</h2>
 * <pre>{@code
 * // Create
 * mutation { create(type: "EntityType", input: {name: "Person", namespace: "demo::types"}) { fqn } }
 *
 * // Update
 * mutation { update(fqn: "demo::types::Person", input: {name: "User"}) { fqn } }
 *
 * // Delete
 * mutation { delete(fqn: "demo::types::Person") { success message } }
 * }</pre>
 */
public class EsmMutations {

    private static final Logger LOG = LoggerFactory.getLogger(
        EsmMutations.class
    );

    private final GenericModelSchema esmSchema;
    private final ObjectMapper objectMapper;
    private final Supplier<Logger> validationLoggerSupplier;
    private final EsmMutator mutator;

    /**
     * Maps slot names (camelCase type names) to their corresponding EClass.
     * Populated during schema building and used for create mutation resolution.
     */
    private final Map<String, EClass> slotNameToEClass = new HashMap<>();

    /**
     * Same as {@link #slotNameToEClass} but for {@code EsmUpdateInput}. Both
     * maps are populated from the same set of concrete EClasses, but
     * separating them avoids any ambiguity if a future schema decision
     * changes the slot set for one but not the other.
     */
    private final Map<String, EClass> updateSlotNameToEClass = new HashMap<>();

    /**
     * Creates a new EsmMutations handler.
     *
     * @param esmSchema the GenericModelSchema for ESM model
     */
    public EsmMutations(GenericModelSchema esmSchema) {
        this(esmSchema, () -> LoggerFactory.getLogger("ESM.Validation"));
    }

    /**
     * Creates a new EsmMutations handler with a custom validation logger supplier.
     *
     * @param esmSchema                the GenericModelSchema for ESM model
     * @param validationLoggerSupplier supplier for the validation logger
     */
    public EsmMutations(
        GenericModelSchema esmSchema,
        Supplier<Logger> validationLoggerSupplier
    ) {
        this.esmSchema = Objects.requireNonNull(
            esmSchema,
            "esmSchema must not be null"
        );
        this.objectMapper = new ObjectMapper();
        this.mutator = new EsmMutator(esmSchema::getFqn);
        this.validationLoggerSupplier =
            validationLoggerSupplier != null
                ? validationLoggerSupplier
                : () -> LoggerFactory.getLogger("ESM.Validation");
    }

    /**
     * Builds the GraphQL mutation type for ESM operations.
     * <p>
     * Uses the Input Container Pattern (OneOf) for type-safe creation:
     * <ul>
     *   <li>{@code create(input: EsmCreateInput!)} - Create using typed input slots</li>
     *   <li>{@code update(fqn: String!, input: JSON!)} - Update by FQN</li>
     *   <li>{@code delete(fqn: String!, force: Boolean)} - Delete by FQN</li>
     * </ul>
     * <p>
     * The EsmCreateInput type has a slot for each concrete ESM type (60+ types).
     * Exactly ONE slot must be provided (OneOf validation).
     *
     * @param codeRegistryBuilder the code registry builder to register data fetchers
     * @return the mutation type
     */
    public GraphQLObjectType buildMutationType(
        GraphQLCodeRegistry.Builder codeRegistryBuilder
    ) {
        // Reference the JSON scalar already defined in CrossModelSchema
        GraphQLTypeReference jsonType = GraphQLTypeReference.typeRef("JSON");

        // Error code enum for structured error handling
        GraphQLEnumType errorCodeEnum = GraphQLEnumType.newEnum()
            .name("ErrorCode")
            .description("Error codes for mutation failures")
            .value("NOT_FOUND", "NOT_FOUND", "Element not found")
            .value(
                "VALIDATION_FAILED",
                "VALIDATION_FAILED",
                "Validation failed"
            )
            .value("DUPLICATE_NAME", "DUPLICATE_NAME", "Duplicate name")
            .value(
                "REFERENCE_VIOLATION",
                "REFERENCE_VIOLATION",
                "Referenced by other elements"
            )
            .value(
                "PERMISSION_DENIED",
                "PERMISSION_DENIED",
                "Permission denied"
            )
            .value("INVALID_INPUT", "INVALID_INPUT", "Invalid input")
            .value(
                "AMBIGUOUS_INPUT",
                "AMBIGUOUS_INPUT",
                "Multiple type slots provided"
            )
            .value("INTERNAL_ERROR", "INTERNAL_ERROR", "Internal error")
            .build();

        // Structured error type
        GraphQLObjectType errorType = newObject()
            .name("MutationError")
            .description("Structured error information")
            .field(
                newFieldDefinition()
                    .name("code")
                    .type(GraphQLNonNull.nonNull(errorCodeEnum))
                    .description("Error code")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("message")
                    .type(GraphQLNonNull.nonNull(GraphQLString))
                    .description("Error message")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("field")
                    .type(GraphQLString)
                    .description("Field that caused the error (if applicable)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("path")
                    .type(GraphQLList.list(GraphQLString))
                    .description("Path to the error location")
                    .build()
            )
            .build();

        // EsmElement type for returning the created/updated element
        GraphQLObjectType esmElementType = newObject()
            .name("EsmElement")
            .description("Generic ESM element with dynamic attributes")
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
                    .name("name")
                    .type(GraphQLString)
                    .description("Element name (if available)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("attributes")
                    .type(jsonType)
                    .description("All attributes as JSON")
                    .build()
            )
            .build();

        // Mutation result type
        GraphQLObjectType mutationResultType = newObject()
            .name("EsmMutationResult")
            .description("Result of an ESM mutation")
            .field(
                newFieldDefinition()
                    .name("success")
                    .type(GraphQLNonNull.nonNull(GraphQLBoolean))
                    .description("Whether the operation succeeded")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("fqn")
                    .type(GraphQLString)
                    .description("FQN of the affected element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("message")
                    .type(GraphQLString)
                    .description("Status or error message")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("type")
                    .type(GraphQLString)
                    .description("Type of the affected element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("errors")
                    .type(GraphQLList.list(errorType))
                    .description("Structured error information (if failed)")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("element")
                    .type(esmElementType)
                    .description("The created or updated element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("index")
                    .type(GraphQLInt)
                    .description(
                        "0-based position of the affected element within its parent's containment list. " +
                        "For elements in single-valued containments this is 0; for the model root or after delete it is null."
                    )
                    .build()
            )
            .build();

        // Delete result type
        GraphQLObjectType deleteResultType = newObject()
            .name("EsmDeleteResult")
            .description("Result of an ESM delete operation")
            .field(
                newFieldDefinition()
                    .name("success")
                    .type(GraphQLNonNull.nonNull(GraphQLBoolean))
                    .description("Whether the operation succeeded")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("message")
                    .type(GraphQLString)
                    .description("Status or error message")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("deletedFqn")
                    .type(GraphQLString)
                    .description("FQN of the deleted element")
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("errors")
                    .type(GraphQLList.list(errorType))
                    .description("Structured error information (if failed)")
                    .build()
            )
            .build();

        // Build EsmCreateInput with slots for ALL concrete ESM types
        GraphQLInputObjectType esmCreateInput = buildEsmCreateInput();
        // EsmUpdateInput mirrors EsmCreateInput but its slots use
        // <Type>UpdateInput shapes (no container/positional fields, no
        // required-attribute markers).
        GraphQLInputObjectType esmUpdateInput = buildEsmUpdateInput();

        GraphQLObjectType.Builder mutationTypeBuilder = newObject()
            .name("Mutation")
            .description("ESM model mutations (create, update, delete)");

        // Create mutation using Input Container Pattern (OneOf)
        mutationTypeBuilder
            .field(
                newFieldDefinition()
                    .name("create")
                    .description(
                        "Create a new ESM element. Provide exactly ONE type slot in the input."
                    )
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("input")
                            .type(GraphQLNonNull.nonNull(esmCreateInput))
                            .description(
                                "Input with exactly ONE type slot populated (e.g., { entityType: { ... } })"
                            )
                            .build()
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("update")
                    .description("Update an existing ESM element by FQN")
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to update")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("input")
                            .type(GraphQLNonNull.nonNull(esmUpdateInput))
                            .description(
                                "Typed input with exactly ONE type slot populated (e.g., { dataField: { label: \"X\" } }). Unknown keys are rejected by GraphQL schema validation."
                            )
                            .build()
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("delete")
                    .description("Delete an ESM element by FQN")
                    .type(deleteResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to delete")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("force")
                            .type(GraphQLBoolean)
                            .defaultValueProgrammatic(false)
                            .description("Deprecated alias of cascade")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("cascade")
                            .type(GraphQLBoolean)
                            .defaultValueProgrammatic(false)
                            .description("Delete even if referenced; inbound references are removed")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("emptyPages")
                            .type(GraphQLBoolean)
                            .defaultValueProgrammatic(false)
                            .description("Designer 'Remove empty pages': drop the empty view/form/table of the "
                                + "transfer object (or of every TO in the package/model); fqn itself is kept")
                            .build()
                    )
                    .build()
            );

        // MoveInput: same three optional positional fields as *CreateInput.
        GraphQLInputObjectType moveInput = newInputObject()
            .name("MoveInput")
            .description(
                "Absolute target position for the move mutation. Provide exactly one of index, before, after."
            )
            .field(
                newInputObjectField()
                    .name("index")
                    .description(
                        "0-based target index in the parent's containment list. Mutually exclusive with before/after."
                    )
                    .type(GraphQLInt)
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("before")
                    .description(
                        "FQN of an existing sibling; the element is moved immediately before it."
                    )
                    .type(GraphQLString)
                    .build()
            )
            .field(
                newInputObjectField()
                    .name("after")
                    .description(
                        "FQN of an existing sibling; the element is moved immediately after it."
                    )
                    .type(GraphQLString)
                    .build()
            )
            .build();

        GraphQLInputObjectType relocateInput = newInputObject()
            .name("RelocateInput")
            .description("Target parent and position for the relocate mutation.")
            .field(newInputObjectField().name("parent").type(GraphQLNonNull.nonNull(GraphQLString))
                .description("FQN (or id:<xmi:id>) of the new parent").build())
            .field(newInputObjectField().name("containment").type(GraphQLString)
                .description("Containment reference of the new parent (if several fit)").build())
            .field(newInputObjectField().name("index").type(GraphQLInt).build())
            .field(newInputObjectField().name("before").type(GraphQLString).build())
            .field(newInputObjectField().name("after").type(GraphQLString).build())
            .build();

        mutationTypeBuilder
            .field(
                newFieldDefinition()
                    .name("move")
                    .description(
                        "Reorder an existing ESM element within its current parent's containment list."
                    )
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to move")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("input")
                            .type(GraphQLNonNull.nonNull(moveInput))
                            .description(
                                "Target position (exactly one of index/before/after)"
                            )
                            .build()
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("fill")
                    .description(
                        "Create a transfer object's view/form/table and populate them from its members (idempotent)."
                    )
                    .type(mutationResultType)
                    .argument(newArgument().name("fqn").type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("FQN of the transfer object").build())
                    .argument(newArgument().name("pages").type(GraphQLList.list(GraphQLString))
                        .description("Subset of view, form, table (default: all)").build())
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("place")
                    .description(
                        "Place features (attribute / relation / operation of the container's TO) into a "
                            + "container; the widget EClass is chosen like the Designer's 'Feature from transfer object'."
                    )
                    .type(mutationResultType)
                    .argument(newArgument().name("fqn").type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("FQN of the container (view, form, table, Group, ActionGroup, TabularReferenceField)").build())
                    .argument(newArgument().name("features").type(GraphQLNonNull.nonNull(GraphQLList.list(GraphQLString)))
                        .description("Feature short names (or FQNs) of the container's TO").build())
                    .argument(newArgument().name("as").type(GraphQLString)
                        .description("column|filter for a table attribute; rowAction|tableAction|bulkAction for a table operation").build())
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("split")
                    .description(
                        "Split a container in two Groups (EsmUtils.splitContainer): VERTICAL gives Top/Bottom, "
                            + "HORIZONTAL gives Left/Right; existing components move into the first."
                    )
                    .type(mutationResultType)
                    .argument(newArgument().name("fqn").type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("FQN of the container").build())
                    .argument(newArgument().name("layout").type(GraphQLNonNull.nonNull(GraphQLString))
                        .description("VERTICAL or HORIZONTAL").build())
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("relocate")
                    .description(
                        "Move an element to a different parent (cut + paste; keeps xmi:id and inbound references)."
                    )
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to relocate")
                            .build()
                    )
                    .argument(
                        newArgument()
                            .name("input")
                            .type(GraphQLNonNull.nonNull(relocateInput))
                            .description("New parent, optional containment and position")
                            .build()
                    )
                    .build()
            );

        // Register mutation data fetchers
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "create"),
            this::handleCreate
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "update"),
            this::handleUpdate
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "delete"),
            this::handleDelete
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "move"),
            this::handleMove
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "relocate"),
            this::handleRelocate
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "fill"),
            this::handleFill
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "split"),
            this::handleSplit
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "place"),
            this::handlePlace
        );

        return mutationTypeBuilder.build();
    }

    /**
     * Builds the EsmCreateInput type with a slot for each concrete ESM EClass.
     * <p>
     * This implements the Input Container Pattern (OneOf): the user provides exactly
     * ONE slot populated, and that determines which type to create.
     * <p>
     * Example:
     * <pre>{@code
     * mutation {
     *   create(input: {
     *     entityType: { container: "demo", name: "Person" }
     *   }) { fqn }
     * }
     * }</pre>
     *
     * @return the EsmCreateInput GraphQL input type
     */
    private GraphQLInputObjectType buildEsmCreateInput() {
        GraphQLInputObjectType.Builder builder = newInputObject()
            .name("EsmCreateInput")
            .description(
                "Input for creating ESM elements. Provide exactly ONE type slot."
            );

        // Clear the slot name mapping
        slotNameToEClass.clear();

        // Get all concrete ESM EClasses and create a slot for each
        List<EClass> concreteClasses = esmSchema
            .getConcreteEClasses()
            .collect(Collectors.toList());

        LOG.debug(
            "Building EsmCreateInput with {} concrete types",
            concreteClasses.size()
        );

        for (EClass eClass : concreteClasses) {
            // Build type-specific input type
            GraphQLInputObjectType typeInput = buildTypeSpecificInput(eClass);

            // Slot name is camelCase of class name (EntityType -> entityType)
            String slotName = toCamelCase(eClass.getName());

            // Store mapping for resolution during create
            slotNameToEClass.put(slotName, eClass);

            builder.field(
                newInputObjectField()
                    .name(slotName)
                    .description("Create a new " + eClass.getName())
                    .type(typeInput)
                    .build()
            );
        }

        return builder.build();
    }

    /**
     * Builds the {@code EsmUpdateInput} type with a slot for each concrete
     * ESM EClass. Mirrors {@link #buildEsmCreateInput()} but uses
     * {@code <Type>UpdateInput} as the slot type, which omits
     * {@code container}/{@code containment}/positional fields and drops the
     * required-attribute marker. Replacing the legacy {@code JSON!} input
     * type makes unknown keys fail at GraphQL schema validation rather than
     * being silently dropped.
     *
     * @return the EsmUpdateInput GraphQL input type
     */
    private GraphQLInputObjectType buildEsmUpdateInput() {
        GraphQLInputObjectType.Builder builder = newInputObject()
            .name("EsmUpdateInput")
            .description(
                "Input for updating ESM elements. Provide exactly ONE type slot populated. Unknown keys are rejected by GraphQL validation."
            );

        updateSlotNameToEClass.clear();

        List<EClass> concreteClasses = esmSchema
            .getConcreteEClasses()
            .collect(Collectors.toList());

        LOG.debug(
            "Building EsmUpdateInput with {} concrete types",
            concreteClasses.size()
        );

        for (EClass eClass : concreteClasses) {
            GraphQLInputObjectType typeInput =
                buildTypeSpecificUpdateInput(eClass);
            // GraphQL forbids empty input object types. Some abstract /
            // placeholder EClasses (e.g. PlaceHolder, InheritedOperationReference,
            // ColumnReference, FilterReference) carry no writable attributes or
            // non-containment references, so their UpdateInput body would be
            // empty. Skip them — a client trying to update one of these will
            // get an "unknown slot" error from handleUpdate, which is the
            // correct outcome (these elements aren't user-mutable).
            if (typeInput.getFields().isEmpty()) {
                LOG.debug(
                    "Skipping empty {}UpdateInput slot \u2014 EClass {} has no writable fields",
                    eClass.getName(),
                    eClass.getName()
                );
                continue;
            }
            String slotName = toCamelCase(eClass.getName());
            updateSlotNameToEClass.put(slotName, eClass);
            builder.field(
                newInputObjectField()
                    .name(slotName)
                    .description("Update fields on a " + eClass.getName())
                    .type(typeInput)
                    .build()
            );
        }

        return builder.build();
    }

    /**
     * Builds a type-specific input type for an EClass.
     * <p>
     * Includes:
     * <ul>
     *   <li>container (required) - FQN of parent container/namespace</li>
     *   <li>All non-derived, non-transient attributes</li>
     *   <li>Non-containment references as FQN strings</li>
     * </ul>
     *
     * @param eClass the EClass to build input for
     * @return the GraphQL input type
     */
    private GraphQLInputObjectType buildTypeSpecificInput(EClass eClass) {
        return buildTypeSpecificInput(eClass, /* forUpdate = */ false);
    }

    /**
     * Mirror of {@link #buildTypeSpecificInput(EClass)} for the {@code update}
     * mutation. Produces a {@code <Type>UpdateInput} that:
     * <ul>
     *   <li>OMITS {@code container}, {@code containment}, and the three
     *       positional fields ({@code index}, {@code before}, {@code after}).</li>
     *   <li>Drops the required-field marker from EAttributes — update can
     *       touch a subset of fields.</li>
     *   <li>Still skips containment refs and derived-name attributes (mirrors
     *       the existing carve-out from {@code *CreateInput}).</li>
     * </ul>
     */
    private GraphQLInputObjectType buildTypeSpecificUpdateInput(EClass eClass) {
        return buildTypeSpecificInput(eClass, /* forUpdate = */ true);
    }

    /**
     * Shared shape builder for both {@code *CreateInput} and
     * {@code *UpdateInput}. The {@code forUpdate} flag controls:
     * <ul>
     *   <li>Type name suffix ({@code CreateInput} vs {@code UpdateInput}).</li>
     *   <li>Whether {@code container}/{@code containment}/positional fields
     *       are emitted (CreateInput only).</li>
     *   <li>Whether the required-attribute marker is applied (CreateInput only).</li>
     * </ul>
     */
    private GraphQLInputObjectType buildTypeSpecificInput(
        EClass eClass,
        boolean forUpdate
    ) {
        String typeName =
            eClass.getName() + (forUpdate ? "UpdateInput" : "CreateInput");

        GraphQLInputObjectType.Builder builder = newInputObject()
            .name(typeName)
            .description(
                (forUpdate ? "Input for updating " : "Input for creating ") +
                    eClass.getName()
            );

        if (!forUpdate) {
            // Container field (required for all creations)
            builder.field(
                newInputObjectField()
                    .name("container")
                    .description("FQN of the parent container/namespace")
                    .type(GraphQLNonNull.nonNull(GraphQLString))
                    .build()
            );

            // Optional containment field for types with multiple containment options
            builder.field(
                newInputObjectField()
                    .name("containment")
                    .description(
                        "Name of containment reference (if multiple options exist)"
                    )
                    .type(GraphQLString)
                    .build()
            );

            // Optional positional inputs. Mutually exclusive at runtime
            // (validated by resolvePosition). When all three are absent the
            // element is appended to the end of the chosen containment list.
            builder.field(
                newInputObjectField()
                    .name("index")
                    .description(
                        "0-based insertion index in the parent's containment list. Mutually exclusive with before/after."
                    )
                    .type(GraphQLInt)
                    .build()
            );
            builder.field(
                newInputObjectField()
                    .name("before")
                    .description(
                        "FQN of an existing sibling; the new element is inserted immediately before it. Mutually exclusive with index/after."
                    )
                    .type(GraphQLString)
                    .build()
            );
            builder.field(
                newInputObjectField()
                    .name("after")
                    .description(
                        "FQN of an existing sibling; the new element is inserted immediately after it. Mutually exclusive with index/before."
                    )
                    .type(GraphQLString)
                    .build()
            );
        }

        if (forUpdate) {
            // Field ops (DECISIONS [44] issues 4/5): unset = eUnset, clear empties a list,
            // add/remove edit lists ({ field: [values] }).
            builder.field(newInputObjectField().name(OP_UNSET).type(GraphQLList.list(GraphQLString))
                .description("Fields to unset (EMF eUnset). null is never a value.").build());
            builder.field(newInputObjectField().name(OP_CLEAR).type(GraphQLList.list(GraphQLString))
                .description("List fields to empty.").build());
            builder.field(newInputObjectField().name(OP_ADD).type(GraphQLTypeReference.typeRef("JSON"))
                .description("Values to append to list fields: { field: [value, ...] }").build());
            builder.field(newInputObjectField().name(OP_REMOVE).type(GraphQLTypeReference.typeRef("JSON"))
                .description("Values to remove from list fields: { field: [value, ...] }").build());
        }

        // Add all non-derived, non-transient attributes. Attributes that are
        // shadowed by a no-arg getter EOperation (the genmodel-derived getter
        // pattern, e.g. DataColumn.getName() returning dataFeature.member.name)
        // are also skipped: their stored value is silently overridden by the
        // derived getter, so accepting them in (Create|Update)Input would be
        // misleading.
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }
            // Computed-name attributes stay in UpdateInput so setFeature can answer with
            // error + fix (field report 0008) instead of a bare GraphQL schema error.
            if (!forUpdate && DerivedAttributes.findGetterOverride(eClass, attr).isPresent() && !DerivedAttributes.isNameFallback(eClass, attr)) {
                LOG.debug(
                    "Skipping derived-name attribute {}.{} from {} {}",
                    eClass.getName(),
                    attr.getName(),
                    eClass.getName(),
                    forUpdate ? "UpdateInput" : "CreateInput"
                );
                continue;
            }

            GraphQLInputType inputType = mapEAttributeToInputType(attr);
            // UpdateInput never marks attributes required — partial updates
            // are normal. CreateInput preserves the existing required marker.
            // No input field is schema-required: EsmUtils fills Designer defaults
            // (unique name, binding, ordinal, …) and the server rejects what is still
            // missing with an error + valid line, inside the rolled-back step.
            boolean isRequired = false;

            builder.field(
                newInputObjectField()
                    .name(attr.getName())
                    .description(attr.getName() + " attribute")
                    .type(
                        isRequired
                            ? GraphQLNonNull.nonNull(inputType)
                            : inputType
                    )
                    .build()
            );
        }

        // Connector fields: one field on the owner creates/wires the auto-created
        // connector element through EsmUtils (Mapping, Generalization, Parameter).
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        var operation = hu.blackbelt.judo.meta.esm.operation.OperationPackage.eINSTANCE;
        Map<String, GraphQLInputType> connectors = new LinkedHashMap<>();
        if (structure.getClass_().isSuperTypeOf(eClass)) {
            connectors.put("superTypes", GraphQLList.list(GraphQLString));
        }
        if (structure.getTransferObjectType().isSuperTypeOf(eClass)
            && !structure.getEntityType().isSuperTypeOf(eClass)) {
            connectors.put("mapping", GraphQLString);
        }
        if (operation.getOperation().isSuperTypeOf(eClass)) {
            connectors.put("input", GraphQLString);
            connectors.put("output", GraphQLString);
            connectors.put("faults", GraphQLList.list(GraphQLString));
        }
        connectors.forEach((name, type) -> builder.field(newInputObjectField().name(name).type(type)
            .description("Connector: FQN of the target (the CLI wires it like the Designer)").build()));

        // Add non-containment references as FQN strings
        for (EReference ref : eClass.getEAllReferences()) {
            if (connectors.containsKey(ref.getName())) {
                continue;
            }
            if (ref.isContainment() || ref.isDerived() || ref.isTransient()) {
                continue;
            }

            GraphQLInputType inputType = ref.isMany()
                ? GraphQLList.list(GraphQLString)
                : GraphQLString;

            builder.field(
                newInputObjectField()
                    .name(ref.getName())
                    .description(
                        "Reference to " +
                            ref.getEReferenceType().getName() +
                            " (FQN)"
                    )
                    .type(inputType)
                    .build()
            );
        }

        return builder.build();
    }

    /**
     * Maps an EAttribute to a GraphQL input type.
     */
    private GraphQLInputType mapEAttributeToInputType(EAttribute attr) {
        EClassifier type = attr.getEAttributeType();

        if (
            type.getName().equals("EString") || type.getName().equals("String")
        ) {
            return GraphQLString;
        } else if (
            type.getName().equals("EBoolean") ||
            type.getName().equals("Boolean")
        ) {
            return GraphQLBoolean;
        } else if (
            type.getName().equals("EInt") ||
            type.getName().equals("Integer") ||
            type.getName().equals("ELong") ||
            type.getName().equals("Long")
        ) {
            return GraphQLInt;
        } else if (
            type.getName().equals("EFloat") ||
            type.getName().equals("Float") ||
            type.getName().equals("EDouble") ||
            type.getName().equals("Double")
        ) {
            return GraphQLFloat;
        } else if (
            type.getInstanceClass() != null && type.getInstanceClass().isEnum()
        ) {
            // Enums are represented as strings
            return GraphQLString;
        }

        // Default to String for unknown types
        return GraphQLString;
    }

    /**
     * Converts a PascalCase name to camelCase.
     * Example: "EntityType" -> "entityType"
     */
    private String toCamelCase(String pascalCase) {
        if (pascalCase == null || pascalCase.isEmpty()) {
            return pascalCase;
        }
        return (
            Character.toLowerCase(pascalCase.charAt(0)) +
            pascalCase.substring(1)
        );
    }

    /**
     * Handles the create mutation using Input Container Pattern (OneOf).
     * <p>
     * Expects input with exactly ONE slot populated:
     * <pre>{@code
     * { entityType: { container: "...", name: "..." } }
     * }</pre>
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> handleCreate(DataFetchingEnvironment env) {
        Map<String, Object> input = env.getArgument("input");

        LOG.debug("Create mutation: input={}", input);

        try {
            // Validate schema is bound
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }

            // OneOf validation: exactly ONE slot must be populated
            // Filter out null values to find which slots are actually provided
            Map<String, Object> populatedSlots = new HashMap<>();
            for (Map.Entry<String, Object> entry : input.entrySet()) {
                if (entry.getValue() != null) {
                    populatedSlots.put(entry.getKey(), entry.getValue());
                }
            }

            if (populatedSlots.isEmpty()) {
                return createErrorResult(
                    "No type slot provided. Provide exactly ONE type slot (e.g., { entityType: { ... } })"
                );
            }

            if (populatedSlots.size() > 1) {
                return createErrorResult(
                    "Ambiguous input: Multiple type slots provided (" +
                        String.join(", ", populatedSlots.keySet()) +
                        "). Provide exactly ONE."
                );
            }

            // Get the single populated slot
            String slotName = populatedSlots.keySet().iterator().next();
            Map<String, Object> typeInput = (Map<
                String,
                Object
            >) populatedSlots.get(slotName);

            // Resolve slot name to EClass
            EClass eClass = slotNameToEClass.get(slotName);
            if (eClass == null) {
                return createErrorResult("Unknown type slot: " + slotName);
            }

            String typeName = eClass.getName();

            // Auto types come from a field on their owner, never from create -t
            Optional<String> autoFix = EsmMutator.autoTypeFix(eClass);
            if (autoFix.isPresent()) {
                return createErrorResult("error " + typeName + " is created automatically, not with create -t"
                    + "\nfix " + autoFix.get());
            }

            // Get the container to create in
            String containerFqn = (String) typeInput.get("container");
            if (containerFqn == null || containerFqn.isBlank()) {
                return createErrorResult(
                    "Container is required for create operation"
                );
            }

            // Get optional containment name (for elements with multiple possible containments)
            String containmentName = (String) typeInput.get("containment");

            // Resolve the container (FQN, id:<xmi:id> or unique short name)
            Optional<EObject> containerOpt = resolveElement(containerFqn, EcorePackage.Literals.EOBJECT);
            if (containerOpt.isEmpty()) {
                return createErrorResult(
                    "Container not found: " + containerFqn
                );
            }

            EObject container = containerOpt.get();

            // Find a containment reference that can hold this type
            // If containmentName is specified, find that specific reference
            EReference containmentRef = findContainmentReference(
                container.eClass(),
                eClass,
                containmentName
            );
            if (containmentRef == null) {
                if (containmentName != null && !containmentName.isEmpty()) {
                    return createErrorResult(
                        "Cannot create " +
                            typeName +
                            " in containment '" +
                            containmentName +
                            "' of " +
                            container.eClass().getName() +
                            ". Available containments: " +
                            getAvailableContainments(container.eClass(), eClass)
                    );
                }
                return createErrorResult(
                    "Cannot create " +
                        typeName +
                        " in " +
                        container.eClass().getName()
                );
            }


            // Extract optional positional inputs. These are mutually-exclusive
            // and pre-validated via resolvePosition below.
            Integer positionIndex = typeInput.get("index") instanceof Number
                ? ((Number) typeInput.get("index")).intValue()
                : null;
            String positionBefore = (String) typeInput.get("before");
            String positionAfter = (String) typeInput.get("after");
            boolean hasPositionInput =
                positionIndex != null ||
                (positionBefore != null && !positionBefore.isBlank()) ||
                (positionAfter != null && !positionAfter.isBlank());

            // Guard: positional inputs are only valid on many-valued containment
            // refs. Reject early with the normative error message.
            if (hasPositionInput && !containmentRef.isMany()) {
                return createErrorResult(
                    String.format(
                        ERR_POSITION_SINGLE_VALUED_FMT,
                        containmentRef.getName()
                    )
                );
            }

            // Resolve the target insertion index. For append (no positional
            // input) this returns list.size() so the existing append semantics
            // are preserved byte-for-byte.
            @SuppressWarnings("unchecked")
            EList<EObject> targetList = containmentRef.isMany()
                ? (EList<EObject>) container.eGet(containmentRef)
                : null;
            int insertIndex;
            try {
                insertIndex = targetList == null
                    ? 0 // single-valued: index is conceptually 0
                    : resolvePosition(
                        targetList,
                        positionIndex,
                        positionBefore,
                        positionAfter,
                        null /* self: not yet created */
                    );
            } catch (EsmMutationException ex) {
                return createErrorResult(ex.getMessage());
            }

            // Create through the Designer's EsmUtils pipeline when one exists
            // (self-Mapping, output Parameter, Inherited*Reference, ordinal,
            // unique name, widget defaults). Classes no Designer path creates
            // use factory + attach + getUniqueName (extend-esm-utils decision).
            EObject newElement;
            Optional<EObject> viaEsmUtils = Optional.empty();
            boolean noContainment = containmentName == null || containmentName.isEmpty();
            Optional<String> targetField = EsmMutator.targetField(eClass);
            Optional<String[]> placement = EsmMutator.placementBinding(eClass);
            Optional<EClass> bindingType = EsmMutator.bindingType(eClass);
            if (noContainment && EsmMutator.isQueryMember(eClass) && Boolean.parseBoolean(String.valueOf(typeInput.get("isQuery")))
                    && container instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType owner) {
                // Query member: the Designer's createQuery / createComplexQuery registers it in queries (0024)
                viaEsmUtils = Optional.of(mutator.createQuery(eClass, owner));
                typeInput = new HashMap<>(typeInput);
                typeInput.remove("isQuery");
            } else if (noContainment && bindingType.isPresent() && typeInput.get("binding") != null
                    && container instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to) {
                // Mapped member: the Designer's binding creator copies required/type from the feature (0030)
                String value = String.valueOf(typeInput.get("binding"));
                EObject binding = mappedFeature(to, value, bindingType.get())
                    .or(() -> resolveElement(value, bindingType.get()).filter(bindingType.get()::isInstance))
                    .orElseThrow(() -> new MutationInputException("error binding: '" + value
                        + "' does not resolve to a " + bindingType.get().getName()));
                viaEsmUtils = Optional.of(mutator.createWithBinding(to, binding));
                typeInput = new HashMap<>(typeInput);
                typeInput.remove("binding");
            } else if (noContainment && placement.isPresent() && typeInput.get(placement.get()[0]) != null) {
                // Feature-bound widget: placed with the Designer's creator, never created unbound (0029)
                var source = EsmMutator.featureSource(container);
                if (source == null) {
                    throw new MutationInputException("error " + esmSchema.getFqn(container).orElse("container")
                        + " is not a UI container of a transfer object");
                }
                EObject feature = placeableFeature(source, String.valueOf(typeInput.get(placement.get()[0])));
                EObject placed;
                try {
                    placed = mutator.placeFeature(container, feature, placement.get()[1]);
                } catch (IllegalArgumentException e) {
                    throw new MutationInputException("error " + e.getMessage());
                }
                if (placed.eClass() != eClass) {
                    org.eclipse.emf.ecore.util.EcoreUtil.delete(placed, true);
                    throw new MutationInputException("error " + placement.get()[0] + ": '" + typeInput.get(placement.get()[0])
                        + "' places as a " + placed.eClass().getName() + ", not a " + eClass.getName()
                        + "\nfix create -t " + placed.eClass().getName() + " --ns " + esmSchema.getFqn(container).orElse("<container>")
                        + " --set " + placement.get()[0] + "=" + typeInput.get(placement.get()[0]));
                }
                viaEsmUtils = Optional.of(placed);
                typeInput = new HashMap<>(typeInput);
                typeInput.remove(placement.get()[0]);
            } else if (noContainment && targetField.isPresent() && typeInput.get(targetField.get()) != null) {
                // Creators that take their target up front (relation, access, mapped TO, function)
                var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
                EClass targetType = switch (targetField.get()) {
                    case "mapping" -> structure.getEntityType();
                    case "output" -> structure.getClass_();
                    default -> ((EReference) eClass.getEStructuralFeature("target")).getEReferenceType();
                };
                String targetValue = String.valueOf(typeInput.get(targetField.get()));
                EObject target = resolveElement(targetValue, targetType)
                    .filter(targetType::isInstance)
                    .orElseThrow(() -> new MutationInputException("error " + targetField.get() + ": '" + targetValue
                        + "' does not resolve to a " + targetType.getName() + "\nvalid " + validTargets(targetType)));
                viaEsmUtils = mutator.createWithTarget(eClass, container, target);
                if (viaEsmUtils.isPresent()) {
                    typeInput = new HashMap<>(typeInput);
                    typeInput.remove(targetField.get());
                }
            }
            if (viaEsmUtils.isEmpty() && noContainment) {
                viaEsmUtils = mutator.createWithEsmUtils(eClass, container);
            }
            if (viaEsmUtils.isPresent() && viaEsmUtils.get().eContainmentFeature() == containmentRef) {
                newElement = viaEsmUtils.get();
                if (hasPositionInput) {
                    mutator.move(newElement, Math.min(insertIndex, targetList.size() - 1));
                }
            } else {
                if (viaEsmUtils.isPresent()) {
                    // Wrong containment for the request: undo by deleting, use the generic path.
                    org.eclipse.emf.ecore.util.EcoreUtil.delete(viaEsmUtils.get(), true);
                }
                newElement = mutator.createWithFactory(eClass, container, containmentRef, insertIndex);
                setDefaultsForTransferObjectType(newElement, container, typeInput);
                setSelfBindingIfNeeded(newElement, container);
            }

            // Apply the requested fields (name, attributes, references)
            setAttributes(newElement, typeInput);

            // Required fields still unset after EsmUtils defaults + input → reject
            String missing = missingRequired(newElement);
            if (missing != null) {
                throw new MutationInputException(missing);
            }

            // Run validation
            runValidation();

            // Get the FQN of the new element
            EsmFqnResolverImpl.invalidateCurrentCache();
            String fqn = esmSchema.getFqn(newElement).orElse(null);
            insertIndex = currentIndexOrNull(newElement) != null ? currentIndexOrNull(newElement) : insertIndex;

            LOG.info("Created {} at FQN: {} (index={})", typeName, fqn, insertIndex);

            // Build element data for the response
            Map<String, Object> elementData = buildElementData(newElement);

            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("fqn", fqn != null ? fqn : "");
            result.put("type", typeName);
            result.put("message", "Created successfully");
            result.put("element", elementData);
            result.put("index", insertIndex);
            return result;
        } catch (MutationInputException ex) {
            // Reference-resolution failures from setAttributes (added upstream
            // via JNG-6396 follow-up). Surfaced as structured error responses.
            LOG.warn("Create mutation rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (EsmMutationException ex) {
            // Positional-input failures from resolvePosition (this branch's
            // graphql-mutations-ordering work).
            LOG.debug("Create mutation rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("Create mutation failed", e);
            return createErrorResult("Create failed: " + e.getMessage());
        }
    }

    /**
     * Handles the update mutation.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> handleUpdate(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Map<String, Object> rawInput = env.getArgument("input");

        LOG.debug("Update mutation: fqn={}, input={}", fqn, rawInput);

        try {
            // Validate schema is bound
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }

            // EsmUpdateInput is a discriminated union: same shape as
            // EsmCreateInput — exactly ONE type slot populated. Unwrap to the
            // EClass-specific property map.
            Map<String, Object> populatedSlots = new HashMap<>();
            if (rawInput != null) {
                for (Map.Entry<String, Object> entry : rawInput.entrySet()) {
                    if (entry.getValue() != null) {
                        populatedSlots.put(entry.getKey(), entry.getValue());
                    }
                }
            }
            if (populatedSlots.isEmpty()) {
                return createErrorResult(
                    "No type slot provided. Provide exactly ONE type slot (e.g., { dataField: { label: \"X\" } })"
                );
            }
            if (populatedSlots.size() > 1) {
                return createErrorResult(
                    "Ambiguous input: Multiple type slots provided (" +
                        String.join(", ", populatedSlots.keySet()) +
                        "). Provide exactly ONE."
                );
            }
            String slotName = populatedSlots.keySet().iterator().next();
            Map<String, Object> input = (Map<String, Object>) populatedSlots.get(
                slotName
            );

            // Resolve the element (FQN, id:<xmi:id> or unique short name)
            Optional<EObject> elementOpt = resolveElement(fqn, EcorePackage.Literals.EOBJECT);
            if (elementOpt.isEmpty()) {
                return createErrorResult("Element not found: " + fqn);
            }

            EObject element = elementOpt.get();
            String typeName = element.eClass().getName();
            fqn = esmSchema.getFqn(element).orElse(fqn);

            // Relation retarget needs the Designer's adapter follow-up (purify, partner move);
            // not supported until EsmUtils provides it.
            if (input.containsKey("target") && (element instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeature)) {
                return createErrorResult("error target: changing a relation target is not supported yet"
                    + "\nfix delete the relation and create a new one with the new target");
            }

            // Verify the slot's EClass is compatible with the resolved element
            EClass slotEClass = updateSlotNameToEClass.get(slotName);
            if (slotEClass != null && !slotEClass.isInstance(element)) {
                return createErrorResult(
                    "Slot '" + slotName + "' is for type " +
                        slotEClass.getName() +
                        ", but resolved element is a " + typeName
                );
            }

            // Update attributes
            int updatedCount = setAttributes(element, input);

            if (updatedCount == 0) {
                // Still return element data even when no attributes were updated
                Map<String, Object> elementData = buildElementData(element);
                Map<String, Object> result = new HashMap<>();
                result.put("success", true);
                result.put("fqn", fqn);
                result.put("type", typeName);
                result.put("message", "No attributes were updated");
                result.put("element", elementData);
                result.put("index", currentIndexOrNull(element));
                return result;
            }

            // Run validation
            runValidation();

            // Get potentially updated FQN
            EsmFqnResolverImpl.invalidateCurrentCache();
            String newFqn = esmSchema.getFqn(element).orElse(fqn);

            LOG.info(
                "Updated {} ({} attributes modified)",
                newFqn,
                updatedCount
            );

            // Build element data for the response
            Map<String, Object> elementData = buildElementData(element);

            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("fqn", newFqn);
            result.put("type", typeName);
            result.put("message", "Updated " + updatedCount + " attribute(s)");
            result.put("element", elementData);
            result.put("index", currentIndexOrNull(element));
            return result;
        } catch (MutationInputException ex) {
            LOG.warn("Update mutation rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("Update mutation failed", e);
            return createErrorResult("Update failed: " + e.getMessage());
        }
    }

    /**
     * Returns the 0-based position of {@code element} within its parent's
     * containment list, or {@code null} when no positional context applies
     * (root element, or single-valued containment). Used to populate the
     * {@code index} field on {@code EsmMutationResult}.
     */
    private Integer currentIndexOrNull(EObject element) {
        if (element == null) return null;
        EObject parent = element.eContainer();
        if (parent == null) return null;
        EReference ref = element.eContainmentFeature();
        if (ref == null || !ref.isMany()) {
            return ref != null ? 0 : null;
        }
        Object value = parent.eGet(ref);
        if (value instanceof List<?>) {
            int idx = ((List<?>) value).indexOf(element);
            return idx >= 0 ? idx : null;
        }
        return null;
    }

    /** {@code delete --empty-pages <fqn>}: EsmUtils.removeEmptyPages on a TO, package or model. */
    private Map<String, Object> removeEmptyPages(EObject element, String fqn) {
        if (element instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to) {
            hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeEmptyPages(to);
        } else if (element instanceof hu.blackbelt.judo.meta.esm.namespace.Package pkg) {
            hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeEmptyPages(pkg);
        } else if (element instanceof hu.blackbelt.judo.meta.esm.namespace.Model model) {
            hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeEmptyPages(model);
        } else {
            return createDeleteErrorResult("error --empty-pages: " + fqn + " is a " + element.eClass().getName()
                + "\nvalid a TransferObjectType, Package or Model");
        }
        runValidation();
        EsmFqnResolverImpl.invalidateCurrentCache();
        return Map.of("success", true, "deletedFqn", fqn, "message", "Removed empty pages");
    }

    /**
     * Handles the delete mutation.
     */
    private Map<String, Object> handleDelete(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Boolean force = Boolean.TRUE.equals(env.getArgument("force"))
            || Boolean.TRUE.equals(env.getArgument("cascade"));

        LOG.debug("Delete mutation: fqn={}, force={}", fqn, force);

        try {
            // Validate schema is bound
            if (!esmSchema.isBound()) {
                return createDeleteErrorResult("ESM model is not loaded");
            }

            // Resolve the element
            Optional<EObject> elementOpt = resolveElement(fqn, EcorePackage.Literals.EOBJECT);
            if (elementOpt.isEmpty()) {
                return createDeleteErrorResult("Element not found: " + fqn);
            }

            EObject element = elementOpt.get();
            String resolvedFqn = esmSchema.getFqn(element).orElse(fqn);

            if (Boolean.TRUE.equals(env.getArgument("emptyPages"))) {
                return removeEmptyPages(element, resolvedFqn);
            }

            // Refuse when referenced from outside the element's own subtree
            if (!force) {
                List<String> references = mutator.outsideReferrers(element);
                if (!references.isEmpty()) {
                    return createDeleteErrorResult(
                        "error " + resolvedFqn + " is referenced by: " +
                            String.join(", ", references) +
                            "\nfix delete --cascade " + resolvedFqn +
                            " (removes the inbound references), or --unset the listed fields first"
                    );
                }
            }

            // Typed delete + removal of every leftover reference (savable model)
            mutator.deleteCascade(element);

            // Run validation
            runValidation();
            fqn = resolvedFqn;

            LOG.info("Deleted element: {}", fqn);

            return Map.of(
                "success",
                true,
                "deletedFqn",
                fqn,
                "message",
                "Deleted successfully"
            );
        } catch (Exception e) {
            LOG.error("Delete mutation failed", e);
            return createDeleteErrorResult("Delete failed: " + e.getMessage());
        }
    }

    /**
     * Handles {@code move(fqn, input: { index | before | after })}: absolute reorder
     * within the element's current containment list, through {@code EsmUtils.move}.
     */
    private Map<String, Object> handleMove(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Map<String, Object> input = env.getArgument("input");
        LOG.debug("move mutation: fqn={}, input={}", fqn, input);

        try {
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }
            Optional<EObject> elementOpt = resolveElement(fqn, EcorePackage.Literals.EOBJECT);
            if (elementOpt.isEmpty()) {
                return createErrorResult("Element not found: " + fqn);
            }
            EObject element = elementOpt.get();
            EObject parent = element.eContainer();
            EReference ref = element.eContainmentFeature();
            if (parent == null || ref == null || !ref.isMany()) {
                return createErrorResult(
                    String.format(
                        ERR_POSITION_SINGLE_VALUED_FMT,
                        ref != null ? ref.getName() : "<none>"
                    )
                );
            }
            @SuppressWarnings("unchecked")
            EList<EObject> list = (EList<EObject>) parent.eGet(ref);
            int currentIndex = list.indexOf(element);
            int targetIndex = targetIndex(list, input, element);
            if (targetIndex > currentIndex) {
                targetIndex--; // the list still contains the element at currentIndex
            }
            targetIndex = Math.max(0, Math.min(targetIndex, list.size() - 1));
            if (targetIndex != currentIndex) {
                mutator.move(element, targetIndex);
                runValidation();
            }
            EsmFqnResolverImpl.invalidateCurrentCache();
            String newFqn = esmSchema.getFqn(element).orElse(fqn);
            return moveResult(element, newFqn, list.indexOf(element));
        } catch (EsmMutationException | MutationInputException ex) {
            LOG.debug("move rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("move mutation failed", e);
            return createErrorResult("move failed: " + e.getMessage());
        }
    }

    /**
     * Handles {@code relocate(fqn, input: { parent, containment?, index|before|after })}:
     * moves an element to a different parent (cut + paste, keeps xmi:id and inbound
     * references) through {@code EsmUtils.relocate}.
     */
    private Map<String, Object> handleRelocate(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Map<String, Object> input = env.getArgument("input");
        LOG.debug("relocate mutation: fqn={}, input={}", fqn, input);
        try {
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }
            EObject element = resolveElement(fqn, EcorePackage.Literals.EOBJECT)
                .orElseThrow(() -> new MutationInputException("Element not found: " + fqn));
            String parentFqn = (String) input.get("parent");
            EObject newParent = resolveElement(parentFqn, EcorePackage.Literals.EOBJECT)
                .orElseThrow(() -> new MutationInputException("Parent not found: " + parentFqn));
            String containmentName = (String) input.get("containment");
            EReference feature = findContainmentReference(newParent.eClass(), element.eClass(), containmentName);
            if (feature == null) {
                throw new MutationInputException("error " + newParent.eClass().getName() + " cannot contain "
                    + element.eClass().getName() + "\nvalid " + getAvailableContainments(newParent.eClass(), element.eClass()));
            }
            int index = -1;
            if (feature.isMany()) {
                @SuppressWarnings("unchecked")
                EList<EObject> list = (EList<EObject>) newParent.eGet(feature);
                index = targetIndex(list, input, element);
                if (index >= list.size()) index = -1;
            }
            String fromFqn = esmSchema.getFqn(element).orElse(fqn);
            mutator.relocate(element, newParent, feature, index);
            runValidation();
            EsmFqnResolverImpl.invalidateCurrentCache();
            String toFqn = esmSchema.getFqn(element).orElse(fqn);
            Map<String, Object> result = moveResult(element, toFqn, currentIndexOrNull(element));
            result.put("message", "Relocated from " + fromFqn);
            return result;
        } catch (MutationInputException | EsmMutationException | IllegalArgumentException ex) {
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("relocate mutation failed", e);
            return createErrorResult("relocate failed: " + e.getMessage());
        }
    }

    /** Handles {@code fill(fqn, pages)} through {@link EsmMutator#fill}. */
    private Map<String, Object> handleFill(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        List<String> pages = env.getArgument("pages");
        try {
            EObject element = resolveElement(fqn, EcorePackage.Literals.EOBJECT)
                .orElseThrow(() -> new MutationInputException("Element not found: " + fqn));
            if (!(element instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to)) {
                throw new MutationInputException("error " + fqn + " is a " + element.eClass().getName()
                    + ", not a TransferObjectType");
            }
            Set<String> wanted = pages == null || pages.isEmpty()
                ? Set.of("view", "form", "table") : new HashSet<>(pages);
            Set<String> unknown = new HashSet<>(wanted);
            unknown.removeAll(Set.of("view", "form", "table"));
            if (!unknown.isEmpty()) {
                throw new MutationInputException("error pages: unknown " + unknown + "\nvalid view · form · table");
            }
            mutator.fill(to, wanted);
            runValidation();
            EsmFqnResolverImpl.invalidateCurrentCache();
            return moveResult(to, esmSchema.getFqn(to).orElse(fqn), currentIndexOrNull(to));
        } catch (MutationInputException | IllegalArgumentException ex) {
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("fill mutation failed", e);
            return createErrorResult("fill failed: " + e.getMessage());
        }
    }

    /**
     * A short-name binding resolved among the mapped entity's features (own and inherited), as the
     * Designer offers them (0034). Empty for an FQN, an unmapped TO or no match.
     */
    private static Optional<EObject> mappedFeature(hu.blackbelt.judo.meta.esm.structure.TransferObjectType to,
                                                   String value, EClass type) {
        if (value.contains(":") || value.contains(".") || to.getMapping() == null || to.getMapping().getTarget() == null) {
            return Optional.empty();
        }
        var entity = to.getMapping().getTarget();
        List<EObject> features = new ArrayList<>();
        features.addAll(entity.getAllAttributes());
        features.addAll(entity.getAllRelations());
        if (entity instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType t) {
            features.addAll(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getAllOperations(t));
        }
        return features.stream()
            .filter(type::isInstance)
            .filter(f -> f instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement n && value.equals(n.getName()))
            .findFirst();
    }

    /**
     * Handles {@code place(fqn, features, as)}: resolves each feature by short name against the
     * container's feature-source TO, then {@link EsmMutator#placeFeature}. Any failure rolls the
     * whole call back (one session step).
     */
    private Map<String, Object> handlePlace(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        List<String> features = env.getArgument("features");
        String as = env.getArgument("as");
        try {
            EObject container = resolveElement(fqn, EcorePackage.Literals.EOBJECT)
                .orElseThrow(() -> new MutationInputException("Container not found: " + fqn));
            var source = EsmMutator.featureSource(container);
            if (source == null) {
                throw new MutationInputException("error " + fqn + " is a " + container.eClass().getName()
                    + ", not a UI container of a transfer object");
            }
            if (features == null || features.isEmpty()) {
                throw new MutationInputException("error --feature is required\nvalid "
                    + ValidSets.inline(placeable(source), 20));
            }
            for (String name : features) {
                EObject feature = placeableFeature(source, name);
                try {
                    mutator.placeFeature(container, feature, as);
                } catch (IllegalArgumentException e) {
                    throw new MutationInputException("error " + e.getMessage());
                }
            }
            runValidation();
            EsmFqnResolverImpl.invalidateCurrentCache();
            return moveResult(container, esmSchema.getFqn(container).orElse(fqn), currentIndexOrNull(container));
        } catch (MutationInputException | IllegalArgumentException ex) {
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("place mutation failed", e);
            return createErrorResult("place failed: " + e.getMessage());
        }
    }

    /** Short names of every attribute, relation and operation the TO can place. */
    private static List<String> placeable(hu.blackbelt.judo.meta.esm.structure.TransferObjectType to) {
        List<String> names = new ArrayList<>();
        to.getAllFeatures().forEach(n -> names.add(n.getName()));
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getAllOperations(to).forEach(op -> names.add(op.getName()));
        return names.stream().distinct().toList();
    }

    private EObject placeableFeature(hu.blackbelt.judo.meta.esm.structure.TransferObjectType to, String value) {
        String simple = value.substring(Math.max(value.lastIndexOf('.'), value.lastIndexOf(':')) + 1);
        for (var f : to.getAllFeatures()) {
            if (simple.equals(f.getName()) && (f instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference
                    || f instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference)) {
                return f;
            }
        }
        for (var op : hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getAllOperations(to)) {
            if (simple.equals(op.getName())) return op;
        }
        throw new MutationInputException("error feature: '" + value + "' is not a feature of " + to.getName()
            + "\nvalid " + ValidSets.inline(placeable(to), 20));
    }

    /** Handles {@code split(fqn, layout)} through {@code EsmUtils.splitContainer}. */
    private Map<String, Object> handleSplit(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        String layoutName = env.getArgument("layout");
        try {
            EObject element = resolveElement(fqn, EcorePackage.Literals.EOBJECT)
                .orElseThrow(() -> new MutationInputException("Element not found: " + fqn));
            if (!(element instanceof hu.blackbelt.judo.meta.esm.ui.Container container)) {
                throw new MutationInputException("error " + fqn + " is a " + element.eClass().getName()
                    + ", not a container\nvalid any Group, view, form or table page");
            }
            hu.blackbelt.judo.meta.esm.ui.Layout layout = layoutName == null ? null
                : hu.blackbelt.judo.meta.esm.ui.Layout.get(layoutName.toUpperCase(java.util.Locale.ROOT));
            if (layout == null) {
                throw new MutationInputException("error layout: '" + layoutName + "' is not valid\nvalid VERTICAL · HORIZONTAL");
            }
            hu.blackbelt.judo.meta.esm.runtime.EsmUtils.splitContainer(container, layout);
            runValidation();
            EsmFqnResolverImpl.invalidateCurrentCache();
            return moveResult(container, esmSchema.getFqn(container).orElse(fqn), currentIndexOrNull(container));
        } catch (MutationInputException | IllegalArgumentException ex) {
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("split mutation failed", e);
            return createErrorResult("split failed: " + e.getMessage());
        }
    }

    /** Resolves the index/before/after position input against {@code list}. */
    private int targetIndex(EList<EObject> list, Map<String, Object> input, EObject self) {
        Integer index = input == null ? null
            : input.get("index") instanceof Number n ? n.intValue() : null;
        String before = input == null ? null : (String) input.get("before");
        String after = input == null ? null : (String) input.get("after");
        return resolvePosition(list, index, before, after, self);
    }

    /**
     * Builds a successful move result.
     */
    private Map<String, Object> moveResult(
        EObject element,
        String fqn,
        Integer index
    ) {
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("fqn", fqn != null ? fqn : "");
        result.put("type", element.eClass().getName());
        result.put("message", "Moved successfully");
        result.put("element", buildElementData(element));
        result.put("index", index);
        return result;
    }

    /**
     * Finds a containment reference in the container that can hold the given type.
     * If containmentName is specified, returns only the matching reference.
     * Otherwise, returns the first compatible reference (backward compatible).
     *
     * @param containerClass the EClass of the container
     * @param elementClass   the EClass of the element to be contained
     * @param containmentName optional name of the specific containment reference to use
     * @return the matching containment reference, or null if not found
     */
    private EReference findContainmentReference(
        EClass containerClass,
        EClass elementClass,
        String containmentName
    ) {
        for (EReference ref : containerClass.getEAllContainments()) {
            EClass refType = ref.getEReferenceType();
            if (
                refType.isSuperTypeOf(elementClass) ||
                refType.equals(elementClass)
            ) {
                if (containmentName != null && !containmentName.isEmpty()) {
                    if (ref.getName().equals(containmentName)) {
                        return ref;
                    }
                    // Continue searching for exact match
                } else {
                    // No containment specified - return first match (backward compatible)
                    return ref;
                }
            }
        }
        return null;
    }

    /**
     * Gets the list of available containment reference names for a given element type in a container.
     *
     * @param containerClass the EClass of the container
     * @param elementClass   the EClass of the element
     * @return comma-separated list of containment reference names
     */
    private String getAvailableContainments(
        EClass containerClass,
        EClass elementClass
    ) {
        List<String> names = new ArrayList<>();
        for (EReference ref : containerClass.getEAllContainments()) {
            EClass refType = ref.getEReferenceType();
            if (
                refType.isSuperTypeOf(elementClass) ||
                refType.equals(elementClass)
            ) {
                names.add(ref.getName());
            }
        }
        return String.join(", ", names);
    }


    /**
     * Required attributes with no value after create; null when complete. Which features are required and
     * unset is {@code EsmUtils.getMissingRequiredFeatures}; the create-time check covers attributes only
     * (references and lists are completed by later commands, as in the Designer) and keeps the spec's
     * derived-getter carve-out ("Create mutation succeeds for derived-name elements").
     */
    private String missingRequired(EObject element) {
        EClass eClass = element.eClass();
        List<String> missing = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getMissingRequiredFeatures(element).stream()
            .filter(name -> eClass.getEStructuralFeature(name) instanceof EAttribute attr
                && DerivedAttributes.findGetterOverride(eClass, attr).isEmpty())
            .map(hu.blackbelt.judo.cli.mutation.EsmFieldNames::toCli).toList();
        return missing.isEmpty() ? null
            : "error required field(s) missing on " + element.eClass().getName() + ": "
                + String.join(", ", missing) + "\nfix --set " + missing.get(0) + "=<value>";
    }

    /**
     * Sets attributes on an EObject from a map of values.
     *
     * @return the number of attributes that were updated
     */
    private static final Set<String> ROUTING_FIELDS = Set.of(
        "container", "containment", "namespace", "index", "before", "after"
    );

    /** Field ops that do not map 1:1 to a feature value: {@code unset}, {@code add}, {@code remove}, {@code clear}. */
    static final String OP_UNSET = "_unset";
    static final String OP_ADD = "_add";
    static final String OP_REMOVE = "_remove";
    static final String OP_CLEAR = "_clear";

    /**
     * Applies field values and field ops to an element. Every rejected field is
     * collected; if any field is rejected a {@link MutationInputException} lists
     * all of them and the surrounding transaction rolls back (field report 0003/0012).
     *
     * <p>Semantics (DECISIONS [44] issues 4/5): {@code null} is an error (use unset),
     * {@code ""} is a real empty string (string attributes only), unset is eUnset,
     * a list value replaces the whole list, add/remove/clear edit lists.
     *
     * @return the number of features changed
     */
    @SuppressWarnings("unchecked")
    private int setAttributes(EObject element, Map<String, Object> input) {
        int count = 0;
        EClass eClass = element.eClass();
        List<String> rejected = new ArrayList<>();

        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String attrName = entry.getKey();
            Object value = entry.getValue();
            if (ROUTING_FIELDS.contains(attrName)) {
                continue;
            }
            try {
                switch (attrName) {
                    case OP_UNSET -> { for (String f : asStringList(value)) { unsetFeature(element, f); count++; } }
                    case OP_CLEAR -> { for (String f : asStringList(value)) { clearFeature(element, f); count++; } }
                    case OP_ADD -> count += listOp(element, (Map<String, Object>) value, true);
                    case OP_REMOVE -> count += listOp(element, (Map<String, Object>) value, false);
                    default -> { setFeature(element, attrName, value); count++; }
                }
            } catch (MutationInputException | IllegalArgumentException ex) {
                rejected.add(ex.getMessage());
            }
        }
        if (!rejected.isEmpty()) {
            throw new MutationInputException(String.join("\n", rejected));
        }
        return count;
    }

    private EStructuralFeature requireFeature(EObject element, String name) {
        if ("superTypes".equals(name) && EsmMutator.isConnectorField(element, name)) {
            // virtual list connector over Class.generalizations
            return hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE.getClass_Generalizations();
        }
        EStructuralFeature feature = element.eClass().getEStructuralFeature(name);
        if (feature == null) {
            String valid = element.eClass().getEAllStructuralFeatures().stream()
                .filter(f -> f.isChangeable() && !f.isDerived() && !f.isTransient()
                    && !(f instanceof EReference r && r.isContainment()))
                .map(EStructuralFeature::getName).sorted().collect(Collectors.joining(" · "));
            throw new MutationInputException("error " + name + ": not a field of " + element.eClass().getName()
                + "\nvalid " + valid);
        }
        if (feature instanceof EReference r && r.isContainment() && !EsmMutator.isConnectorField(element, name)) {
            throw new MutationInputException("error " + name + ": containment; create children with create -t <Type> --ns <parent>");
        }
        return feature;
    }

    @SuppressWarnings("unchecked")
    private void setFeature(EObject element, String name, Object value) {
        EClass eClass = element.eClass();
        if (value == null) {
            throw new MutationInputException("error " + name + ": null is not a value; use --unset " + name);
        }
        EStructuralFeature feature = requireFeature(element, name);
        if (feature instanceof EAttribute attr) {
            // Fallback-name widgets (DataField, ReferenceField, OperationForm) store a name and only
            // fall back to the bound feature when it is blank: --set name= is allowed. Computed-name
            // widgets (DataColumn, RelationColumn, DataFilter) never read the stored name (0008).
            if (DerivedAttributes.findGetterOverride(eClass, attr).isPresent() && !DerivedAttributes.isNameFallback(eClass, attr)) {
                throw new MutationInputException("error " + name + ": computed on " + eClass.getName()
                    + " from its bound feature; rename the bound member instead"
                    + "\nfix update <boundMember> --set name=<newName>");
            }
            if ("".equals(value) && attr.getEAttributeType().getInstanceClass() != String.class) {
                throw new MutationInputException("error " + name + ": empty value is only allowed for string fields; use --unset " + name);
            }
            if (attr.isMany()) {
                List<Object> converted = new ArrayList<>();
                for (Object v : asList(value)) converted.add(convertOrFail(attr, v));
                ((List<Object>) element.eGet(attr)).clear();
                ((List<Object>) element.eGet(attr)).addAll(converted);
            } else if (element instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType
                && "name".equals(name)) {
                // Designer rename: the pages follow the new name (EsmUtils.setValue → fixTransferUi, 0032)
                var result = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.setValue(element, name, convertOrFail(attr, value));
                if (!result.applied()) {
                    throw new MutationInputException("error " + name + ": " + result.rejection().orElse("rejected"));
                }
            } else if (element instanceof hu.blackbelt.judo.meta.esm.ui.OperationForm form
                && "operation".equals(name)) {
                setOperationFormOperation(form, value.toString());
            } else {
                element.eSet(attr, convertOrFail(attr, value));
            }
            return;
        }
        EReference ref = (EReference) feature;
        if (EsmMutator.isConnectorField(element, name) && ref.isMany()) {
            List<EObject> targets = resolveAll(element, virtualRef(name), asList(value));
            for (EObject old : mutator.connectorTargets(element, name)) mutator.removeConnector(element, name, old);
            for (EObject t : targets) mutator.addConnector(element, name, t);
            return;
        }
        if (ref.isMany()) {
            List<EObject> targets = resolveAll(element, ref, asList(value));
            List<EObject> list = (List<EObject>) element.eGet(ref);
            list.clear();
            list.addAll(targets);
            return;
        }
        EObject target = resolveTarget(element, ref, value.toString());
        if (!mutator.setReferenceWithEsmUtils(element, ref, target)) {
            element.eSet(ref, target);
        }
    }

    /**
     * {@code OperationForm.operation} is a string resolved by simple name against the form's root
     * TO (field report 0005). Accept a short name or an FQN ({@code a::B.op} / {@code a::B::op}),
     * store the simple name, and verify the binding resolves; otherwise list the valid names.
     */
    private void setOperationFormOperation(hu.blackbelt.judo.meta.esm.ui.OperationForm form, String value) {
        // last segment after '.' or '::' ("a::B.op" and "a::B::op" both give "op")
        String simple = value.substring(Math.max(value.lastIndexOf('.'), value.lastIndexOf(':')) + 1);
        String previous = form.getOperation();
        form.setOperation(simple);
        if (form.getOperationReference() != null) {
            return;
        }
        form.setOperation(previous);
        List<String> valid = new ArrayList<>();
        for (EObject o = form.eContainer(); o != null; o = o.eContainer()) {
            if (o instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to) {
                to.getOperations().forEach(op -> valid.add(op.getName()));
                if (to instanceof hu.blackbelt.judo.meta.esm.structure.Class cls) {
                    cls.getAllSuperClasses().forEach(st -> {
                        if (st instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType sto) {
                            sto.getOperations().forEach(op -> valid.add(op.getName()));
                        }
                    });
                }
                break;
            }
        }
        throw new MutationInputException("error operation: '" + value + "' is not an operation of the form's root type"
            + "\nvalid " + (valid.isEmpty() ? "(none)" : String.join(" \u00b7 ", valid.stream().distinct().toList())));
    }

    private void unsetFeature(EObject element, String name) {
        EStructuralFeature feature = requireFeature(element, name);
        if (feature instanceof EReference ref && EsmMutator.isConnectorField(element, name)) {
            if (ref.isMany()) {
                for (EObject old : mutator.connectorTargets(element, name)) mutator.removeConnector(element, name, old);
            } else {
                mutator.setReferenceWithEsmUtils(element, ref, null);
            }
            return;
        }
        element.eUnset(feature);
    }

    @SuppressWarnings("unchecked")
    private void clearFeature(EObject element, String name) {
        EStructuralFeature feature = requireFeature(element, name);
        if (!feature.isMany()) {
            throw new MutationInputException("error " + name + ": not a list; use --unset " + name);
        }
        unsetFeature(element, name);
    }

    @SuppressWarnings("unchecked")
    private int listOp(EObject element, Map<String, Object> ops, boolean add) {
        int count = 0;
        for (Map.Entry<String, Object> op : ops.entrySet()) {
            String name = op.getKey();
            EStructuralFeature feature = requireFeature(element, name);
            if (!feature.isMany()) {
                throw new MutationInputException("error " + name + ": not a list; use --set " + name + "=<value>");
            }
            if (feature instanceof EAttribute attr) {
                List<Object> list = (List<Object>) element.eGet(attr);
                for (Object v : asList(op.getValue())) {
                    Object c = convertOrFail(attr, v);
                    if (add) list.add(c); else if (!list.remove(c)) throw new MutationInputException("error " + name + ": '" + v + "' is not in the list");
                    count++;
                }
                continue;
            }
            EReference ref = (EReference) feature;
            EReference resolveAs = EsmMutator.isConnectorField(element, name)
                ? virtualRef(name) : ref;
            for (EObject target : resolveAll(element, resolveAs, asList(op.getValue()))) {
                if (EsmMutator.isConnectorField(element, name)) {
                    if (add) mutator.addConnector(element, name, target); else mutator.removeConnector(element, name, target);
                } else {
                    List<EObject> list = (List<EObject>) element.eGet(ref);
                    if (add) list.add(target);
                    else if (!list.remove(target)) throw new MutationInputException("error " + name + ": " + esmSchema.getFqn(target).orElse("?") + " is not in the list");
                }
                count++;
            }
        }
        return count;
    }

    private Object convertOrFail(EAttribute attr, Object value) {
        Object converted = convertValue(value, attr.getEAttributeType());
        if (converted == null) {
            String valid = attr.getEAttributeType() instanceof EEnum en
                ? en.getELiterals().stream().map(EEnumLiteral::getName).collect(Collectors.joining("|"))
                : attr.getEAttributeType().getName();
            throw new MutationInputException("error " + attr.getName() + ": '" + value + "' is not valid\nvalid " + valid);
        }
        return converted;
    }

    private List<EObject> resolveAll(EObject element, EReference ref, List<Object> values) {
        List<EObject> result = new ArrayList<>();
        for (Object v : values) result.add(resolveTarget(element, ref, String.valueOf(v)));
        return result;
    }

    /** Fields whose valid set is scoped to the owning TO (ValidSets context scope table). */
    private static final Set<String> SCOPED = Set.of("dataFeature", "relationFeature", "operation",
        "hiddenBy", "enabledBy", "requiredBy");

    /** Resolves a reference value by FQN, {@code id:<xmi:id>} or unique short name. */
    private EObject resolveTarget(EObject element, EReference ref, String value) {
        if (SCOPED.contains(ref.getName()) && element instanceof hu.blackbelt.judo.meta.esm.namespace.Element) {
            return resolveScoped(element, ref.getName(), value);
        }
        EClass type = connectorTargetType(element, ref);
        Optional<EObject> target = resolveElement(value, type);
        if (target.isEmpty()) {
            throw new MutationInputException("error " + ref.getName() + ": '" + value + "' does not resolve to a "
                + type.getName() + "\nvalid " + validTargets(type));
        }
        if (!type.isInstance(target.get())) {
            throw new MutationInputException("error " + ref.getName() + ": '" + value + "' is a "
                + target.get().eClass().getName() + ", not a " + type.getName() + "\nvalid " + validTargets(type));
        }
        return target.get();
    }

    /**
     * Owner-scoped fields resolve against {@link ValidSets} only: simple name, FQN or
     * {@code id:}. Anything outside the set is rejected with the set as {@code valid}.
     */
    private EObject resolveScoped(EObject element, String field, String value) {
        var set = ValidSets.of(element, null, element.eClass(), field, o -> esmSchema.getFqn(o).orElse("?"))
            .orElseThrow(() -> new MutationInputException("error " + field + ": " + element.eClass().getName()
                + " is not inside a transfer object, so '" + value + "' cannot be checked"));
        String simple = value.substring(Math.max(value.lastIndexOf('.'), value.lastIndexOf(':')) + 1);
        for (EObject candidate : set.elements()) {
            if (value.equals("id:" + candidate.eResource().getURIFragment(candidate))
                    || value.equals(esmSchema.getFqn(candidate).orElse(null))
                    || simple.equals(memberName(candidate))) {
                return candidate;
            }
        }
        throw new MutationInputException("error " + field + ": '" + value + "' is not a " + set.kind()
            + "\nvalid " + ValidSets.inline(set.display(), 20));
    }

    private static String memberName(EObject o) {
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference d) return d.getMember().getName();
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference r) return r.getMember().getName();
        if (o instanceof hu.blackbelt.judo.meta.esm.operation.OperationReference op) return op.getMember().getName();
        var f = o.eClass().getEStructuralFeature("name");
        return f == null ? null : String.valueOf(o.eGet(f));
    }

    /** A detached EReference named like the connector field, typed by its target class. */
    private static EReference virtualRef(String name) {
        EReference r = EcoreFactory.eINSTANCE.createEReference();
        r.setName(name);
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        r.setEType("superTypes".equals(name) ? structure.getClass_() : structure.getTransferObjectType());
        return r;
    }

    /** Connector fields take the *target* type (an entity/TO), not the auto-created connector. */
    private static EClass connectorTargetType(EObject element, EReference ref) {
        String name = ref.getName();
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        if (ref.eContainer() == null) {
            return ref.getEReferenceType(); // virtualRef: already the target type
        }
        if (EsmMutator.isConnectorField(element, name)) {
            return switch (name) {
                case "mapping" -> structure.getEntityType();
                case "superTypes" -> structure.getClass_();
                default -> structure.getTransferObjectType();
            };
        }
        return ref.getEReferenceType();
    }

    /**
     * Resolves {@code value} as an FQN, then {@code id:<xmi:id>}, then a unique simple
     * name of the given type. An ambiguous short name fails listing the candidates.
     */
    Optional<EObject> resolveElement(String value, EClass type) {
        if (value == null || value.isBlank()) return Optional.empty();
        if (value.startsWith("id:")) {
            return Optional.ofNullable(esmSchema.getResource())
                .map(r -> r.getEObject(value.substring(3)));
        }
        Optional<EObject> byFqn = esmSchema.resolve(value);
        if (byFqn.isPresent()) return byFqn;
        if (type == null) return Optional.empty();
        if (!value.contains("::") && value.contains(".")) {
            // Short owner + member path, e.g. Order.total: resolve the owner, then its FQN path.
            int dot = value.indexOf('.');
            Optional<EObject> owner = resolveElement(value.substring(0, dot), EcorePackage.Literals.EOBJECT);
            return owner.flatMap(o -> esmSchema.getFqn(o)).flatMap(f -> esmSchema.resolve(f + value.substring(dot)));
        }
        if (value.contains("::")) return Optional.empty();
        List<EObject> matches = esmSchema.resolveAll(value).stream().filter(type::isInstance)
            .collect(Collectors.toList());
        if (matches.size() > 1) {
            throw new MutationInputException("error '" + value + "' is ambiguous\nvalid "
                + matches.stream().map(m -> esmSchema.getFqn(m).orElse("?")).collect(Collectors.joining(" · ")));
        }
        return matches.stream().findFirst();
    }

    private String validTargets(EClass type) {
        List<String> fqns = esmSchema.streamInstances(type)
            .map(o -> esmSchema.getFqn(o).orElse(null)).filter(Objects::nonNull).sorted().collect(Collectors.toList());
        String shown = fqns.stream().limit(10).collect(Collectors.joining(" · "));
        return fqns.size() > 10 ? shown + " (+" + (fqns.size() - 10) + " more)" : shown;
    }

    /** List values: collections flatten, and comma-separated strings split (list fields only). */
    private static List<Object> asList(Object value) {
        List<Object> result = new ArrayList<>();
        for (Object v : value instanceof Collection<?> c ? c : List.of(value)) {
            if (v instanceof String s && s.contains(",")) {
                Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).forEach(result::add);
            } else {
                result.add(v);
            }
        }
        return result;
    }

    private static List<String> asStringList(Object value) {
        return asList(value).stream().map(String::valueOf).collect(Collectors.toList());
    }

    /**
     * Converts a value to the appropriate EMF type.
     */
    private Object convertValue(Object value, EDataType dataType) {
        if (value == null) {
            return null;
        }

        String typeName = dataType.getName();
        Class<?> instanceClass = dataType.getInstanceClass();

        if (instanceClass == String.class) {
            return value.toString();
        } else if (
            instanceClass == Boolean.class || instanceClass == boolean.class
        ) {
            if (value instanceof Boolean) {
                return value;
            }
            return Boolean.parseBoolean(value.toString());
        } else if (
            instanceClass == Integer.class || instanceClass == int.class
        ) {
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return Integer.parseInt(value.toString());
        } else if (instanceClass == Long.class || instanceClass == long.class) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(value.toString());
        } else if (
            instanceClass == Double.class || instanceClass == double.class
        ) {
            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }
            return Double.parseDouble(value.toString());
        } else if (
            instanceClass == Float.class || instanceClass == float.class
        ) {
            if (value instanceof Number) {
                return ((Number) value).floatValue();
            }
            return Float.parseFloat(value.toString());
        } else if (instanceClass != null && instanceClass.isEnum()) {
            return findEnumValue(instanceClass, value.toString());
        }

        // Default: try to use the factory
        try {
            return dataType
                .getEPackage()
                .getEFactoryInstance()
                .createFromString(dataType, value.toString());
        } catch (Exception e) {
            LOG.warn(
                "Could not convert value '{}' to type {}",
                value,
                typeName
            );
            return null;
        }
    }

    /**
     * Finds an enum constant by name.
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private Object findEnumValue(Class<?> enumClass, String name) {
        try {
            return Enum.valueOf((Class<Enum>) enumClass, name.toUpperCase());
        } catch (IllegalArgumentException e) {
            // Try case-insensitive match
            for (Object constant : enumClass.getEnumConstants()) {
                if (constant.toString().equalsIgnoreCase(name)) {
                    return constant;
                }
            }
            return null;
        }
    }

    // -----------------------------------------------------------------
    // Positional-mutation error message constants.
    //
    // These are normative — the graphql-mutations capability spec quotes them
    // verbatim. {0} placeholders are filled via {@link String#format} when
    // constructing the exception message.
    // -----------------------------------------------------------------

    /** Error string when more than one of index/before/after is supplied. */
    static final String ERR_AMBIGUOUS_POSITION =
        "Container position is ambiguous: only one of index/before/after may be set";

    /** Error string when before/after refers to a non-sibling FQN. */
    static final String ERR_SIBLING_NOT_FOUND_FMT =
        "Sibling not found in container: %s";

    /** Error string when an explicit index is negative or > size. */
    static final String ERR_INDEX_OUT_OF_BOUNDS_FMT =
        "Index out of bounds: %d (size=%d)";

    /** Error string when a positional input is applied to a single-valued ref. */
    static final String ERR_POSITION_SINGLE_VALUED_FMT =
        "Position not applicable for single-valued containment: %s";


    /**
     * Resolves an absolute insertion / target index from the three optional
     * positional inputs accepted by {@code *CreateInput} and {@code MoveInput}:
     * {@code index}, {@code before}, {@code after}. At most one may be set.
     *
     * <p>Behavior contract (mirrors the graphql-mutations capability spec):
     * <ul>
     *   <li>All three null → returns {@code list.size()} (append semantics).
     *   <li>More than one non-null → throws with {@link #ERR_AMBIGUOUS_POSITION}.
     *   <li>{@code index} negative or {@code > list.size()} → throws with
     *       {@link #ERR_INDEX_OUT_OF_BOUNDS_FMT}.
     *   <li>{@code before} / {@code after} not resolving to a sibling already
     *       contained by {@code list} (and distinct from {@code self}) → throws
     *       with {@link #ERR_SIBLING_NOT_FOUND_FMT}.
     * </ul>
     *
     * <p>{@code self} is the element being moved (for {@code move}) and is excluded from the
     * {@code before} / {@code after} lookup so users cannot place an element
     * relative to itself. For {@code create}, {@code self} is {@code null}.
     *
     * @param list   the parent containment list the resolved index refers to
     * @param index  optional explicit 0-based index
     * @param before optional FQN of a sibling — resolved index is the sibling's
     *               current position (caller decides whether to use this directly
     *               or after compensating for a removed self)
     * @param after  optional FQN of a sibling — resolved index is the sibling's
     *               current position + 1
     * @param self   the element being repositioned, or {@code null} for create
     * @return the resolved 0-based target index in {@code list}
     * @throws EsmMutationException on validation failure
     */
    int resolvePosition(
        EList<? extends EObject> list,
        Integer index,
        String before,
        String after,
        EObject self
    ) {
        return resolvePosition(
            list,
            index,
            before,
            after,
            self,
            eo -> esmSchema.getFqn(eo)
        );
    }

    /**
     * Test-friendly overload of {@link #resolvePosition(EList, Integer, String, String, EObject)}
     * that takes the FQN lookup as an explicit function, decoupling the
     * helper from the {@code esmSchema} field. Production code calls the
     * 5-arg overload; unit tests inject a fake fqn provider.
     */
    int resolvePosition(
        EList<? extends EObject> list,
        Integer index,
        String before,
        String after,
        EObject self,
        java.util.function.Function<EObject, Optional<String>> fqnLookup
    ) {
        int provided = 0;
        if (index != null) provided++;
        if (before != null && !before.isBlank()) provided++;
        if (after != null && !after.isBlank()) provided++;

        if (provided > 1) {
            throw new EsmMutationException(ERR_AMBIGUOUS_POSITION);
        }
        if (provided == 0) {
            return list.size();
        }

        if (index != null) {
            if (index < 0 || index > list.size()) {
                throw new EsmMutationException(
                    String.format(
                        ERR_INDEX_OUT_OF_BOUNDS_FMT,
                        index,
                        list.size()
                    )
                );
            }
            return index;
        }

        String siblingFqn = (before != null && !before.isBlank())
            ? before
            : after;
        int siblingIndex = findSiblingIndex(list, siblingFqn, self, fqnLookup);
        if (siblingIndex < 0) {
            throw new EsmMutationException(
                String.format(ERR_SIBLING_NOT_FOUND_FMT, siblingFqn)
            );
        }
        return (before != null && !before.isBlank())
            ? siblingIndex
            : siblingIndex + 1;
    }

    /**
     * Looks up a sibling's index in {@code list} by FQN, excluding {@code self}.
     * Returns -1 if no sibling matches.
     *
     * <p>FQN comparison goes through the supplied {@code fqnLookup} so unit
     * tests can drive the lookup from a fixture map; production callers pass
     * {@code eo -> esmSchema.getFqn(eo)} which uses the same recursive
     * {@code parent::name} semantics as the rest of the CLI.
     */
    private int findSiblingIndex(
        EList<? extends EObject> list,
        String fqn,
        EObject self,
        java.util.function.Function<EObject, Optional<String>> fqnLookup
    ) {
        for (int i = 0; i < list.size(); i++) {
            EObject candidate = list.get(i);
            if (candidate == self) {
                continue;
            }
            String candidateFqn = fqnLookup.apply(candidate).orElse(null);
            if (fqn.equals(candidateFqn)) {
                return i;
            }
        }
        return -1;
    }







    /**
     * Post-mutation validation findings of the current request thread; printed as
     * {@code warn} lines by the command instead of only being logged (field report 0003).
     */
    public static final ThreadLocal<List<String>> VALIDATION = ThreadLocal.withInitial(ArrayList::new);

    /**
     * Runs validation using the GenericModelSchema and records the findings.
     */
    private void runValidation() {
        try {
            Logger validationLogger = validationLoggerSupplier.get();
            esmSchema.validate(validationLogger);
        } catch (CliValidationException e) {
            VALIDATION.get().addAll(e.getErrors());
            LOG.debug("ESM validation errors: {}", String.join(", ", e.getErrors()));
        } catch (Exception e) {
            VALIDATION.get().add("validation could not run: " + e.getMessage());
            LOG.debug("ESM validation failed: {}", e.getMessage());
        }
    }


    /**
     * Creates an error result for create/update mutations (backward compatible).
     */
    private Map<String, Object> createErrorResult(String message) {
        return Map.of(
            "success",
            false,
            "fqn",
            "",
            "type",
            "",
            "message",
            message
        );
    }

    /**
     * Creates an error result for delete mutations (backward compatible).
     */
    private Map<String, Object> createDeleteErrorResult(String message) {
        return Map.of("success", false, "deletedFqn", "", "message", message);
    }

    /**
     * Sets self-binding for STORED DataFeature/RelationFeature members on EntityTypes.
     * <p>
     * ESM validation rules require that STORED members on EntityTypes have their
     * `binding` reference set to themselves. This enables the transformation system
     * to map EntityType members to auto-generated TransferObject members.
     * <p>
     * This method checks:
     * <ul>
     *   <li>Container is an EntityType</li>
     *   <li>Element has a 'binding' reference</li>
     *   <li>Element has a 'memberType' attribute equal to STORED (or is STORED by default)</li>
     * </ul>
     *
     * @param element   the newly created element
     * @param container the container (namespace) where the element was added
     */
    private void setSelfBindingIfNeeded(EObject element, EObject container) {
        EClass eClass = element.eClass();
        EClass containerClass = container.eClass();

        // Check if container is an EntityType
        if (!"EntityType".equals(containerClass.getName())) {
            return;
        }

        // Check if element has a 'binding' reference
        EStructuralFeature bindingFeature = eClass.getEStructuralFeature(
            "binding"
        );
        if (!(bindingFeature instanceof EReference)) {
            return;
        }

        // Check if element has 'memberType' attribute
        EStructuralFeature memberTypeFeature = eClass.getEStructuralFeature(
            "memberType"
        );
        if (memberTypeFeature instanceof EAttribute) {
            Object memberType = element.eGet(memberTypeFeature);
            // memberType is an enum - check if it's STORED (the first literal, value 0)
            // MemberType.STORED has value 0, DERIVED=1, MAPPED=2, TRANSIENT=3
            if (memberType != null) {
                String memberTypeName = memberType.toString();
                if (!"STORED".equalsIgnoreCase(memberTypeName)) {
                    // Not STORED, don't set self-binding
                    return;
                }
            }
            // If memberType is null, default is STORED, so continue
        }

        // Set binding to self
        EReference bindingRef = (EReference) bindingFeature;

        // Verify the binding reference type is compatible with the element
        if (bindingRef.getEReferenceType().isInstance(element)) {
            element.eSet(bindingRef, element);
            LOG.debug(
                "Set self-binding for {} in EntityType",
                eClass.getName()
            );
        }
    }

    /**
     * Sets context-specific defaults for elements created in TransferObjectType containers.
     * <p>
     * EMF metamodel defaults are designed for EntityType:
     * <ul>
     *   <li>memberType = STORED</li>
     *   <li>relationKind = ASSOCIATION</li>
     *   <li>operationType = INSTANCE</li>
     * </ul>
     * <p>
     * However, TransferObjectType requires different defaults:
     * <ul>
     *   <li>memberType = TRANSIENT (STORED is only valid for EntityType)</li>
     *   <li>relationKind = AGGREGATION (unmapped TransferObjects require AGGREGATION)</li>
     *   <li>operationType = STATIC (INSTANCE is only valid for EntityType)</li>
     * </ul>
     * <p>
     * This mirrors the behavior of EsmUtils in the Designer which sets these
     * context-specific defaults when creating elements via the UI.
     *
     * @param element   the newly created element
     * @param container the container where the element was added
     * @param input     the user-provided input (to check if user explicitly set values)
     */
    private void setDefaultsForTransferObjectType(
        EObject element,
        EObject container,
        Map<String, Object> input
    ) {
        EClass eClass = element.eClass();
        EClass containerClass = container.eClass();

        // Check if container is a TransferObjectType but NOT an EntityType
        // EntityType extends TransferObjectType in the metamodel
        // We use isSuperTypeOf for proper EMF type hierarchy checking
        EClass transferObjectTypeClass = (EClass) containerClass
            .getEPackage()
            .getEClassifier("TransferObjectType");
        EClass entityTypeClass = (EClass) containerClass
            .getEPackage()
            .getEClassifier("EntityType");

        if (transferObjectTypeClass == null) {
            return; // TransferObjectType not found in metamodel
        }

        boolean isTransferObjectType = transferObjectTypeClass.isSuperTypeOf(
            containerClass
        );
        boolean isEntityType =
            entityTypeClass != null &&
            entityTypeClass.isSuperTypeOf(containerClass);

        // Only apply defaults for TransferObjectType that is NOT an EntityType
        if (!isTransferObjectType || isEntityType) {
            return;
        }

        // Set memberType = TRANSIENT if not explicitly provided
        if (!input.containsKey("memberType")) {
            EStructuralFeature memberTypeFeature = eClass.getEStructuralFeature(
                "memberType"
            );
            if (memberTypeFeature instanceof EAttribute) {
                Object transientValue = findEnumLiteral(
                    (EAttribute) memberTypeFeature,
                    "TRANSIENT"
                );
                if (transientValue != null) {
                    element.eSet(memberTypeFeature, transientValue);
                    LOG.debug(
                        "Set default memberType=TRANSIENT for {} in TransferObjectType",
                        eClass.getName()
                    );
                }
            }
        }

        // Set relationKind = AGGREGATION if not explicitly provided
        if (!input.containsKey("relationKind")) {
            EStructuralFeature relationKindFeature =
                eClass.getEStructuralFeature("relationKind");
            if (relationKindFeature instanceof EAttribute) {
                Object aggregationValue = findEnumLiteral(
                    (EAttribute) relationKindFeature,
                    "AGGREGATION"
                );
                if (aggregationValue != null) {
                    element.eSet(relationKindFeature, aggregationValue);
                    LOG.debug(
                        "Set default relationKind=AGGREGATION for {} in TransferObjectType",
                        eClass.getName()
                    );
                }
            }
        }

        // Set operationType = STATIC if not explicitly provided
        if (!input.containsKey("operationType")) {
            EStructuralFeature operationTypeFeature =
                eClass.getEStructuralFeature("operationType");
            if (operationTypeFeature instanceof EAttribute) {
                Object staticValue = findEnumLiteral(
                    (EAttribute) operationTypeFeature,
                    "STATIC"
                );
                if (staticValue != null) {
                    element.eSet(operationTypeFeature, staticValue);
                    LOG.debug(
                        "Set default operationType=STATIC for {} in TransferObjectType",
                        eClass.getName()
                    );
                }
            }
        }
    }

    /**
     * Builds a map representing an EObject for GraphQL element return.
     * <p>
     * Creates a map with:
     * <ul>
     *   <li>fqn - Fully qualified name</li>
     *   <li>_type - EClass name</li>
     *   <li>name - Element name (if available)</li>
     *   <li>attributes - All non-derived, non-transient attributes as a map</li>
     * </ul>
     *
     * @param obj the EObject to convert
     * @return a map suitable for GraphQL response
     */
    private Map<String, Object> buildElementData(EObject obj) {
        Map<String, Object> result = new LinkedHashMap<>();

        // Core fields
        result.put("fqn", esmSchema.getFqn(obj).orElse(null));
        result.put("_type", obj.eClass().getName());

        // Get name attribute if it exists
        EStructuralFeature nameFeature = obj.eClass().getEStructuralFeature("name");
        if (nameFeature instanceof EAttribute) {
            result.put("name", obj.eGet(nameFeature));
        } else {
            result.put("name", null);
        }

        // Build attributes map from all non-derived, non-transient EAttributes
        Map<String, Object> attributes = new LinkedHashMap<>();
        for (EAttribute attr : obj.eClass().getEAllAttributes()) {
            if (!attr.isDerived() && !attr.isTransient()) {
                Object value = obj.eGet(attr);
                if (value != null) {
                    if (value instanceof Enum<?>) {
                        attributes.put(attr.getName(), ((Enum<?>) value).name());
                    } else {
                        attributes.put(attr.getName(), value);
                    }
                }
            }
        }
        result.put("attributes", attributes);

        return result;
    }

    /**
     * Finds an enum literal by name from an EAttribute's type.
     *
     * @param attribute   the EAttribute with enum type
     * @param literalName the name of the literal to find
     * @return the enum literal instance, or null if not found
     */
    /** Signals a user-input failure that should surface verbatim in the response. */
    private static final class MutationInputException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        MutationInputException(String message) {
            super(message);
        }
    }

    private Object findEnumLiteral(EAttribute attribute, String literalName) {
        EDataType dataType = attribute.getEAttributeType();
        if (!(dataType instanceof EEnum)) {
            return null;
        }
        EEnum eEnum = (EEnum) dataType;
        EEnumLiteral literal = eEnum.getEEnumLiteral(literalName);
        if (literal != null) {
            return literal.getInstance();
        }
        return null;
    }
}
