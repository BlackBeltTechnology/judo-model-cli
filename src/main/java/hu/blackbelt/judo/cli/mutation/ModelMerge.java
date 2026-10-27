package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare.MergeConflict;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.eclipse.emf.common.util.Enumerator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Three-way merge of a model copy ({@code theirs}) into the loaded model ({@code mine}) against
 * a common {@code base} (model-merge spec, DECISIONS [53]). Runs as ONE editing step
 * {@code merge <theirs>}; {@code EsmModelCompare.merge} does the matching (by xmi:id) and the
 * merging. This class only classifies the result and renders CLI fix commands. No git.
 */
public final class ModelMerge {

    /** Command inputs as the user typed them (used verbatim in the fix commands). */
    public record Options(String theirsArg, String baseArg, boolean preferTheirs, Set<String> take, boolean dryRun) {
        public Options {
            take = Set.copyOf(take);
        }

        public static Options of(String theirsArg, String baseArg) {
            return new Options(theirsArg, baseArg, false, Set.of(), false);
        }

        public Options preferTheirs(boolean value) {
            return new Options(theirsArg, baseArg, value, take, dryRun);
        }

        public Options take(Set<String> keys) {
            return new Options(theirsArg, baseArg, preferTheirs, keys, dryRun);
        }

        public Options dryRun(boolean value) {
            return new Options(theirsArg, baseArg, preferTheirs, take, value);
        }

        String takeCommand(String key) {
            return "merge " + arg(theirsArg) + " --base " + arg(baseArg) + " --take " + key;
        }
    }

    /**
     * One conflict. {@code key} is stable across runs ({@code <xmi:id>[.<feature>]},
     * {@code add:<xmi:id>}, {@code validation:<n>}) and is what {@code --take} accepts.
     */
    public record Conflict(
        String key,
        String kind,
        String fqn,
        String feature,
        String base,
        String mine,
        String theirs,
        List<String> fixKeepMine,
        List<String> fixTakeTheirs,
        boolean resolvedTheirs
    ) {
    }

    /** Step result (created/changed/removed), merged change count and every conflict. */
    public record Report(MutationResult result, int merged, List<Conflict> conflicts) {
        /** Conflicts still open (mine kept). */
        public int open() {
            return (int) conflicts.stream().filter(c -> !c.resolvedTheirs()).count();
        }
    }

    static final String ABSENT = "absent";
    static final String NOTHING = "nothing to do";

    private ModelMerge() {}

    /**
     * @param validator quick ESM validation findings of the current in-memory state; findings
     *                  new after the merge are reported as {@code validation} conflicts
     */
    public static Report run(EsmTransaction tx, Resource base, Resource theirs, Options options,
                             Function<EObject, String> fqn, Supplier<List<String>> validator) {
        Resource mine = tx.model().getResource();
        Set<String> baseIds = ids(base);
        List<String> findingsBefore = validator.get();
        int[] merged = new int[1];
        List<Conflict> conflicts = new ArrayList<>();

        EsmTransaction.Outcome<Void> outcome = tx.run("merge " + options.theirsArg(), options.dryRun(), () -> {
            EsmModelCompare.MergeResult result = EsmModelCompare.merge(base, mine, theirs,
                c -> options.preferTheirs() || options.take().contains(key(c)) || ownerKey(c) != null && options.take().contains(ownerKey(c)));
            merged[0] = result.mergedChangeCount();
            EsmFqnResolverImpl.invalidateCurrentCache();
            Set<String> keys = new HashSet<>();
            result.details().forEach(c -> keys.add(key(c)));
            for (MergeConflict c : result.details()) {
                if (ownerKey(c) != null && keys.contains(ownerKey(c))) continue; // folded into the TO rename
                conflicts.add(describe(c, options, fqn));
            }
            conflicts.addAll(addAdd(mine, theirs, baseIds, options, fqn));
            conflicts.addAll(validation(findingsBefore, validator.get()));
            return null;
        });
        if (outcome.failed()) {
            throw outcome.failure();
        }
        MutationResult result = outcome.result();
        if (!options.dryRun() && result.isEmpty() && merged[0] == 0 && tx.session().canUndo()) {
            tx.session().undo(); // nothing merged: no unsaved step
        }
        EsmFqnResolverImpl.invalidateCurrentCache();
        return new Report(result, merged[0], List.copyOf(conflicts));
    }

    // --- EMF Compare conflicts ------------------------------------------------------------

    static String key(MergeConflict c) {
        String id = id(shown(c));
        return c.feature() == null ? id : id + "." + c.feature();
    }

    /**
     * Key of the owning transfer object's name conflict for a page name/label conflict (view, form or
     * table of a TO), else null. The Designer derives page names and labels from the TO name
     * (fixTransferUi on rename), so such a page conflict that follows a TO-name conflict is not reported separately
     * and is taken together with it.
     */
    static String ownerKey(MergeConflict c) {
        EObject page = shown(c);
        if (!("name".equals(c.feature()) || "label".equals(c.feature())) || page == null
            || !(page.eContainer() instanceof hu.blackbelt.judo.meta.esm.structure.TransferObjectType to)) {
            return null;
        }
        boolean isPage = to.getView() == page || to.getForm() == page || to.getTable() == page;
        return isPage ? id(to) + ".name" : null;
    }

    private static Conflict describe(MergeConflict c, Options options, Function<EObject, String> fqn) {
        String key = key(c);
        String take = options.takeCommand(key);
        String target = fqn.apply(shown(c));
        List<String> takeTheirs = new ArrayList<>();
        String kind;
        switch (c.kind()) {
            case DELETE_CHANGE -> kind = "delete-change";
            case CHANGE_DELETE -> {
                kind = "change-delete";
                takeTheirs.add("delete " + arg(target));
            }
            default -> {
                kind = "change-change";
                String edit = updateCommand(target, c, fqn);
                if (edit != null) takeTheirs.add(edit);
            }
        }
        takeTheirs.add(take);
        return new Conflict(
            key, kind, target, c.feature(),
            value(c.baseElement(), c.baseValue(), fqn),
            value(c.mineElement(), c.mineValue(), fqn),
            value(c.theirsElement(), c.theirsValue(), fqn),
            List.of(NOTHING), List.copyOf(takeTheirs), c.applied());
    }

    /** {@code update} that sets mine's feature to theirs' value, or null when only --take can. */
    private static String updateCommand(String target, MergeConflict c, Function<EObject, String> fqn) {
        if (c.feature() == null || c.theirsElement() == null) return null;
        EStructuralFeature feature = c.theirsElement().eClass().getEStructuralFeature(c.feature());
        if (feature == null || feature instanceof EReference ref && ref.isContainment()) return null;
        Object theirs = c.theirsValue();
        String head = "update " + arg(target) + " ";
        if (feature.isMany()) {
            List<?> values = theirs instanceof List<?> l ? l : List.of();
            return values.isEmpty() ? head + "--clear " + c.feature()
                : head + "--set " + c.feature() + "=" + arg(render(values, fqn));
        }
        return theirs == null ? head + "--unset " + c.feature()
            : head + "--set " + c.feature() + "=" + arg(render(theirs, fqn));
    }

    // --- add-add: both sides created a same-named element in one container ----------------

    /**
     * Elements theirs added (in theirs, not in base) that sit in mine next to a same-named element
     * only mine has. Works on the merged state, so it finds the clash on the first merge (then
     * names theirs' element {@code <name>_theirs}) and on every later one (pending until resolved).
     */
    private static List<Conflict> addAdd(Resource mine, Resource theirs, Set<String> baseIds,
                                         Options options, Function<EObject, String> fqn) {
        Set<String> theirsIds = ids(theirs);
        List<NamedElement> incoming = new ArrayList<>();
        mine.getAllContents().forEachRemaining(o -> {
            String id = id(o);
            if (o instanceof NamedElement && theirsIds.contains(id) && !baseIds.contains(id)) {
                incoming.add((NamedElement) o);
            }
        });
        List<Conflict> out = new ArrayList<>();
        for (NamedElement incomingElement : incoming) {
            EObject original = theirs.getEObject(id(incomingElement));
            String name = original instanceof NamedElement named ? named.getName() : null;
            NamedElement own = sibling(incomingElement, name, theirsIds);
            if (own == null) continue;
            String key = "add:" + id(incomingElement);
            String ownId = id(own);
            String theirsId = id(incomingElement);
            if (options.preferTheirs() || options.take().contains(key)) {
                String ownFqn = fqn.apply(own);
                EsmUtils.deleteAndCleanUp(own);
                incomingElement.setName(name);
                EsmFqnResolverImpl.invalidateCurrentCache();
                out.add(new Conflict(key, "add-add", ownFqn, "name", ABSENT, "id:" + ownId,
                    "id:" + theirsId, List.of(), List.of(), true));
                continue;
            }
            if (name.equals(incomingElement.getName())) {
                incomingElement.setName(free(incomingElement, name + "_theirs"));
            }
            EsmFqnResolverImpl.invalidateCurrentCache();
            String ownFqn = fqn.apply(own);
            String theirsFqn = fqn.apply(incomingElement);
            out.add(new Conflict(key, "add-add", ownFqn, "name", ABSENT, "id:" + ownId, "id:" + theirsId,
                List.of("delete " + arg(theirsFqn)),
                List.of("delete " + arg(ownFqn),
                    "update " + arg(theirsFqn) + " --set name=" + arg(name),
                    options.takeCommand(key)),
                false));
        }
        return out;
    }

    /** Mine's own element (not in theirs) named {@code name} next to {@code incoming}. */
    private static NamedElement sibling(NamedElement incoming, String name, Set<String> theirsIds) {
        EObject parent = incoming.eContainer();
        if (parent == null || name == null) return null;
        for (EObject o : parent.eContents()) {
            if (o != incoming && o instanceof NamedElement named && name.equals(named.getName())
                && !theirsIds.contains(id(o))) {
                return named;
            }
        }
        return null;
    }

    private static String free(NamedElement element, String wanted) {
        Set<String> taken = new HashSet<>();
        for (EObject o : element.eContainer().eContents()) {
            if (o != element && o instanceof NamedElement named) taken.add(named.getName());
        }
        String name = wanted;
        for (int i = 2; taken.contains(name); i++) name = wanted + "_" + i;
        return name;
    }

    // --- validation findings that the merge introduced ------------------------------------

    private static List<Conflict> validation(List<String> before, List<String> after) {
        List<String> remaining = new ArrayList<>(before);
        List<Conflict> out = new ArrayList<>();
        for (String finding : after) {
            if (remaining.remove(finding)) continue;
            out.add(new Conflict("validation:" + (out.size() + 1), "validation", null, null,
                ABSENT, finding, ABSENT, List.of(), List.of(), false));
        }
        return out;
    }

    // --- rendering -----------------------------------------------------------------------

    private static String value(EObject element, Object value, Function<EObject, String> fqn) {
        if (element == null) return ABSENT;
        return value == null ? "unset" : render(value, fqn);
    }

    private static String render(Object value, Function<EObject, String> fqn) {
        if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object v : list) parts.add(render(v, fqn));
            return String.join(",", parts);
        }
        if (value instanceof EObject o) return fqn.apply(o);
        if (value instanceof Enumerator e) return e.getLiteral();
        return String.valueOf(value);
    }

    /** Shell-safe argument: plain tokens unchanged, everything else single-quoted. */
    static String arg(String s) {
        if (s == null || s.isEmpty()) return "''";
        if (s.matches("[A-Za-z0-9_:.,/@%+=-]+")) return s;
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private static Set<String> ids(Resource resource) {
        Set<String> ids = new HashSet<>();
        resource.getAllContents().forEachRemaining(o -> ids.add(id(o)));
        return ids;
    }

    /** Mine's, else theirs', else base's element, skipping one a taken delete has detached. */
    private static EObject shown(MergeConflict c) {
        for (EObject e : new EObject[] {c.mineElement(), c.theirsElement(), c.baseElement()}) {
            if (e != null && e.eResource() != null) return e;
        }
        return c.baseElement();
    }

    private static String id(EObject o) {
        return o == null || o.eResource() == null ? null : o.eResource().getURIFragment(o);
    }
}
