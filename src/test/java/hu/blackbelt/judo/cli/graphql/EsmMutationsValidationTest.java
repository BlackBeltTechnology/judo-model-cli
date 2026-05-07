package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for {@link EsmMutations#validateRequiredAttributes}.
 *
 * <p>Verifies that the pre-write required-attribute validator honours the
 * same {@link DerivedAttributes#findGetterOverride} carve-out that
 * {@code buildTypeSpecificInput} and {@code setAttributes} apply, so the
 * GraphQL schema contract (no {@code name} in derived-name CreateInputs)
 * and the runtime contract agree.
 *
 * <p>Bug context: in {@code judo-model-cli:1.1.0.20260428_135011_…} the
 * schema-builder skipped {@code name} for derived-name EClasses, but this
 * validator still required it, producing
 * {@code "Required field 'name' is missing"} for inputs the schema
 * explicitly accepts.
 */
class EsmMutationsValidationTest {

    /**
     * {@code validateRequiredAttributes} is private; we drive it via
     * reflection so the regression test does not depend on a downstream
     * GraphQL execution path.
     */
    private static Method validateMethod() throws Exception {
        Method m = EsmMutations.class.getDeclaredMethod(
            "validateRequiredAttributes",
            EClass.class,
            Map.class
        );
        m.setAccessible(true);
        return m;
    }

    /**
     * Construct an EsmMutations instance without invoking its constructor
     * (which requires a real {@code GenericModelSchema}). The validator under
     * test reads no instance fields, so a bare-allocated instance suffices.
     */
    private static EsmMutations bareInstance() throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        return (EsmMutations) unsafe.allocateInstance(EsmMutations.class);
    }

    private static String invoke(EClass cls, Map<String, Object> input)
        throws Exception {
        return (String) validateMethod().invoke(bareInstance(), cls, input);
    }

    private static EAttribute requiredNameAttr() {
        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        attr.setLowerBound(1);
        return attr;
    }

    @Test
    @DisplayName(
        "Required-check is skipped for an EClass with a getName() EOperation override"
    )
    void skipsRequiredCheckForDerivedNameEClass() throws Exception {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("DataColumn");
        cls.getEStructuralFeatures().add(requiredNameAttr());

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("getName");
        op.setEType(EcorePackage.Literals.ESTRING);
        cls.getEOperations().add(op);

        Map<String, Object> input = new HashMap<>();
        input.put("dataFeature", "demo::entities::Order#code");

        String error = invoke(cls, input);

        assertNull(
            error,
            "validateRequiredAttributes must not flag 'name' on an EClass " +
            "whose getName() EOperation override shadows the stored attribute"
        );
    }

    @Test
    @DisplayName(
        "Required-check still fires for an EClass without a getName() override"
    )
    void enforcesRequiredCheckForPlainEClass() throws Exception {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("EntityType");
        cls.getEStructuralFeatures().add(requiredNameAttr());
        // No EOperation override.

        Map<String, Object> input = new HashMap<>();

        String error = invoke(cls, input);

        assertEquals(
            "Required field 'name' is missing",
            error,
            "carve-out must be scoped to derived-getter EClasses; plain " +
            "required attributes still trigger the missing-field error"
        );
    }
}
