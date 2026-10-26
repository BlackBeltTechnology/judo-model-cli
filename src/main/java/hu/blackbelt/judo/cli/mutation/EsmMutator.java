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
 * <p>Classes no Designer path creates (by decision of {@code extend-esm-utils}) use
 * the generated factory + attach + {@code getUniqueName}; that is the caller's
 * generic path and is signalled by {@link #createWithEsmUtils} returning empty.
 */
public final class EsmMutator {

    private final Function<EObject, Optional<String>> fqnOf;

    public EsmMutator(Function<EObject, Optional<String>> fqnOf) {
        this.fqnOf = fqnOf;
    }

    /**
     * Creates {@code eClass} under {@code parent} with the matching EsmUtils pipeline.
     * Returns empty when no EsmUtils creator applies to this (parent, type) pair.
     */
    public Optional<EObject> createWithEsmUtils(EClass eClass, EObject parent) {
        String type = eClass.getName();
        EObject created = switch (type) {
            // Designer: creator + fixTransferUi (view, form and table pages), via EsmUtils.create (0032)
            case "EntityType", "TransferObjectType" -> parent instanceof Namespace ? EsmUtils.create(parent, eClass, null).orElse(null) : null;
            case "ActorType" -> parent instanceof Namespace ns ? EsmUtils.createActor(ns) : null;
            case "Package" -> parent instanceof Namespace ns ? EsmUtils.createPackage(ns) : null;
            case "EnumerationType" -> parent instanceof Namespace ns ? EsmUtils.createEnumerationType(ns) : null;
            case "Measure" -> parent instanceof Namespace ns ? EsmUtils.createMeasure(ns) : null;
            case "EnumerationMember" -> parent instanceof EnumerationType en ? EsmUtils.addEnumerationMember(en) : null;
            case "Unit" -> parent instanceof Measure m ? EsmUtils.addUnit(m) : null;
            case "DurationUnit" -> parent instanceof Measure m ? EsmUtils.addDurationUnit(m) : null;
            case "DataMember" -> parent instanceof TransferObjectType to ? requireCreated(EsmUtils.createAttribute(to),
                "Cannot create a DataMember: the model has no primitive type; create one first") : null;
            case "Operation" -> parent instanceof TransferObjectType to ? EsmUtils.createOperation(to, null) : null;
            case "Annotation" -> parent instanceof Model m ? EsmUtils.addAnnotation(m) : null;
            case "MenuItemGroup" -> parent instanceof ActorType a ? EsmUtils.addMenuItemGroup(a, null) : null;
            case "Group" -> parent instanceof SwitchView sv ? EsmUtils.addTab(sv)
                : parent instanceof Container c ? EsmUtils.addGroup(c) : null;
            case "TabBar" -> parent instanceof Container c ? EsmUtils.addTabBar(c) : null;
            case "Stepper" -> parent instanceof Container c ? EsmUtils.addStepper(c) : null;
            case "TextField" -> parent instanceof Container c ? EsmUtils.addTextField(c) : null;
            case "Divider" -> parent instanceof Container c ? EsmUtils.addDivider(c) : null;
            case "Icon" -> parent instanceof Container c ? EsmUtils.addIcon(c) : null;
            case "Placeholder" -> parent instanceof Container c ? EsmUtils.addPlaceholder(c) : null;
            case "ActionGroup" -> parent instanceof Container c ? EsmUtils.addActionGroup(c) : null;
            case "ActionButton" -> parent instanceof ActionGroup ag ? EsmUtils.addActionButton(ag)
                : parent instanceof Container c ? EsmUtils.addActionButton(c) : null;
            default -> null;
        };
        if (created == null && parent instanceof Namespace ns
            && TypePackage.eINSTANCE.getFlatPrimitiveType().isSuperTypeOf(eClass) && !eClass.isAbstract()) {
            created = EsmUtils.createPrimitiveType(ns, eClass);
        }
        return Optional.ofNullable(created);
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

    /**
     * Auto types are created by EsmUtils as a side effect of a field on their owner and are
     * never {@code create -t} targets (design §1). Maps each to the owner field to use.
     */
    private static final java.util.Map<String, String> AUTO_TYPES = java.util.Map.ofEntries(
        java.util.Map.entry("Mapping", "update <transferObject> --set mapping=<entity>"),
        java.util.Map.entry("Generalization", "update <class> --add superTypes=<class>"),
        java.util.Map.entry("Parameter", "update <operation> --set input|output=<transferObject> or --add faults=<transferObject>"),
        java.util.Map.entry("InheritedDataFeatureReference", "created with its attribute"),
        java.util.Map.entry("InheritedRelationFeatureReference", "created with its relation"),
        java.util.Map.entry("InheritedOperationReference", "created with its operation"),
        java.util.Map.entry("MenuItemAccess", "create -t Access --ns <actor> --set target=<transferObject>"),
        java.util.Map.entry("TransferObjectView", "fill <transferObject> --pages view"),
        java.util.Map.entry("TransferObjectForm", "fill <transferObject> --pages form"),
        java.util.Map.entry("TransferObjectTable", "fill <transferObject> --pages table")
    );

    /** Returns the fix line when {@code eClass} is an auto type, else empty. */
    public static Optional<String> autoTypeFix(EClass eClass) {
        return Optional.ofNullable(AUTO_TYPES.get(eClass.getName()));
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

    /** Generic path for classes no Designer path creates: factory + attach + unique name. */
    @SuppressWarnings("unchecked")
    public EObject createWithFactory(EClass eClass, EObject parent, EReference containment, int index) {
        EObject created = eClass.getEPackage().getEFactoryInstance().create(eClass);
        if (containment.isMany()) {
            List<EObject> list = (List<EObject>) parent.eGet(containment);
            list.add(index < 0 || index > list.size() ? list.size() : index, created);
        } else {
            parent.eSet(containment, created);
        }
        if (created instanceof NamedElement named && named.getName() == null) {
            named.setName(EsmUtils.getUniqueName(named));
        }
        return created;
    }

    /**
     * Sets a reference through the EsmUtils wiring helper when one exists, so the
     * follow-up work (mapping purify, eOpposite, Parameter creation, cycle check)
     * matches the Designer. Returns false when the caller must use a typed eSet.
     */
    public boolean setReferenceWithEsmUtils(EObject element, EReference ref, Object value) {
        String name = ref.getName();
        if (element instanceof TransferObjectType to && !(element instanceof EntityType) && "mapping".equals(name)) {
            if (value == null) {
                EsmUtils.removeMapping(to);
            } else {
                EsmUtils.setMapping(to, (EntityType) value);
            }
            return true;
        }
        if (element instanceof ActorType actor && "principal".equals(name)) {
            EsmUtils.setPrincipal(actor, (TransferObjectType) value);
            return true;
        }
        if (element instanceof Operation op && ("input".equals(name) || "output".equals(name))) {
            TransferObjectType target = (TransferObjectType) value;
            if ("input".equals(name)) EsmUtils.setInput(op, target); else EsmUtils.setOutput(op, target);
            return true;
        }
        return false;
    }

    /** Typed setter targets for single-sided connector fields (value is a TO / entity). */
    public static boolean isConnectorField(EObject element, String field) {
        return (element instanceof TransferObjectType && !(element instanceof EntityType) && "mapping".equals(field))
            || (element instanceof ActorType && "principal".equals(field))
            || (element instanceof Operation && ("input".equals(field) || "output".equals(field) || "faults".equals(field)))
            || (element instanceof hu.blackbelt.judo.meta.esm.structure.Class && "superTypes".equals(field));
    }

    /** Applies list connector ops: superTypes and faults go through EsmUtils add/remove. */
    public void addConnector(EObject element, String field, EObject target) {
        if (element instanceof hu.blackbelt.judo.meta.esm.structure.Class sub && "superTypes".equals(field)) {
            EsmUtils.addSuperType(sub, (hu.blackbelt.judo.meta.esm.structure.Class) target);
        } else if (element instanceof Operation op && "faults".equals(field)) {
            EsmUtils.addFault(op, (TransferObjectType) target);
        } else {
            throw new IllegalArgumentException(field + " is not a list connector of " + element.eClass().getName());
        }
    }

    public void removeConnector(EObject element, String field, EObject target) {
        if (element instanceof hu.blackbelt.judo.meta.esm.structure.Class sub && "superTypes".equals(field)) {
            if (!EsmUtils.removeSuperType(sub, (hu.blackbelt.judo.meta.esm.structure.Class) target)) {
                throw new IllegalArgumentException(describe(target) + " is not a supertype of " + describe(element));
            }
        } else if (element instanceof Operation op && "faults".equals(field)) {
            if (!EsmUtils.removeFault(op, (TransferObjectType) target)) {
                throw new IllegalArgumentException(describe(target) + " is not a fault of " + describe(element));
            }
        } else {
            throw new IllegalArgumentException(field + " is not a list connector of " + element.eClass().getName());
        }
    }

    /** Current targets of a list connector field (supertypes, fault targets). */
    public List<EObject> connectorTargets(EObject element, String field) {
        if (element instanceof hu.blackbelt.judo.meta.esm.structure.Class sub && "superTypes".equals(field)) {
            return sub.getGeneralizations().stream().map(Generalization::getTarget).collect(Collectors.toList());
        }
        if (element instanceof Operation op && "faults".equals(field)) {
            return op.getFaults().stream().map(p -> (EObject) p.getTarget()).collect(Collectors.toList());
        }
        return List.of();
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
        if (pages.containsAll(java.util.Set.of("view", "form", "table"))) {
            EsmUtils.addAllPages(to);
            EsmUtils.addFeaturesToRepresentations(to);
            return;
        }
        var view = pages.contains("view") ? EsmUtils.addView(to) : null;
        var form = pages.contains("form") ? EsmUtils.addForm(to) : null;
        var table = pages.contains("table") ? EsmUtils.addTable(to) : null;
        for (var attr : to.getAllAttributes()) {
            if (attr.isIsQuery()) continue;
            if (view != null && !view.includesFeature(attr)) EsmUtils.addDataField(view, attr);
            if (form != null && !form.includesFeature(attr)) EsmUtils.addDataField(form, attr);
            if (table != null && !table.includesFeature(attr)) {
                EsmUtils.addDataColumn(table, attr);
                EsmUtils.addDataFilter(table, attr);
            }
        }
        for (var rel : to.getAllRelations()) {
            if (rel.isIsQuery()) continue;
            if (view != null && !view.includesFeature(rel)) EsmUtils.addTabularReferenceField(view, rel);
            if (form != null && !form.includesFeature(rel)) EsmUtils.addTabularReferenceField(form, rel);
        }
        if (view != null) {
            for (var op : to.getAllOperations()) {
                if (!view.includesFeature(op)) EsmUtils.addOperationForm(view, op);
            }
        }
    }

    /** Roles {@code --as} accepts, per container kind (spec: feature-bound widgets). */
    public static final java.util.Set<String> TABLE_ATTRIBUTE_ROLES = java.util.Set.of("column", "filter");
    public static final java.util.Set<String> TABLE_OPERATION_ROLES = java.util.Set.of("rowAction", "tableAction", "bulkAction");

    /** TO whose members a container can place: the tabular's column owner, else the page's TO. */
    public static TransferObjectType featureSource(EObject container) {
        if (container instanceof hu.blackbelt.judo.meta.esm.ui.Tabular t && t.getColumnsOwner() != null) {
            return t.getColumnsOwner();
        }
        return ValidSets.ownerTo(container);
    }

    /**
     * Places a feature into a container like the Designer's "Feature from transfer object":
     * the widget EClass follows (container kind x feature kind); {@code role} only picks
     * between column/filter (table attribute) and row/table/bulk action (table operation).
     * Returns the created widget.
     */
    public EObject placeFeature(EObject container, EObject feature, String role) {
        boolean tabular = container instanceof hu.blackbelt.judo.meta.esm.ui.Tabular;
        if (feature instanceof hu.blackbelt.judo.meta.esm.structure.DataFeatureReference attr) {
            if (tabular) {
                var t = (hu.blackbelt.judo.meta.esm.ui.Tabular) container;
                String r = role == null ? "column" : role;
                requireRole(r, TABLE_ATTRIBUTE_ROLES, "table attribute");
                return "filter".equals(r) ? EsmUtils.addDataFilter(t, attr) : EsmUtils.addDataColumn(t, attr);
            }
            requireNoRole(role, "attribute in a container");
            return EsmUtils.addDataField(requireContainer(container), attr);
        }
        if (feature instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference rel) {
            requireNoRole(role, tabular ? "relation in a table" : "relation in a container");
            return tabular ? EsmUtils.addRelationColumn((hu.blackbelt.judo.meta.esm.ui.Tabular) container, rel)
                : EsmUtils.addTabularReferenceField(requireContainer(container), rel);
        }
        if (feature instanceof hu.blackbelt.judo.meta.esm.operation.OperationReference op) {
            if (tabular) {
                var t = (hu.blackbelt.judo.meta.esm.ui.Tabular) container;
                String r = role == null ? "tableAction" : role;
                requireRole(r, TABLE_OPERATION_ROLES, "table operation");
                return "rowAction".equals(r) ? EsmUtils.addOperationFormToTableRowActions(t, op)
                    : EsmUtils.addOperationFormToTableActions(t, op, "bulkAction".equals(r));
            }
            if (container instanceof hu.blackbelt.judo.meta.esm.ui.ActionGroup ag) {
                requireNoRole(role, "operation in an ActionGroup");
                return EsmUtils.addOperationFormToActionGroup(ag, op);
            }
            requireNoRole(role, "operation in a container");
            return EsmUtils.addOperationForm(requireContainer(container), op);
        }
        throw new IllegalArgumentException(describe(feature) + " is not a feature (attribute, relation or operation)");
    }

    private hu.blackbelt.judo.meta.esm.ui.Container requireContainer(EObject container) {
        if (container instanceof hu.blackbelt.judo.meta.esm.ui.Container c) return c;
        throw new IllegalArgumentException(describe(container) + " cannot hold features"
            + "\nvalid a view, form, table, Group, TabularReferenceField or ActionGroup");
    }

    private static void requireRole(String role, java.util.Set<String> valid, String what) {
        if (!valid.contains(role)) {
            throw new IllegalArgumentException("--as " + role + " is not a role for a " + what
                + "\nvalid " + String.join(" \u00b7 ", new java.util.TreeSet<>(valid)));
        }
    }

    private static void requireNoRole(String role, String what) {
        if (role != null) {
            throw new IllegalArgumentException("--as " + role + ": a " + what + " has one widget; drop --as");
        }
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
