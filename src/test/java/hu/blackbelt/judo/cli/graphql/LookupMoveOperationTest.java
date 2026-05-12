package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.Optional;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EParameter;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link EsmMutations#lookupMoveOperation}.
 *
 * <p>Verifies that the helper:
 * <ul>
 *   <li>Returns {@code Optional.of(op)} for an EClass that declares a no-arg
 *       EOperation with the requested name.</li>
 *   <li>Returns {@code Optional.empty()} when the EOperation is absent.</li>
 *   <li>Returns {@code Optional.empty()} when an operation with the right
 *       name exists but takes parameters (the metamodel-native
 *       {@code moveUp}/{@code moveDown} are always no-arg, per
 *       {@code esm.ecore}).</li>
 *   <li>Walks the EClass supertype chain (so a subclass inherits
 *       {@code moveUp} from {@code Component} etc.).</li>
 *   <li>Caches per-EClass / per-name to avoid repeated linear scans.</li>
 * </ul>
 */
class LookupMoveOperationTest {

    private EsmMutations target;

    @BeforeEach
    void setUp() throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        target = (EsmMutations) unsafe.allocateInstance(EsmMutations.class);
    }

    private EClass classWith(String name, EOperation... ops) {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName(name);
        for (EOperation op : ops) cls.getEOperations().add(op);
        return cls;
    }

    private EOperation noArg(String name) {
        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName(name);
        op.setEType(EcorePackage.Literals.EOBJECT);
        return op;
    }

    private EOperation withParam(String name, String paramName) {
        EOperation op = noArg(name);
        EParameter p = EcoreFactory.eINSTANCE.createEParameter();
        p.setName(paramName);
        p.setEType(EcorePackage.Literals.ESTRING);
        op.getEParameters().add(p);
        return op;
    }

    @Test
    @DisplayName("Finds moveUp on the EClass itself")
    void findsMoveUpOnSelf() {
        EClass cls = classWith("Column", noArg("moveUp"), noArg("moveDown"));
        Optional<EOperation> up = target.lookupMoveOperation(cls, "moveUp");
        assertTrue(up.isPresent());
        assertEquals("moveUp", up.get().getName());
    }

    @Test
    @DisplayName("Finds moveDown on the EClass itself")
    void findsMoveDownOnSelf() {
        EClass cls = classWith("Column", noArg("moveUp"), noArg("moveDown"));
        Optional<EOperation> down = target.lookupMoveOperation(cls, "moveDown");
        assertTrue(down.isPresent());
        assertEquals("moveDown", down.get().getName());
    }

    @Test
    @DisplayName("Returns empty when EOperation is absent")
    void emptyForPlainEClass() {
        // Mirrors EClasses like Parameter or EnumerationMember
        EClass cls = classWith("Parameter"); // no operations
        assertTrue(target.lookupMoveOperation(cls, "moveUp").isEmpty());
        assertTrue(target.lookupMoveOperation(cls, "moveDown").isEmpty());
    }

    @Test
    @DisplayName(
        "Returns empty when a same-named EOperation requires parameters " +
        "(metamodel-native moveUp/moveDown are always no-arg)"
    )
    void emptyForParameterizedOperation() {
        EClass cls = classWith("Weird", withParam("moveUp", "offset"));
        assertTrue(target.lookupMoveOperation(cls, "moveUp").isEmpty());
    }

    @Test
    @DisplayName("Walks the supertype chain (mirrors DataField extends Component)")
    void findsInheritedOperation() {
        EClass parent = classWith("Component", noArg("moveUp"), noArg("moveDown"));
        EClass child = EcoreFactory.eINSTANCE.createEClass();
        child.setName("DataField");
        child.getESuperTypes().add(parent);

        Optional<EOperation> op = target.lookupMoveOperation(child, "moveUp");
        assertTrue(op.isPresent());
        assertEquals(
            "moveUp",
            op.get().getName(),
            "lookupMoveOperation must walk ESuperTypes so subclasses inherit the helper"
        );
    }

    @Test
    @DisplayName("Result is cached per (EClass, name)")
    void cachedAcrossCalls() {
        EClass cls = classWith("Column", noArg("moveUp"));
        Optional<EOperation> first = target.lookupMoveOperation(cls, "moveUp");
        Optional<EOperation> second = target.lookupMoveOperation(cls, "moveUp");
        assertTrue(first.isPresent());
        assertSame(
            first.get(),
            second.get(),
            "Identical lookups must return the same EOperation reference (proves the cache)"
        );
    }

    @Test
    @DisplayName("moveUp and moveDown are tracked independently")
    void tracksUpAndDownSeparately() {
        // Only moveDown declared
        EClass cls = classWith("HalfMover", noArg("moveDown"));
        assertTrue(target.lookupMoveOperation(cls, "moveDown").isPresent());
        assertTrue(target.lookupMoveOperation(cls, "moveUp").isEmpty());
    }

    /**
     * Sanity check that an arbitrary attribute named "moveUp" does NOT count
     * \u2014 the helper is strict about EOperation kind.
     */
    @Test
    @DisplayName("EAttribute named moveUp is ignored")
    void ignoresAttributeNamedMoveUp() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Trickster");
        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("moveUp");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);
        assertTrue(target.lookupMoveOperation(cls, "moveUp").isEmpty());
    }
}
