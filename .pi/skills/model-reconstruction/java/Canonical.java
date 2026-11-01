package recon;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * xmi:id-independent canonical form of a model (reconstruction-test D3).
 * Key {@code <path>|<feature>}, value as text. Paths are built from the containment
 * tree: {@code /<containment>[<name>]}, same-name siblings {@code [<name>~k]},
 * unnamed {@code [#<index>]}, single-valued unnamed {@code /<containment>}.
 * References are the target's path; many-valued features keep their order;
 * {@code <path>|<containment>.order} records containment order.
 */
public final class Canonical {

    private Canonical() {
    }

    /** Canonical lines of {@code resource}, keyed and sorted by key. */
    public static TreeMap<String, String> of(Resource resource, Set<String> volatileFeatures) {
        Map<EObject, String> paths = paths(resource);
        TreeMap<String, String> out = new TreeMap<>();
        for (Map.Entry<EObject, String> e : paths.entrySet()) {
            EObject o = e.getKey();
            String path = e.getValue();
            out.put(path + "|@type", typeName(o.eClass()));
            for (EStructuralFeature f : o.eClass().getEAllStructuralFeatures()) {
                if (f.isDerived() || f.isTransient() || f.isVolatile() || isVolatile(o.eClass(), f, volatileFeatures)) {
                    continue;
                }
                if (f instanceof EReference r && r.isContainer()) continue;
                if (f instanceof EReference r && r.isContainment()) {
                    if (r.isMany() && !((Collection<?>) o.eGet(r)).isEmpty()) {
                        List<String> segs = new ArrayList<>();
                        for (Object c : (Collection<?>) o.eGet(r)) segs.add(lastSegment(paths.get((EObject) c)));
                        out.put(path + "|" + r.getName() + ".order", segs.toString());
                    }
                    continue;
                }
                if (!o.eIsSet(f)) continue;
                out.put(path + "|" + f.getName(), value(o, f, paths));
            }
        }
        return out;
    }

    /**
     * Default of every single-valued attribute of every element ({@code <path>|<feature>} → text):
     * the feature's EMF default, or "" when it has none. A value present on one side only and equal
     * to its default (or "") is serialization residue, not a model difference.
     */
    public static Map<String, String> defaults(Resource resource) {
        Map<String, String> out = new HashMap<>();
        paths(resource).forEach((o, path) -> {
            for (EAttribute a : o.eClass().getEAllAttributes()) {
                if (a.isMany() || a.isDerived() || a.isTransient()) continue;
                out.put(path + "|" + a.getName(), defaultValue(o, a));
            }
        });
        return out;
    }

    /**
     * Effective value of an unset attribute: its EMF default, or "" when it has none. A relation
     * table's unset representationComponent is computed from isNavigation (TabularReferenceFieldImpl
     * isTable/isButton): "button" for navigation, else "table".
     */
    public static String defaultValue(EObject o, EAttribute a) {
        if (a.getName().equals("representationComponent") && o.eClass().getName().equals("TabularReferenceField")) {
            try {
                Object nav = o.getClass().getMethod("isNavigation").invoke(o);
                return Boolean.TRUE.equals(nav) ? "button" : "table";
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "";
            }
        }
        Object d = a.getDefaultValue();
        return d == null ? "" : String.valueOf(d);
    }

    /** Canonical text: one {@code key=value} line per entry, sorted. */
    public static String text(Map<String, String> canonical) {
        StringBuilder sb = new StringBuilder();
        canonical.forEach((k, v) -> sb.append(k).append('=').append(v).append('\n'));
        return sb.toString();
    }

    /** {@code <EClass>.<feature>} entries of a volatile list; '#' comments and text after ' — ' ignored. */
    public static Set<String> parseVolatile(List<String> lines) {
        Set<String> out = new java.util.HashSet<>();
        for (String l : lines) {
            String t = l.strip();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int dash = t.indexOf(" \u2014 ");
            if (dash < 0) throw new IllegalArgumentException("volatile entry needs ' \u2014 <reason>': " + l);
            out.add(t.substring(0, dash).strip());
        }
        return out;
    }

    static String typeName(EClass c) {
        return c.getEPackage().getNsPrefix() + ":" + c.getName();
    }

    private static boolean isVolatile(EClass c, EStructuralFeature f, Set<String> volatileFeatures) {
        if (volatileFeatures.isEmpty()) return false;
        if (volatileFeatures.contains(c.getName() + "." + f.getName())) return true;
        for (EClass s : c.getEAllSuperTypes()) {
            if (volatileFeatures.contains(s.getName() + "." + f.getName())) return true;
        }
        return false;
    }

    private static String value(EObject o, EStructuralFeature f, Map<EObject, String> paths) {
        Object v = o.eGet(f);
        if (f instanceof EAttribute) {
            return f.isMany() ? new ArrayList<>((Collection<?>) v).toString() : String.valueOf(v);
        }
        if (f.isMany()) {
            List<String> targets = new ArrayList<>();
            for (Object t : (Collection<?>) v) targets.add(target((EObject) t, paths));
            return targets.toString();
        }
        return target((EObject) v, paths);
    }

    private static String target(EObject t, Map<EObject, String> paths) {
        if (t == null) return "null";
        String p = paths.get(t);
        return p != null ? p : EcoreUtil.getURI(t).toString();
    }

    /** Path of every element of the resource (root = "/"), in containment pre-order. */
    static Map<EObject, String> paths(Resource resource) {
        Map<EObject, String> paths = new LinkedHashMap<>();
        List<EObject> roots = resource.getContents();
        for (int i = 0; i < roots.size(); i++) {
            walk(roots.get(i), roots.size() == 1 ? "/" : "/#" + i, paths);
        }
        requireUnique(paths.values());
        return paths;
    }

    private static void walk(EObject o, String path, Map<EObject, String> paths) {
        paths.put(o, path);
        String base = path.equals("/") ? "" : path;
        for (EReference r : o.eClass().getEAllContainments()) {
            if (r.isDerived() || r.isTransient()) continue;
            if (r.isMany()) {
                List<?> children = (List<?>) o.eGet(r);
                Map<String, Integer> seen = new HashMap<>();
                for (int i = 0; i < children.size(); i++) {
                    EObject c = (EObject) children.get(i);
                    String name = nameOf(c);
                    String seg;
                    if (name == null) {
                        seg = r.getName() + "[#" + i + "]";
                    } else {
                        int k = seen.merge(name, 1, Integer::sum);
                        seg = r.getName() + "[" + name + (k > 1 ? "~" + k : "") + "]";
                    }
                    walk(c, base + "/" + seg, paths);
                }
            } else {
                EObject c = (EObject) o.eGet(r);
                if (c == null) continue;
                String name = nameOf(c);
                walk(c, base + "/" + r.getName() + (name == null ? "" : "[" + name + "]"), paths);
            }
        }
    }

    /** Guard: two elements must never share a path. */
    static void requireUnique(Collection<String> paths) {
        Set<String> seen = new java.util.HashSet<>();
        for (String p : paths) {
            if (!seen.add(p)) throw new IllegalStateException("canonical path collision: " + p);
        }
    }

    private static String lastSegment(String path) {
        return path == null ? "?" : path.substring(path.lastIndexOf('/') + 1);
    }

    /** Effective name (derived getters included); null when absent or not computable. */
    static String nameOf(EObject o) {
        EStructuralFeature f = o.eClass().getEStructuralFeature("name");
        if (!(f instanceof EAttribute)) return null;
        try {
            Object v = o.eGet(f);
            return v == null || v.toString().isEmpty() ? null : v.toString();
        } catch (RuntimeException e) {
            return null; // derived name over an unset binding
        }
    }
}
