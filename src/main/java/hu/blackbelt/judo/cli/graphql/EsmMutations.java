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
                            .description("Force deletion even if referenced")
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
                    .name("moveUp")
                    .description(
                        "Move an element one position toward index 0. No-op at index 0."
                    )
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to move up")
                            .build()
                    )
                    .build()
            )
            .field(
                newFieldDefinition()
                    .name("moveDown")
                    .description(
                        "Move an element one position toward the end. No-op at last index."
                    )
                    .type(mutationResultType)
                    .argument(
                        newArgument()
                            .name("fqn")
                            .type(GraphQLNonNull.nonNull(GraphQLString))
                            .description("FQN of the element to move down")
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
            coordinates("Mutation", "moveUp"),
            this::handleMoveUp
        );
        codeRegistryBuilder.dataFetcher(
            coordinates("Mutation", "moveDown"),
            this::handleMoveDown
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
            if (DerivedAttributes.findGetterOverride(eClass, attr).isPresent()) {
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
            boolean isRequired =
                !forUpdate &&
                attr.getLowerBound() >= 1 &&
                attr.getDefaultValue() == null;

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

        // Add non-containment references as FQN strings
        for (EReference ref : eClass.getEAllReferences()) {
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

            // Get the container to create in
            String containerFqn = (String) typeInput.get("container");
            if (containerFqn == null || containerFqn.isBlank()) {
                return createErrorResult(
                    "Container is required for create operation"
                );
            }

            // Get optional containment name (for elements with multiple possible containments)
            String containmentName = (String) typeInput.get("containment");

            // Resolve the container
            Optional<EObject> containerOpt = esmSchema.resolve(containerFqn);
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

            // Pre-validate required attributes before creating element
            String validationError = validateRequiredAttributes(
                eClass,
                typeInput
            );
            if (validationError != null) {
                return createErrorResult(validationError);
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

            // Create the new element
            EObject newElement = eClass
                .getEPackage()
                .getEFactoryInstance()
                .create(eClass);

            // Set attributes from input
            setAttributes(newElement, typeInput);

            // Add to container at the resolved index
            addToContainerAt(
                container,
                containmentRef,
                newElement,
                insertIndex
            );

            // Set context-specific defaults for TransferObjectType containers
            // EMF defaults (STORED, ASSOCIATION, INSTANCE) are designed for EntityType
            // TransferObjectType requires different defaults (TRANSIENT, AGGREGATION, STATIC)
            setDefaultsForTransferObjectType(newElement, container, typeInput);

            // Set self-binding for STORED members on EntityTypes
            // This is required by ESM validation rules
            setSelfBindingIfNeeded(newElement, container);

            // Run validation
            runValidation();

            // Get the FQN of the new element
            String fqn = esmSchema.getFqn(newElement).orElse(null);

            // Mark model as dirty
            markDirty();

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

            // Resolve the element
            Optional<EObject> elementOpt = esmSchema.resolve(fqn);
            if (elementOpt.isEmpty()) {
                return createErrorResult("Element not found: " + fqn);
            }

            EObject element = elementOpt.get();
            String typeName = element.eClass().getName();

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
            String newFqn = esmSchema.getFqn(element).orElse(fqn);

            // Mark model as dirty
            markDirty();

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

    /**
     * Handles the delete mutation.
     */
    private Map<String, Object> handleDelete(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Boolean force = env.getArgumentOrDefault("force", false);

        LOG.debug("Delete mutation: fqn={}, force={}", fqn, force);

        try {
            // Validate schema is bound
            if (!esmSchema.isBound()) {
                return createDeleteErrorResult("ESM model is not loaded");
            }

            // Resolve the element
            Optional<EObject> elementOpt = esmSchema.resolve(fqn);
            if (elementOpt.isEmpty()) {
                return createDeleteErrorResult("Element not found: " + fqn);
            }

            EObject element = elementOpt.get();

            // Check for references if not forcing
            if (!force) {
                List<String> references = findReferences(element);
                if (!references.isEmpty()) {
                    return createDeleteErrorResult(
                        "Element is referenced by: " +
                            String.join(", ", references) +
                            ". Use force=true to delete anyway."
                    );
                }
            }

            // Remove from container
            EObject container = element.eContainer();
            if (container != null) {
                EReference containmentRef = element.eContainmentFeature();
                if (containmentRef != null) {
                    removeFromContainer(container, containmentRef, element);
                }
            } else {
                // Root element - remove from resource
                Resource resource = element.eResource();
                if (resource != null) {
                    resource.getContents().remove(element);
                }
            }

            // Run validation
            runValidation();

            // Mark model as dirty
            markDirty();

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
     * Handles the {@code moveUp(fqn)} mutation.
     *
     * <p>Decrement the element's position in its parent's containment list by
     * one. At index 0, returns {@code success: true} as a no-op with the
     * unchanged index — the metamodel-native EOperations do not guard against
     * this and would otherwise throw {@link ArrayIndexOutOfBoundsException}
     * via {@code BasicEList.move(-1, e)}.
     *
     * <p>When the element's EClass declares a no-arg {@code moveUp}
     * EOperation (Component, Column, Filter, MenuItem, DataFeature,
     * RelationFeature, Operation — see esm.genmodel), it is invoked via
     * {@link EObject#eInvoke}; otherwise the CLI falls back to
     * {@code EList.move(currentIndex - 1, element)} directly. The reuse path
     * preserves the {@code MenuItem} cross-group-jump behavior documented at
     * {@code esm.genmodel:1080-1081}, which the fallback would silently break.
     */
    private Map<String, Object> handleMoveUp(DataFetchingEnvironment env) {
        return handleRelativeMove(env, /* direction = */ -1, "moveUp");
    }

    /**
     * Handles the {@code moveDown(fqn)} mutation.
     *
     * <p>Symmetric to {@link #handleMoveUp}: increment position by one, no-op
     * at {@code currentIndex == size - 1}.
     */
    private Map<String, Object> handleMoveDown(DataFetchingEnvironment env) {
        return handleRelativeMove(env, /* direction = */ +1, "moveDown");
    }

    /**
     * Shared implementation for {@link #handleMoveUp} / {@link #handleMoveDown}.
     *
     * @param env       the GraphQL data fetching environment carrying {@code fqn}
     * @param direction {@code -1} for moveUp, {@code +1} for moveDown
     * @param opName    name of the metamodel EOperation to look up for the
     *                  reuse path ({@code "moveUp"} or {@code "moveDown"})
     */
    private Map<String, Object> handleRelativeMove(
        DataFetchingEnvironment env,
        int direction,
        String opName
    ) {
        String fqn = env.getArgument("fqn");
        LOG.debug("{} mutation: fqn={}", opName, fqn);

        try {
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }
            Optional<EObject> elementOpt = esmSchema.resolve(fqn);
            if (elementOpt.isEmpty()) {
                return createErrorResult("Element not found: " + fqn);
            }
            EObject element = elementOpt.get();
            EObject parent = element.eContainer();
            EReference ref = element.eContainmentFeature();
            if (parent == null || ref == null || !ref.isMany()) {
                // Single-valued or root — nothing to move. No-op success.
                return moveResult(element, fqn, currentIndexOrNull(element));
            }
            @SuppressWarnings("unchecked")
            EList<EObject> list = (EList<EObject>) parent.eGet(ref);
            int currentIndex = list.indexOf(element);

            // Boundary no-op: moveUp at index 0, moveDown at last index.
            boolean atBoundary = direction < 0
                ? currentIndex <= 0
                : currentIndex >= list.size() - 1;
            if (atBoundary) {
                return moveResult(element, fqn, currentIndex);
            }

            performStep(element, list, currentIndex, direction, opName);

            // Re-resolve element location: a reuse-path moveUp on a MenuItem at
            // the top of a MenuItemGroup can relocate the element to a
            // *different* containment list (esm.genmodel:1080-1081). Read
            // eContainer()/eContainmentFeature() again to get the truth.
            EObject newParent = element.eContainer();
            EReference newRef = element.eContainmentFeature();
            Integer newIndex = null;
            if (newParent != null && newRef != null && newRef.isMany()) {
                Object v = newParent.eGet(newRef);
                if (v instanceof List<?>) {
                    int idx = ((List<?>) v).indexOf(element);
                    if (idx >= 0) newIndex = idx;
                }
            }

            runValidation();
            markDirty();

            String newFqn = esmSchema.getFqn(element).orElse(fqn);
            return moveResult(element, newFqn, newIndex);
        } catch (EsmMutationException ex) {
            LOG.debug("{} rejected: {}", opName, ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("{} mutation failed", opName, e);
            return createErrorResult(opName + " failed: " + e.getMessage());
        }
    }

    /**
     * Performs a single positional step — either via the EClass's native
     * {@code moveUp}/{@code moveDown} EOperation (reuse path) or via direct
     * {@code EList.move} (fallback path).
     */
    private void performStep(
        EObject element,
        EList<EObject> list,
        int currentIndex,
        int direction,
        String opName
    ) {
        Optional<EOperation> opOpt = lookupMoveOperation(
            element.eClass(),
            opName
        );
        if (opOpt.isPresent()) {
            try {
                element.eInvoke(
                    opOpt.get(),
                    org.eclipse.emf.common.util.ECollections.emptyEList()
                );
                return;
            } catch (java.lang.reflect.InvocationTargetException ite) {
                throw new EsmMutationException(
                    opName + " failed: " + ite.getTargetException().getMessage(),
                    ite.getTargetException()
                );
            } catch (Exception ex) {
                throw new EsmMutationException(
                    opName + " failed: " + ex.getMessage(),
                    ex
                );
            }
        }
        // Fallback: direct EList.move. Bounds already enforced by the caller's
        // atBoundary check (currentIndex ± 1 is guaranteed in range).
        list.move(currentIndex + direction, element);
    }

    /**
     * Handles the {@code move(fqn, input: { index | before | after })}
     * mutation — absolute repositioning within the element's current parent.
     *
     * <p>Same-parent only. Decomposes into a sequence of
     * {@code moveUp}/{@code moveDown} EOperation invocations when the EClass
     * is reuse-eligible; otherwise calls {@code EList.move(targetIndex, element)}
     * once.
     */
    private Map<String, Object> handleMove(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Map<String, Object> input = env.getArgument("input");
        LOG.debug("move mutation: fqn={}, input={}", fqn, input);

        try {
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }
            Optional<EObject> elementOpt = esmSchema.resolve(fqn);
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

            Integer positionIndex = input == null ? null
                : input.get("index") instanceof Number
                    ? ((Number) input.get("index")).intValue()
                    : null;
            String positionBefore = input == null ? null
                : (String) input.get("before");
            String positionAfter = input == null ? null
                : (String) input.get("after");

            // Compute target index. `self == element` so it's excluded from
            // before/after lookup. After resolvePosition we still need to
            // compensate when the user asked to move *after self's current
            // slot*: if targetIndex > currentIndex, the sibling-relative
            // resolution computed against a list that still contains element,
            // so the effective destination is targetIndex - 1.
            int rawTarget = resolvePosition(
                list,
                positionIndex,
                positionBefore,
                positionAfter,
                element
            );
            int targetIndex = rawTarget;
            // No-op when target equals current.
            if (targetIndex == currentIndex) {
                return moveResult(element, fqn, currentIndex);
            }

            // Reuse path: chain moveUp / moveDown EOperation calls.
            String opName = targetIndex > currentIndex ? "moveDown" : "moveUp";
            Optional<EOperation> opOpt = lookupMoveOperation(
                element.eClass(),
                opName
            );
            int steps = Math.abs(targetIndex - currentIndex);
            if (opOpt.isPresent()) {
                int direction = targetIndex > currentIndex ? +1 : -1;
                for (int i = 0; i < steps; i++) {
                    int idxNow = list.indexOf(element);
                    if (idxNow < 0) {
                        // MenuItem cross-group jump may have relocated the
                        // element. Stop chaining — single-step semantics.
                        break;
                    }
                    boolean atBoundary = direction < 0
                        ? idxNow <= 0
                        : idxNow >= list.size() - 1;
                    if (atBoundary) break;
                    performStep(element, list, idxNow, direction, opName);
                }
            } else {
                // Fallback: single EList.move call.
                list.move(targetIndex, element);
            }

            // Recompute index after motion (handles MenuItem relocation).
            EObject newParent = element.eContainer();
            EReference newRef = element.eContainmentFeature();
            Integer newIndex = null;
            if (newParent != null && newRef != null && newRef.isMany()) {
                Object v = newParent.eGet(newRef);
                if (v instanceof List<?>) {
                    int idx = ((List<?>) v).indexOf(element);
                    if (idx >= 0) newIndex = idx;
                }
            }

            runValidation();
            markDirty();

            String newFqn = esmSchema.getFqn(element).orElse(fqn);
            return moveResult(element, newFqn, newIndex);
        } catch (EsmMutationException ex) {
            LOG.debug("move rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("move mutation failed", e);
            return createErrorResult("move failed: " + e.getMessage());
        }
    }

    /**
     * Builds a successful move/moveUp/moveDown result.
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
     * Validates that all required attributes are present in the input.
     * Uses EMF metadata (lowerBound) to determine required attributes.
     * Skips attributes that have default values defined in the metamodel.
     *
     * @return error message if validation fails, null if valid
     */
    private String validateRequiredAttributes(
        EClass eClass,
        Map<String, Object> input
    ) {
        for (EAttribute attr : eClass.getEAllAttributes()) {
            // Check if attribute is required (lowerBound >= 1) and not derived/transient
            if (
                attr.getLowerBound() >= 1 &&
                !attr.isDerived() &&
                !attr.isTransient()
            ) {
                // Skip if attribute has a default value
                if (attr.getDefaultValue() != null) {
                    continue;
                }
                // Skip attributes shadowed by a derived getter EOperation. Their
                // effective value is computed from a bound reference (e.g.
                // DataColumn.dataFeature.member.name), so the EAttribute is
                // already omitted from <Kind>CreateInput by buildTypeSpecificInput
                // and silently no-op'd by setAttributes. Treating it as
                // "required" here would reject inputs the schema explicitly
                // accepts, contradicting the contract documented in the
                // graphql-mutations capability spec.
                if (DerivedAttributes.findGetterOverride(eClass, attr).isPresent()) {
                    LOG.debug(
                        "Skipping required-check for derived-name attribute {}.{}: value is computed from a binding reference",
                        eClass.getName(), attr.getName()
                    );
                    continue;
                }
                Object value = input.get(attr.getName());
                // Only check for null - empty strings are valid for String attributes
                // EMF requires the attribute to be SET, not that it has content
                if (value == null) {
                    return "Required field '" + attr.getName() + "' is missing";
                }
            }
        }
        return null;
    }

    /**
     * Sets attributes on an EObject from a map of values.
     *
     * @return the number of attributes that were updated
     */
    @SuppressWarnings("unchecked")
    private int setAttributes(EObject element, Map<String, Object> input) {
        int count = 0;
        EClass eClass = element.eClass();

        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String attrName = entry.getKey();
            Object value = entry.getValue();

            // Skip special fields that are only used for create routing
            // or positional placement (consumed by handleCreate before this
            // method is invoked, and intentionally absent from UpdateInput).
            if (
                "container".equals(attrName) ||
                "containment".equals(attrName) ||
                "namespace".equals(attrName) ||
                "index".equals(attrName) ||
                "before".equals(attrName) ||
                "after".equals(attrName)
            ) {
                continue;
            }

            // Skip null values
            if (value == null) {
                continue;
            }

            EStructuralFeature feature = eClass.getEStructuralFeature(attrName);
            if (feature instanceof EAttribute) {
                EAttribute attr = (EAttribute) feature;

                // Silently skip writes to attributes shadowed by a derived
                // getter EOperation. Their effective value is computed from
                // a bound feature (e.g. DataColumn.dataFeature.member.name),
                // so writing the raw EAttribute would be a no-op visible to
                // the user as a misleading success.
                if (DerivedAttributes.findGetterOverride(eClass, attr).isPresent()) {
                    LOG.debug(
                        "Ignoring write to derived-name attribute {}.{}: value is computed from a binding reference",
                        eClass.getName(), attr.getName()
                    );
                    continue;
                }

                // Convert value to appropriate type
                Object convertedValue = convertValue(
                    value,
                    attr.getEAttributeType()
                );
                if (convertedValue != null) {
                    element.eSet(attr, convertedValue);
                    count++;
                }
            } else if (feature instanceof EReference) {
                EReference ref = (EReference) feature;

                // Don't set containment references - those are managed by parent/child relationships
                if (ref.isContainment()) {
                    LOG.debug("Skipping containment reference: {}", attrName);
                    continue;
                }
                String targetFqn = value.toString();
                Optional<EObject> targetOpt = esmSchema.resolve(targetFqn);
                if (targetOpt.isEmpty()) {
                    throw new MutationInputException(
                        "Could not resolve reference target '" + targetFqn +
                        "' for attribute '" + attrName +
                        "' on " + eClass.getName() +
                        ". Check the FQN format — expected forms: namespace separator '::', " +
                        "DataMember separator '.', InheritedDataFeatureReference suffix '.inherited'. " +
                        "Use `{ esm { resolve(fqn: \"...\") { fqn _type } } }` to verify a reachable FQN before retrying."
                    );
                }
                EObject target = targetOpt.get();
                if (!ref.getEReferenceType().isInstance(target)) {
                    throw new MutationInputException(
                        "Reference target '" + targetFqn +
                        "' for attribute '" + attrName +
                        "' on " + eClass.getName() +
                        " resolves to " + target.eClass().getName() +
                        ", which is not assignable to the declared reference type " +
                        ref.getEReferenceType().getName() + ". " +
                        "Provide an FQN whose target is a subtype of " +
                        ref.getEReferenceType().getName() + "."
                    );
                }
                element.eSet(ref, target);
                count++;
                LOG.debug("Set reference {} to {}", attrName, targetFqn);
            }
        }

        return count;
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
     * Cache mapping (EClass, opName) to the resolved no-arg EOperation, or
     * {@link Optional#empty()} if the EClass doesn't declare one. Keyed on
     * EClass identity + name to avoid repeated linear lookups via
     * {@link EClass#getEAllOperations()}.
     */
    private static final Map<EClass, Map<String, Optional<EOperation>>>
        MOVE_OP_CACHE = new ConcurrentHashMap<>();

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
     * <p>{@code self} is the element being moved (for {@code move} /
     * {@code moveUp} / {@code moveDown}) and is excluded from the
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
     * Returns the no-arg EOperation named exactly {@code name} declared on
     * {@code eClass} (or any of its supertypes), if one exists. The lookup is
     * memoized in {@link #MOVE_OP_CACHE} so repeated mutations on the same
     * EClass don't repeat the linear scan.
     *
     * <p>Used to detect whether the CLI's {@code move}, {@code moveUp},
     * {@code moveDown} mutations should invoke the metamodel-native
     * {@code moveUp()} / {@code moveDown()} EOperations (defined in
     * {@code esm.genmodel} for Component, Column, Filter, MenuItem,
     * DataFeature, RelationFeature, Operation) instead of touching the
     * underlying {@link EList} directly. See the design decision D2 in the
     * graphql-mutations-ordering change.
     *
     * <p>A returned EOperation is suitable for invocation via
     * {@code element.eInvoke(op, ECollections.emptyEList())}.
     *
     * @param eClass the EClass to search
     * @param name   the operation name (expected: {@code "moveUp"} or
     *               {@code "moveDown"})
     * @return the EOperation, or {@link Optional#empty()} if absent
     */
    Optional<EOperation> lookupMoveOperation(EClass eClass, String name) {
        Map<String, Optional<EOperation>> perClass = MOVE_OP_CACHE
            .computeIfAbsent(eClass, k -> new ConcurrentHashMap<>());
        return perClass.computeIfAbsent(name, k -> findNoArgEOperation(eClass, k));
    }

    private static Optional<EOperation> findNoArgEOperation(
        EClass eClass,
        String name
    ) {
        for (EOperation op : eClass.getEAllOperations()) {
            if (name.equals(op.getName()) && op.getEParameters().isEmpty()) {
                return Optional.of(op);
            }
        }
        return Optional.empty();
    }

    /**
     * Adds an element to a container's reference at the end of the list
     * (or via {@link #addToContainerAt} for positional inserts).
     */
    @SuppressWarnings("unchecked")
    private void addToContainer(
        EObject container,
        EReference ref,
        EObject element
    ) {
        if (ref.isMany()) {
            ((List<EObject>) container.eGet(ref)).add(element);
        } else {
            container.eSet(ref, element);
        }
    }

    /**
     * Adds an element to a container's reference at a specific index.
     *
     * <p>For many-valued containments, the element is inserted at
     * {@code position} via {@code EList.add(int, E)}; existing siblings at
     * {@code position} and beyond are shifted right by one. For single-valued
     * containments, {@code position} is ignored and {@code eSet} is used.
     *
     * <p>Position pre-validation (mutual exclusion, single-valued guard,
     * bounds checking) is the caller's responsibility — typically via
     * {@link #resolvePosition}.
     *
     * @param container the parent EObject
     * @param ref       the containment EReference
     * @param element   the element to insert
     * @param position  the 0-based insertion index for many-valued refs
     */
    @SuppressWarnings("unchecked")
    private void addToContainerAt(
        EObject container,
        EReference ref,
        EObject element,
        int position
    ) {
        if (ref.isMany()) {
            ((List<EObject>) container.eGet(ref)).add(position, element);
        } else {
            container.eSet(ref, element);
        }
    }

    /**
     * Removes an element from a container's reference.
     */
    @SuppressWarnings("unchecked")
    private void removeFromContainer(
        EObject container,
        EReference ref,
        EObject element
    ) {
        if (ref.isMany()) {
            ((List<EObject>) container.eGet(ref)).remove(element);
        } else {
            container.eUnset(ref);
        }
    }

    /**
     * Finds references to an element from other elements.
     */
    private List<String> findReferences(EObject element) {
        List<String> references = new ArrayList<>();

        // This is a simplified implementation
        // A full implementation would use ECrossReferenceAdapter

        Resource resource = element.eResource();
        if (resource != null) {
            for (EObject root : resource.getContents()) {
                findReferencesRecursive(root, element, references);
            }
        }

        return references;
    }

    /**
     * Recursively finds references to an element.
     */
    private void findReferencesRecursive(
        EObject current,
        EObject target,
        List<String> references
    ) {
        if (current == target) {
            return;
        }

        for (EReference ref : current.eClass().getEAllReferences()) {
            if (!ref.isContainment()) {
                Object value = current.eGet(ref);
                if (value == target) {
                    esmSchema.getFqn(current).ifPresent(references::add);
                } else if (value instanceof Collection<?>) {
                    if (((Collection<?>) value).contains(target)) {
                        esmSchema.getFqn(current).ifPresent(references::add);
                    }
                }
            }
        }

        // Recurse into contained elements
        for (EObject child : current.eContents()) {
            findReferencesRecursive(child, target, references);
        }
    }

    /**
     * Runs validation using the GenericModelSchema.
     */
    private void runValidation() {
        try {
            Logger validationLogger = validationLoggerSupplier.get();
            esmSchema.validate(validationLogger);
        } catch (CliValidationException e) {
            LOG.warn(
                "ESM validation errors: {}",
                String.join(", ", e.getErrors())
            );
        } catch (Exception e) {
            LOG.warn("ESM validation failed: {}", e.getMessage());
        }
    }

    /**
     * Marks the model as dirty (unsaved changes) and invalidates the FQN cache.
     */
    private void markDirty() {
        JudoModelServer server = JudoModelServer.getInstance();
        if (server != null) {
            server.markDirty();
        }
        // Invalidate FQN cache so subsequent queries see the new elements
        EsmFqnResolverImpl.invalidateCurrentCache();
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
