package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmEditingSession;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Owns the {@link EsmEditingSession} of the loaded ESM model and runs every mutation
 * step through it (DECISIONS [51]).
 *
 * <ul>
 *   <li>A step is one EMF transaction: an exception, or a {@link Rejected} signal from
 *       the work, rolls back every change of the step.</li>
 *   <li>A dry-run step is executed for real, compared, then undone.</li>
 *   <li>The step result comes from {@link EsmModelCompare} (before vs. after state).</li>
 * </ul>
 */
public final class EsmTransaction {

    /** Thrown by step work to reject the whole step; the step is rolled back. */
    public static final class Rejected extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final Object payload;

        public Rejected(String message, Object payload) {
            super(message);
            this.payload = payload;
        }

        public Object getPayload() {
            return payload;
        }
    }

    /** Outcome of a step: the work's own value, plus the compare-based model result. */
    public record Outcome<T>(T value, MutationResult result, RuntimeException failure) {
        public boolean failed() {
            return failure != null;
        }
    }

    private final EsmModel model;
    private final EsmEditingSession session;

    private EsmTransaction(EsmModel model) {
        this.model = model;
        this.session = EsmEditingSession.create(model);
    }

    public static EsmTransaction open(EsmModel model) {
        return new EsmTransaction(Objects.requireNonNull(model, "model"));
    }

    public EsmEditingSession session() {
        return session;
    }

    public EsmModel model() {
        return model;
    }

    /**
     * Runs {@code work} as one undoable step labelled {@code comment}.
     * Failures (exceptions or {@link Rejected}) roll back the full step.
     */
    public <T> Outcome<T> run(String comment, boolean dryRun, Supplier<T> work) {
        requireLock();
        Resource resource = model.getResource();
        Resource before = ModelSnapshots.copy(resource);
        Object[] holder = new Object[1];
        try {
            session.execute(comment, () -> holder[0] = work.get());
        } catch (RuntimeException failure) {
            return new Outcome<>(null, MutationResult.fromSummary(comment, dryRun, List.of()), failure);
        }
        @SuppressWarnings("unchecked")
        T value = (T) holder[0];
        List<String> lines = new java.util.ArrayList<>(EsmModelCompare.summarize(EsmModelCompare.diff(before, resource)));
        lines.addAll(nullEmptyChanges(before, resource, lines));
        MutationResult result = MutationResult.fromSummary(comment, dryRun, lines);
        if (dryRun && session.canUndo()) {
            session.undo();
        }
        return new Outcome<>(value, result, null);
    }

    /** Thrown inside a probe step to abort it (rollback path: no undo or redo entry). */
    private static final class Abort extends RuntimeException {
        Abort() {
            super(null, null, false, false);
        }
    }

    /**
     * Runs {@code work} inside a step that is always aborted (D3): the model, dirty state and
     * undo/redo stacks are as before. Returns what {@code work} returned.
     */
    public <T> T probe(Supplier<T> work) {
        requireLock();
        Object[] holder = new Object[1];
        try {
            session.execute("probe", () -> {
                holder[0] = work.get();
                throw new Abort();
            });
        } catch (Abort expected) {
            // rolled back
        }
        @SuppressWarnings("unchecked")
        T value = (T) holder[0];
        return value;
    }

    private java.util.function.Function<org.eclipse.emf.ecore.EObject, String> fqn =
        o -> "id:" + o.eResource().getURIFragment(o);

    /** FQN printer for lines the CLI adds itself (the server passes the ESM resolver). */
    public void setFqn(java.util.function.Function<org.eclipse.emf.ecore.EObject, String> fqn) {
        this.fqn = fqn;
    }

    /**
     * EMF Compare treats a null and an empty string as equal, but in JUDO they differ
     * (unset vs ""). Reports single-valued string attributes that moved between null and ""
     * as {@code changed <fqn>.<attr>}, so the result never says "unchanged" for them.
     */
    private List<String> nullEmptyChanges(Resource before, Resource after, List<String> already) {
        List<String> out = new java.util.ArrayList<>();
        after.getAllContents().forEachRemaining(o -> {
            org.eclipse.emf.ecore.EObject old = before.getEObject(after.getURIFragment(o));
            if (old == null || old.eClass() != o.eClass()) return;
            for (org.eclipse.emf.ecore.EAttribute a : o.eClass().getEAllAttributes()) {
                if (a.isMany() || a.isDerived() || a.isTransient() || a.getEAttributeType().getInstanceClass() != String.class) {
                    continue;
                }
                Object now = o.eGet(a);
                Object was = old.eGet(a);
                boolean nullVsEmpty = (now == null && "".equals(was)) || ("".equals(now) && was == null);
                if (nullVsEmpty) {
                    String line = "changed " + fqn.apply(o) + "." + a.getName();
                    if (!already.contains(line)) out.add(line);
                }
            }
        });
        return out;
    }

    /** Runs a non-undoable write (e.g. reload bookkeeping) outside the step history. */
    public void runUnrecorded(Runnable work) {
        session.run(work);
    }

    public boolean isDirty() {
        return session.isDirty();
    }

    public List<String> comments() {
        return session.getComments();
    }

    /**
     * Intent lines of edits made before a daemon restart (persisted next to the dirty overlay
     * by {@code PersistenceThread}); shown by {@code status} after a restart.
     */
    private final List<String> recovered = new java.util.ArrayList<>();

    public void recoverComments(List<String> lines) {
        recovered.clear();
        recovered.addAll(lines);
    }

    /** Recovered intent followed by this session's step comments. */
    public List<String> allComments() {
        List<String> all = new java.util.ArrayList<>(recovered);
        all.addAll(comments());
        return all;
    }

    /** Marks the session clean after a successful durable save. */
    public void flush() {
        recovered.clear();
        session.flush();
    }

    public void dispose() {
        session.dispose();
    }

    private java.util.concurrent.locks.ReentrantLock guard;

    /**
     * The lock the persistence thread serializes the model under (0033/R11). When set, a step only
     * runs on a thread that holds it: an edit transaction and a background serialization must never
     * overlap (that corrupted the transaction: "domain is null", "transaction already active").
     */
    public void setGuard(java.util.concurrent.locks.ReentrantLock guard) {
        this.guard = guard;
    }

    private void requireLock() {
        if (guard != null && !guard.isHeldByCurrentThread()) {
            throw new IllegalStateException("edit outside the model lock: run it as a command (the model lock guards the persistence thread)");
        }
    }
}
