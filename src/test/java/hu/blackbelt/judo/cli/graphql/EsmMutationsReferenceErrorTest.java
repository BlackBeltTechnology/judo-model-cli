package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import hu.blackbelt.judo.cli.api.FqnResolver;
import hu.blackbelt.judo.cli.GenericModelSchema;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Regression tests for the loud-failure behaviour of EsmMutations.setAttributes on reference inputs. */
class EsmMutationsReferenceErrorTest {

    private static Class<?> mutationInputExceptionClass() throws Exception {
        return Stream.of(EsmMutations.class.getDeclaredClasses())
            .filter(c -> "MutationInputException".equals(c.getSimpleName()))
            .findFirst()
            .orElseThrow();
    }

    private static Method setAttributesMethod() throws Exception {
        Method m = EsmMutations.class.getDeclaredMethod(
            "setAttributes",
            EObject.class,
            Map.class
        );
        m.setAccessible(true);
        return m;
    }

    private static EsmMutations newMutations(FakeSchema schema) throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        EsmMutations m = (EsmMutations) unsafe.allocateInstance(EsmMutations.class);
        Field f = EsmMutations.class.getDeclaredField("esmSchema");
        f.setAccessible(true);
        f.set(m, schema.delegate());
        Field mf = EsmMutations.class.getDeclaredField("mutator");
        mf.setAccessible(true);
        mf.set(m, new hu.blackbelt.judo.cli.mutation.EsmMutator(schema.delegate()::getFqn));
        return m;
    }

    private static EObject newHostInstance(EClass refTargetType) {
        EClass host = EcoreFactory.eINSTANCE.createEClass();
        host.setName("DataColumnSurrogate");
        EReference ref = EcoreFactory.eINSTANCE.createEReference();
        ref.setName("dataFeature");
        ref.setEType(refTargetType);
        ref.setContainment(false);
        ref.setLowerBound(1);
        host.getEStructuralFeatures().add(ref);

        org.eclipse.emf.ecore.EPackage pkg = EcoreFactory.eINSTANCE.createEPackage();
        pkg.setName("test");
        pkg.setNsPrefix("test");
        pkg.setNsURI("http://test/" + System.nanoTime());
        pkg.getEClassifiers().add(host);
        if (refTargetType.getEPackage() == null) {
            pkg.getEClassifiers().add(refTargetType);
        }

        return pkg.getEFactoryInstance().create(host);
    }

    @Test
    @DisplayName(
        "Reference whose FQN does not resolve raises MutationInputException with actionable message"
    )
    void unresolvedReferenceFqnThrowsActionableException() throws Exception {
        EClass targetType = EcoreFactory.eINSTANCE.createEClass();
        targetType.setName("DataFeatureReferenceSurrogate");

        EObject host = newHostInstance(targetType);
        EsmMutations m = newMutations(FakeSchema.resolvesNothing());

        Map<String, Object> input = new HashMap<>();
        input.put("dataFeature", "ns::nonexistent#oops");

        InvocationTargetException wrapper = expectThrows(
            InvocationTargetException.class,
            () -> setAttributesMethod().invoke(m, host, input)
        );
        Throwable cause = wrapper.getCause();
        assertNotNull(cause, "underlying exception is required");
        assertTrue(
            mutationInputExceptionClass().isInstance(cause),
            "expected MutationInputException, got " + cause.getClass().getName()
        );
        String msg = cause.getMessage();
        assertTrue(msg.startsWith("error dataFeature: 'ns::nonexistent#oops' does not resolve to a "), msg);
        assertTrue(msg.contains("DataFeatureReferenceSurrogate"), msg);
        assertTrue(msg.contains("\nvalid "), "a valid line must follow the error: " + msg);
    }

    @Test
    @DisplayName(
        "Reference whose target type is incompatible raises MutationInputException with both types named"
    )
    void incompatibleReferenceTargetThrowsTypedException() throws Exception {
        EClass declaredType = EcoreFactory.eINSTANCE.createEClass();
        declaredType.setName("ExpectedRefType");
        EClass actualType = EcoreFactory.eINSTANCE.createEClass();
        actualType.setName("UnrelatedType");

        EObject wrongTarget = wrap(actualType);

        EObject host = newHostInstance(declaredType);
        EsmMutations m = newMutations(FakeSchema.resolvesTo(wrongTarget));

        Map<String, Object> input = new HashMap<>();
        input.put("dataFeature", "ns::any.fqn");

        InvocationTargetException wrapper = expectThrows(
            InvocationTargetException.class,
            () -> setAttributesMethod().invoke(m, host, input)
        );
        Throwable cause = wrapper.getCause();
        assertNotNull(cause);
        assertTrue(
            mutationInputExceptionClass().isInstance(cause),
            "expected MutationInputException, got " + cause.getClass().getName()
        );
        String msg = cause.getMessage();
        assertTrue(msg.contains("is a UnrelatedType, not a ExpectedRefType"), msg);
        assertTrue(msg.contains("\nvalid "), msg);
    }

    @Test
    @DisplayName(
        "Valid reference whose target IS assignable to the declared type still succeeds"
    )
    void validReferenceTargetIsAccepted() throws Exception {
        EClass declaredType = EcoreFactory.eINSTANCE.createEClass();
        declaredType.setName("ExpectedRefType");
        EObject target = wrap(declaredType);

        EObject host = newHostInstance(declaredType);
        EsmMutations m = newMutations(FakeSchema.resolvesTo(target));

        Map<String, Object> input = new HashMap<>();
        input.put("dataFeature", "ns::valid.fqn");

        Object count = setAttributesMethod().invoke(m, host, input);
        assertEquals(1, count, "exactly one feature must be updated");
        EReference ref = (EReference) host
            .eClass()
            .getEStructuralFeature("dataFeature");
        assertSame(target, host.eGet(ref), "target must be wired in memory");
    }

    // --- helpers ----------------------------------------------------------

    private static EObject wrap(EClass type) {
        org.eclipse.emf.ecore.EPackage pkg = type.getEPackage();
        if (pkg == null) {
            pkg = EcoreFactory.eINSTANCE.createEPackage();
            pkg.setName("wrap");
            pkg.setNsPrefix("wrap");
            pkg.setNsURI("http://wrap/" + System.nanoTime());
            pkg.getEClassifiers().add(type);
        }
        return pkg.getEFactoryInstance().create(type);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Throwable;
    }

    private static <T extends Throwable> T expectThrows(
        Class<T> type,
        ThrowingRunnable r
    ) {
        try {
            r.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
            throw new AssertionError(
                "expected " + type.getName() + ", got " + t.getClass().getName(),
                t
            );
        }
        fail("expected " + type.getName() + " to be thrown");
        return null;
    }

    private static final class FakeSchema {

        private final GenericModelSchema delegate;

        private FakeSchema(GenericModelSchema delegate) {
            this.delegate = delegate;
        }

        GenericModelSchema delegate() {
            return delegate;
        }

        static FakeSchema resolvesNothing() throws Exception {
            return new FakeSchema(buildSchema(fqn -> Optional.empty()));
        }

        static FakeSchema resolvesTo(EObject target) throws Exception {
            return new FakeSchema(buildSchema(fqn -> Optional.of(target)));
        }

        private static GenericModelSchema buildSchema(
            java.util.function.Function<String, Optional<EObject>> resolveFn
        ) throws Exception {
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            GenericModelSchema schema =
                (GenericModelSchema) unsafe.allocateInstance(GenericModelSchema.class);

            FqnResolver resolver = new FqnResolver() {
                @Override
                public void bind(ResourceSet rs) {}
                @Override
                public void unbind() {}
                @Override
                public boolean isBound() {
                    return true;
                }
                @Override
                public String getModelType() {
                    return "esm";
                }
                @Override
                public Optional<EObject> resolve(String fqn) {
                    return resolveFn.apply(fqn);
                }
                @Override
                public Optional<EObject> resolveByXmiId(String xmiId) {
                    return Optional.empty();
                }
                @Override
                public Optional<String> getFqn(EObject e) {
                    return Optional.empty();
                }
                @Override
                public java.util.stream.Stream<String> getFqnCollection() {
                    return java.util.stream.Stream.empty();
                }
            };

            Field rf = GenericModelSchema.class.getDeclaredField("fqnResolver");
            rf.setAccessible(true);
            rf.set(schema, resolver);

            try {
                Field rsf = GenericModelSchema.class.getDeclaredField("resourceSet");
                rsf.setAccessible(true);
                rsf.set(schema, new ResourceSetImpl());
            } catch (NoSuchFieldException ignored) {
            }

            return schema;
        }
    }
}
