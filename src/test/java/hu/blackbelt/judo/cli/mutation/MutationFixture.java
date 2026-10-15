package hu.blackbelt.judo.cli.mutation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.meta.esm.cli.EsmFqnResolverImpl;
import hu.blackbelt.judo.meta.esm.cli.EsmValidatorImpl;
import hu.blackbelt.judo.meta.esm.namespace.Model;
import hu.blackbelt.judo.meta.esm.namespace.NamespaceFactory;
import hu.blackbelt.judo.meta.esm.namespace.Package;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.esm.type.StringType;
import hu.blackbelt.judo.meta.esm.type.TypeFactory;
import java.util.Map;
import org.eclipse.emf.common.util.URI;

/**
 * A small ESM model (M::types::String, M::entities) wired to the real CrossModelSchema +
 * EsmMutations + EsmTransaction, exactly as the server does, for end-to-end mutation tests.
 */
final class MutationFixture implements AutoCloseable {

    static final ObjectMapper MAPPER = new ObjectMapper();

    final EsmModel esm;
    final Model model;
    final GenericModelSchema esmSchema;
    final CrossModelSchema schema;
    final EsmTransaction tx;
    int afterMutationCalls;

    MutationFixture() {
        esm = EsmModel.buildEsmModel().uri(URI.createURI("urn:fixture.model")).build();
        model = NamespaceFactory.eINSTANCE.createModel();
        model.setName("M");
        Package types = NamespaceFactory.eINSTANCE.createPackage();
        types.setName("types");
        StringType string = TypeFactory.eINSTANCE.createStringType();
        string.setName("String");
        string.setMaxLength(255);
        types.getElements().add(string);
        Package entities = NamespaceFactory.eINSTANCE.createPackage();
        entities.setName("entities");
        model.getElements().add(types);
        model.getElements().add(entities);
        esm.addContent(model);

        esmSchema = GenericModelSchema.builder()
            .modelType("esm")
            .namespaceUriPrefix("http://blackbelt.hu/judo/meta/esm")
            .fqnResolver(new EsmFqnResolverImpl())
            .validator(new EsmValidatorImpl())
            .supportsMutations(true)
            .build();
        ModelSchemaRegistry registry = new ModelSchemaRegistry();
        registry.registerPlainSchema(esmSchema);
        esmSchema.setSharedModel(esm);
        registry.bind("esm", esm.getResourceSet());
        tx = EsmTransaction.open(esm);
        schema = new CrossModelSchema(registry);
        schema.setTransactionSupport(() -> tx, () -> {
            afterMutationCalls++;
            EsmFqnResolverImpl.invalidateCurrentCache();
        });
    }

    JsonNode run(String document, Map<String, Object> variables) throws Exception {
        return MAPPER.readTree(schema.execute(document, variables));
    }

    JsonNode run(String document) throws Exception {
        return run(document, null);
    }

    JsonNode dryRun(String document, Map<String, Object> variables) throws Exception {
        CrossModelSchema.DRY_RUN.set(true);
        try {
            return run(document, variables);
        } finally {
            CrossModelSchema.DRY_RUN.remove();
        }
    }

    byte[] bytes() {
        return ModelSnapshots.bytes(esm.getResource());
    }

    @Override
    public void close() {
        tx.dispose();
    }
}
