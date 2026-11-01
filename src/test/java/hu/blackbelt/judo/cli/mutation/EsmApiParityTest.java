package hu.blackbelt.judo.cli.mutation;

import static org.junit.jupiter.api.Assertions.fail;

import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils;
import hu.blackbelt.judo.meta.esm.runtime.EsmUtils.VirtualFeature;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

/**
 * The CLI's {@code --schema} against the EsmUtils authoring API on Designer-made models (change
 * esm-authoring-api-migration, D8, task 1.3). The API is the independent source: for every element
 * and every field the CLI describes, the valid labels, the conditional marker and the read-only flag
 * must equal the API's, every API label must parse back to its candidate, and every virtual feature
 * that applies to the element must be described.
 *
 * <p>Any mismatch fails; there is no list of tolerated mismatches. Mismatches are reported once per
 * {@code <kind> <EClass>.<field>} with one example element.
 */
class EsmApiParityTest {


    /** Mismatch key to one example (element FQN and both sides), in key order. */
    private final Map<String, String> found = new TreeMap<>();

    @ParameterizedTest
    // Designer-made models (judo-tatami-tests): DebateTest (inheritance, mapped TOs), OperationParametersTest (operations, parameters, tables)
    @ValueSource(strings = {"DebateTest", "OperationParametersTest"})
    void schemaMatchesTheAuthoringApi(String name, @TempDir Path dir) throws Exception {
        Path model = dir.resolve(name + ".model");
        Files.copy(Path.of("src/test/resources/models", name, "model", name + ".model"), model, StandardCopyOption.REPLACE_EXISTING);
        JudoModelServer server = JudoModelServer.openInProcess(model);
        try {
            var esm = server.getModelSchemaRegistry().get("esm").orElseThrow();
            Function<EObject, String> fqn = o -> esm.getFqn(o).orElseGet(() -> "id:" + o.eResource().getURIFragment(o));
            Resource resource = esm.getResource();
            List<EObject> all = new ArrayList<>();
            resource.getAllContents().forEachRemaining(all::add);
            for (EObject element : all) {
                compare(element, fqn);
            }
        } finally {
            server.closeInProcess();
        }

        if (!found.isEmpty()) {
            fail(found.size() + " CLI --schema vs EsmUtils mismatch(es):\n" + found.entrySet().stream()
                .map(e -> e.getKey() + "\n    " + e.getValue()).collect(Collectors.joining("\n")));
        }
    }

    private void compare(EObject element, Function<EObject, String> fqn) {
        String type = element.eClass().getName();
        String where = fqn.apply(element);
        List<SchemaDescriber.Field> fields;
        try {
            fields = SchemaDescriber.describe(element.eClass(), null, element, fqn);
        } catch (RuntimeException e) {
            record("cli-throws " + type, where + ": " + e);
            return;
        }
        Set<String> described = fields.stream().map(SchemaDescriber.Field::name).collect(Collectors.toSet());
        for (SchemaDescriber.Field field : fields) {
            String api = EsmFieldNames.toApi(field.name());
            String key = type + "." + field.name();
            try {
                compareValid(element, field, api, key, where);
                String condition = EsmUtils.getApplicabilityCondition(element.eClass(), api);
                String apiCondition = condition == null || condition.isEmpty() ? null : condition;
                if (!Objects.equals(field.conditional(), apiCondition)) {
                    record("conditional " + key, where + ": cli=" + field.conditional() + " api=" + apiCondition);
                }
                boolean cliReadOnly = field.note() != null && field.note().contains("read-only");
                boolean apiReadOnly = !EsmUtils.isFeatureEditable(element, api);
                if (cliReadOnly != apiReadOnly) {
                    record("readonly " + key, where + ": cli=" + cliReadOnly + " api=" + apiReadOnly);
                }
            } catch (RuntimeException e) {
                record("api-throws " + key, where + ": " + e);
            }
        }
        for (VirtualFeature virtual : EsmUtils.getVirtualFeatures(element.eClass())) {
            if (EsmUtils.isFeatureApplicable(element, virtual.name()) && !described.contains(virtual.name())) {
                record("virtual-missing " + type + "." + virtual.name(), where);
            }
        }
    }

    private void compareValid(EObject element, SchemaDescriber.Field field, String api, String key, String where) {
        Optional<List<?>> candidates = EsmUtils.getCandidates(element, api);
        boolean isEnum = element.eClass().getEStructuralFeature(api) instanceof EAttribute a
            && a.getEAttributeType() instanceof EEnum;
        List<String> cli = field.valid();
        if (candidates.isEmpty()) {
            // free value; enum literal lists are the type, not a picker, on both sides
            if (cli != null && !isEnum) record("valid-extra " + key, where + ": cli=" + cap(cli));
            return;
        }
        List<String> labels = EsmUtils.getCandidateLabels(element, api);
        if (!Objects.equals(cli, labels)) {
            record("valid " + key, where + ": cli=" + cap(cli) + " api=" + cap(labels));
        }
        List<?> list = candidates.get();
        for (int i = 0; i < labels.size() && i < list.size(); i++) {
            Optional<Object> back = EsmUtils.findCandidateByLabel(element, api, labels.get(i));
            if (back.isEmpty() || back.get() != list.get(i)) {
                record("roundtrip " + key, where + ": label '" + labels.get(i) + "' -> " + back.map(Object::toString).orElse("empty"));
                break;
            }
        }
    }

    private void record(String key, String example) {
        found.putIfAbsent(key, example);
    }

    private static String cap(List<String> l) {
        if (l == null) return "null";
        return l.size() <= 6 ? l.toString() : l.subList(0, 6) + " +" + (l.size() - 6) + " more";
    }

}
