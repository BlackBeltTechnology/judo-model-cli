package hu.blackbelt.judo.cli.util;

import hu.blackbelt.judo.meta.esm.accesspoint.ActorType;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import hu.blackbelt.judo.meta.esm.namespace.Namespace;
import hu.blackbelt.judo.meta.esm.operation.Operation;
import hu.blackbelt.judo.meta.esm.operation.Parameter;
import hu.blackbelt.judo.meta.esm.structure.DataFeature;
import hu.blackbelt.judo.meta.esm.structure.EntityType;
import hu.blackbelt.judo.meta.esm.structure.Generalization;
import hu.blackbelt.judo.meta.esm.structure.MemberType;
import hu.blackbelt.judo.meta.esm.structure.PrimitiveTypedElement;
import hu.blackbelt.judo.meta.esm.structure.RelationFeature;
import hu.blackbelt.judo.meta.esm.structure.RelationKind;
import hu.blackbelt.judo.meta.esm.structure.TransferObjectType;
import hu.blackbelt.judo.meta.esm.structure.TwoWayRelationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationMember;
import hu.blackbelt.judo.meta.esm.type.EnumerationType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.eclipse.emf.ecore.EObject;

/**
 * Draws ESM elements as Mermaid classDiagrams straight from the EMF model (spec mermaid-output,
 * "ESM class mapping"). Read-only. Used by {@code mermaid model} and {@code query esm ... --mermaid}.
 */
public final class EsmClassDiagram {

    /** Element kinds that become classes; {@code OPERATION} adds method rows. */
    public enum Kind { ENTITY, ENUM, TRANSFER, ACTOR, OPERATION }

    public enum Members { TYPES, NAMES, NONE }

    public enum Split { AGGREGATE, PACKAGE, NONE }

    public record Diagram(String title, String text, int classes, int edges) {}

    private final Function<EObject, String> fqn;

    public EsmClassDiagram(Function<EObject, String> fqn) {
        this.fqn = fqn;
    }

    // ------------------------------------------------------------------ selection

    /** Kind of a drawable element, or null when the element is not a class in the diagram. */
    public static Kind kindOf(EObject o) {
        if (o instanceof EntityType) return Kind.ENTITY;
        if (o instanceof TransferObjectType) return Kind.TRANSFER;
        if (o instanceof EnumerationType) return Kind.ENUM;
        if (o instanceof ActorType) return Kind.ACTOR;
        return null;
    }

    /** Drawable elements of the given kinds under {@code scope} (itself included), in model order. */
    public List<EObject> collect(EObject scope, Set<Kind> kinds) {
        List<EObject> out = new ArrayList<>();
        if (kinds.contains(kindOf(scope))) out.add(scope);
        if (scope instanceof Namespace) {
            scope.eAllContents().forEachRemaining(o -> {
                if (kinds.contains(kindOf(o))) out.add(o);
            });
        }
        return out;
    }

    /** {@code center} plus every drawable element (of {@code kinds}) up to {@code depth} links away, in and out. */
    public Set<EObject> neighbourhood(EObject root, EObject center, int depth, Set<Kind> kinds) {
        List<EObject> universe = collect(root, kinds);
        Map<EObject, Set<EObject>> adj = new HashMap<>();
        for (EObject o : universe) {
            for (EObject t : links(o)) {
                adj.computeIfAbsent(o, k -> new LinkedHashSet<>()).add(t);
                adj.computeIfAbsent(t, k -> new LinkedHashSet<>()).add(o);
            }
        }
        for (EObject t : links(center)) {
            adj.computeIfAbsent(center, k -> new LinkedHashSet<>()).add(t);
        }
        Set<EObject> allowed = new HashSet<>(universe);
        Set<EObject> seen = new LinkedHashSet<>(List.of(center));
        Deque<EObject> frontier = new ArrayDeque<>(List.of(center));
        for (int d = 0; d < depth; d++) {
            Deque<EObject> next = new ArrayDeque<>();
            for (EObject o : frontier) {
                for (EObject n : adj.getOrDefault(o, Set.of())) {
                    if (allowed.contains(n) && seen.add(n)) next.add(n);
                }
            }
            frontier = next;
        }
        return seen;
    }

    /** Outgoing links of a drawable element: relation and parameter targets, supertypes, mapping, principal. */
    private static List<EObject> links(EObject o) {
        List<EObject> out = new ArrayList<>();
        if (o instanceof TransferObjectType t) {
            for (RelationFeature r : t.getRelations()) if (r.getTarget() != null) out.add(r.getTarget());
            for (Generalization g : t.getGeneralizations()) if (g.getTarget() != null) out.add(g.getTarget());
            if (!(o instanceof EntityType) && t.getMapping() != null && t.getMapping().getTarget() != null) {
                out.add(t.getMapping().getTarget());
            }
        }
        if (o instanceof ActorType a && a.getPrincipal() != null) out.add(a.getPrincipal());
        return out;
    }

    // ------------------------------------------------------------------ splitting

    public List<Diagram> split(Collection<EObject> elements, Split split, Set<Kind> kinds, Members members) {
        Map<String, Set<EObject>> groups = new LinkedHashMap<>();
        switch (split) {
            case NONE -> groups.put("model", new LinkedHashSet<>(elements));
            case PACKAGE -> {
                for (EObject e : elements) {
                    EObject ns = e.eContainer();
                    while (ns != null && !(ns instanceof Namespace)) ns = ns.eContainer();
                    String title = ns == null ? "(root)" : fqn.apply(ns);
                    groups.computeIfAbsent(title, k -> new LinkedHashSet<>()).add(e);
                }
            }
            case AGGREGATE -> groups.putAll(aggregates(elements));
        }
        List<Diagram> out = new ArrayList<>();
        groups.forEach((title, set) -> {
            if (!set.isEmpty()) out.add(draw(title, set, kinds, members));
        });
        out.sort(Comparator.comparingInt(Diagram::classes).reversed().thenComparing(Diagram::title));
        return out;
    }

    private Map<String, Set<EObject>> aggregates(Collection<EObject> elements) {
        Set<EObject> entities = new LinkedHashSet<>();
        for (EObject e : elements) if (e instanceof EntityType) entities.add(e);
        Map<EObject, List<EObject>> children = new HashMap<>();
        Set<EObject> contained = new HashSet<>();
        for (EObject e : entities) {
            for (RelationFeature r : ((EntityType) e).getRelations()) {
                EObject t = r.getTarget();
                if (r.getRelationKind() == RelationKind.COMPOSITION && entities.contains(t) && t != e) {
                    children.computeIfAbsent(e, k -> new ArrayList<>()).add(t);
                    contained.add(t);
                }
            }
        }
        Map<String, Set<EObject>> groups = new LinkedHashMap<>();
        Map<EObject, String> groupOf = new HashMap<>();
        Set<EObject> standalone = new LinkedHashSet<>();
        for (EObject root : entities) {
            if (contained.contains(root)) continue;
            Set<EObject> tree = new LinkedHashSet<>();
            Deque<EObject> todo = new ArrayDeque<>(List.of(root));
            while (!todo.isEmpty()) {
                EObject x = todo.pop();
                if (tree.add(x)) todo.addAll(children.getOrDefault(x, List.of()));
            }
            if (tree.size() == 1) {
                standalone.add(root);
                groupOf.put(root, "standalone");
            } else {
                String title = uniqueTitle(groups, name(root));
                groups.put(title, tree);
                tree.forEach(x -> groupOf.put(x, title));
            }
        }
        // entities only reachable through a composition cycle have no root: keep them visible
        for (EObject e : entities) {
            if (!groupOf.containsKey(e)) {
                standalone.add(e);
                groupOf.put(e, "standalone");
            }
        }
        groups.put("standalone", standalone);
        Set<EObject> transfer = new LinkedHashSet<>();
        Set<EObject> actors = new LinkedHashSet<>();
        Set<EObject> enums = new LinkedHashSet<>();
        for (EObject e : elements) {
            if (e instanceof EntityType) continue;
            if (e instanceof TransferObjectType t) {
                EObject mapped = t.getMapping() == null ? null : t.getMapping().getTarget();
                String g = mapped == null ? null : groupOf.get(mapped);
                if (g != null) groups.get(g).add(e); else transfer.add(e);
            } else if (e instanceof ActorType) {
                actors.add(e);
            } else if (e instanceof EnumerationType) {
                enums.add(e);
            }
        }
        // enums appear where they are used; list the unused ones on their own
        Set<EObject> used = new HashSet<>();
        for (Set<EObject> g : groups.values()) for (EObject e : g) used.addAll(enumsUsedBy(e));
        transfer.forEach(t -> used.addAll(enumsUsedBy(t)));
        enums.removeAll(used);
        groups.put("transfer objects", transfer);
        groups.put("actors", actors);
        groups.put("enumerations", enums);
        return groups;
    }

    private static String uniqueTitle(Map<String, ?> taken, String base) {
        String t = base;
        for (int i = 2; taken.containsKey(t); i++) t = base + " (" + i + ")";
        return t;
    }

    private static List<EnumerationType> enumsUsedBy(EObject e) {
        List<EnumerationType> out = new ArrayList<>();
        if (e instanceof TransferObjectType t) {
            for (DataFeature a : t.getAttributes()) {
                if (a instanceof PrimitiveTypedElement p && p.getDataType() instanceof EnumerationType en) out.add(en);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ drawing

    /** One classDiagram for {@code only}, plus used enums and {@code <<external>>} stubs for outside targets. */
    public Diagram draw(String title, Collection<? extends EObject> only, Set<Kind> kinds, Members members) {
        Set<EObject> drawn = new LinkedHashSet<>(only);
        Set<EObject> enums = new LinkedHashSet<>();
        if (kinds.contains(Kind.ENUM)) {
            for (EObject e : drawn) enums.addAll(enumsUsedBy(e));
            enums.removeAll(drawn);
        }
        Set<EObject> visible = new LinkedHashSet<>(drawn);
        visible.addAll(enums);
        Set<EObject> externals = new LinkedHashSet<>();
        for (EObject e : drawn) for (EObject t : links(e)) if (!visible.contains(t)) externals.add(t);

        List<EObject> all = new ArrayList<>(visible);
        all.addAll(externals);
        Map<EObject, String> ids = ids(all);

        List<String> lines = new ArrayList<>();
        lines.add("classDiagram");
        Comparator<EObject> byName = Comparator.comparing(EsmClassDiagram::name).thenComparing(fqn);
        List<EObject> sorted = new ArrayList<>(drawn);
        sorted.sort(byName);
        for (EObject e : sorted) classBlock(lines, ids, e, kinds, members);
        List<EObject> enumList = new ArrayList<>(enums);
        enumList.sort(byName);
        for (EObject e : enumList) classBlock(lines, ids, e, kinds, members);
        List<EObject> extList = new ArrayList<>(externals);
        extList.sort(byName);
        for (EObject e : extList) {
            lines.add("  class " + head(ids, e) + " {");
            lines.add("    <<external>>");
            lines.add("  }");
        }
        Set<String> edges = new TreeSet<>();
        Set<EObject> doneTwoWay = new HashSet<>();
        for (EObject e : sorted) edges(e, ids, visible, enums, doneTwoWay, edges);
        lines.addAll(edges);
        return new Diagram(title, String.join("\n", lines) + "\n", all.size(), edges.size());
    }

    private void classBlock(List<String> lines, Map<EObject, String> ids, EObject e, Set<Kind> kinds, Members members) {
        lines.add("  class " + head(ids, e) + " {");
        lines.add("    <<" + stereotype(e) + ">>");
        if (e instanceof EnumerationType en) {
            if (members != Members.NONE) for (EnumerationMember m : en.getMembers()) lines.add("    " + m.getName());
        } else if (e instanceof TransferObjectType t && members != Members.NONE) {
            for (DataFeature a : t.getAttributes()) lines.add("    " + member(a, members));
            if (kinds.contains(Kind.OPERATION)) {
                for (Operation op : t.getOperations()) {
                    String in = paramType(op.getInput());
                    String outType = paramType(op.getOutput());
                    lines.add("    +" + op.getName() + "(" + in + ")" + (outType.isEmpty() ? "" : " " + outType));
                }
            }
        }
        lines.add("  }");
    }

    private static String paramType(Parameter p) {
        return p == null || p.getTarget() == null ? "" : name(p.getTarget());
    }

    private static String stereotype(EObject e) {
        if (e instanceof EntityType en) return en.isAbstract() ? "Abstract Entity" : "Entity";
        if (e instanceof TransferObjectType) return "Transfer";
        if (e instanceof EnumerationType) return "Enumeration";
        if (e instanceof ActorType) return "Actor";
        return e.eClass().getName();
    }

    private static String member(DataFeature a, Members members) {
        boolean derived = a instanceof hu.blackbelt.judo.meta.esm.structure.DataMember m
            && m.getMemberType() == MemberType.DERIVED;
        String n = (derived ? "/" : "") + a.getName();
        if (members == Members.NAMES) return "+" + n;
        String type = "?";
        boolean required = false;
        if (a instanceof PrimitiveTypedElement p) {
            if (p.getDataType() != null) type = p.getDataType().getName();
            required = p.isRequired();
        }
        return "+" + type + " " + n + (required ? " [1]" : "");
    }

    private void edges(EObject e, Map<EObject, String> ids, Set<EObject> visible, Set<EObject> enums,
                       Set<EObject> doneTwoWay, Set<String> out) {
        String from = ids.get(e);
        if (e instanceof TransferObjectType t) {
            for (RelationFeature r : t.getRelations()) {
                if (r.getTarget() == null || !ids.containsKey(r.getTarget())) continue;
                String to = ids.get(r.getTarget());
                String card = card(r.getLower(), r.getUpper());
                if (r instanceof TwoWayRelationMember tw && tw.getPartner() != null) {
                    if (doneTwoWay.contains(tw)) continue;
                    doneTwoWay.add(tw);
                    doneTwoWay.add(tw.getPartner());
                    TwoWayRelationMember p = tw.getPartner();
                    out.add("  " + from + " \"" + card(p.getLower(), p.getUpper()) + "\" -- \"" + card + "\" " + to
                        + " : " + r.getName() + " / " + p.getName());
                } else {
                    String arrow = r.getRelationKind() == RelationKind.COMPOSITION ? "*--"
                        : r.getRelationKind() == RelationKind.AGGREGATION ? "o--" : "-->";
                    out.add("  " + from + " " + arrow + " \"" + card + "\" " + to + " : " + r.getName());
                }
            }
            for (Generalization g : t.getGeneralizations()) {
                if (g.getTarget() != null && ids.containsKey(g.getTarget())) {
                    out.add("  " + ids.get(g.getTarget()) + " <|-- " + from);
                }
            }
            if (!(e instanceof EntityType) && t.getMapping() != null && ids.containsKey(t.getMapping().getTarget())) {
                out.add("  " + from + " ..> " + ids.get(t.getMapping().getTarget()) + " : maps");
            }
            for (DataFeature a : t.getAttributes()) {
                if (a instanceof PrimitiveTypedElement p && p.getDataType() instanceof EnumerationType en
                    && visible.contains(en)) {
                    out.add("  " + from + " ..> " + ids.get(en) + " : " + a.getName());
                }
            }
        }
        if (e instanceof ActorType a && a.getPrincipal() != null && ids.containsKey(a.getPrincipal())) {
            out.add("  " + from + " ..> " + ids.get(a.getPrincipal()) + " : principal");
        }
    }

    static String card(int lower, int upper) {
        if (lower == 1 && upper == 1) return "1";
        if (lower == 0 && upper == 1) return "0..1";
        if (lower == 0 && upper == -1) return "*";
        if (lower == 1 && upper == -1) return "1..*";
        return lower + ".." + (upper == -1 ? "*" : String.valueOf(upper));
    }

    /** Simple-name ids; FQN-derived ids (with a label) where two classes share a name. */
    private Map<EObject, String> ids(Collection<EObject> all) {
        Map<String, Integer> count = new HashMap<>();
        for (EObject e : all) count.merge(name(e), 1, Integer::sum);
        Map<EObject, String> ids = new HashMap<>();
        for (EObject e : all) {
            ids.put(e, count.get(name(e)) > 1 ? sanitize(fqn.apply(e).replace("::", "_")) : sanitize(name(e)));
        }
        return ids;
    }

    private static String head(Map<EObject, String> ids, EObject e) {
        String id = ids.get(e);
        return id.equals(sanitize(name(e))) ? id : id + "[\"" + name(e) + "\"]";
    }

    static String sanitize(String s) {
        return s.replaceAll("[^A-Za-z0-9_]", "_");
    }

    static String name(EObject e) {
        return e instanceof NamedElement n && n.getName() != null ? n.getName() : e.eClass().getName();
    }
}
