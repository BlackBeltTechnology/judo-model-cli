package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.DataFeatureReference;
import hu.blackbelt.judo.meta.esm.structure.DataMember;
import hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference;
import hu.blackbelt.judo.meta.esm.structure.StructurePackage;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.type.BooleanType;
import hu.blackbelt.judo.meta.esm.ui.VisualElement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * The one valid-set function (spec "--schema describes an element..." and "Every value is
 * validated against the same valid set"). {@code --schema} lists these sets; {@code --set}
 * / {@code --add} values are checked against them before any write.
 *
 * <p>Context scope table (deterministic):
 * <ul>
 *   <li>{@code dataFeature} (DataField/DataColumn/DataFilter) — data members of the owning TO</li>
 *   <li>{@code relationFeature} (ReferenceField/RelationColumn) — relations of the owning TO</li>
 *   <li>{@code operation} (OperationForm, TableOperation) — operations of the owning TO (simple names)</li>
 *   <li>{@code hiddenBy}/{@code enabledBy}/{@code requiredBy} — boolean data members of the owning TO</li>
 *   <li>{@code mapping} — EntityTypes; {@code superTypes} — Classes excluding self and descendants</li>
 *   <li>{@code target}/{@code principal}/{@code input}/{@code output}/{@code faults} — TransferObjectTypes</li>
 *   <li>{@code dataType} — Primitive types; any other reference — instances of its type</li>
 *   <li>enums — their literals</li>
 * </ul>
 */
public final class ValidSets {

    /** Values a field accepts; {@code display} is what the user types (FQN or simple name). */
    public record ValidSet(String field, String kind, List<String> display, List<EObject> elements) {
        public boolean isEmpty() {
            return display.isEmpty();
        }
    }

    private ValidSets() {
    }

    /**
     * Valid values of {@code field} for {@code element} (an existing element) or, when creating,
     * for a new {@code eClass} under {@code parent}. Empty for free-form attributes.
     */
    public static Optional<ValidSet> of(EObject element, EObject parent, EClass eClass, String field,
            Function<EObject, String> fqn) {
        EObject context = element != null ? element : parent;
        TransferObjectType owner = ownerTo(context);
        EStructuralFeature feature = eClass.getEStructuralFeature(field);
        var structure = StructurePackage.eINSTANCE;

        switch (field) {
            case "dataFeature" -> {
                return owner == null ? Optional.empty() : Optional.of(named(field, "DataMember of " + owner.getName(),
                    dataMembers(owner).toList(), o -> ((DataFeatureReference) o).getMember().getName()));
            }
            case "relationFeature" -> {
                return owner == null ? Optional.empty() : Optional.of(named(field, "relation of " + owner.getName(),
                    relations(owner).toList(), o -> ((RelationFeatureReference) o).getMember().getName()));
            }
            case "operation" -> {
                return owner == null ? Optional.empty() : Optional.of(named(field, "operation of " + owner.getName(),
                    new ArrayList<>(EsmUtils.getAllOperations(owner)), o -> nameOf(o)));
            }
            case "hiddenBy", "enabledBy", "requiredBy" -> {
                if (owner == null) return Optional.empty();
                List<EObject> bools = dataMembers(owner)
                    .filter(r -> r.getMember() instanceof DataMember dm && dm.getDataType() instanceof BooleanType)
                    .map(r -> (EObject) r).toList();
                return Optional.of(named(field, "boolean DataMember of " + owner.getName(), bools,
                    o -> ((DataFeatureReference) o).getMember().getName()));
            }
            case "mapping" -> {
                return Optional.of(byType(field, structure.getEntityType(), context, fqn));
            }
            case "superTypes" -> {
                ValidSet all = byType(field, structure.getClass_(), context, fqn);
                if (element == null) return Optional.of(all);
                Set<EObject> excluded = descendantsAndSelf(element, structure.getClass_());
                List<EObject> keep = all.elements().stream().filter(o -> !excluded.contains(o)).toList();
                return Optional.of(new ValidSet(field, "Class (no cycle)", keep.stream().map(fqn).toList(), keep));
            }
            case "target", "principal", "input", "output", "faults" -> {
                if (feature instanceof EReference ref && !structure.getTransferObjectType().isSuperTypeOf(ref.getEReferenceType())
                        && !ref.getEReferenceType().isSuperTypeOf(structure.getTransferObjectType())) {
                    return Optional.of(byType(field, ref.getEReferenceType(), context, fqn));
                }
                return Optional.of(byType(field, structure.getTransferObjectType(), context, fqn));
            }
            default -> {
                // fall through to the generic rules below
            }
        }
        if (feature instanceof EAttribute attr && attr.getEAttributeType() instanceof EEnum en) {
            List<String> literals = en.getELiterals().stream().map(EEnumLiteral::getName).toList();
            return Optional.of(new ValidSet(field, "enum", literals, List.of()));
        }
        if (feature instanceof EReference ref && !ref.isContainment() && !ref.isDerived()) {
            return Optional.of(byType(field, ref.getEReferenceType(), context, fqn));
        }
        return Optional.empty();
    }

    /** The TO whose members a widget binds to (EsmUtils.getOwnerTransferObject), or the TO itself. */
    static TransferObjectType ownerTo(EObject context) {
        for (EObject o = context; o != null; o = o.eContainer()) {
            if (o instanceof VisualElement ve) {
                TransferObjectType to = EsmUtils.getOwnerTransferObject(ve);
                if (to != null) return to;
            }
            if (o instanceof TransferObjectType to) return to;
        }
        return null;
    }

    private static Stream<DataFeatureReference> dataMembers(TransferObjectType to) {
        return to.getAllFeatures().stream()
            .filter(DataFeatureReference.class::isInstance).map(DataFeatureReference.class::cast);
    }

    private static Stream<RelationFeatureReference> relations(TransferObjectType to) {
        return to.getAllFeatures().stream()
            .filter(RelationFeatureReference.class::isInstance).map(RelationFeatureReference.class::cast);
    }

    private static ValidSet named(String field, String kind, List<? extends EObject> elements,
            Function<EObject, String> name) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        elements.forEach(e -> names.add(name.apply(e)));
        return new ValidSet(field, kind, new ArrayList<>(names), new ArrayList<>(elements));
    }

    private static ValidSet byType(String field, EClass type, EObject context, Function<EObject, String> fqn) {
        List<EObject> found = new ArrayList<>();
        Resource r = context == null ? null : context.eResource();
        if (r != null) {
            r.getAllContents().forEachRemaining(o -> {
                if (type.isInstance(o)) found.add(o);
            });
        }
        return new ValidSet(field, type.getName(), found.stream().map(fqn).toList(), found);
    }

    /** Self plus every class that has {@code element} as a (transitive) supertype. */
    private static Set<EObject> descendantsAndSelf(EObject element, EClass classType) {
        Set<EObject> out = new LinkedHashSet<>();
        out.add(element);
        Resource r = element.eResource();
        if (r == null) return out;
        boolean grew = true;
        while (grew) {
            grew = false;
            var it = r.getAllContents();
            while (it.hasNext()) {
                EObject o = it.next();
                if (classType.isInstance(o) && !out.contains(o)
                        && ((hu.blackbelt.judo.meta.esm.structure.Class) o).getSuperClasses().stream().anyMatch(out::contains)) {
                    out.add(o);
                    grew = true;
                }
            }
        }
        return out;
    }

    private static String nameOf(EObject o) {
        EStructuralFeature f = o.eClass().getEStructuralFeature("name");
        return f == null ? String.valueOf(o) : String.valueOf(o.eGet(f));
    }

    /** Inline display: at most {@code cap} values, then {@code +N more}. */
    public static String inline(List<String> values, int cap) {
        if (values.isEmpty()) return "(none)";
        String head = String.join(" \u00b7 ", values.subList(0, Math.min(cap, values.size())));
        return values.size() > cap ? head + " \u00b7 +" + (values.size() - cap) + " more" : head;
    }
}
