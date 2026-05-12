package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link EsmMutations#resolvePosition} \u2014 the shared
 * position-resolution helper that drives both {@code handleCreate}'s
 * positional inserts and {@code handleMove}'s absolute repositioning.
 *
 * <p>The 6-arg overload of {@code resolvePosition} accepts an explicit
 * FQN-lookup function so the test can drive sibling resolution from a
 * fixture map without instantiating a {@code GenericModelSchema}. The
 * helper itself is instance-scoped but reads no fields beyond the lookup,
 * so we bare-allocate an {@link EsmMutations} via {@code sun.misc.Unsafe}.
 */
class ResolvePositionTest {

    private EsmMutations target;
    private final Map<EObject, String> fqns = new IdentityHashMap<>();
    private final Function<EObject, Optional<String>> fqnLookup = eo ->
        Optional.ofNullable(fqns.get(eo));

    /**
     * Shared synthetic EClass registered in a synthetic EPackage. The
     * EPackage registration provides the EFactory needed by
     * {@code EcoreFactory.eINSTANCE.create(eClass)} — without it EMF rejects
     * the EClass as "not a valid classifier".
     */
    private static final EClass PROBE_CLASS;

    static {
        EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("resolvepositiontest");
        pkg.setNsPrefix("rpt");
        pkg.setNsURI(
            "http://test/judo-model-cli/resolve-position-test/v1"
        );
        PROBE_CLASS = EcoreFactory.eINSTANCE.createEClass();
        PROBE_CLASS.setName("Probe");
        EAttribute nameAttr = EcoreFactory.eINSTANCE.createEAttribute();
        nameAttr.setName("name");
        nameAttr.setEType(EcorePackage.Literals.ESTRING);
        PROBE_CLASS.getEStructuralFeatures().add(nameAttr);
        pkg.getEClassifiers().add(PROBE_CLASS);
    }

    @BeforeEach
    void setUp() throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        target = (EsmMutations) unsafe.allocateInstance(EsmMutations.class);
        fqns.clear();
    }

    // ---------------------------------------------------------------------
    // Synthetic-element helpers
    // ---------------------------------------------------------------------

    private EObject newElement(String fqn) {
        EObject obj = EcoreFactory.eINSTANCE.create(PROBE_CLASS);
        fqns.put(obj, fqn);
        return obj;
    }

    private EList<EObject> listOf(EObject... items) {
        EList<EObject> list = new BasicEList<>();
        for (EObject e : items) list.add(e);
        return list;
    }

    private int resolve(
        EList<EObject> list,
        Integer index,
        String before,
        String after,
        EObject self
    ) {
        return target.resolvePosition(list, index, before, after, self, fqnLookup);
    }

    // ---------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("All nulls \u2192 append (returns list.size())")
    void appendsWhenAllNull() {
        EList<EObject> list = listOf(
            newElement("a"),
            newElement("b"),
            newElement("c")
        );
        assertEquals(3, resolve(list, null, null, null, null));
    }

    @Test
    @DisplayName("Empty list with all nulls \u2192 0")
    void appendsToEmpty() {
        EList<EObject> list = listOf();
        assertEquals(0, resolve(list, null, null, null, null));
    }

    @Test
    @DisplayName("Explicit index in range \u2192 returns index")
    void explicitIndex() {
        EList<EObject> list = listOf(
            newElement("a"),
            newElement("b"),
            newElement("c")
        );
        assertEquals(0, resolve(list, 0, null, null, null));
        assertEquals(1, resolve(list, 1, null, null, null));
        // index == size means append, which is valid
        assertEquals(3, resolve(list, 3, null, null, null));
    }

    @Test
    @DisplayName("Negative index \u2192 EsmMutationException with normative message")
    void rejectsNegativeIndex() {
        EList<EObject> list = listOf(newElement("a"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, -1, null, null, null)
        );
        assertEquals("Index out of bounds: -1 (size=1)", ex.getMessage());
    }

    @Test
    @DisplayName("Index > size \u2192 EsmMutationException")
    void rejectsOutOfBoundsIndex() {
        EList<EObject> list = listOf(newElement("a"), newElement("b"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, 5, null, null, null)
        );
        assertEquals("Index out of bounds: 5 (size=2)", ex.getMessage());
    }

    @Test
    @DisplayName("before: returns sibling's current index")
    void resolvesBeforeSibling() {
        EObject a = newElement("a");
        EObject b = newElement("b");
        EObject c = newElement("c");
        EList<EObject> list = listOf(a, b, c);
        assertEquals(1, resolve(list, null, "b", null, null));
        assertEquals(0, resolve(list, null, "a", null, null));
        assertEquals(2, resolve(list, null, "c", null, null));
    }

    @Test
    @DisplayName("after: returns sibling's index + 1")
    void resolvesAfterSibling() {
        EObject a = newElement("a");
        EObject b = newElement("b");
        EObject c = newElement("c");
        EList<EObject> list = listOf(a, b, c);
        assertEquals(1, resolve(list, null, null, "a", null));
        assertEquals(2, resolve(list, null, null, "b", null));
        assertEquals(3, resolve(list, null, null, "c", null));
    }

    @Test
    @DisplayName(
        "self is excluded from before/after lookup (for move mutations)"
    )
    void excludesSelfFromLookup() {
        EObject a = newElement("shared-fqn");
        EObject b = newElement("shared-fqn"); // duplicate FQN (pre-JNG-6396 sim)
        EObject c = newElement("c");
        EList<EObject> list = listOf(a, b, c);
        // With self=a, the lookup for "shared-fqn" must skip past a and
        // return b's index (1), not a's (0).
        assertEquals(1, resolve(list, null, "shared-fqn", null, a));
    }

    @Test
    @DisplayName("Ambiguous: index + before \u2192 normative message")
    void rejectsAmbiguousIndexAndBefore() {
        EList<EObject> list = listOf(newElement("a"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, 0, "a", null, null)
        );
        assertEquals(
            "Container position is ambiguous: only one of index/before/after may be set",
            ex.getMessage()
        );
    }

    @Test
    @DisplayName("Ambiguous: before + after \u2192 normative message")
    void rejectsAmbiguousBeforeAndAfter() {
        EList<EObject> list = listOf(newElement("a"), newElement("b"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, null, "a", "b", null)
        );
        assertEquals(
            "Container position is ambiguous: only one of index/before/after may be set",
            ex.getMessage()
        );
    }

    @Test
    @DisplayName("Ambiguous: all three set \u2192 normative message")
    void rejectsAllThreeAmbiguous() {
        EList<EObject> list = listOf(newElement("a"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, 0, "a", "a", null)
        );
        assertEquals(
            "Container position is ambiguous: only one of index/before/after may be set",
            ex.getMessage()
        );
    }

    @Test
    @DisplayName("Sibling not found via before: normative message includes fqn")
    void rejectsBeforeWithUnknownSibling() {
        EList<EObject> list = listOf(newElement("a"), newElement("b"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, null, "nope", null, null)
        );
        assertEquals("Sibling not found in container: nope", ex.getMessage());
    }

    @Test
    @DisplayName("Sibling not found via after: normative message includes fqn")
    void rejectsAfterWithUnknownSibling() {
        EList<EObject> list = listOf(newElement("a"));
        EsmMutationException ex = assertThrows(
            EsmMutationException.class,
            () -> resolve(list, null, null, "ghost", null)
        );
        assertEquals("Sibling not found in container: ghost", ex.getMessage());
    }

    @Test
    @DisplayName(
        "Blank before/after counted as absent (mirrors handleCreate behavior)"
    )
    void blankBeforeOrAfterTreatedAsAbsent() {
        EList<EObject> list = listOf(newElement("a"));
        assertEquals(1, resolve(list, null, "", "", null));
        assertEquals(1, resolve(list, null, "   ", null, null));
    }
}
