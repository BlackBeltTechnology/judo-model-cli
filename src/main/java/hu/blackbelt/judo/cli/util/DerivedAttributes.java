package hu.blackbelt.judo.cli.util;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utility for handling EAttributes whose effective value is computed by a
 * genmodel-generated {@code getX()} {@link EOperation} override rather than
 * by the stored EMF attribute.
 *
 * <p>EMF metamodels (notably the JUDO ESM metamodel) frequently declare an
 * EOperation that overrides the stored EAttribute on a same-named field.
 * For example, {@code DataColumn.name} is stored as a regular EAttribute on
 * {@code NamedElement}, but {@code DataColumn} declares a {@code getName()}
 * EOperation whose body returns {@code dataFeature.member.name}. When such
 * a derived getter exists, callers that read the stored EAttribute via
 * {@code eGet(attribute)} see the (typically blank) raw value and miss the
 * authoritative derived value.
 *
 * <p>This helper provides:
 * <ul>
 *   <li>{@link #findGetterOverride(EClass, EAttribute)} — detects whether an
 *       EClass declares a no-argument, non-void EOperation that shadows a
 *       given EAttribute.</li>
 *   <li>{@link #readEffective(EObject, EAttribute)} — returns the override's
 *       result when present, falling back to {@code eGet(attribute)} when
 *       no override exists.</li>
 * </ul>
 *
 * <p>The detector matches the genmodel override pattern strictly: a no-arg
 * EOperation whose name equals either the attribute's name or
 * {@code "get" + capitalize(attr.getName())}, and whose return type is
 * assignment-compatible with the attribute's type. This avoids false matches
 * against unrelated EOperations that happen to share an attribute's name.
 *
 * <p>Lookup results are cached per {@code (EClass, attribute name)} pair to
 * make repeated reads cheap (one cache lookup per row in a GraphQL response,
 * one Method resolution per (class, attribute) ever).
 */
public final class DerivedAttributes {

    private static final Logger LOG = LoggerFactory.getLogger(DerivedAttributes.class);

    /**
     * Cached EOperation override per (EClass, attribute name).
     * Optional.empty() means "we looked, no override exists" — a negative
     * cache so repeated lookups remain O(1).
     */
    private static final ConcurrentHashMap<CacheKey, Optional<EOperation>> OPERATION_CACHE =
            new ConcurrentHashMap<>();

    /**
     * Cached reflective Method handle for a resolved EOperation, keyed on
     * the concrete Java class of the receiving EObject and the EOperation
     * itself. Method lookup walks superclasses and interfaces, so we cache
     * the resolved handle.
     */
    private static final ConcurrentHashMap<MethodCacheKey, Optional<Method>> METHOD_CACHE =
            new ConcurrentHashMap<>();

    /**
     * Whether {@code attr} is a fallback name: the widget keeps a manually set name and derives it
     * only when empty. The rule is {@code EsmUtils.isNameFallback} (esm-authoring-api-migration 2.1).
     */
    public static boolean isNameFallback(EClass cls, EAttribute attr) {
        return attr != null && "name".equals(attr.getName())
            && hu.blackbelt.judo.meta.esm.runtime.EsmUtils.isNameFallback(cls);
    }

    private DerivedAttributes() {
        // utility class
    }

    /**
     * Finds an EOperation that overrides the given EAttribute as a derived
     * getter, if one is declared on the EClass or any of its supertypes.
     *
     * <p>An EOperation is considered an override when all of the following
     * are true:
     * <ul>
     *   <li>It takes zero parameters.</li>
     *   <li>It has a non-null, non-void return type.</li>
     *   <li>Its name equals either the attribute's name or
     *       {@code "get" + capitalize(attribute.name)}.</li>
     *   <li>Its return type is assignment-compatible with the attribute's
     *       type, evaluated via {@link EClassifier#getInstanceClass()} when
     *       both classifiers expose Java instance classes.</li>
     * </ul>
     *
     * @param cls  the EClass that owns the attribute (or a subclass thereof)
     * @param attr the EAttribute to check
     * @return the matching EOperation if one is found, otherwise empty
     */
    public static Optional<EOperation> findGetterOverride(EClass cls, EAttribute attr) {
        if (cls == null || attr == null) {
            return Optional.empty();
        }
        return OPERATION_CACHE.computeIfAbsent(
                new CacheKey(cls, attr.getName()),
                key -> computeOverride(cls, attr)
        );
    }

    /**
     * Reads the effective value of an attribute on an EObject, invoking the
     * genmodel-generated getter override when one is present and falling
     * back to {@link EObject#eGet(org.eclipse.emf.ecore.EStructuralFeature)}
     * when no override is declared (or when invocation fails for any reason
     * — in which case the raw stored value is the safe fallback).
     *
     * @param obj  the EObject to read from
     * @param attr the EAttribute being read
     * @return the effective value, or {@code null} when neither path yields
     *         a value
     */
    public static Object readEffective(EObject obj, EAttribute attr) {
        if (obj == null || attr == null) {
            return null;
        }
        Optional<EOperation> override = findGetterOverride(obj.eClass(), attr);
        if (override.isPresent()) {
            try {
                Object result = invoke(obj, override.get());
                if (result != null) {
                    return result;
                }
            } catch (RuntimeException e) {
                LOG.debug(
                        "Falling back to eGet for {}.{}: getter override invocation failed: {}",
                        obj.eClass().getName(), attr.getName(), e.getMessage()
                );
            }
        }
        return obj.eGet(attr);
    }

    /**
     * Invokes a no-arg EOperation on an EObject reflectively. The receiving
     * EObject's runtime Java class is consulted because EMF generates
     * EOperation bodies on the implementation class (not the EObject
     * interface).
     *
     * @param obj      the receiver
     * @param operation the EOperation to invoke (must be no-arg)
     * @return the operation's return value (may be {@code null})
     * @throws RuntimeException wrapping any reflective failure
     */
    private static Object invoke(EObject obj, EOperation operation) {
        Optional<Method> method = METHOD_CACHE.computeIfAbsent(
                new MethodCacheKey(obj.getClass(), operation),
                key -> resolveMethod(obj.getClass(), operation)
        );
        if (method.isEmpty()) {
            throw new IllegalStateException(
                    "No Java method resolved for EOperation "
                            + operation.getEContainingClass().getName() + "." + operation.getName()
            );
        }
        try {
            return method.get().invoke(obj);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException(
                    "Failed to invoke " + operation.getName() + "() on " + obj.eClass().getName(), e
            );
        }
    }

    /**
     * Resolves an EOperation to its generated Java {@link Method} on the
     * concrete receiver class. EMF emits two possible names for getter
     * overrides — the attribute's bare name and the JavaBeans-style
     * {@code getXxx} form — so both are tried.
     */
    private static Optional<Method> resolveMethod(Class<?> receiverClass, EOperation operation) {
        String opName = operation.getName();
        Optional<Method> method = lookupNoArgMethod(receiverClass, opName);
        if (method.isPresent()) {
            return method;
        }
        if (!opName.startsWith("get")) {
            String getterName = "get" + capitalize(opName);
            method = lookupNoArgMethod(receiverClass, getterName);
            if (method.isPresent()) {
                return method;
            }
        }
        return Optional.empty();
    }

    private static Optional<Method> lookupNoArgMethod(Class<?> cls, String name) {
        try {
            Method m = cls.getMethod(name);
            return Optional.of(m);
        } catch (NoSuchMethodException ignored) {
            return Optional.empty();
        }
    }

    /**
     * Computes whether an EClass declares an EOperation that shadows the
     * given attribute as a no-arg getter. Considers the EClass and all
     * inherited supertypes via {@link EClass#getEAllOperations()}.
     */
    private static Optional<EOperation> computeOverride(EClass cls, EAttribute attr) {
        String attrName = attr.getName();
        String getterName = "get" + capitalize(attrName);
        for (EOperation op : cls.getEAllOperations()) {
            if (!op.getEParameters().isEmpty()) {
                continue;
            }
            if (op.getEType() == null) {
                continue;
            }
            String opName = op.getName();
            if (!opName.equals(attrName) && !opName.equals(getterName)) {
                continue;
            }
            if (!isAssignmentCompatible(op.getEType(), attr.getEAttributeType())) {
                continue;
            }
            return Optional.of(op);
        }
        return Optional.empty();
    }

    /**
     * Returns true when the EOperation's return type can stand in for the
     * EAttribute's type. We compare {@link EClassifier#getInstanceClass()}
     * when both are available; if either is missing (a synthetic EDataType
     * without a Java mapping) we fall back to identity equality on the
     * classifiers themselves.
     */
    private static boolean isAssignmentCompatible(EClassifier opType, EClassifier attrType) {
        if (opType == null || attrType == null) {
            return false;
        }
        if (opType == attrType) {
            return true;
        }
        Class<?> opClass = opType.getInstanceClass();
        Class<?> attrClass = attrType.getInstanceClass();
        if (opClass != null && attrClass != null) {
            return attrClass.isAssignableFrom(opClass);
        }
        // Fallback: compare instance class name when only one side is known
        if (opClass == null && attrClass == null) {
            return opType.getName().equals(attrType.getName());
        }
        return false;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * Visible for testing: clears all cached lookups so a test can exercise
     * the cold path multiple times.
     */
    static void clearCachesForTesting() {
        OPERATION_CACHE.clear();
        METHOD_CACHE.clear();
    }

    private record CacheKey(EClass eClass, String attributeName) {}

    private record MethodCacheKey(Class<?> javaClass, EOperation operation) {}
}
