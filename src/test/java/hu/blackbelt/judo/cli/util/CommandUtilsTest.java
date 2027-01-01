package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import graphql.language.Argument;
import graphql.language.Document;
import graphql.language.Field;
import graphql.language.OperationDefinition;
import graphql.language.StringValue;
import graphql.parser.Parser;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** JNG-6545: every value survives the way through a quoted GraphQL string. */
class CommandUtilsTest {

    @ParameterizedTest
    @ValueSource(strings = {"plain", "two\nlines", "two\r\nlines", "back\\slash", "literal \\n stays", "\"quoted\"", "tab\there", ""})
    void escapedValueIsParsedBack(String value) {
        Document document = Parser.parse("{ f(v: \"" + CommandUtils.escapeGraphQL(value) + "\") }");
        Field field = (Field) ((OperationDefinition) document.getDefinitions().get(0)).getSelectionSet().getSelections().get(0);
        Argument argument = field.getArguments().get(0);
        assertEquals(value, ((StringValue) argument.getValue()).getValue());
    }
}
