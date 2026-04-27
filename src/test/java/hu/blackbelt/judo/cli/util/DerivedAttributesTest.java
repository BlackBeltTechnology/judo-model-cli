package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DerivedAttributes}.
 *
 * <p>The tests build small synthetic EPackages so the helper can be exercised
 * without depending on the full ESM metamodel. Detection rules and caching
 * are verified end-to-end against in-memory EClasses.
 *
 * <p>Note: invoking the EOperation reflectively requires a generated Java
 * implementation class (only available for "real" generated EMF metamodels).
 * Synthetic EClasses created via {@link EcoreFactory} do not carry generated
 * code, so {@link DerivedAttributes#readEffective} on them exercises the
 * fallback path. This is the expected behaviour: on synthetic EClasses there
 * is no Java {@code getName()} method to invoke, so the helper must
 * gracefully fall back to {@code eGet}.
 */
class DerivedAttributesTest {

    @BeforeEach
    void clearCaches() {
        DerivedAttributes.clearCachesForTesting();
    }

    @Test
    @DisplayName("findGetterOverride matches a no-arg EOperation whose name equals the attribute's name")
    void detectsBareNameOperation() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");

        EAttribute nameAttr = EcoreFactory.eINSTANCE.createEAttribute();
        nameAttr.setName("name");
        nameAttr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(nameAttr);

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.ESTRING);
        cls.getEOperations().add(op);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(cls, nameAttr);

        assertTrue(override.isPresent(), "EOperation with the attribute's name should be detected");
        assertSame(op, override.get(), "Detected EOperation should be the one we declared");
    }

    @Test
    @DisplayName("findGetterOverride matches a no-arg EOperation whose name is JavaBeans-style getXxx")
    void detectsGetterStyleName() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");

        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("displayLabel");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("getDisplayLabel");
        op.setEType(EcorePackage.Literals.ESTRING);
        cls.getEOperations().add(op);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(cls, attr);

        assertTrue(override.isPresent(), "getXxx-style EOperation should be detected");
        assertSame(op, override.get());
    }

    @Test
    @DisplayName("findGetterOverride ignores parametrised EOperations even with matching name and type")
    void ignoresParametrisedOperation() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");

        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.ESTRING);
        EAttribute param = EcoreFactory.eINSTANCE.createEAttribute();
        // Add an ad-hoc parameter to the operation
        org.eclipse.emf.ecore.EParameter p = EcoreFactory.eINSTANCE.createEParameter();
        p.setName("locale");
        p.setEType(EcorePackage.Literals.ESTRING);
        op.getEParameters().add(p);
        cls.getEOperations().add(op);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(cls, attr);

        assertTrue(override.isEmpty(), "Parametrised EOperation must NOT be treated as a getter override");
    }

    @Test
    @DisplayName("findGetterOverride ignores EOperations whose return type is incompatible with the attribute's type")
    void ignoresIncompatibleReturnType() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");

        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.EINT);
        cls.getEOperations().add(op);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(cls, attr);

        assertTrue(override.isEmpty(), "Type-incompatible EOperation must NOT be treated as a getter override");
    }

    @Test
    @DisplayName("findGetterOverride returns empty when the EClass has no matching EOperation")
    void returnsEmptyWhenNoOverride() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Plain");

        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("description");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(cls, attr);

        assertTrue(override.isEmpty(), "EClass without override should return empty Optional");
    }

    @Test
    @DisplayName("findGetterOverride detects an inherited EOperation from a supertype")
    void detectsInheritedOverride() {
        // Build a tiny EPackage so getEAllOperations() walks the supertype chain.
        EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("test");
        pkg.setNsURI("urn:test");
        pkg.setNsPrefix("test");

        EClass parent = EcoreFactory.eINSTANCE.createEClass();
        parent.setName("Base");
        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        parent.getEStructuralFeatures().add(attr);
        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.ESTRING);
        parent.getEOperations().add(op);
        pkg.getEClassifiers().add(parent);

        EClass child = EcoreFactory.eINSTANCE.createEClass();
        child.setName("Sub");
        child.getESuperTypes().add(parent);
        pkg.getEClassifiers().add(child);

        Optional<EOperation> override = DerivedAttributes.findGetterOverride(child, attr);

        assertTrue(override.isPresent(), "Override declared on a supertype should be visible on the subtype");
        assertSame(op, override.get());
    }

    @Test
    @DisplayName("findGetterOverride caches results per (EClass, attributeName)")
    void cachesPerEClassAndAttribute() {
        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");

        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);

        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.ESTRING);
        cls.getEOperations().add(op);

        Optional<EOperation> first = DerivedAttributes.findGetterOverride(cls, attr);
        Optional<EOperation> second = DerivedAttributes.findGetterOverride(cls, attr);

        assertTrue(first.isPresent());
        assertTrue(second.isPresent());
        assertSame(first.get(), second.get(), "Cache should return the same EOperation instance");
        assertSame(
                first, second,
                "The cached Optional itself should be reused (negative cache idempotency)"
        );
    }

    @Test
    @DisplayName("readEffective falls back to eGet when no override exists on the EClass")
    void readEffectiveFallsBackToEGet() {
        EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("plain");
        pkg.setNsURI("urn:plain");
        pkg.setNsPrefix("plain");

        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Plain");
        EAttribute descAttr = EcoreFactory.eINSTANCE.createEAttribute();
        descAttr.setName("description");
        descAttr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(descAttr);
        pkg.getEClassifiers().add(cls);

        EObject instance = pkg.getEFactoryInstance().create(cls);
        instance.eSet(descAttr, "stored value");

        Object effective = DerivedAttributes.readEffective(instance, descAttr);

        assertEquals("stored value", effective, "readEffective must return the stored EAttribute value");
    }

    @Test
    @DisplayName("readEffective falls back to eGet when an override is declared but no Java method exists (synthetic EClass)")
    void readEffectiveFallsBackOnSyntheticOverride() {
        EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("synthetic");
        pkg.setNsURI("urn:synthetic");
        pkg.setNsPrefix("syn");

        EClass cls = EcoreFactory.eINSTANCE.createEClass();
        cls.setName("Column");
        EAttribute attr = EcoreFactory.eINSTANCE.createEAttribute();
        attr.setName("name");
        attr.setEType(EcorePackage.Literals.ESTRING);
        cls.getEStructuralFeatures().add(attr);
        EOperation op = EcoreFactory.eINSTANCE.createEOperation();
        op.setName("name");
        op.setEType(EcorePackage.Literals.ESTRING);
        cls.getEOperations().add(op);
        pkg.getEClassifiers().add(cls);

        EObject instance = pkg.getEFactoryInstance().create(cls);
        instance.eSet(attr, "raw");

        Object effective = DerivedAttributes.readEffective(instance, attr);

        assertEquals(
                "raw", effective,
                "When no generated Java method exists, readEffective must gracefully fall back to eGet"
        );
    }
}
