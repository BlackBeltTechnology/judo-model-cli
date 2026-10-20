package hu.blackbelt.judo.cli.commands;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import graphql.schema.GraphQLInputObjectType;
import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLSchema;
import org.junit.jupiter.api.Test;

/** Slice 5e: graphql read errors carry a `valid` line taken from the schema itself. */
class ReadPathErrorsTest {

    private static GraphQLSchema schema() {
        var where = GraphQLInputObjectType.newInputObject().name("ESM_EntityTypeWhereInput")
            .field(f -> f.name("name").type(graphql.Scalars.GraphQLString))
            .field(f -> f.name("abstract").type(graphql.Scalars.GraphQLBoolean))
            .build();
        var esm = GraphQLObjectType.newObject().name("ESMQuery")
            .field(f -> f.name("entitytypes").type(graphql.Scalars.GraphQLString)
                .argument(a -> a.name("where").type(where)))
            .field(f -> f.name("datamembers").type(graphql.Scalars.GraphQLString))
            .build();
        var query = GraphQLObjectType.newObject().name("Query")
            .field(f -> f.name("esm").type(esm)).build();
        return GraphQLSchema.newSchema().query(query).build();
    }

    @Test
    void undefinedFieldListsTheFieldsOfItsType() {
        String hint = GraphqlCommand.validHint(schema(),
            "Validation error (FieldUndefined@[esm/entitytyps]) : Field 'entitytyps' in type 'ESMQuery' is undefined");
        assertTrue(hint.startsWith("valid datamembers \u00b7 entitytypes"), hint);
    }

    @Test
    void unknownWhereFieldListsTheInputFields() {
        String hint = GraphqlCommand.validHint(schema(),
            "argument 'where' ... contains a field not in 'ESM_EntityTypeWhereInput': 'nmae'");
        assertTrue(hint.equals("valid abstract \u00b7 name"), hint);
    }

    @Test
    void otherErrorsGetNoHint() {
        assertNull(GraphqlCommand.validHint(schema(), "Invalid syntax with ANTLR error"));
    }
}
