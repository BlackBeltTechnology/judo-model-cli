package hu.blackbelt.judo.cli.graphql;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Spec-mandated unit test for the four normative error strings on
 * {@link EsmMutations}.
 *
 * <p>Per the {@code graphql-mutations} capability spec
 * (change {@code graphql-mutations-ordering}), the requirement
 * "Position-resolution error messages are normative" states:
 *
 * <blockquote>
 *   The four positional-input error messages SHALL be the exact strings
 *   listed below and SHALL be referenced from a single source location in
 *   {@code EsmMutations}. <b>A unit test SHALL assert that the strings in
 *   the code match these spec strings verbatim.</b>
 * </blockquote>
 *
 * <p>This test class is that unit test. It reads each of the four
 * package-private constants on {@code EsmMutations} via reflection and
 * compares the value byte-for-byte against the spec text. Any drift between
 * the code constants and the spec causes a failure here.
 *
 * <p>The placeholder strings used in the format-string variants
 * ({@code %s}, {@code %d}) reflect how the spec quotes the templates,
 * with the bracket-notation ({@code <fqn>}, {@code <index>}, etc.) standing
 * in for printf placeholders. The two existing per-scenario tests
 * ({@link ResolvePositionTest}, {@link EsmMutationsValidationTest})
 * exercise the formatted output end-to-end.
 */
class PositionErrorMessagesTest {

    private static Object readConst(String name) throws Exception {
        Field f = EsmMutations.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    @Test
    @DisplayName("ERR_AMBIGUOUS_POSITION matches spec verbatim")
    void ambiguousMatchesSpec() throws Exception {
        assertEquals(
            "Container position is ambiguous: only one of index/before/after may be set",
            readConst("ERR_AMBIGUOUS_POSITION")
        );
    }

    @Test
    @DisplayName(
        "ERR_SIBLING_NOT_FOUND_FMT format string matches spec template"
    )
    void siblingNotFoundFormatMatchesSpec() throws Exception {
        assertEquals(
            "Sibling not found in container: %s",
            readConst("ERR_SIBLING_NOT_FOUND_FMT")
        );
    }

    @Test
    @DisplayName(
        "ERR_INDEX_OUT_OF_BOUNDS_FMT format string matches spec template"
    )
    void indexOutOfBoundsFormatMatchesSpec() throws Exception {
        assertEquals(
            "Index out of bounds: %d (size=%d)",
            readConst("ERR_INDEX_OUT_OF_BOUNDS_FMT")
        );
    }

    @Test
    @DisplayName(
        "ERR_POSITION_SINGLE_VALUED_FMT format string matches spec template"
    )
    void singleValuedFormatMatchesSpec() throws Exception {
        assertEquals(
            "Position not applicable for single-valued containment: %s",
            readConst("ERR_POSITION_SINGLE_VALUED_FMT")
        );
    }
}
