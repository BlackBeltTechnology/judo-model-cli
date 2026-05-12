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
                            .type(GraphQLNonNull.nonNull(jsonType))
                            .description("Properties to update as JSON object")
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
        String typeName = eClass.getName() + "CreateInput";

        GraphQLInputObjectType.Builder builder = newInputObject()
            .name(typeName)
            .description("Input for creating " + eClass.getName());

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

        // Add all non-derived, non-transient attributes. Attributes that are
        // shadowed by a no-arg getter EOperation (the genmodel-derived getter
        // pattern, e.g. DataColumn.getName() returning dataFeature.member.name)
        // are also skipped: their stored value is silently overridden by the
        // derived getter, so accepting them in CreateInput would be misleading.
        for (EAttribute attr : eClass.getEAllAttributes()) {
            if (attr.isDerived() || attr.isTransient()) {
                continue;
            }
            if (DerivedAttributes.findGetterOverride(eClass, attr).isPresent()) {
                LOG.debug(
                    "Skipping derived-name attribute {}.{} from {} CreateInput",
                    eClass.getName(), attr.getName(), eClass.getName()
                );
                continue;
            }

            GraphQLInputType inputType = mapEAttributeToInputType(attr);
            boolean isRequired =
                attr.getLowerBound() >= 1 && attr.getDefaultValue() == null;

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

            // Create the new element
            EObject newElement = eClass
                .getEPackage()
                .getEFactoryInstance()
                .create(eClass);

            // Set attributes from input
            setAttributes(newElement, typeInput);

            // Add to container
            addToContainer(container, containmentRef, newElement);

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

            LOG.info("Created {} at FQN: {}", typeName, fqn);

            // Build element data for the response
            Map<String, Object> elementData = buildElementData(newElement);

            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("fqn", fqn != null ? fqn : "");
            result.put("type", typeName);
            result.put("message", "Created successfully");
            result.put("element", elementData);
            return result;
        } catch (MutationInputException ex) {
            LOG.warn("Create mutation rejected: {}", ex.getMessage());
            return createErrorResult(ex.getMessage());
        } catch (Exception e) {
            LOG.error("Create mutation failed", e);
            return createErrorResult("Create failed: " + e.getMessage());
        }
    }

    /**
     * Handles the update mutation.
     */
    private Map<String, Object> handleUpdate(DataFetchingEnvironment env) {
        String fqn = env.getArgument("fqn");
        Map<String, Object> input = env.getArgument("input");

        LOG.debug("Update mutation: fqn={}, input={}", fqn, input);

        try {
            // Validate schema is bound
            if (!esmSchema.isBound()) {
                return createErrorResult("ESM model is not loaded");
            }

            // Resolve the element
            Optional<EObject> elementOpt = esmSchema.resolve(fqn);
            if (elementOpt.isEmpty()) {
                return createErrorResult("Element not found: " + fqn);
            }

            EObject element = elementOpt.get();
            String typeName = element.eClass().getName();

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
            if (
                "container".equals(attrName) ||
                "containment".equals(attrName) ||
                "namespace".equals(attrName)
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

    /**
     * Adds an element to a container's reference.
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
