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
     * @param validationLoggerSupplier unused (validation findings are captured, 0041); kept for callers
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
            .field(
                newFieldDefinition()
                    .name("fromIndex")
                    .type(GraphQLInt)
                    .description("move only: 0-based position of the element before the move; null for other mutations.")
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

        // Virtual features (EsmUtils.getVirtualFeatures): Designer fields over several features,
        // written through EsmUtils.setValue with the Designer's follow-on changes. Values as text.
        for (var v : hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getVirtualFeatures(eClass)) {
            if (eClass.getEStructuralFeature(v.name()) != null || connectors.containsKey(v.name())) continue;
            builder.field(newInputObjectField().name(v.name()).type(v.valueType() == Boolean.class ? GraphQLBoolean : GraphQLString)
                .description("Designer field over " + String.join(", ", v.backingFeatures())).build());
        }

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
        // by instance class: boxed types (EIntegerObject rowsPerPage) are numbers too (R20); enums as strings
        return switch (hu.blackbelt.judo.cli.util.EmfScalars.kind(attr.getEAttributeType())) {
            case BOOLEAN -> GraphQLBoolean;
            case INT -> GraphQLInt;
            case FLOAT -> GraphQLFloat;
            case STRING, ENUM -> GraphQLString;
        };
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

            // D5: types with a non-create route (connector, page fill, inheritance, not authored)
            var route = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCreationRoute(eClass);
            Optional<String> routeError = route.flatMap(r -> EsmMutator.routeError(eClass, r));
            if (routeError.isPresent()) {
                return createErrorResult(routeError.get());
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
                var source = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getFeatureSource(container);
                if (source == null) {
                    throw new MutationInputException("error " + esmSchema.getFqn(container).orElse("container")
                        + " is not a UI container of a transfer object");
                }
                Object feature = placeableFeature(container, String.valueOf(typeInput.get(placement.get()[0])), placement.get()[1]);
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
                // Creators that take their target up front (relation, access, mapped TO, operation output)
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
            } else if (noContainment && route.isPresent()
                    && route.get().kind() == hu.blackbelt.judo.meta.esm.runtime.EsmUtils.CreationRoute.Kind.PLACEMENT) {
                throw new MutationInputException(EsmMutator.placementError(eClass, container,
                    esmSchema.getFqn(container).orElse("<container>")));
            } else if (noContainment && route.isPresent()
                    && route.get().kind() == hu.blackbelt.judo.meta.esm.runtime.EsmUtils.CreationRoute.Kind.DEDICATED) {
                typeInput = new HashMap<>(typeInput);
                viaEsmUtils = Optional.of(createDedicated(eClass, container, typeInput));
            }
            if (viaEsmUtils.isEmpty()) {
                // D5: creatable types go through EsmUtils.create in the containment getCreatableTypes names
                final EReference wanted = containmentRef;
                boolean creatable = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCreatableTypes(container).stream()
                    .anyMatch(c -> c.type() == eClass && c.containment() == wanted);
                if (!creatable) {
                    throw new MutationInputException("error " + typeName + " cannot be created in "
                        + esmSchema.getFqn(container).orElse(container.eClass().getName())
                        + "\nvalid " + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCreatableTypes(container)
                            .stream().map(c -> c.type().getName()).distinct().sorted().toList(), 20));
                }
                viaEsmUtils = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.create(container, eClass, containmentRef);
            }
            newElement = viaEsmUtils.orElseThrow(() -> new MutationInputException("error " + typeName
                + " cannot be created in " + esmSchema.getFqn(container).orElse(container.eClass().getName())));
            if (newElement.eContainer() == container && newElement.eContainmentFeature() == containmentRef
                    && hasPositionInput) {
                mutator.move(newElement, Math.min(insertIndex, targetList.size() - 1));
            }

            // Apply the requested fields (name, attributes, references)
            setAttributes(newElement, typeInput);

            // Required fields still unset after EsmUtils defaults + input → reject
            String missing = missingRequired(newElement);
            if (missing != null) {
                throw new MutationInputException(missing);
            }
            requireUniqueName(newElement);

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
            if (input.containsKey("name")) {
                requireUniqueName(element);
            }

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
        } catch (MutationInputException e) {
            return createDeleteErrorResult(e.getMessage());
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
            Map<String, Object> result = moveResult(element, newFqn, list.indexOf(element));
            result.put("fromIndex", currentIndex);
            return result;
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
            requireUniqueName(element);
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
     * D5 DEDICATED creators. Arguments come from {@code input} (consumed); a missing required
     * argument is an {@code error} + {@code fix}. MenuItemAccess has no creator (made with its Access).
     */
    private EObject createDedicated(EClass eClass, EObject parent, Map<String, Object> input) {
        var m = hu.blackbelt.judo.meta.esm.measure.MeasurePackage.eINSTANCE;
        var s = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        var o = hu.blackbelt.judo.meta.esm.operation.OperationPackage.eINSTANCE;
        var a = hu.blackbelt.judo.meta.esm.accesspoint.AccesspointPackage.eINSTANCE;
        var ui = hu.blackbelt.judo.meta.esm.ui.UiPackage.eINSTANCE;
        String type = eClass.getName();
        String ns = esmSchema.getFqn(parent).orElse("<parent>");
        switch (type) {
            case "OneWayRelationMember", "TwoWayRelationMember", "Access" ->
                throw new MutationInputException("error target: required for " + type
                    + "\nfix create -t " + type + " --ns " + ns + " --set target=<" + ("Access".equals(type) ? "transferObject" : "class") + ">");
            case "MeasuredType" -> {
                var unit = (hu.blackbelt.judo.meta.esm.measure.Unit) dedicatedArg(input, "storeUnit", m.getUnit(), true, type, ns);
                return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.createMeasuredType(requireParent(parent,
                    hu.blackbelt.judo.meta.esm.namespace.Namespace.class, type), unit);
            }
            case "MeasureDefinitionTerm" -> {
                var unit = (hu.blackbelt.judo.meta.esm.measure.Unit) dedicatedArg(input, "unit", m.getUnit(), true, type, ns);
                return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addMeasureDefinitionTerm(requireParent(parent,
                    hu.blackbelt.judo.meta.esm.measure.Measure.class, type), unit);
            }
            case "MimeType" -> {
                String t = stringArg(input, "type", type, ns);
                String sub = stringArg(input, "subType", type, ns);
                return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addMimeType(requireParent(parent,
                    hu.blackbelt.judo.meta.esm.namespace.Model.class, type), t, sub);
            }
            case "Claim" -> {
                Object ct = input.remove("claimType");
                var claimType = ct == null ? null : hu.blackbelt.judo.meta.esm.accesspoint.ClaimType.get(String.valueOf(ct));
                if (ct != null && claimType == null) {
                    throw new MutationInputException("error claimType: '" + ct + "' is not valid\nvalid "
                        + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(hu.blackbelt.judo.meta.esm.accesspoint.ClaimType.VALUES.stream().map(Object::toString).toList(), 20));
                }
                var attribute = (hu.blackbelt.judo.meta.esm.structure.DataMember) dedicatedArg(input, "attribute", s.getDataMember(), false, type, ns);
                return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addClaim(requireParent(parent,
                    hu.blackbelt.judo.meta.esm.accesspoint.ActorType.class, type), claimType, attribute);
            }
            case "MenuItemOperation" -> {
                var op = (hu.blackbelt.judo.meta.esm.operation.Operation) dedicatedArg(input, "operation", o.getOperation(), true, type, ns);
                var target = (hu.blackbelt.judo.meta.esm.structure.TransferObjectType) dedicatedArg(input, "target", s.getTransferObjectType(), false, type, ns);
                hu.blackbelt.judo.meta.esm.ui.MenuItemGroup group = parent instanceof hu.blackbelt.judo.meta.esm.ui.MenuItemGroup g ? g : null;
                EObject actor = parent;
                while (actor != null && !(actor instanceof hu.blackbelt.judo.meta.esm.accesspoint.ActorType)) actor = actor.eContainer();
                if (actor == null) {
                    throw new MutationInputException("error " + ns + " is not an actor or a menu group of one");
                }
                return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addMenuItemOperation(
                    (hu.blackbelt.judo.meta.esm.accesspoint.ActorType) actor, op, target, group);
            }
            default -> throw new MutationInputException("error " + type + " has no CLI creator: "
                + hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCreationRoute(eClass).map(r -> r.description()).orElse(""));
        }
    }

    private <T> T requireParent(EObject parent, Class<T> type, String created) {
        if (type.isInstance(parent)) return type.cast(parent);
        throw new MutationInputException("error " + created + " is created in a " + type.getSimpleName()
            + ", not in " + esmSchema.getFqn(parent).orElse(parent.eClass().getName()));
    }

    private EObject dedicatedArg(Map<String, Object> input, String field, EClass type, boolean required, String created, String ns) {
        Object value = input.remove(field);
        if (value == null) {
            if (!required) return null;
            throw new MutationInputException("error " + field + ": required for " + created
                + "\nfix create -t " + created + " --ns " + ns + " --set " + field + "=<" + type.getName() + ">");
        }
        String v = String.valueOf(value);
        return resolveElement(v, type).filter(type::isInstance)
            .orElseThrow(() -> new MutationInputException("error " + field + ": '" + v + "' does not resolve to a "
                + type.getName() + "\nvalid " + validTargets(type)));
    }

    private static String stringArg(Map<String, Object> input, String field, String created, String ns) {
        Object value = input.remove(field);
        if (value == null || String.valueOf(value).isBlank()) {
            throw new MutationInputException("error " + field + ": required for " + created
                + "\nfix create -t " + created + " --ns " + ns + " --set " + field + "=<value>");
        }
        return String.valueOf(value);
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
            var source = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getFeatureSource(container);
            if (source == null) {
                throw new MutationInputException("error " + fqn + " is a " + container.eClass().getName()
                    + ", not a UI container of a transfer object");
            }
            if (features == null || features.isEmpty()) {
                throw new MutationInputException("error --feature is required\nvalid "
                    + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(placeable(container), 20));
            }
            for (String name : features) {
                Object feature = placeableFeature(container, name, as);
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

    /** Short names of the features {@code container} can place ({@code EsmUtils.getPlaceableFeatures}). */
    private static List<String> placeable(EObject container) {
        return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getPlaceableFeatures(container).stream()
            .map(f -> f instanceof EObject o ? memberName(o) : String.valueOf(f)).distinct().toList();
    }

    /**
     * The placeable feature of {@code container} named {@code value}. A qualified name ({@code ::} or {@code .})
     * matches only that feature. A simple name shared by several features (a relation table offers the row
     * type's and the page owner's operations, R18) takes the one that has role {@code as}, else the first.
     */
    private Object placeableFeature(EObject container, String value, String as) {
        boolean qualified = value.contains(":") || value.contains(".");
        List<Object> matches = new ArrayList<>();
        for (Object f : hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getPlaceableFeatures(container)) {
            if (!(f instanceof EObject o)) continue;
            if (qualified ? sameFqn(value, esmSchema.getFqn(o).orElse(null)) : value.equals(memberName(o))) {
                matches.add(f);
            }
        }
        if (matches.size() > 1 && as != null) {
            for (Object f : matches) {
                if (hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getPlacementRoles(container, f).stream()
                    .anyMatch(r -> hu.blackbelt.judo.cli.mutation.EsmMutator.roleName(r).equals(as))) {
                    return f;
                }
            }
        }
        if (!matches.isEmpty()) {
            return matches.get(0);
        }
        var to = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getFeatureSource(container);
        throw new MutationInputException("error feature: '" + value + "' is not a feature "
            + (to == null ? "this container can place" : "of " + to.getName() + " placeable here")
            + "\nvalid " + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(placeable(container), 20));
    }

    /**
     * {@code a} names {@code fqn}, up to the member separator ({@code Type.member} vs {@code Type::member}); a
     * partly qualified name ({@code Type.member}) matches the end of the full one.
     */
    private static boolean sameFqn(String a, String fqn) {
        if (fqn == null) return false;
        String x = a.replace(".", "::"), y = fqn.replace(".", "::");
        return y.equals(x) || y.endsWith("::" + x);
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
     * Refuses a name already used in the element's container, as judo-meta-esm's
     * {@code EsmUtils.isUniqueName} decides (field report item 4). Called inside the step, so
     * the exception rolls the whole step back.
     */
    private void requireUniqueName(EObject element) {
        if (element instanceof hu.blackbelt.judo.meta.esm.namespace.NamedElement named && named.getName() != null
                && !hu.blackbelt.judo.meta.esm.runtime.EsmUtils.isUniqueName(named)) {
            throw new MutationInputException("error name '" + named.getName() + "' is already used in "
                + esmSchema.getFqn(element.eContainer()).orElse(element.eContainer().eClass().getName())
                + "\nfix choose another name");
        }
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
     * Applies field values and field ops to an element (D2 + D4). Fields are taken in command order:
     * each is validated (lexical rules, applicability, editability, conversion, candidate resolution)
     * against the state the earlier fields left, then written through {@code EsmUtils.setValue} /
     * {@code addValue} / {@code removeValue}, which apply the Designer's follow-on changes. Every
     * failure is collected; any failure fails the whole step (the transaction rolls back, nothing is
     * written).
     *
     * <p>{@code null} is an error (use unset), {@code ""} is a real empty string (string attributes
     * only), a list value replaces the whole list, add/remove/clear edit lists.
     *
     * @return the number of field edits planned
     */
    @SuppressWarnings("unchecked")
    private int setAttributes(EObject element, Map<String, Object> input) {
        int count = 0;
        List<Map.Entry<String, Object>> pending = new ArrayList<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            if (!ROUTING_FIELDS.contains(entry.getKey())) pending.add(entry);
        }
        Map<String, String> rejected = new LinkedHashMap<>();
        // fields in command order; a rejected field is retried after the others, so a field enabled by a
        // later one (getterExpression before memberType=DERIVED) still lands (0040). Stops when a pass
        // writes nothing new.
        while (!pending.isEmpty()) {
            List<Map.Entry<String, Object>> retry = new ArrayList<>();
            rejected.clear();
            int before = count;
            for (Map.Entry<String, Object> entry : pending) {
                try {
                    count += write(element, entry.getKey(), entry.getValue());
                } catch (MutationInputException | IllegalArgumentException ex) {
                    retry.add(entry);
                    rejected.put(entry.getKey(), ex.getMessage());
                }
            }
            if (retry.isEmpty() || count == before) break;
            pending = retry;
        }
        if (!rejected.isEmpty()) {
            // any failure fails the step: the transaction rolls every write of this command back
            throw new MutationInputException(String.join("\n", rejected.values()));
        }
        return count;
    }

    /** Validates one field (or field op) against the current state and writes it; returns the write count. */
    @SuppressWarnings("unchecked")
    private int write(EObject element, String key, Object value) {
        List<Write> writes = switch (key) {
            case OP_UNSET -> asStringList(value).stream().map(f -> planUnset(element, f, false)).toList();
            case OP_CLEAR -> asStringList(value).stream().map(f -> planUnset(element, f, true)).toList();
            case OP_ADD -> planListOp(element, (Map<String, Object>) value, true);
            case OP_REMOVE -> planListOp(element, (Map<String, Object>) value, false);
            default -> List.of(planSet(element, key, value));
        };
        for (Write w : writes) w.apply(element);
        return writes.size();
    }

    /** One planned API edit: {@code values} are candidate objects / converted literals. */
    private record Write(String cli, String api, Kind kind, List<Object> values) {
        enum Kind { SET, UNSET, REPLACE, ADD, REMOVE, NONE }

        void apply(EObject element) {
            var esm = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.class;
            switch (kind) {
                case SET -> check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.setValue(element, api, values.get(0)));
                case UNSET -> check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.setValue(element, api, null));
                case ADD -> values.forEach(v -> check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addValue(element, api, v)));
                case REMOVE -> values.forEach(v -> check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeValue(element, api, v)));
                case REPLACE -> {
                    List<Object> current = currentList(element, api);
                    for (Object old : current) {
                        if (!values.contains(old)) check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeValue(element, api, old));
                    }
                    for (Object v : values) {
                        if (!current.contains(v)) check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addValue(element, api, v));
                    }
                    // R38: the requested order too — re-add the entries in order when it differs
                    if (!currentList(element, api).equals(values)) {
                        for (Object v : values) check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.removeValue(element, api, v));
                        for (Object v : values) check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.addValue(element, api, v));
                    }
                }
                case NONE -> { }
            }
        }

        private void check(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.EditResult result) {
            if (!result.applied() && result.rejection().isPresent()) {
                throw new MutationInputException("error " + cli + ": " + result.rejection().get());
            }
        }
    }

    /** Current values of a many-valued API feature in candidate form (superTypes, faults, plain lists). */
    @SuppressWarnings("unchecked")
    private static List<Object> currentList(EObject element, String api) {
        if ("superTypes".equals(api) && element instanceof hu.blackbelt.judo.meta.esm.structure.Class c) {
            return new ArrayList<>(c.getGeneralizations().stream().map(g -> (Object) g.getTarget()).toList());
        }
        if ("faults".equals(api) && element instanceof hu.blackbelt.judo.meta.esm.operation.Operation op) {
            return new ArrayList<>(op.getFaults().stream().map(f -> (Object) f.getTarget()).toList());
        }
        EStructuralFeature f = element.eClass().getEStructuralFeature(api);
        return f == null ? new ArrayList<>() : new ArrayList<>((List<Object>) element.eGet(f));
    }

    /** The API feature of a CLI field: structural, virtual or connector; else an error listing the fields. */
    private Field field(EObject element, String cli) {
        String api = hu.blackbelt.judo.cli.mutation.EsmFieldNames.toApi(cli);
        EClass eClass = element.eClass();
        var virtual = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getVirtualFeatures(eClass).stream()
            .filter(v -> v.name().equals(api)).findFirst();
        if (virtual.isPresent()) return new Field(cli, api, null, virtual.get().valueType(), false);
        EStructuralFeature feature = eClass.getEStructuralFeature(api);
        if (hu.blackbelt.judo.cli.mutation.SchemaDescriber.isConnector(eClass, cli)) {
            // wired by the API (setMapping, addSuperType, setInput, setPrincipal, faults): values are its candidates
            return new Field(cli, api, null, null, hu.blackbelt.judo.cli.mutation.SchemaDescriber.isListConnector(eClass, cli));
        }
        if (feature == null || (!feature.isChangeable() || feature.isDerived() || feature.isTransient()
                || feature instanceof EReference r && (r.isContainment() || r.isContainer()))) {
            if (feature instanceof EReference r && r.isContainment()) {
                throw new MutationInputException("error " + cli + ": containment; create children with create -t <Type> --ns <parent>");
            }
            String valid = hu.blackbelt.judo.cli.mutation.SchemaDescriber.describe(eClass, null, null, o -> "").stream()
                .map(hu.blackbelt.judo.cli.mutation.SchemaDescriber.Field::name).sorted().collect(Collectors.joining(" · "));
            throw new MutationInputException("error " + cli + ": not a field of " + eClass.getName() + "\nvalid " + valid);
        }
        return new Field(cli, api, feature, null, feature.isMany());
    }

    private record Field(String cli, String api, EStructuralFeature feature, Class<?> virtualType, boolean many) {
    }

    /** D4 phase-1 checks shared by every write: applicable and editable. */
    private void requireWritable(EObject element, Field f) {
        EClass eClass = element.eClass();
        if (f.feature() instanceof EAttribute attr && DerivedAttributes.findGetterOverride(eClass, attr).isPresent()
                && !DerivedAttributes.isNameFallback(eClass, attr)) {
            // computed-name widgets never read the stored name (0008)
            throw new MutationInputException("error " + f.cli() + ": computed on " + eClass.getName()
                + " from its bound feature; rename the bound member instead"
                + "\nfix update <boundMember> --set name=<newName>");
        }
        if (!hu.blackbelt.judo.meta.esm.runtime.EsmUtils.isFeatureApplicable(element, f.api())) {
            String condition = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getApplicabilityCondition(eClass, f.api());
            throw new MutationInputException("error " + f.cli() + ": does not apply to this " + eClass.getName()
                + (condition == null || condition.isEmpty() ? "" : " (applies when " + condition + ")"));
        }
        if (!hu.blackbelt.judo.meta.esm.runtime.EsmUtils.isFeatureEditable(element, f.api())) {
            throw new MutationInputException("error " + f.cli() + ": read-only on " + eClass.getName() + " in its current state");
        }
    }

    private Write planSet(EObject element, String cli, Object value) {
        if (value == null) {
            throw new MutationInputException("error " + cli + ": null is not a value; use --unset " + cli);
        }
        Field f = field(element, cli);
        try {
            requireWritable(element, f);
        } catch (MutationInputException notWritable) {
            // R15: the value it already has is accepted as a no-op (a mapped member's required
            // follows its binding; a computed name equals the bound feature's)
            if (hasValue(element, f, value)) return new Write(cli, f.api(), Write.Kind.NONE, List.of());
            throw notWritable;
        }
        if (f.many()) {
            List<Object> values = new ArrayList<>();
            for (Object v : asList(value)) values.add(convert(element, f, v));
            return new Write(cli, f.api(), Write.Kind.REPLACE, values);
        }
        return new Write(cli, f.api(), Write.Kind.SET, List.of(convert(element, f, value)));
    }

    /** True when the element's current value of {@code f} equals the requested one. */
    private boolean hasValue(EObject element, Field f, Object value) {
        if (!(f.feature() instanceof EStructuralFeature sf) || sf.isMany()) return false;
        Object current = element.eGet(sf);
        if (current == null) return false;
        if (String.valueOf(current).equals(String.valueOf(value))) return true;
        try {
            Object converted = convert(element, f, value);
            return Objects.equals(current, converted) || String.valueOf(current).equals(String.valueOf(converted));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Write planUnset(EObject element, String cli, boolean clear) {
        Field f = field(element, cli);
        if (clear && !f.many()) {
            throw new MutationInputException("error " + cli + ": not a list; use --unset " + cli);
        }
        requireWritable(element, f);
        return f.many() ? new Write(cli, f.api(), Write.Kind.REPLACE, List.of())
            : new Write(cli, f.api(), Write.Kind.UNSET, List.of());
    }

    private List<Write> planListOp(EObject element, Map<String, Object> ops, boolean add) {
        List<Write> out = new ArrayList<>();
        for (Map.Entry<String, Object> op : ops.entrySet()) {
            String cli = op.getKey();
            Field f = field(element, cli);
            if (!f.many()) {
                throw new MutationInputException("error " + cli + ": not a list; use --set " + cli + "=<value>");
            }
            requireWritable(element, f);
            List<Object> values = new ArrayList<>();
            for (Object v : asList(op.getValue())) {
                Object c = convert(element, f, v);
                if (!add && !currentList(element, f.api()).contains(c)) {
                    throw new MutationInputException("error " + cli + ": '" + v + "' is not in the list");
                }
                values.add(c);
            }
            out.add(new Write(cli, f.api(), add ? Write.Kind.ADD : Write.Kind.REMOVE, values));
        }
        return out;
    }

    /**
     * D2 conversion: a literal by the feature's own type (enums checked against the API's
     * candidates), a virtual feature by its value type and candidates, a reference resolved to an
     * API candidate (else by FQN within the feature's type).
     */
    private Object convert(EObject element, Field f, Object value) {
        if (value == null) {
            throw new MutationInputException("error " + f.cli() + ": null is not a value; use --unset " + f.cli());
        }
        String text = String.valueOf(value);
        if (f.virtualType() != null) {
            Object v = f.virtualType() == Boolean.class ? parseBoolean(f.cli(), text) : text;
            var candidates = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidates(element, f.api());
            if (candidates.isPresent() && !candidates.get().contains(v)) {
                throw new MutationInputException("error " + f.cli() + ": '" + text + "' is not valid\nvalid "
                    + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidateLabels(element, f.api()), 20));
            }
            return v;
        }
        if (f.feature() instanceof EAttribute attr) {
            if ("".equals(value) && attr.getEAttributeType().getInstanceClass() != String.class) {
                throw new MutationInputException("error " + f.cli() + ": empty value is only allowed for string fields; use --unset " + f.cli());
            }
            if (element instanceof hu.blackbelt.judo.meta.esm.ui.OperationForm && "operation".equals(f.api())) {
                // stored as the operation's name; the API resolves the candidate Operation
                return resolveCandidate(element, f.cli(), text).map(o -> (Object) o)
                    .orElse(text.substring(Math.max(text.lastIndexOf('.'), text.lastIndexOf(':')) + 1));
            }
            return convertOrFail(element, attr, value);
        }
        Optional<EObject> candidate = resolveCandidate(element, f.cli(), text);
        if (candidate.isPresent()) return candidate.get();
        EClass type = f.feature() != null ? ((EReference) f.feature()).getEReferenceType() : connectorType(f.api());
        EObject target = resolveElement(text, type).orElseThrow(() -> new MutationInputException("error " + f.cli()
            + ": '" + text + "' does not resolve to a " + type.getName() + "\nvalid " + validTargets(type)));
        if (!type.isInstance(target)) {
            throw new MutationInputException("error " + f.cli() + ": '" + text + "' is a " + target.eClass().getName()
                + ", not a " + type.getName() + "\nvalid " + validTargets(type));
        }
        return target;
    }

    /** Target type of a connector field without an API candidate list. */
    private static EClass connectorType(String api) {
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        return switch (api) {
            case "mappedEntity" -> structure.getEntityType();
            case "superTypes" -> structure.getClass_();
            default -> structure.getTransferObjectType(); // inputType, outputType, faults, principal
        };
    }

    private static Boolean parseBoolean(String cli, String text) {
        if ("true".equalsIgnoreCase(text)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(text)) return Boolean.FALSE;
        throw new MutationInputException("error " + cli + ": '" + text + "' is not valid\nvalid true · false");
    }

    private Object convertOrFail(EObject element, EAttribute attr, Object value) {
        Object converted = convertValue(value, attr.getEAttributeType());
        List<String> apiLabels = enumCandidates(element, attr);
        if (converted == null || apiLabels != null && !apiLabels.contains(literalName(converted))) {
            String valid = apiLabels != null ? hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(apiLabels, 20)
                : attr.getEAttributeType() instanceof EEnum en
                ? en.getELiterals().stream().map(EEnumLiteral::getName).collect(Collectors.joining("|"))
                : attr.getEAttributeType().getName();
            throw new MutationInputException("error " + attr.getName() + ": '" + value + "' is not valid\nvalid " + valid);
        }
        return converted;
    }

    /** D3: the API's allowed literals of an enum field on {@code element}, or null when it has none. */
    private static List<String> enumCandidates(EObject element, EAttribute attr) {
        if (element == null || !(attr.getEAttributeType() instanceof EEnum)) return null;
        String api = hu.blackbelt.judo.cli.mutation.EsmFieldNames.toApi(attr.getName());
        try {
            return hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidates(element, api).isPresent()
                ? hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidateLabels(element, api) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String literalName(Object v) {
        if (v instanceof org.eclipse.emf.common.util.Enumerator e) return e.getName();
        return String.valueOf(v);
    }


    /**
     * D2/D3: resolves {@code value} among the API candidates of {@code field} on {@code element}:
     * label ({@code findCandidateByLabel}), the candidate's FQN or {@code id:}, the FQN or name of
     * the member it wraps, or a short name unique among the candidates. Empty when the API offers no
     * candidate list (free field); a value outside a present list fails with {@code valid} = the
     * API's labels.
     */
    private Optional<EObject> resolveCandidate(EObject element, String field, String value) {
        if (element == null || element.eResource() == null) return Optional.empty();
        String api = hu.blackbelt.judo.cli.mutation.EsmFieldNames.toApi(field);
        Optional<List<?>> candidates;
        try {
            candidates = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidates(element, api);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (candidates.isEmpty() || candidates.get().stream().anyMatch(c -> !(c instanceof EObject))) return Optional.empty();
        Optional<Object> byLabel = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.findCandidateByLabel(element, api, value);
        if (byLabel.isPresent() && byLabel.get() instanceof EObject o) return Optional.of(o);
        String simple = value.substring(Math.max(value.lastIndexOf('.'), value.lastIndexOf(':')) + 1);
        List<EObject> byName = new ArrayList<>();
        for (Object c : candidates.get()) {
            EObject o = (EObject) c;
            EObject member = wrappedMember(o);
            if (value.equals("id:" + o.eResource().getURIFragment(o))
                    || value.equals(esmSchema.getFqn(o).orElse(null))
                    || member != null && value.equals(esmSchema.getFqn(member).orElse(null))) {
                return Optional.of(o);
            }
            if (simple.equals(memberName(o))) byName.add(o);
        }
        if (byName.size() == 1) return Optional.of(byName.get(0));
        List<String> labels = hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getCandidateLabels(element, api);
        if (byName.size() > 1) {
            throw new MutationInputException("error " + field + ": '" + value + "' is ambiguous\nvalid "
                + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(byName.stream().map(o -> esmSchema.getFqn(wrappedMember(o) != null ? wrappedMember(o) : o).orElse("?")).toList(), 20));
        }
        throw new MutationInputException("error " + field + ": '" + value + "' is not an allowed value"
            + "\nvalid " + hu.blackbelt.judo.cli.mutation.SchemaDescriber.inline(labels, 20));
    }

    private static EObject wrappedMember(EObject o) {
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference d) return d.getMember();
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference r) return r.getMember();
        if (o instanceof hu.blackbelt.judo.meta.esm.operation.OperationReference op) return op.getMember();
        return null;
    }

    private static String memberName(EObject o) {
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference d) return d.getMember().getName();
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference r) return r.getMember().getName();
        if (o instanceof hu.blackbelt.judo.meta.esm.operation.OperationReference op) return op.getMember().getName();
        var f = o.eClass().getEStructuralFeature("name");
        return f == null ? null : String.valueOf(o.eGet(f));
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
        Optional<EObject> byFqn;
        try {
            byFqn = esmSchema.resolveExact(value);
        } catch (IllegalArgumentException ambiguous) {
            throw new MutationInputException("error " + ambiguous.getMessage());
        }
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

    /** Findings of the previous validation; null before the first one (0041). */
    private Set<String> previousFindings;

    /**
     * Runs the ESM validation after an edit and records only the findings the edit introduced
     * (0041): the whole model's report is not repeated on every edit. The first validation of a
     * session reports a count instead (pre-existing findings; {@code validate} lists them).
     */
    private void runValidation() {
        if (hu.blackbelt.judo.cli.util.RequestOptions.noCheck()) return; // R3: the next checked edit reports it
        CapturingLogger capture = new CapturingLogger();
        Set<String> findings = new LinkedHashSet<>();
        try {
            esmSchema.validate(capture);
        } catch (CliValidationException e) {
            findings.addAll(capture.findings());
            if (findings.isEmpty()) findings.addAll(e.getErrors());
            LOG.debug("ESM validation errors: {}", String.join(", ", e.getErrors()));
        } catch (Exception e) {
            VALIDATION.get().add("validation could not run: " + e.getMessage());
            LOG.debug("ESM validation failed: {}", e.getMessage());
            return;
        }
        findings.addAll(capture.findings());
        if (previousFindings == null) {
            if (!findings.isEmpty()) {
                VALIDATION.get().add("validation: " + findings.size() + " finding(s) in the model (run validate to list them)");
            }
        } else {
            for (String f : findings) if (!previousFindings.contains(f)) VALIDATION.get().add(f);
        }
        previousFindings = findings;
    }

    /** Collects the finding lines of the EVL report (warn/error messages), one per constraint hit. */
    private static final class CapturingLogger extends org.slf4j.helpers.LegacyAbstractLogger {
        private final List<String> lines = new ArrayList<>();

        List<String> findings() {
            List<String> out = new ArrayList<>();
            for (String l : lines) {
                for (String t : l.split("\n")) {
                    String x = t.strip();
                    if (x.isEmpty() || x.startsWith("- ") || x.matches("\\d+ (error|warning)\\(s\\).*")
                        || x.startsWith("EVL validation failed") || x.endsWith(":")) continue;
                    out.add(x);
                }
            }
            return out;
        }

        @Override public String getName() { return "ESM.Validation.capture"; }
        @Override public boolean isTraceEnabled() { return false; }
        @Override public boolean isDebugEnabled() { return false; }
        @Override public boolean isInfoEnabled() { return false; }
        @Override public boolean isWarnEnabled() { return true; }
        @Override public boolean isErrorEnabled() { return true; }
        @Override protected String getFullyQualifiedCallerName() { return null; }

        @Override
        protected void handleNormalizedLoggingCall(org.slf4j.event.Level level, org.slf4j.Marker marker, String msg,
                                                   Object[] args, Throwable t) {
            if (level.toInt() < org.slf4j.event.Level.WARN.toInt()) return;
            lines.add(args == null ? msg : org.slf4j.helpers.MessageFormatter.basicArrayFormat(msg, args));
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
