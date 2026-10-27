package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for {@link EsmMutations#missingRequired}: the post-create check for
 * required attributes still unset after EsmUtils defaults and the user's input.
 *
 * <p>Attributes shadowed by a derived getter EOperation (e.g. {@code DataColumn.getName()})
 * are computed from a bound feature and must never be reported missing.
 */
class EsmMutationsValidationTest {

    private static String missing(EObject element) throws Exception {
        Method m = EsmMutations.class.getDeclaredMethod("missingRequired", EObject.class);
        m.setAccessible(true);
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        Object bare = unsafe.allocateInstance(EsmMutations.class);
        return (String) m.invoke(bare, element);
    }

    private static EClass classWithRequired(String attrName, boolean derivedGetter) {
        EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("t");
        pkg.setNsURI("urn:t:" + attrName + derivedGetter);
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Thing");
        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName(attrName);
        attr.setEType(EcorePackage.Literals.ESTRING);
        attr.setLowerBound(1);
        cls.getEStructuralFeatures().add(attr);
        if (derivedGetter) {
            EOperation getter = EcoreFactory.eINSTANCE.createEOperation();
            getter.setName("get" + Character.toUpperCase(attrName.charAt(0)) + attrName.substring(1));
            getter.setEType(EcorePackage.Literals.ESTRING);
            cls.getEOperations().add(getter);
        }
        pkg.getEClassifiers().add(cls);
        return cls;
    }

    @Test
    @DisplayName("A derived-getter attribute is never reported missing")
    void skipsDerivedNameAttribute() throws Exception {
        EObject o = EcoreUtil.create(classWithRequired("name", true));
        assertNull(missing(o));
    }

    @Test
    @DisplayName("A plain required attribute left unset is reported with a fix line")
    void reportsPlainRequiredAttribute() throws Exception {
        EObject o = EcoreUtil.create(classWithRequired("ordinal", false));
        assertEquals(
            "error required field(s) missing on Thing: ordinal\nfix --set ordinal=<value>",
            missing(o)
        );
    }

    @Test
    @DisplayName("A set required attribute passes")
    void passesWhenSet() throws Exception {
        EClass cls = classWithRequired("ordinal", false);
        EObject o = EcoreUtil.create(cls);
        o.eSet(cls.getEStructuralFeature("ordinal"), "1");
        assertNull(missing(o));
    }
}
