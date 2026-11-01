package hu.blackbelt.judo.cli.util;

import org.eclipse.emf.ecore.EClassifier;

/** GraphQL scalar kind of an EMF attribute type, by instance class (so boxed types like EIntegerObject map too). */
public final class EmfScalars {

    public enum Kind { STRING, INT, BOOLEAN, FLOAT, ENUM }

    private EmfScalars() {
    }

    public static Kind kind(EClassifier type) {
        Class<?> c = type.getInstanceClass();
        if (c == null) return Kind.STRING;
        if (c.isEnum()) return Kind.ENUM;
        if (c == int.class || c == Integer.class || c == long.class || c == Long.class
            || c == short.class || c == Short.class) return Kind.INT;
        if (c == boolean.class || c == Boolean.class) return Kind.BOOLEAN;
        if (c == double.class || c == Double.class || c == float.class || c == Float.class) return Kind.FLOAT;
        return Kind.STRING;
    }
}
