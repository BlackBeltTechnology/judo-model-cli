package hu.blackbelt.judo.cli.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Converts JSON output from GraphQL queries to Mermaid classDiagram syntax.
 * <p>
 * This formatter uses a unified classDiagram approach for all model types
 * (ESM, PSM, ASM, RDBMS, UI) for simplicity and consistency.
 * <p>
 * Example usage:
 * <pre>{@code
 * String json = schema.execute(graphqlQuery);
 * String mermaid = MermaidFormatter.toMermaid(json);
 * }</pre>
 */
public final class MermaidFormatter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private MermaidFormatter() {
        // Utility class - prevent instantiation
    }

    /**
     * Convert JSON output to Mermaid classDiagram.
     * Single entry point - parses JSON, generates classDiagram for all model types.
     *
     * @param jsonOutput the JSON string from GraphQL execution
     * @return Mermaid classDiagram syntax
     */
    public static String toMermaid(String jsonOutput) {
        if (jsonOutput == null || jsonOutput.isBlank()) {
            return "classDiagram\n    %% No data";
        }

        try {
            JsonNode root = OBJECT_MAPPER.readTree(jsonOutput);
            JsonNode data = root.get("data");

            if (data == null || data.isNull()) {
                // Check for errors
                JsonNode errors = root.get("errors");
                if (errors != null && errors.isArray() && !errors.isEmpty()) {
                    return "classDiagram\n    %% Error: " + errors.get(0).path("message").asText("Unknown error");
                }
                return "classDiagram\n    %% No data";
            }

            // Collect all classes and relations
            Map<String, ClassDefinition> classes = new LinkedHashMap<>();
            List<Relation> relations = new ArrayList<>();

            // Process all model types in the data
            processDataNode(data, classes, relations);

            // Generate Mermaid output
            return generateMermaid(classes, relations);

        } catch (Exception e) {
            return "classDiagram\n    %% Error parsing JSON: " + e.getMessage();
        }
    }

    /**
     * Processes the data node to extract classes and relations.
     */
    private static void processDataNode(
            JsonNode data,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        Iterator<String> fieldNames = data.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            JsonNode modelNode = data.get(fieldName);

            if (modelNode == null || modelNode.isNull()) {
                continue;
            }

            // Handle mutation results (create, update, delete)
            if (fieldName.equals("create") || fieldName.equals("update") || fieldName.equals("delete")) {
                processMutationResult(modelNode, classes, relations);
                continue;
            }

            // Handle model queries (esm, psm, asm, rdbms, ui)
            if (modelNode.isObject()) {
                processModelNode(modelNode, classes, relations);
            }
        }
    }

    /**
     * Processes a mutation result node that may contain an 'element' field.
     */
    private static void processMutationResult(
            JsonNode mutationNode,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        JsonNode elementNode = mutationNode.get("element");
        if (elementNode != null && elementNode.isObject()) {
            processElement(elementNode, classes, relations);
        }
    }

    /**
     * Processes a model node (esm, psm, etc.) containing type-specific queries.
     */
    private static void processModelNode(
            JsonNode modelNode,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        Iterator<String> typeNames = modelNode.fieldNames();
        while (typeNames.hasNext()) {
            String typeName = typeNames.next();
            JsonNode typeNode = modelNode.get(typeName);

            if (typeNode == null || typeNode.isNull()) {
                continue;
            }

            // Handle collection results with items array
            JsonNode items = typeNode.get("items");
            if (items != null && items.isArray()) {
                for (JsonNode item : items) {
                    processElement(item, classes, relations);
                }
            } else if (typeNode.isArray()) {
                // Direct array of elements
                for (JsonNode item : typeNode) {
                    processElement(item, classes, relations);
                }
            } else if (typeNode.isObject()) {
                // Single element
                processElement(typeNode, classes, relations);
            }
        }
    }

    /**
     * Processes a single element and adds it to the classes map.
     */
    private static void processElement(
            JsonNode element,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        if (element == null || element.isNull() || !element.isObject()) {
            return;
        }

        String type = element.path("_type").asText(null);

        // Check if this is a relation member (OneWayRelationMember, TwoWayRelationMember)
        // These have a 'target' field and 'lower'/'upper' cardinality
        if (isRelationMember(element)) {
            processRelationMember(element, classes, relations);
            return;
        }

        // Get class name from name, fqn, or sqlName
        String className = getClassName(element);
        if (className == null || className.isBlank()) {
            return;
        }

        ClassDefinition classDef = classes.computeIfAbsent(className, k -> new ClassDefinition(k, type));

        // Process attributes based on model type
        processAttributes(element, classDef);

        // Process relations
        processRelations(element, className, classes, relations);
    }

    /**
     * Checks if an element is a relation member (OneWayRelationMember, TwoWayRelationMember).
     */
    private static boolean isRelationMember(JsonNode element) {
        // Check for target field with nested object (the actual target reference)
        JsonNode target = element.path("target");
        if (target.isMissingNode() || !target.isObject()) {
            return false;
        }
        // Must also have lower/upper cardinality fields
        return element.has("lower") && element.has("upper");
    }

    /**
     * Processes a relation member element (OneWayRelationMember, TwoWayRelationMember).
     * Creates source and target classes with a direct arrow showing cardinality.
     * Format: Source "cardinality" --> Target : relationName
     */
    private static void processRelationMember(
            JsonNode element,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        // Extract source class from FQN (e.g., "rackinspect::entities::Address.country" -> Address)
        String fqn = element.path("fqn").asText(null);
        String sourceClassName = extractSourceClassFromFqn(fqn);

        // Extract target class
        JsonNode target = element.path("target");
        String targetClassName = getClassName(target);
        String targetType = target.path("_type").asText(null);

        // Extract relation name
        String relationName = element.path("name").asText("");

        // Extract cardinality
        int lower = element.path("lower").asInt(0);
        int upper = element.path("upper").asInt(1);
        String cardinality = formatCardinality(lower, upper);

        // Create source class if not exists
        if (sourceClassName != null && !sourceClassName.isBlank()) {
            if (!classes.containsKey(sourceClassName)) {
                classes.put(sourceClassName, new ClassDefinition(sourceClassName, null));
            }
        }

        // Create target class if not exists
        if (targetClassName != null && !targetClassName.isBlank()) {
            if (!classes.containsKey(targetClassName)) {
                ClassDefinition targetDef = new ClassDefinition(targetClassName, targetType);
                classes.put(targetClassName, targetDef);
                // If target has queried attributes, add them
                processAttributes(target, targetDef);
            } else if (targetType != null) {
                classes.get(targetClassName).setStereotype(targetType);
            }
        }

        // Create direct arrow with cardinality: Source "card" --> Target : name
        if (sourceClassName != null && !sourceClassName.isBlank() &&
            targetClassName != null && !targetClassName.isBlank()) {
            relations.add(new Relation(sourceClassName, targetClassName, relationName, cardinality));
        }
    }

    /**
     * Adds scalar fields from a relation element to a class definition.
     * Similar to addScalarFields but includes relation-specific fields.
     */
    private static void addScalarFieldsToRelation(JsonNode element, ClassDefinition classDef) {
        // Skip nested object fields but include relation metadata
        Set<String> skipFields = Set.of(
            "target", "partner", "attributes", "relations",
            "eStructuralFeatures", "eReferences", "eSuperTypes",
            "container", "referenceKey"
        );

        Iterator<String> fieldNames = element.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            if (skipFields.contains(fieldName)) {
                continue;
            }

            JsonNode fieldValue = element.get(fieldName);
            if (fieldValue.isValueNode()) {
                String valueType = getJsonValueType(fieldValue);
                classDef.addAttribute(valueType, fieldName);
            }
        }
    }

    /**
     * Extracts the source class name from a relation FQN.
     * E.g., "rackinspect::entities::Address.country" -> "Address"
     */
    private static String extractSourceClassFromFqn(String fqn) {
        if (fqn == null || fqn.isBlank()) {
            return null;
        }
        // Find the last "::" before the "."
        int dotIndex = fqn.lastIndexOf('.');
        if (dotIndex < 0) {
            return null;
        }
        String containerPart = fqn.substring(0, dotIndex);
        int lastSep = containerPart.lastIndexOf("::");
        String className = lastSep >= 0 ? containerPart.substring(lastSep + 2) : containerPart;
        return sanitizeClassName(className);
    }

    /**
     * Formats cardinality for Mermaid display.
     * E.g., lower=0, upper=1 -> "0..1", lower=0, upper=-1 -> "*"
     */
    private static String formatCardinality(int lower, int upper) {
        String lowerStr = String.valueOf(lower);
        String upperStr = upper == -1 ? "*" : String.valueOf(upper);

        if (lower == upper) {
            return lowerStr;
        }
        return lowerStr + ".." + upperStr;
    }

    /**
     * Gets the class name from an element node.
     */
    private static String getClassName(JsonNode element) {
        // Try name first (most common)
        String name = element.path("name").asText(null);
        if (name != null && !name.isBlank()) {
            return sanitizeClassName(name);
        }

        // Try fqn (for entities)
        String fqn = element.path("fqn").asText(null);
        if (fqn != null && !fqn.isBlank()) {
            // Extract last part of FQN for display
            int lastSep = fqn.lastIndexOf("::");
            return sanitizeClassName(lastSep >= 0 ? fqn.substring(lastSep + 2) : fqn);
        }

        // Try sqlName (for RDBMS)
        String sqlName = element.path("sqlName").asText(null);
        if (sqlName != null && !sqlName.isBlank()) {
            return sanitizeClassName(sqlName);
        }

        return null;
    }

    /**
     * Sanitizes a class name for Mermaid compatibility.
     * Removes characters that would break Mermaid syntax.
     */
    private static String sanitizeClassName(String name) {
        if (name == null) {
            return null;
        }
        // Replace characters that break Mermaid syntax
        // Keep underscores, remove other special chars, replace colons with underscores
        return name.replaceAll("::", "_")
                   .replaceAll("[^a-zA-Z0-9_]", "_");
    }

    /**
     * Processes attributes from an element based on its type.
     */
    private static void processAttributes(JsonNode element, ClassDefinition classDef) {
        String type = element.path("_type").asText("");

        // ESM/PSM: attributes with dataType
        JsonNode attributes = element.path("attributes");
        if (attributes.has("items")) {
            for (JsonNode attr : attributes.get("items")) {
                String attrName = attr.path("name").asText("");
                String dataType = attr.path("dataType").path("name").asText("unknown");
                if (!attrName.isBlank()) {
                    classDef.addAttribute(dataType, attrName);
                }
            }
        }

        // ASM: eStructuralFeatures (only EAttribute, not EReference - those become relations)
        JsonNode eFeatures = element.path("eStructuralFeatures");
        if (eFeatures.has("items")) {
            for (JsonNode feature : eFeatures.get("items")) {
                String featureMetaType = feature.path("_type").asText("");
                // Skip EReference - these are handled in processRelations
                if ("EReference".equals(featureMetaType)) {
                    continue;
                }
                String featureName = feature.path("name").asText("");
                String featureType = feature.path("eType").path("name").asText("unknown");
                if (!featureName.isBlank()) {
                    classDef.addAttribute(featureType, featureName);
                }
            }
        }

        // RDBMS: fields with sqlName and _type
        JsonNode fields = element.path("fields");
        if (fields.has("items")) {
            for (JsonNode field : fields.get("items")) {
                String fieldName = field.path("sqlName").asText("");
                String fieldType = field.path("_type").asText("Field");
                if (!fieldName.isBlank()) {
                    classDef.addAttribute(fieldType, fieldName);
                }
            }
        }

        // UI: actions as methods
        JsonNode actions = element.path("actions");
        if (actions.has("items")) {
            for (JsonNode action : actions.get("items")) {
                String actionName = action.path("name").asText("");
                if (!actionName.isBlank()) {
                    classDef.addMethod(actionName);
                }
            }
        }

        // Add any directly queried scalar fields as attributes
        addScalarFields(element, classDef);
    }

    /**
     * Adds scalar fields that were directly queried (not nested objects).
     */
    private static void addScalarFields(JsonNode element, ClassDefinition classDef) {
        // Skip standard metadata fields
        Set<String> skipFields = Set.of(
            "name", "fqn", "sqlName", "_type",
            "attributes", "relations", "fields", "actions",
            "eStructuralFeatures", "eReferences", "eSuperTypes",
            "container", "target", "referenceKey"
        );

        Iterator<String> fieldNames = element.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            if (skipFields.contains(fieldName)) {
                continue;
            }

            JsonNode fieldValue = element.get(fieldName);
            if (fieldValue.isValueNode()) {
                // Simple scalar value - show type based on JSON type
                String valueType = getJsonValueType(fieldValue);
                // Only add if not already present from structured attributes
                if (!classDef.hasAttribute(fieldName)) {
                    classDef.addAttribute(valueType, fieldName);
                }
            }
        }
    }

    /**
     * Gets a type name based on JSON value type.
     */
    private static String getJsonValueType(JsonNode value) {
        if (value.isBoolean()) {
            return "Boolean";
        } else if (value.isInt() || value.isLong()) {
            return "Integer";
        } else if (value.isDouble() || value.isFloat()) {
            return "Decimal";
        } else {
            return "String";
        }
    }

    /**
     * Processes relations from an element.
     */
    private static void processRelations(
            JsonNode element,
            String className,
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        // ESM/PSM: relations with target
        JsonNode relationsNode = element.path("relations");
        if (relationsNode.has("items")) {
            for (JsonNode rel : relationsNode.get("items")) {
                String relName = rel.path("name").asText("");
                JsonNode target = rel.path("target");
                String targetName = getClassName(target);
                if (targetName != null && !targetName.isBlank()) {
                    relations.add(new Relation(className, targetName, relName));
                    // Create stub class for target if not already present
                    if (!classes.containsKey(targetName)) {
                        classes.put(targetName, new ClassDefinition(targetName, null));
                        // If target has queried attributes, add them to stub
                        processAttributes(target, classes.get(targetName));
                    }
                }
            }
        }

        // ASM: eReferences (direct field)
        JsonNode eRefs = element.path("eReferences");
        if (eRefs.has("items")) {
            for (JsonNode ref : eRefs.get("items")) {
                String refName = ref.path("name").asText("");
                JsonNode eType = ref.path("eType");
                String targetName = getClassName(eType);
                if (targetName != null && !targetName.isBlank()) {
                    relations.add(new Relation(className, targetName, refName));
                    if (!classes.containsKey(targetName)) {
                        classes.put(targetName, new ClassDefinition(targetName, null));
                    }
                }
            }
        }

        // ASM: eStructuralFeatures with _type=EReference (via inline fragment)
        JsonNode eFeatures = element.path("eStructuralFeatures");
        if (eFeatures.has("items")) {
            for (JsonNode feature : eFeatures.get("items")) {
                String featureMetaType = feature.path("_type").asText("");
                if ("EReference".equals(featureMetaType)) {
                    String refName = feature.path("name").asText("");
                    JsonNode eType = feature.path("eType");
                    String targetName = getClassName(eType);
                    if (targetName != null && !targetName.isBlank()) {
                        relations.add(new Relation(className, targetName, refName));
                        if (!classes.containsKey(targetName)) {
                            classes.put(targetName, new ClassDefinition(targetName, null));
                        }
                    }
                }
            }
        }

        // ASM: eSuperTypes (inheritance)
        JsonNode superTypes = element.path("eSuperTypes");
        if (superTypes.has("items")) {
            for (JsonNode superType : superTypes.get("items")) {
                String superName = getClassName(superType);
                if (superName != null && !superName.isBlank()) {
                    relations.add(new Relation(className, superName, "extends", true));
                    if (!classes.containsKey(superName)) {
                        classes.put(superName, new ClassDefinition(superName, null));
                    }
                }
            }
        }

        // RDBMS: foreign keys
        JsonNode fields = element.path("fields");
        if (fields.has("items")) {
            for (JsonNode field : fields.get("items")) {
                String fieldType = field.path("_type").asText("");
                if ("RdbmsForeignKey".equals(fieldType)) {
                    String fkName = field.path("sqlName").asText("");
                    JsonNode refKey = field.path("referenceKey");
                    String targetName = getClassName(refKey);
                    if (targetName == null) {
                        targetName = refKey.path("fqn").asText(null);
                        if (targetName != null) {
                            targetName = sanitizeClassName(targetName);
                        }
                    }
                    if (targetName != null && !targetName.isBlank()) {
                        relations.add(new Relation(className, targetName, fkName));
                        if (!classes.containsKey(targetName)) {
                            classes.put(targetName, new ClassDefinition(targetName, null));
                        }
                    }
                }
            }
        }

        // UI: container reference
        JsonNode container = element.path("container");
        if (container.isObject() && !container.isMissingNode()) {
            String containerName = getClassName(container);
            if (containerName != null && !containerName.isBlank()) {
                relations.add(new Relation(className, containerName, "container"));
                if (!classes.containsKey(containerName)) {
                    classes.put(containerName, new ClassDefinition(containerName, null));
                }
            }
        }
    }

    /**
     * Generates Mermaid classDiagram syntax from collected classes and relations.
     */
    private static String generateMermaid(
            Map<String, ClassDefinition> classes,
            List<Relation> relations) {

        StringBuilder sb = new StringBuilder();
        sb.append("classDiagram\n");

        if (classes.isEmpty()) {
            sb.append("    %% No elements found\n");
            return sb.toString();
        }

        // Generate class definitions
        for (ClassDefinition classDef : classes.values()) {
            sb.append("    class ").append(classDef.name);

            if (classDef.hasContent()) {
                sb.append(" {\n");
                // Add stereotype if present
                if (classDef.stereotype != null && !classDef.stereotype.isBlank()) {
                    sb.append("        <<").append(classDef.stereotype).append(">>\n");
                }
                for (String attr : classDef.attributes) {
                    sb.append("        ").append(attr).append("\n");
                }
                for (String method : classDef.methods) {
                    sb.append("        ").append(method).append("\n");
                }
                sb.append("    }\n");
            } else {
                sb.append("\n");
            }
        }

        // Generate relations
        Set<String> addedRelations = new HashSet<>();
        for (Relation rel : relations) {
            String relKey = rel.from + "->" + rel.to + ":" + rel.label;
            if (addedRelations.add(relKey)) {
                if (rel.isInheritance) {
                    // Inheritance: child --|> parent
                    sb.append("    ").append(rel.from).append(" --|> ").append(rel.to).append("\n");
                } else {
                    // Association with optional cardinality: from "card" --> "card" to : label
                    sb.append("    ").append(rel.from);
                    if (rel.cardinality != null && !rel.cardinality.isBlank()) {
                        sb.append(" \"").append(rel.cardinality).append("\"");
                    }
                    sb.append(" --> ").append(rel.to);
                    if (rel.label != null && !rel.label.isBlank()) {
                        sb.append(" : ").append(rel.label);
                    }
                    sb.append("\n");
                }
            }
        }

        return sb.toString();
    }

    /**
     * Internal class to hold class definition data.
     */
    private static class ClassDefinition {
        final String name;
        String stereotype;
        final List<String> attributes = new ArrayList<>();
        final List<String> methods = new ArrayList<>();
        private final Set<String> attributeNames = new HashSet<>();

        ClassDefinition(String name, String type) {
            this.name = name;
            this.stereotype = type;
        }

        void setStereotype(String type) {
            if (type != null && !type.isBlank() && this.stereotype == null) {
                this.stereotype = type;
            }
        }

        void addAttribute(String dataType, String attrName) {
            if (attributeNames.add(attrName)) {
                attributes.add("+" + dataType + " " + attrName);
            }
        }

        void addMethod(String methodName) {
            methods.add("+" + methodName + "()");
        }

        boolean hasAttribute(String attrName) {
            return attributeNames.contains(attrName);
        }

        boolean hasContent() {
            return stereotype != null || !attributes.isEmpty() || !methods.isEmpty();
        }
    }

    /**
     * Internal class to hold relation data.
     */
    private static class Relation {
        final String from;
        final String to;
        final String label;
        final String cardinality;
        final boolean isInheritance;

        Relation(String from, String to, String label) {
            this(from, to, label, null, false);
        }

        Relation(String from, String to, String label, boolean isInheritance) {
            this(from, to, label, null, isInheritance);
        }

        Relation(String from, String to, String label, String cardinality) {
            this(from, to, label, cardinality, false);
        }

        Relation(String from, String to, String label, String cardinality, boolean isInheritance) {
            this.from = from;
            this.to = to;
            this.label = label;
            this.cardinality = cardinality;
            this.isInheritance = isInheritance;
        }
    }
}
