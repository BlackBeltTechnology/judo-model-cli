package recon;

import hu.blackbelt.judo.cli.mutation.EsmFieldNames;
import hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils.CreationRoute;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Plans the CLI commands that turn {@code current} into {@code reference} (one wave).
 * usage: PlanMain <reference> <current> [--scope prefix]...
 * Output: one JSON object per line {"kind","path","args":[...]} (args without -m), then a summary line.
 * Kinds: create, connector, place, fill, update, move, delete, skip (route that the CLI cannot take).
 */
public final class PlanMain {

    private PlanMain() {
    }

    public static void main(String[] args) throws Exception {
        Resource ref = Load.load(Path.of(args[0]));
        Resource cur = Load.load(Path.of(args[1]));
        List<String> scopes = new ArrayList<>();
        for (int i = 2; i < args.length; i++) if (args[i].equals("--scope")) scopes.add(args[++i]);
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        new PlanMain().plan(ref, cur, scopes, out);
    }

    private Map<EObject, String> refPaths;
    private Map<String, EObject> refByPath;
    private Map<EObject, String> curPaths;
    private Map<String, EObject> curByPath;
    private final Map<EObject, String> refFqn = new HashMap<>();
    private final Map<EObject, String> curFqn = new HashMap<>();
    private final Set<String> planned = new HashSet<>();
    private PrintStream out;
    private final Map<String, Integer> counts = new LinkedHashMap<>();

    void plan(Resource ref, Resource cur, List<String> scopes, PrintStream out) {
        this.out = out;
        refPaths = Canonical.paths(ref);
        curPaths = Canonical.paths(cur);
        refByPath = invert(refPaths);
        curByPath = invert(curPaths);
        fqns(ref, refPaths, refFqn);
        fqns(cur, curPaths, curFqn);

        renames(scopes);
        // 1. creates (pre-order: parents first), 2. field diffs, 3. order, 4. deletes
        // connectors first (a TO's mapping decides which member types are valid), then the rest
        for (Map.Entry<EObject, String> e : refPaths.entrySet()) {
            if (!inScope(e.getValue(), scopes) || curByPath.containsKey(e.getValue())) continue;
            if (isConnector(e.getKey())) create(e.getKey(), e.getValue());
        }
        for (Map.Entry<EObject, String> e : refPaths.entrySet()) {
            if (!inScope(e.getValue(), scopes) || curByPath.containsKey(e.getValue()) || planned.contains(e.getValue())) continue;
            if (!isConnector(e.getKey())) create(e.getKey(), e.getValue());
        }
        for (Map.Entry<EObject, String> e : refPaths.entrySet()) {
            EObject c = curByPath.get(e.getValue());
            if (c != null && !planned.contains(e.getValue()) && inScope(e.getValue(), scopes)) fields(e.getKey(), c, e.getValue());
        }
        for (Map.Entry<EObject, String> e : refPaths.entrySet()) {
            EObject c = curByPath.get(e.getValue());
            if (c != null && !planned.contains(e.getValue()) && inScope(e.getValue(), scopes)) order(e.getKey(), c, e.getValue());
        }
        for (Map.Entry<EObject, String> e : curPaths.entrySet()) {
            String p = e.getValue();
            if (refByPath.containsKey(p) || renamedFrom.contains(p) || !inScope(p, scopes)) continue;
            String parent = parentPath(p);
            if (parent != null && refByPath.containsKey(parent)) {
                // a same-name duplicate is referenced only by duplicates of its widgets: take them along
                emit("delete", p, p.contains("~") ? List.of("delete", curFqn(e.getKey()), "--cascade") : List.of("delete", curFqn(e.getKey())));
            }
        }
        out.println("{\"summary\":" + json(counts.toString()) + "}");
    }

    // ---- renames ------------------------------------------------------------------------

    /** A missing reference element and an extra rebuilt one of the same type in the same slot: rename. */
    private void renames(List<String> scopes) {
        Map<String, List<EObject>> missing = new LinkedHashMap<>(), extra = new LinkedHashMap<>();
        for (Map.Entry<EObject, String> e : refPaths.entrySet()) {
            String p = e.getValue();
            if (curByPath.containsKey(p) || !inScope(p, scopes) || parentPath(p) == null || !curByPath.containsKey(parentPath(p))) continue;
            if (Canonical.nameOf(e.getKey()) == null) continue;
            missing.computeIfAbsent(slot(p, e.getKey()) + "|" + shown(e.getKey(), refPaths), k -> new ArrayList<>()).add(e.getKey());
        }
        for (Map.Entry<EObject, String> e : curPaths.entrySet()) {
            String p = e.getValue();
            if (refByPath.containsKey(p) || !inScope(p, scopes) || parentPath(p) == null || !refByPath.containsKey(parentPath(p))) continue;
            if (Canonical.nameOf(e.getKey()) == null) continue;
            extra.computeIfAbsent(slot(p, e.getKey()) + "|" + shown(e.getKey(), curPaths), k -> new ArrayList<>()).add(e.getKey());
        }
        missing.forEach((slot, ms) -> {
            List<EObject> xs = extra.get(slot);
            if (xs == null || xs.size() != 1 || ms.size() != 1) return;
            EObject r = ms.get(0), c = xs.get(0);
            if (!(r.eClass().getEStructuralFeature("name") instanceof EAttribute na) || na.isDerived()) return;
            String newPath = refPaths.get(r);
            emit("rename", newPath, List.of("update", curFqn(c), "--set", "name=" + Canonical.nameOf(r)));
            // treat as existing from now on: fields are compared next wave
            planned.add(newPath);
            curByPath.put(newPath, c);
            renamedFrom.add(curPaths.get(c));
        });
    }

    private final Set<String> renamedFrom = new HashSet<>();

    /** Path (or name) of the feature a widget shows; "" for other elements. */
    private static String shown(EObject o, Map<EObject, String> paths) {
        for (String n : List.of("dataFeature", "relationFeature", "operation", "access")) {
            EStructuralFeature f = o.eClass().getEStructuralFeature(n);
            if (f == null || !o.eIsSet(f)) continue;
            Object v = o.eGet(f);
            if (v instanceof EObject t) {
                String tp = String.valueOf(paths.get(t));
                return tp.endsWith("/inherited") ? tp.substring(0, tp.length() - "/inherited".length()) : tp;
            }
            return String.valueOf(v);
        }
        return "";
    }

    private static String slot(String path, EObject o) {
        String parent = parentPath(path);
        String last = path.substring(path.lastIndexOf('/') + 1);
        int b = last.indexOf('[');
        return parent + "|" + (b < 0 ? last : last.substring(0, b)) + "|" + o.eClass().getName();
    }

    // ---- creates ------------------------------------------------------------------------

    /** CLI field that makes a connector element: operation parameters by slot (input/output/faults), else the route's feature. */
    private static String connectorField(EObject o, CreationRoute r) {
        String slot = o.eContainmentFeature().getName();
        if (Set.of("input", "output", "faults").contains(slot)) return slot;
        return EsmFieldNames.toCli(r.feature().orElse("?"));
    }

    private static boolean isConnector(EObject o) {
        return EsmUtils.getCreationRoute(o.eClass()).map(r -> r.kind() == CreationRoute.Kind.CONNECTOR).orElse(false);
    }

    private void create(EObject o, String path) {
        String parentPath = parentPath(path);
        if (parentPath == null || !(curByPath.containsKey(parentPath) || planned.contains(parentPath))) return;
        EObject parent = o.eContainer();
        String parentFqn = refFqn.get(parent);
        Optional<CreationRoute> route = EsmUtils.getCreationRoute(o.eClass());
        String type = o.eClass().getName();
        if (route.isEmpty() || route.get().kind() == CreationRoute.Kind.DEDICATED) {
            if ("MenuItemAccess".equals(type)) {
                // only made with its Access: if the Access exists without it, make the Access again
                EObject access = o.eGet(o.eClass().getEStructuralFeature("access")) instanceof EObject acc ? acc : null;
                String ap = access == null ? null : refPaths.get(access);
                if (ap != null && curByPath.containsKey(ap) && !planned.contains(ap)) {
                    planned.add(ap);
                    emit("recreate", ap, List.of("delete", curFqn(curByPath.get(ap)), "--cascade"));
                } else {
                    emit("skip", path, List.of("auto", type, "created with its Access"));
                }
                return;
            }
            List<String> a = new ArrayList<>(List.of("create", "-t", type, "--ns", parentFqn));
            String name = Canonical.nameOf(o);
            if (name != null && o.eClass().getEStructuralFeature("name") instanceof EAttribute na && !na.isDerived()) {
                a.add("-n"); a.add(name);
            }
            boolean twoWay = "TwoWayRelationMember".equals(type);
            if (o instanceof hu.blackbelt.judo.meta.esm.operation.Operation op && !operationReady(op)) {
                return; // Designer order: parameter types and the base operation first (parameters lock once bound)
            }
            for (EStructuralFeature f : settable(o)) {
                if (twoWay && f.getName().equals("partner")) continue; // createTwoWayRelation makes the partner end
                if (o.eGet(f) == o) continue; // self-binding of an entity member: the API sets it on create
                if (f instanceof EReference fr && isMandatoryOnCreate(fr) && valueForCommand(o, f, true).isEmpty()) {
                    return; // its target is not built yet: next wave
                }
            }
            for (EStructuralFeature f : settable(o)) {
                if (f.getName().equals("name")) continue;
                if (o.eGet(f) == o) continue; // self-binding: set by the API on create
                if (twoWay && f.getName().equals("partner")) continue;
                if (f instanceof EAttribute && "".equals(o.eGet(f))) continue; // empty strings: set by the update wave
                if (f instanceof EAttribute && isLeftover(o, f)) continue;      // kept from an earlier state: update wave (enabler round trip)
                Optional<String> v = valueForCommand(o, f, true);
                v.ifPresent(s -> { a.add("--set"); a.add(EsmFieldNames.toCli(f.getName()) + "=" + s); });
            }
            // connector children (mapping, generalizations) go into the create itself
            Map<String, List<String>> connectors = new LinkedHashMap<>();
            List<String> connectorPaths = new ArrayList<>();
            for (EObject child : o.eContents()) {
                Optional<CreationRoute> cr = EsmUtils.getCreationRoute(child.eClass());
                if (cr.isEmpty() || cr.get().kind() != CreationRoute.Kind.CONNECTOR) continue;
                EObject target = connectorTarget(child);
                if (target == null || !available(target)) continue;
                connectors.computeIfAbsent(connectorField(child, cr.get()), k -> new ArrayList<>()).add(refFqn.get(target));
                connectorPaths.add(refPaths.get(child));
            }
            connectors.forEach((field, targets) -> { a.add("--set"); a.add(field + "=" + String.join(",", targets)); });
            planned.add(path);
            planned.addAll(connectorPaths);
            if (twoWay && o.eGet(o.eClass().getEStructuralFeature("partner")) instanceof EObject partner && refPaths.get(partner) != null
                && !curByPath.containsKey(refPaths.get(partner))) {
                planned.add(refPaths.get(partner)); // made with this end (default name; renamed next wave)
            }
            emit("create", path, a);
            return;
        }
        CreationRoute r = route.get();
        // the parent's creator may make this element itself: wait until the parent exists
        if (!curByPath.containsKey(parentPath)) return;
        switch (r.kind()) {
            case CONNECTOR -> {
                String field = connectorField(o, r);
                EObject target = connectorTarget(o);
                if (target == null || !available(target)) return; // target not built yet
                boolean many = o.eContainmentFeature().isMany();
                planned.add(path);
                emit("connector", path, List.of("update", parentFqn, many ? "--add" : "--set", field + "=" + refFqn.get(target)));
            }
            case PLACEMENT -> {
                if (!o.eContainmentFeature().isMany()) return; // e.g. a TableOperation's operationForm: made with its owner
                for (EReference ref : o.eClass().getEAllReferences()) {
                    if (ref.isContainment() || ref.isContainer() || ref.isDerived() || ref.isMany() || !o.eIsSet(ref)) continue;
                    if (o.eGet(ref) instanceof EObject t && refPaths.containsKey(t) && !available(t)) return; // feature not built yet
                }
                String feature = placedFeature(o);
                List<String> a = new ArrayList<>(List.of("update", parentFqn, "--add", "feature", "--feature", feature == null ? "?" : feature));
                String role = roleFor(o, r);
                if (role != null) { a.add("--as"); a.add(role); }
                planned.add(path);
                emit("place", path, a);
            }
            case PAGE_FILL -> {
                String page = switch (type) { case "TransferObjectView" -> "view"; case "TransferObjectForm" -> "form"; default -> "table"; };
                planned.add(path);
                emit("fill", path, List.of("fill", parentFqn, "--pages", page));
            }
            default -> emit("skip", path, List.of("route", r.kind().name(), type));
        }
    }

    /** References a create cannot go without (the CLI asks for them): required ones and relation/access targets, types. */
    private static boolean isMandatoryOnCreate(EReference r) {
        return r.getLowerBound() > 0 || Set.of("target", "dataType", "inputType", "outputType", "binding").contains(r.getName());
    }

    /** Name of the feature a widget shows: its dataFeature / relationFeature / operation target (inherited → member). */
    private String placedFeature(EObject o) {
        for (String n : List.of("dataFeature", "relationFeature", "operation", "feature")) {
            EStructuralFeature f = o.eClass().getEStructuralFeature(n);
            if (f == null || !o.eIsSet(f)) continue;
            Object v = o.eGet(f);
            if (v instanceof String str) return str;
            if (v instanceof EObject t) {
                EObject member = t.eClass().getName().startsWith("Inherited") ? t.eContainer() : t;
                return Canonical.nameOf(member);
            }
        }
        return Canonical.nameOf(o);
    }

    /** Placement role from the containment slot the widget sits in. */
    private static String roleFor(EObject o, CreationRoute r) {
        String slot = o.eContainmentFeature().getName();
        return switch (slot) {
            case "rowOperations" -> "rowAction";
            case "tableOperations" -> Boolean.TRUE.equals(o.eGet(o.eClass().getEStructuralFeature("isBulk"))) ? "bulkAction" : "tableAction";
            case "bulkOperations" -> "bulkAction";
            case "filters" -> "filter";
            case "columns" -> o.eClass().getName().equals("DataColumn") ? "column" : "relationColumn";
            default -> null; // the CLI picks the container's single role (field / action)
        };
    }

    private EObject connectorTarget(EObject o) {
        for (String n : List.of("target", "entityType")) {
            if (o.eClass().getEStructuralFeature(n) instanceof EReference r && !r.isMany() && o.eGet(r) instanceof EObject t) return t;
        }
        for (EReference r : o.eClass().getEAllReferences()) {
            if (!r.isContainment() && !r.isContainer() && !r.isMany() && !r.isDerived() && o.eGet(r) instanceof EObject t) return t;
        }
        return null;
    }

    /**
     * An operation is created together with its parameters: once it is bound (MAPPED) or overrides / is
     * bound by another operation, its parameter types are locked (EsmCandidates.isParameterLocked), and
     * a separate connector later is refused. So wait until every parameter type exists, and until the
     * base operation (bound entity operation, same-name supertype operation) is created.
     */
    private boolean operationReady(hu.blackbelt.judo.meta.esm.operation.Operation op) {
        for (EObject child : op.eContents()) {
            if (isConnector(child)) {
                EObject target = connectorTarget(child);
                if (target != null && !available(target)) return false;
            }
        }
        if (!(op.eContainer() instanceof hu.blackbelt.judo.meta.esm.structure.Class owner)) return true;
        List<hu.blackbelt.judo.meta.esm.structure.Class> bases = new ArrayList<>();
        owner.getGeneralizations().forEach(g -> { if (g.getTarget() != null) bases.add(g.getTarget()); });
        if (op.getOperationType() == hu.blackbelt.judo.meta.esm.operation.OperationType.MAPPED
            && owner instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to && to.isMapped()
            && to.getMapping().getTarget() != null) {
            bases.add(to.getMapping().getTarget());
        }
        for (hu.blackbelt.judo.meta.esm.structure.Class base : bases) {
            if (!(base instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType baseTo)) continue;
            for (hu.blackbelt.judo.meta.esm.operation.Operation b : baseTo.getOperations()) {
                if (b != op && Objects.equals(b.getName(), op.getName())
                    && b.getOperationType() != hu.blackbelt.judo.meta.esm.operation.OperationType.STATIC
                    && refPaths.containsKey(b) && !available(b)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean available(EObject refTarget) {
        String p = refPaths.get(refTarget);
        return p != null && (curByPath.containsKey(p) || planned.contains(p));
    }

    // ---- fields -------------------------------------------------------------------------

    private void fields(EObject r, EObject c, String path) {
        if (!r.eClass().equals(c.eClass())) {
            emit("skip", path, List.of("type", Canonical.typeName(r.eClass()), "rebuilt " + Canonical.typeName(c.eClass())));
            return;
        }
        List<String> a = new ArrayList<>(List.of("update", curFqn(c)));
        int n = 0;
        List<EStructuralFeature> order = new ArrayList<>(allFields(r));
        order.sort(java.util.Comparator.comparing(f -> !f.getName().equals("binding")));
        for (EStructuralFeature f : order) {
            boolean rs = r.eIsSet(f), cs = c.eIsSet(f);
            if (!rs && !cs) continue;
            String rv = rs ? text(r, f, refPaths) : null, cv = cs ? text(c, f, curPaths) : null;
            if (Objects.equals(rv, cv)) continue;
            String def = f instanceof EAttribute fa && !fa.isMany() ? Canonical.defaultValue(r, fa) : null;
            // one side unset, the other its default or "": equivalent, nothing to do
            if (def != null && (!rs && (cv.equals(def) || cv.isEmpty()) || !cs && (rv.equals(def) || rv.isEmpty()))) continue;
            if (!rs) {
                if (def != null && !def.isEmpty()) { a.add("--set"); a.add(EsmFieldNames.toCli(f.getName()) + "=" + def); }
                else { a.add("--unset"); a.add(EsmFieldNames.toCli(f.getName())); }
                n++;
                continue;
            }
            if (f instanceof EReference && r.eGet(f) instanceof EObject t && t.eClass().getName().startsWith("Inherited")
                && Set.of("dataFeature", "relationFeature").contains(f.getName())) {
                // a widget bound to the inherited reference (older Designer); the API offers members only
                emit("skip", path + "|" + f.getName(), List.of("not-expressible", "widget bound to an inherited reference", String.valueOf(refPaths.get(t))));
                continue;
            }
            Optional<String> v = valueForCommand(r, f, false);
            if (v.isEmpty()) continue;
            boolean refMapped = r.eClass().getEStructuralFeature("memberType") instanceof EAttribute mt && "MAPPED".equals(String.valueOf(r.eGet(mt)));
            if (f.getName().equals("binding") && !cs && refMapped && isLeftover(c, f)) {
                // a mapped member's binding is only set by its creator: make it again with the binding
                emit("recreate", path, List.of("delete", curFqn(c), "--cascade"));
                return;
            }
            if (isLeftover(r, f)) {
                // a value the reference kept from an earlier state: switch the enabler on, set it, switch back
                String[] en = ENABLERS.get(f.getName());
                if (en == null || !en[2].equals("*") && !r.eClass().getName().equals(en[2])) {
                    emit("skip", path + "|" + f.getName(), List.of("not-expressible", "value kept from an earlier state; no same-element enabler", f.getName()));
                    continue;
                }
                EStructuralFeature ef = r.eClass().getEStructuralFeature(en[0]);
                String back = ef instanceof EAttribute ea ? (r.eIsSet(ea) ? String.valueOf(r.eGet(ea)) : Canonical.defaultValue(r, ea)) : null;
                if (back == null || back.isEmpty()) {
                    emit("skip", path + "|" + f.getName(), List.of("not-expressible", "enabler without a value to return to", en[0]));
                    continue;
                }
                leftovers.add(List.of("update", curFqn(c), "--set", en[0] + "=" + en[1], "--set", EsmFieldNames.toCli(f.getName()) + "=" + v.get()));
                leftovers.add(List.of("update", curFqn(c), "--set", en[0] + "=" + back));
                continue;
            }
            a.add("--set"); a.add(EsmFieldNames.toCli(f.getName()) + "=" + v.get()); n++;
        }
        if (n > 0) emit("update", path, a);
        for (List<String> l : leftovers) emit("leftover", path, l);
        leftovers.clear();
    }

    private final List<List<String>> leftovers = new ArrayList<>();

    /** field → {enabler field, enabling value, owner EClass or "*"}: same-element switches that make a field editable. */
    private static final Map<String, String[]> ENABLERS = Map.ofEntries(
        Map.entry("binding", new String[] { "memberType", "MAPPED", "*" }),
        Map.entry("confirmationMessage", new String[] { "confirmationType", "MANDATORY", "OperationForm" }),
        Map.entry("dialogSize", new String[] { "openInDialog", "true", "*" }),
        Map.entry("buttonStyle", new String[] { "representationComponent", "button", "TabularReferenceField" }),
        Map.entry("textPrimaryColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("textSecondaryColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("primaryColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("secondaryColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("subtitleColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("backgroundColor", new String[] { "kind", "HUMAN", "ActorType" }),
        Map.entry("paperBackgroundColor", new String[] { "kind", "HUMAN", "ActorType" }));

    /** The reference holds a value the API would not let it set in its current state. */
    private static boolean isLeftover(EObject r, EStructuralFeature f) {
        try {
            return !EsmUtils.isFeatureApplicable(r, f.getName()) || !EsmUtils.isFeatureEditable(r, f.getName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- order --------------------------------------------------------------------------

    private void order(EObject r, EObject c, String path) {
        for (EReference ref : r.eClass().getEAllContainments()) {
            if (!ref.isMany() || ref.isDerived() || ref.isTransient()) continue;
            List<String> want = new ArrayList<>(), have = new ArrayList<>();
            for (Object x : (Collection<?>) r.eGet(ref)) want.add(refPaths.get((EObject) x));
            for (Object x : (Collection<?>) c.eGet(ref)) have.add(curPaths.get((EObject) x));
            List<String> haveCommon = have.stream().filter(want::contains).toList();
            List<String> wantCommon = want.stream().filter(have::contains).toList();
            if (haveCommon.equals(wantCommon)) continue;
            // simulate the list; move only elements out of place, after their reference predecessor
            List<String> sim = new ArrayList<>(haveCommon);
            for (int i = 0; i < wantCommon.size(); i++) {
                String p = wantCommon.get(i);
                if (sim.get(i).equals(p)) continue;
                String fq = curFqn(curByPath.get(p));
                if (i == 0) emit("move", p, List.of("move", fq, "--before", curFqn(curByPath.get(sim.get(0)))));
                else emit("move", p, List.of("move", fq, "--after", curFqn(curByPath.get(wantCommon.get(i - 1)))));
                sim.remove(p);
                sim.add(i, p);
            }
        }
    }

    // ---- values -------------------------------------------------------------------------

    private static List<EStructuralFeature> allFields(EObject o) {
        List<EStructuralFeature> fs = new ArrayList<>();
        for (EStructuralFeature f : o.eClass().getEAllStructuralFeatures()) {
            if (f.isDerived() || f.isTransient() || f.isVolatile()) continue;
            if (f instanceof EReference r && (r.isContainer() || r.isContainment())) continue;
            fs.add(f);
        }
        return fs;
    }

    private static List<EStructuralFeature> settable(EObject o) {
        return allFields(o).stream().filter(o::eIsSet).toList();
    }

    private String text(EObject o, EStructuralFeature f, Map<EObject, String> paths) {
        Object v = o.eGet(f);
        if (f instanceof EAttribute) return f.isMany() ? new ArrayList<>((Collection<?>) v).toString() : String.valueOf(v);
        if (f.isMany()) {
            List<String> t = new ArrayList<>();
            for (Object x : (Collection<?>) v) t.add(String.valueOf(paths.get((EObject) x)));
            return t.toString();
        }
        return v == null ? "null" : String.valueOf(paths.get((EObject) v));
    }

    /** Value as the CLI takes it; references as FQNs. On create, references to unbuilt targets are left out. */
    private Optional<String> valueForCommand(EObject o, EStructuralFeature f, boolean onCreate) {
        Object v = o.eGet(f);
        if (f instanceof EAttribute) {
            if (f.isMany()) return Optional.of(String.join(",", ((Collection<?>) v).stream().map(String::valueOf).toList()));
            String s = String.valueOf(v);
            return Optional.of(s.isEmpty() ? "\"\"" : s);
        }
        List<EObject> targets = new ArrayList<>();
        if (f.isMany()) for (Object x : (Collection<?>) v) targets.add((EObject) x);
        else if (v != null) targets.add((EObject) v);
        List<String> fq = new ArrayList<>();
        for (EObject t : targets) {
            if (onCreate && !available(t)) return Optional.empty();
            String q = refFqn.get(t);
            if (q == null) return Optional.empty();
            fq.add(q);
        }
        return Optional.of(String.join(",", fq));
    }

    // ---- helpers ------------------------------------------------------------------------

    /** FQN of a rebuilt element; same-name duplicates ({@code [name~k]}) by xmi:id, since their FQN is ambiguous. */
    private String curFqn(EObject c) {
        String p = curPaths.get(c);
        if (p != null && p.contains("~") || curFqn.get(c) == null) {
            String id = c.eResource() instanceof org.eclipse.emf.ecore.xmi.XMLResource x ? x.getID(c) : null;
            if (id != null) return "id:" + id;
        }
        String q = curFqn.get(c);
        return q != null ? q : "?" + p;
    }

    private static void fqns(Resource res, Map<EObject, String> paths, Map<EObject, String> out) {
        EsmFqnResolverImpl.invalidateCurrentCache();
        EsmFqnResolverImpl r = new EsmFqnResolverImpl();
        r.bind(res.getResourceSet());
        for (EObject o : paths.keySet()) r.getFqn(o).ifPresent(q -> out.put(o, q));
        r.unbind();
        EsmFqnResolverImpl.invalidateCurrentCache();
    }

    private static Map<String, EObject> invert(Map<EObject, String> m) {
        Map<String, EObject> r = new HashMap<>();
        m.forEach((k, v) -> r.put(v, k));
        return r;
    }

    private static String parentPath(String p) {
        if (p.equals("/")) return null;
        int i = p.lastIndexOf('/');
        return i <= 0 ? "/" : p.substring(0, i);
    }

    private static boolean inScope(String p, List<String> scopes) {
        if (scopes.isEmpty()) return true;
        for (String s : scopes) if (p.startsWith(s) || s.startsWith(p + "/") || s.equals(p)) return true;
        return false;
    }

    private void emit(String kind, String path, List<String> args) {
        counts.merge(kind, 1, Integer::sum);
        StringBuilder sb = new StringBuilder("{\"kind\":").append(json(kind)).append(",\"path\":").append(json(path)).append(",\"args\":[");
        for (int i = 0; i < args.size(); i++) sb.append(i > 0 ? "," : "").append(json(args.get(i)));
        out.println(sb.append("]}"));
    }

    private static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch)); else b.append(ch); }
            }
        }
        return b.append('"').toString();
    }
}
