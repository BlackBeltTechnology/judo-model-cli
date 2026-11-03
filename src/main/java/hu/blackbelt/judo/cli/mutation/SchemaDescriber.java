package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.cli.util.DerivedAttributes;
import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * {@code --schema} in three levels (spec requirement "--schema describes an element, its valid
 * values and legal operations"), generated from the metamodel so it cannot drift (0007).
 * Read-only: creates or changes nothing.
 * <ul>
 *   <li>type: {@code create -t T --schema}</li>
 *   <li>in-context: {@code create -t T --ns parent --schema} (adds {@code valid:} per reference)</li>
 *   <li>element: {@code update fqn --schema} (adds current values and legal ops)</li>
 * </ul>
 */
public final class SchemaDescriber {

    /** One field: name, type, required, current value, valid values, conditional marker. */
    public record Field(String name, String type, boolean required, String note, Object value,
            List<String> valid, String conditional) {
    }

    /** State-conditional marker: {@code EsmUtils.getApplicabilityCondition}, none when it always applies. */
    private static String conditional(EClass eClass, String cliName) {
        String text = EsmUtils.getApplicabilityCondition(eClass, EsmFieldNames.toApi(cliName));
        return text == null || text.isEmpty() ? null : text;
    }

    /** Whether {@code cliName} is a connector field of {@code eClass} (mapping, superTypes, principal, input, output, faults). */
    public static boolean isConnector(EClass eClass, String cliName) {
        return connectorFields(eClass).stream().anyMatch(f -> f.name().equals(cliName));
    }

    /** Whether the connector field is a list (superTypes, faults). */
    public static boolean isListConnector(EClass eClass, String cliName) {
        return connectorFields(eClass).stream().anyMatch(f -> f.name().equals(cliName) && f.type().startsWith("list"));
    }

    /** Connector fields: single-sided values wired through EsmUtils (not plain features). */
    private static List<Field> connectorFields(EClass eClass) {
        List<Field> out = new ArrayList<>();
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        var operation = hu.blackbelt.judo.meta.esm.operation.OperationPackage.eINSTANCE;
        var accesspoint = hu.blackbelt.judo.meta.esm.accesspoint.AccesspointPackage.eINSTANCE;
        if (structure.getTransferObjectType().isSuperTypeOf(eClass) && !structure.getEntityType().isSuperTypeOf(eClass)) {
            out.add(new Field("mapping", "ref EntityType", false, "creates the Mapping", null, null, null));
        }
        if (structure.getClass_().isSuperTypeOf(eClass)) {
            out.add(new Field("superTypes", "list Class", false, "creates Generalizations; no cycles", null, null, null));
        }
        if (accesspoint.getActorType().isSuperTypeOf(eClass)) {
            out.add(new Field("principal", "ref TransferObjectType", false, "both ends wired", null, null, null));
        }
        if (operation.getOperation().isSuperTypeOf(eClass)) {
            out.add(new Field("input", "ref TransferObjectType", false, "creates the input Parameter", null, null, null));
            out.add(new Field("output", "ref TransferObjectType", false, "creates the output Parameter", null, null, null));
            out.add(new Field("faults", "list TransferObjectType", false, "creates fault Parameters", null, null, null));
        }
        return out;
    }

    private SchemaDescriber() {
    }

    /** {@code a · b · c} capped at {@code max} entries with {@code +N more}; {@code (none)} when empty. */
    public static String inline(List<String> values, int max) {
        if (values == null || values.isEmpty()) return "(none)";
        String head = String.join(" \u00b7 ", values.subList(0, Math.min(max, values.size())));
        return values.size() > max ? head + " \u00b7 +" + (values.size() - max) + " more" : head;
    }

    /**
     * Describes {@code eClass}. {@code parent} (create in context) or {@code element}
     * (update) add {@code valid:} lists; {@code element} adds current values.
     */
    public static List<Field> describe(EClass eClass, EObject parent, EObject element, Function<EObject, String> fqn) {
        List<Field> fields = new ArrayList<>();
        boolean context = parent != null || element != null;
        for (Field c : connectorFields(eClass)) {
            Field conditional = new Field(c.name(), c.type(), c.required(), c.note(), null, null, conditional(eClass, c.name()));
            fields.add(withContext(conditional, eClass, parent, element, fqn, context));
        }
        for (EStructuralFeature f : eClass.getEAllStructuralFeatures()) {
            if (f.isDerived() || f.isTransient() || !f.isChangeable()) continue;
            if (f instanceof EReference r && (r.isContainment() || r.isContainer())) continue;
            if (connectorFields(eClass).stream().anyMatch(c -> c.name().equals(f.getName()))) continue;
            if (f instanceof EReference r && isConnectorBacking(eClass, r)) continue;
            String note = null;
            boolean computed = false;
            if (f instanceof EAttribute a && DerivedAttributes.findGetterOverride(eClass, a).isPresent()) {
                computed = !DerivedAttributes.isNameFallback(eClass, a);
                note = computed ? "computed from the bound feature, read-only" : "defaults to the bound feature";
            }
            // computed and fallback names are never required input
            boolean required = f.getLowerBound() > 0 && defaultOf(f) == null && note == null;
            Field field = new Field(f.getName(), typeOf(f), required, note,
                null, null, conditional(eClass, f.getName()));
            fields.add(withContext(field, eClass, parent, element, fqn, context));
        }
        // Designer fields over several structural features (cardinality, composition, ...): EsmUtils.getVirtualFeatures
        for (var v : EsmUtils.getVirtualFeatures(eClass)) {
            if (element != null && !EsmUtils.isFeatureApplicable(element, v.name())) continue;
            String type = v.valueType() == Boolean.class ? "boolean" : "string";
            Field field = new Field(v.name(), type, false, "sets " + String.join(", ", v.backingFeatures()),
                null, null, conditional(eClass, v.name()));
            Field described = withContext(field, eClass, parent, element, fqn, context);
            Object value = element == null ? null : EsmUtils.getValue(element, v.name()).orElse(null);
            fields.add(new Field(described.name(), described.type(), false, described.note(), value,
                described.valid() == null ? null : described.valid(), described.conditional()));
        }
        return fields;
    }

    /** Legal update ops for an element (spec: --set/--unset/--add/--remove/--clear/--move). */
    public static List<String> ops(EClass eClass, List<Field> fields) {
        boolean anyList = fields.stream().anyMatch(f -> f.type().startsWith("list"));
        List<String> ops = new ArrayList<>(List.of("--set", "--unset"));
        if (anyList) ops.addAll(List.of("--add", "--remove", "--clear"));
        ops.add("move");
        ops.add("relocate");
        ops.add("delete");
        if (hu.blackbelt.judo.meta.esm.ui.UiPackage.eINSTANCE.getContainer().isSuperTypeOf(eClass)) ops.add("split");
        if (hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE.getTransferObjectType().isSuperTypeOf(eClass)) {
            ops.add("fill");
        }
        return ops;
    }

    private static Field withContext(Field f, EClass eClass, EObject parent, EObject element,
            Function<EObject, String> fqn, boolean context) {
        List<String> valid = f.valid();
        EStructuralFeature feature = eClass.getEStructuralFeature(f.name());
        boolean isEnum = feature instanceof EAttribute a && a.getEAttributeType() instanceof EEnum;
        String api = EsmFieldNames.toApi(f.name());
        if (element != null && EsmUtils.getCandidates(element, api).isPresent()) {
            // D3: allowed values are the API's candidate labels (enums: the Designer's subset and order)
            valid = EsmUtils.getCandidateLabels(element, api);
        } else if (element != null && !isEnum) {
            valid = null; // free value: no list
        } else if (isEnum) {
            // no element to ask (create without a creatable parent): the type's literals
            valid = ((EEnum) ((EAttribute) feature).getEAttributeType()).getELiterals().stream().map(EEnumLiteral::getName).toList();
        }
        Object value = element == null ? null : currentValue(element, f.name(), fqn);
        String note = f.note();
        if (element != null && !EsmUtils.isFeatureEditable(element, EsmFieldNames.toApi(f.name()))
                && (note == null || !note.contains("read-only"))) {
            note = note == null ? "read-only" : note + ", read-only";
        }
        return new Field(f.name(), f.type(), f.required(), note, value, valid, f.conditional());
    }

    private static Object currentValue(EObject element, String name, Function<EObject, String> fqn) {
        if ("mapping".equals(name) && element instanceof TransferObjectType to && !(element instanceof EntityType)) {
            return to.getMapping() == null || to.getMapping().getTarget() == null ? null : fqn.apply(to.getMapping().getTarget());
        }
        if ("superTypes".equals(name) && element instanceof hu.blackbelt.judo.meta.esm.structure.Class c) {
            return c.getSuperClasses().stream().map(fqn).toList();
        }
        if ("principal".equals(name) && element instanceof ActorType a) {
            return a.getPrincipal() == null ? null : fqn.apply(a.getPrincipal());
        }
        if (element instanceof hu.blackbelt.judo.meta.esm.operation.Operation op) {
            switch (name) {
                case "input": return op.getInput() == null || op.getInput().getTarget() == null ? null : fqn.apply(op.getInput().getTarget());
                case "output": return op.getOutput() == null || op.getOutput().getTarget() == null ? null : fqn.apply(op.getOutput().getTarget());
                case "faults": return op.getFaults().stream().filter(p -> p.getTarget() != null).map(p -> fqn.apply(p.getTarget())).toList();
                default: break;
            }
        }
        EStructuralFeature f = element.eClass().getEStructuralFeature(name);
        if (f == null || !element.eIsSet(f) && !(f instanceof EAttribute)) return null;
        Object v = f instanceof EAttribute a ? DerivedAttributes.readEffective(element, a) : element.eGet(f);
        if (v instanceof EObject o) return label(o, fqn);
        if (v instanceof List<?> l) return l.stream().map(x -> x instanceof EObject o ? label(o, fqn) : x).toList();
        if (v instanceof EEnumLiteral lit) return lit.getName();
        return v;
    }

    private static String label(EObject o, Function<EObject, String> fqn) {
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference d) return d.getMember().getName();
        if (o instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference r) return r.getMember().getName();
        return fqn.apply(o);
    }

    /** The containment-backed feature behind a connector field (e.g. Operation.input Parameter). */
    private static boolean isConnectorBacking(EClass eClass, EReference r) {
        return connectorFields(eClass).stream().anyMatch(c -> c.name().equals(r.getName()));
    }

    private static Object defaultOf(EStructuralFeature f) {
        return f instanceof EAttribute a ? a.getDefaultValue() : null;
    }

    private static String typeOf(EStructuralFeature f) {
        String base;
        if (f instanceof EAttribute a && a.getEAttributeType() instanceof EEnum en) {
            base = "enum(" + String.join("|", en.getELiterals().stream().map(EEnumLiteral::getName).toList()) + ")";
        } else if (f instanceof EAttribute a) {
            String n = a.getEAttributeType().getInstanceClass() == null ? a.getEAttributeType().getName()
                : a.getEAttributeType().getInstanceClass().getSimpleName();
            base = switch (n) {
                case "boolean", "Boolean" -> "boolean";
                case "int", "Integer", "long", "Long" -> "int";
                default -> "string";
            };
        } else {
            base = "ref " + ((EReference) f).getEReferenceType().getName();
        }
        return f.isMany() ? "list " + base.replaceFirst("^ref ", "") : base;
    }

    /** Text form: one line per field; {@code valid} capped inline with +N more. */
    public static List<String> lines(String head, List<Field> fields, List<String> ops, String only) {
        List<String> out = new ArrayList<>();
        if (only == null) out.add(head);
        for (Field f : fields) {
            if (only != null && !only.equals(f.name())) continue;
            if (only != null) {
                out.add(f.name() + " " + f.type());
                (f.valid() == null ? List.<String>of() : f.valid()).forEach(v -> out.add("  " + v));
                return out;
            }
            StringBuilder sb = new StringBuilder("  ").append(f.name()).append(' ').append(f.type());
            if (f.required()) sb.append(" required");
            if (f.conditional() != null) sb.append(" when ").append(f.conditional());
            if (f.note() != null) sb.append(" (").append(f.note()).append(')');
            if (f.value() != null) sb.append(" = ").append(f.value());
            if (f.valid() != null && !f.type().startsWith("enum")) {
                sb.append("\n      valid ").append(inline(f.valid(), 8));
            }
            out.add(sb.toString());
        }
        if (only != null) {
            out.add("error " + only + ": not a field\nvalid " + String.join(" \u00b7 ", fields.stream().map(Field::name).toList()));
            return out;
        }
        if (ops != null) out.add("ops " + String.join(" ", ops));
        return out;
    }

    /** {@code --json}: {fields[{name,type,required,value,valid[],conditional}], ops[]}. */
    public static Map<String, Object> json(List<Field> fields, List<String> ops) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Field f : fields) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", f.name());
            m.put("type", f.type());
            m.put("required", f.required());
            if (f.note() != null) m.put("note", f.note());
            if (f.value() != null) m.put("value", f.value());
            if (f.valid() != null) m.put("valid", f.valid());
            if (f.conditional() != null) m.put("conditional", f.conditional());
            list.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fields", list);
        if (ops != null) out.put("ops", ops);
        return out;
    }
}
