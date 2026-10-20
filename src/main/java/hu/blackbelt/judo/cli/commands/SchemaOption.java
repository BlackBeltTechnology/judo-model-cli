package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.mutation.EsmMutator;
import hu.blackbelt.judo.cli.mutation.SchemaDescriber;
import java.io.PrintWriter;
import java.util.List;
import java.util.function.Function;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

/**
 * Prints {@code --schema} for {@code create} / {@code update} (Slice 0b). {@code --schema}
 * alone describes every field; {@code --schema <field>} prints that field's full valid list.
 */
final class SchemaOption {

    /** picocli fallback value: {@code --schema} given without a field name. */
    static final String ALL = "__all__";

    private SchemaOption() {
    }

    /** {@code create -t T [--ns parent] --schema [field]}. */
    static int forCreate(PrintWriter out, PrintWriter err, String type, String parentRef, String field, boolean json) {
        EClass eClass = esmClass(type);
        if (eClass == null) {
            err.println("error -t " + type + ": not an ESM element type");
            err.println("valid " + String.join(" \u00b7 ", concreteTypes()));
            return FlatMutation.EXIT_REJECTED;
        }
        var fix = EsmMutator.autoTypeFix(eClass);
        if (fix.isPresent()) {
            err.println("error " + type + " is created automatically, not with create -t");
            err.println("fix " + fix.get());
            return FlatMutation.EXIT_REJECTED;
        }
        EObject parent = null;
        if (parentRef != null && !parentRef.isBlank()) {
            parent = resolve(parentRef, err);
            if (parent == null) return FlatMutation.EXIT_REJECTED;
        }
        List<SchemaDescriber.Field> fields = SchemaDescriber.describe(eClass, parent, null, fqn());
        String head = "schema " + type + (parent == null ? "" : " in " + fqn().apply(parent));
        return print(out, err, head, fields, null, field, json);
    }

    /** {@code update fqn --schema [field]}. */
    static int forUpdate(PrintWriter out, PrintWriter err, String ref, String field, boolean json) {
        EObject element = resolve(ref, err);
        if (element == null) return FlatMutation.EXIT_REJECTED;
        if ("feature".equals(field)) {
            return placeableFeatures(out, err, element);
        }
        List<SchemaDescriber.Field> fields = SchemaDescriber.describe(element.eClass(), null, element, fqn());
        List<String> ops = SchemaDescriber.ops(element.eClass(), fields);
        String head = "schema " + element.eClass().getName() + " " + fqn().apply(element);
        return print(out, err, head, fields, ops, field, json);
    }

    /** {@code update <container> --schema feature}: the TO's features not yet placed in the container. */
    private static int placeableFeatures(PrintWriter out, PrintWriter err, EObject container) {
        var to = EsmMutator.featureSource(container);
        if (to == null) {
            err.println("error " + fqn().apply(container) + " is a " + container.eClass().getName()
                + ", not a UI container of a transfer object");
            return FlatMutation.EXIT_REJECTED;
        }
        // the metamodel's own includesFeature (Container / Tabular) decides what is already placed
        java.util.function.Predicate<EObject> placedIn = f -> f instanceof hu.blackbelt.judo.meta.esm.namespace.Element e
            && (container instanceof hu.blackbelt.judo.meta.esm.ui.Container c ? c.includesFeature(e)
                : container instanceof hu.blackbelt.judo.meta.esm.ui.Tabular t && t.includesFeature(e));
        java.util.Set<EObject> placed = new java.util.HashSet<>();
        to.getAllFeatures().stream().filter(placedIn).forEach(placed::add);
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getAllOperations(to).stream().filter(placedIn).forEach(placed::add);
        out.println("feature of " + to.getName() + " not yet in " + fqn().apply(container));
        to.getAllFeatures().forEach(f -> {
            if (!placed.contains(f)) out.println("  " + f.getName() + " " + kind(f));
        });
        hu.blackbelt.judo.meta.esm.runtime.EsmUtils.getAllOperations(to).forEach(op -> {
            if (!placed.contains(op)) out.println("  " + op.getName() + " operation");
        });
        out.println("fix update " + fqn().apply(container) + " --add feature --feature <name>[,<name>] [--as <role>]");
        return FlatMutation.EXIT_OK;
    }

    private static String kind(EObject f) {
        return f instanceof hu.blackbelt.judo.meta.esm.structure.RelationFeatureReference ? "relation" : "attribute";
    }

    private static int print(PrintWriter out, PrintWriter err, String head, List<SchemaDescriber.Field> fields,
            List<String> ops, String field, boolean json) {
        String only = field == null || ALL.equals(field) ? null : field;
        if (only != null && fields.stream().noneMatch(f -> f.name().equals(only))) {
            err.println("error " + only + ": not a field");
            err.println("valid " + String.join(" \u00b7 ", fields.stream().map(SchemaDescriber.Field::name).toList()));
            return FlatMutation.EXIT_REJECTED;
        }
        if (json) {
            try {
                var map = SchemaDescriber.json(only == null ? fields
                    : fields.stream().filter(f -> f.name().equals(only)).toList(), ops);
                out.println(new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(map));
            } catch (Exception e) {
                err.println("error " + e.getMessage());
                return 1;
            }
            return FlatMutation.EXIT_OK;
        }
        SchemaDescriber.lines(head, fields, ops, only).forEach(out::println);
        return FlatMutation.EXIT_OK;
    }

    private static Function<EObject, String> fqn() {
        var esm = JudoModelServer.getInstance().getModelSchemaRegistry().get("esm").orElseThrow();
        return o -> esm.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
    }

    private static EObject resolve(String ref, PrintWriter err) {
        var esm = JudoModelServer.getInstance().getModelSchemaRegistry().get("esm").orElseThrow();
        try {
            if (FlatMutation.resolveType(ref) == null) {
                err.println("error '" + ref + "' does not resolve to an element");
                return null;
            }
        } catch (IllegalArgumentException ambiguous) {
            for (String line : ambiguous.getMessage().split("\n")) err.println(line.startsWith("valid") ? line : "error " + line);
            return null;
        }
        if (ref.startsWith("id:")) return esm.getResource().getEObject(ref.substring(3));
        return esm.resolve(ref).orElseGet(() -> esm.streamInstances(org.eclipse.emf.ecore.EcorePackage.Literals.EOBJECT)
            .filter(o -> o.eClass().getEStructuralFeature("name") != null
                && ref.equals(o.eGet(o.eClass().getEStructuralFeature("name"))))
            .findFirst().orElse(null));
    }

    static EClass esmClass(String name) {
        for (EPackage p : esmPackages()) {
            EClassifier c = p.getEClassifier(name);
            if (c instanceof EClass ec && !ec.isAbstract() && !ec.isInterface()) return ec;
        }
        return null;
    }

    private static List<String> concreteTypes() {
        return esmPackages().stream().flatMap(p -> p.getEClassifiers().stream())
            .filter(c -> c instanceof EClass ec && !ec.isAbstract() && !ec.isInterface())
            .filter(c -> EsmMutator.autoTypeFix((EClass) c).isEmpty())
            .map(EClassifier::getName).sorted().toList();
    }

    private static List<EPackage> esmPackages() {
        return hu.blackbelt.judo.meta.esm.namespace.NamespacePackage.eINSTANCE.getESuperPackage() == null
            ? List.of(
                hu.blackbelt.judo.meta.esm.namespace.NamespacePackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.type.TypePackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.structure.StructurePackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.operation.OperationPackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.accesspoint.AccesspointPackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.measure.MeasurePackage.eINSTANCE,
                hu.blackbelt.judo.meta.esm.ui.UiPackage.eINSTANCE)
            : hu.blackbelt.judo.meta.esm.namespace.NamespacePackage.eINSTANCE.getESuperPackage().getESubpackages();
    }
}
