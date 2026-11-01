package hu.blackbelt.judo.cli;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Client → daemon argument encoding keeps every argument verbatim (finding 0027). */
class ArgsProtocolTest {

    private static void roundTrip(String... args) {
        String line = JudoModelClient.encodeArgs(List.of(args));
        assertArrayEquals(args, JudoModelServer.parseArgs(line), line);
    }

    @Test
    void newlinesSurvive() {
        roundTrip("update", "X.op", "-s", "body=a\nb\r\nc");
    }

    @Test
    void backslashesAndQuotesSurvive() {
        roundTrip("-s", "regExp=^\\d+\\.\\n$", "-s", "symbol=\"", "-s", "x='y'");
    }

    @Test
    void emptyAndBlankArgumentsSurvive() {
        roundTrip("-s", "", "  ", "rangeExpression=");
    }

    @Test
    void plainArgumentsSurvive() {
        roundTrip("query", "--json", "entities::Order");
    }
}
