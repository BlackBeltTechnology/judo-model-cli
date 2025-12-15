package hu.blackbelt.judo.cli.util;

import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

import hu.blackbelt.judo.cli.api.ModelSchema;

/**
 * Helper utilities for Operations classes.
 * <p>
 * Provides common functionality for describing EObjects as Maps.
 * <p>
 * <b>Unified ModelSchema Design (Decision 26)</b>: This class uses
 * {@link ModelSchema} for FQN resolution instead of a separate FqnResolver.
 */
public final class OperationsHelper {

    private OperationsHelper() {
        // Utility class
    }

    /**
     * Describes an EObject as a Map for GraphQL output.
     * Includes all EAttributes and resolves EReferences to FQNs.
     *
     * @param eObject the object to describe
     * @param schema  the ModelSchema for FQN resolution (may be null)
     * @return a Map containing the object's properties
     */
    public static Map<String, Object> describe(EObject eObject, ModelSchema schema) {
        Map<String, Object> result = new LinkedHashMap<>();

        // Add FQN if available
        if (schema != null) {
            schema.getFqn(eObject).ifPresent(fqn -> result.put("fqn", fqn));
        }

        // Add type
        result.put("type", eObject.eClass().getName());

        // Add all attributes
        for (EAttribute attr : eObject.eClass().getEAllAttributes()) {
            Object value = eObject.eGet(attr);
            if (value != null) {
                result.put(attr.getName(), value);
            }
        }

        // Add references as FQNs
        if (schema != null) {
            for (EReference ref : eObject.eClass().getEAllReferences()) {
                if (!ref.isContainment() && !ref.isMany()) {
                    Object refValue = eObject.eGet(ref);
                    if (refValue instanceof EObject) {
                        schema.getFqn((EObject) refValue)
                                .ifPresent(fqn -> result.put(ref.getName(), fqn));
                    }
                }
            }
        }

        return result;
    }
}
