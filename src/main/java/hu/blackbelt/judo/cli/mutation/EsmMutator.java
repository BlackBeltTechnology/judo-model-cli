package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.measure.Measure;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import hu.blackbelt.judo.meta.esm.namespace.Namespace;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.Generalization;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.type.EnumerationType;
import hu.blackbelt.judo.meta.esm.type.TypePackage;
import hu.blackbelt.judo.meta.esm.ui.ActionGroup;
import hu.blackbelt.judo.meta.esm.ui.Container;
import hu.blackbelt.judo.meta.esm.ui.SwitchView;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * Maps CLI verbs to EsmUtils calls so a CLI-made element equals a Designer-made one
 * (DECISIONS [47], [50]). Runs inside an {@link EsmTransaction} step; any thrown
 * exception rolls the whole step back.
 *
 * <p>Creation follows the API's routes (D5): creatable types through {@code EsmUtils.create},
 * DEDICATED types through their creators, the rest are rejected with a {@code fix}.
 */
public final class EsmMutator {

    private final Function<EObject, Optional<String>> fqnOf;

    public EsmMutator(Function<EObject, Optional<String>> fqnOf) {
        this.fqnOf = fqnOf;
    }

    /**
     * Creators that need a target at creation time (relation target, access target, mapped
     * entity). {@code target} is already resolved. Returns empty when (type, parent, target)
     * has no such creator.
     */
    public Optional<EObject> createWithTarget(EClass eClass, EObject parent, EObject target) {
        String type = eClass.getName();
        EObject created = switch (type) {
            case "OneWayRelationMember" -> parent instanceof hu.blackbelt.judo.meta.esm.structure.Class src
                && target instanceof hu.blackbelt.judo.meta.esm.structure.Class t ? EsmUtils.createOneWayRelation(src, t) : null;
            case "TwoWayRelationMember" -> {
                if (!(parent instanceof EntityType src) || !(target instanceof EntityType t)) {
                    throw new IllegalArgumentException(
                        "two-way relations exist only between entity types (source and target must be EntityType)");
                }
                yield EsmUtils.createTwoWayRelation(src, t);
            }
            case "Access" -> parent instanceof ActorType a && target instanceof TransferObjectType t
                ? EsmUtils.createAccess(a, t) : null;
            case "TransferObjectType" -> parent instanceof Namespace ns && target instanceof EntityType e
                ? EsmUtils.createMappedTransferObject(ns, e) : null;
            case "Operation" -> parent instanceof TransferObjectType to
                && target instanceof hu.blackbelt.judo.meta.esm.structure.Class t ? EsmUtils.createOperation(to, t) : null;
            default -> null;
        };
        return Optional.ofNullable(created);
    }

    /** The input field carrying the creation target for {@link #createWithTarget}, if any. */
    public static Optional<String> targetField(EClass eClass) {
        return switch (eClass.getName()) {
            case "OneWayRelationMember", "TwoWayRelationMember", "Access" -> Optional.of("target");
            case "TransferObjectType" -> Optional.of("mapping");
            case "Operation" -> Optional.of("output");
            default -> Optional.empty();
        };
    }

    /**
     * D5: the message for a type whose route is not a create (CONNECTOR, PAGE_FILL, INHERITANCE,
     * NOT_AUTHORED, MenuItemAccess); empty for creatable, DEDICATED and PLACEMENT types.
     */
    public static Optional<String> routeError(EClass eClass, hu.blackbelt.judo.meta.esm.runtime.EsmUtils.CreationRoute route) {
        String type = eClass.getName();
        String head = "error " + type + " is created automatically, not with create -t";
        String why = "\nwhy " + route.description();
        return switch (route.kind()) {
            case CONNECTOR -> {
                String owner = route.ownerType().map(c -> lowerFirst(c.getName())).orElse("owner");
                String field = route.feature().map(EsmFieldNames::toCli).orElse("?");
                boolean many = route.ownerType().map(c -> c.getEStructuralFeature(route.feature().orElse("")))
                    .map(f -> f != null && f.isMany()).orElse(false) || "superTypes".equals(field);
                yield Optional.of(head + "\nfix update <" + owner + "> " + (many ? "--add " : "--set ") + field + "=<value>" + why);
            }
            case PAGE_FILL -> Optional.of(head + "\nfix fill <transferObject> --pages "
                + switch (type) { case "TransferObjectView" -> "view"; case "TransferObjectForm" -> "form"; default -> "table"; } + why);
            case INHERITANCE, NOT_AUTHORED -> Optional.of("error " + type + " cannot be created with create -t" + why);
            case DEDICATED -> "MenuItemAccess".equals(type)
                ? Optional.of(head + "\nfix create -t Access --ns <actor> --set target=<transferObject>" + why)
                : Optional.empty();
            case PLACEMENT -> Optional.empty();
        };
    }

    /**
     * D5 PLACEMENT without a feature: the widget is placed, not created; the fix shows the
     * {@code --add feature} command with every role legal for the container kind.
     */
    public static String placementError(EClass eClass, EObject container, String containerFqn) {
        String roles = container instanceof hu.blackbelt.judo.meta.esm.ui.Tabular
            ? "column|filter|relationColumn|tableAction|rowAction|bulkAction" : "field|action";
        return "error " + eClass.getName() + " is placed from a transfer-object feature, not created unbound"
            + "\nfix update " + containerFqn + " --add feature --feature <feature> [--as " + roles + "]";
    }

    private static String lowerFirst(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /** DataMember / OneWayRelationMember: the classes with a Designer query creator (0024). */
    public static boolean isQueryMember(EClass eClass) {
        return "DataMember".equals(eClass.getName()) || "OneWayRelationMember".equals(eClass.getName());
    }

    /** Query member through {@code createQuery} / {@code createComplexQuery}: DERIVED, registered in {@code queries}. */
    public EObject createQuery(EClass eClass, TransferObjectType owner) {
        return "DataMember".equals(eClass.getName())
            ? requireCreated(EsmUtils.createQuery(owner), "Cannot create a query: the model has no primitive type; create one first")
            : EsmUtils.createComplexQuery(owner);
    }

    /**
     * Type a {@code binding} must have for members the Designer creates with a binding creator
     * (finding 0030): DataMember → DataFeature, OneWayRelationMember → RelationFeature,
     * Operation → Operation.
     */
    public static Optional<EClass> bindingType(EClass eClass) {
        var structure = hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE;
        return switch (eClass.getName()) {
            case "DataMember" -> Optional.of(structure.getDataFeature());
            case "OneWayRelationMember" -> Optional.of(structure.getRelationFeature());
            case "Operation" -> Optional.of(hu.blackbelt.judo.meta.esm.operation.OperationPackage.eINSTANCE.getOperation());
            default -> Optional.empty();
        };
    }

    /**
     * Mapped member through the Designer's binding creators ({@code createAttributeBinding} /
     * {@code createRelationBinding} / {@code createOperationBinding}): copies name, type,
     * {@code required} / cardinality and the empty expressions from the bound feature.
     */
    public EObject createWithBinding(TransferObjectType to, EObject binding) {
        if (binding instanceof hu.blackbelt.judo.meta.esm.structure.DataFeature f) return EsmUtils.createAttributeBinding(to, f);
        if (binding instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeature f) return EsmUtils.createRelationBinding(to, f);
        if (binding instanceof hu.blackbelt.judo.meta.esm.operation.Operation f) return EsmUtils.createOperationBinding(to, f);
        throw new IllegalArgumentException(describe(binding) + " cannot be bound");
    }

    /**
     * Feature-bound widgets the Designer only places (finding 0029): EClass name → {binding field,
     * placement role}. A create that names the feature goes through {@link #placeFeature}.
     */
    public static Optional<String[]> placementBinding(EClass eClass) {
        return switch (eClass.getName()) {
            case "TabularReferenceField" -> Optional.of(new String[] {"relationFeature", null});
            case "DataField" -> Optional.of(new String[] {"dataFeature", null});
            case "DataColumn" -> Optional.of(new String[] {"dataFeature", "column"});
            case "DataFilter" -> Optional.of(new String[] {"dataFeature", "filter"});
            default -> Optional.empty();
        };
    }

    private static EObject requireCreated(EObject created, String message) {
        if (created == null) {
            throw new IllegalArgumentException(message);
        }
        return created;
    }

    /** Referrers from outside the element's subtree, as "fqn.feature" strings. */
    public List<String> outsideReferrers(EObject element) {
        return EsmUtils.findReferrers(element).stream()
            .map(s -> path(s.getEObject()) + "." + s.getEStructuralFeature().getName())
            .distinct()
            .collect(Collectors.toList());
    }

    /** FQN of the element, or of its nearest named ancestor plus the containment path. */
    private String path(EObject o) {
        Optional<String> fqn = fqnOf.apply(o);
        if (fqn.isPresent() && !fqn.get().isBlank()) return fqn.get();
        if (o.eContainer() == null) return o.eClass().getName();
        return path(o.eContainer()) + "/" + o.eContainmentFeature().getName();
    }

    public void deleteCascade(EObject element) {
        EsmUtils.deleteAndCleanUp(element);
    }

    public void move(EObject element, int index) {
        EsmUtils.move(element, index);
    }

    public void relocate(EObject element, EObject newParent, EReference feature, int index) {
        EsmUtils.relocate(element, newParent, feature, index);
    }

    /**
     * Creates and populates a TO's pages like the Designer. With all pages, this is
     * {@code addAllPages} + {@code addFeaturesToRepresentations} (pages first: Designer
     * precondition). With a subset, the same EsmUtils per-page adders are used and
     * only the requested pages are created or filled. Idempotent.
     */
    public void fill(TransferObjectType to, java.util.Set<String> pages) {
        // D7: create each selected missing page as addAllPages names it, then fill only those pages
        java.util.Set<hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PageKind> kinds = java.util.EnumSet.noneOf(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PageKind.class);
        if (pages.contains("view")) { EsmUtils.addView(to); kinds.add(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PageKind.VIEW); }
        if (pages.contains("form")) { EsmUtils.addForm(to); kinds.add(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PageKind.FORM); }
        if (pages.contains("table")) { EsmUtils.addTable(to); kinds.add(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PageKind.TABLE); }
        EsmUtils.addFeaturesToRepresentations(to, kinds);
    }

    /** CLI {@code --as} names of the API's placement roles (spec: feature-bound widgets). */
    private static final java.util.Map<hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole, String> ROLE_NAMES = java.util.Map.of(
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.FIELD, "field",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.COLUMN, "column",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.RELATION_COLUMN, "relationColumn",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.FILTER, "filter",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.TABLE_ACTION, "tableAction",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.BULK_ACTION, "bulkAction",
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole.ROW_ACTION, "rowAction");

    public static String roleName(hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole role) {
        return ROLE_NAMES.getOrDefault(role, role.name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * D6: places {@code feature} in {@code container} with {@code EsmUtils.placeFeature}. Roles come
     * from {@code getPlacementRoles}: {@code --as} must be one of them; without it a single role is
     * used, an attribute in a table takes the first ({@code column}), and an operation with several
     * roles fails listing them. Returns the created widget.
     */
    public EObject placeFeature(EObject container, Object feature, String as) {
        var roles = EsmUtils.getPlacementRoles(container, feature);
        String name = feature instanceof EObject o ? describe(o) : String.valueOf(feature);
        if (roles.isEmpty()) {
            throw new IllegalArgumentException(name + " cannot be placed in " + describe(container));
        }
        String valid = "\nvalid " + String.join(" \u00b7 ", roles.stream().map(EsmMutator::roleName).toList());
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.PlacementRole role;
        if (as != null) {
            role = roles.stream().filter(r -> roleName(r).equals(as)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("--as " + as + " is not a role for " + name + " here" + valid));
        } else if (roles.size() == 1 || !isOperation(feature)) {
            role = roles.get(0);
        } else {
            throw new IllegalArgumentException(name + " can be placed in several roles; choose one with --as" + valid);
        }
        return EsmUtils.placeFeature(container, feature, role)
            .orElseThrow(() -> new IllegalArgumentException(name + " cannot be placed as " + roleName(role)));
    }

    private static boolean isOperation(Object feature) {
        return feature instanceof hu.blackbelt.judo.meta.esm.operation.Operation
            || feature instanceof hu.blackbelt.judo.meta.esm.operation.OperationReference;
    }

    private String describe(EObject o) {
        return o.eClass().getName() + " " + fqnOf.apply(o).orElse("?");
    }

    static boolean isMany(EStructuralFeature f) {
        return f.isMany();
    }

    static Collection<?> asCollection(Object v) {
        return v instanceof Collection<?> c ? c : List.of(v);
    }
}
