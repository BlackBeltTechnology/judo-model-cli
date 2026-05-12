package hu.blackbelt.judo.cli.graphql;

/**
 * Runtime exception used by {@link EsmMutations} to signal a structured,
 * client-visible failure during a mutation. The handler at the top of
 * {@link EsmMutations#handleCreate(graphql.schema.DataFetchingEnvironment)
 * handleCreate} (and the equivalent handlers for {@code update},
 * {@code delete}, {@code move}, {@code moveUp}, {@code moveDown}) converts the
 * caught exception into a {@code MutationResult { success: false, message }}
 * payload.
 *
 * <p>The exception's {@code message} is the verbatim text that appears in the
 * GraphQL response. Helpers in {@link EsmMutations} (notably
 * {@code resolvePosition}) construct this exception with one of the normative
 * error strings defined by the {@code graphql-mutations} capability spec:
 *
 * <ul>
 *   <li>{@code "Container position is ambiguous: only one of index/before/after may be set"}</li>
 *   <li>{@code "Sibling not found in container: <fqn>"}</li>
 *   <li>{@code "Index out of bounds: <index> (size=<size>)"}</li>
 *   <li>{@code "Position not applicable for single-valued containment: <refName>"}</li>
 * </ul>
 */
public class EsmMutationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EsmMutationException(String message) {
        super(message);
    }

    public EsmMutationException(String message, Throwable cause) {
        super(message, cause);
    }
}
