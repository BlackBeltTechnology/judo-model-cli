package hu.blackbelt.judo.cli.mutation;

import static hu.blackbelt.epsilon.runtime.execution.ExecutionContext.executionContextBuilder;
import static hu.blackbelt.epsilon.runtime.execution.contexts.EvlExecutionContext.evlExecutionContextBuilder;
import static hu.blackbelt.epsilon.runtime.execution.model.emf.WrappedEmfModelContext.wrappedEmfModelContextBuilder;
import static hu.blackbelt.judo.meta.ui.runtime.UiScriptUriProvider.calculateUiValidationScriptURI;

import hu.blackbelt.epsilon.runtime.execution.ExecutionContext;
import hu.blackbelt.epsilon.runtime.execution.exceptions.EvlScriptExecutionException;
import hu.blackbelt.judo.meta.esm.runtime.EsmModel;
import hu.blackbelt.judo.meta.ui.runtime.UiModel;
import hu.blackbelt.judo.meta.ui.runtime.UiUtils;
import hu.blackbelt.judo.tatami.core.workflow.work.TransformationContext;
import hu.blackbelt.judo.tatami.esm2ui.Esm2UiWork;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.epsilon.common.util.UriUtil;
import org.eclipse.epsilon.evl.execute.UnsatisfiedConstraint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * esm2ui + UI EVL on the in-memory (dirty) ESM model (field report 0004, DECISIONS [44]).
 *
 * <p>Expensive (minutes on large models): only {@code validate} and {@code transform} call it.
 * Mutations run the quick ESM EVL only — never this class.
 *
 * <p>The ESM state is snapshotted first, so the transformation never touches the live editing
 * session. UI EVL findings are read from {@code getUnsatisfiedErrors/Warnings()} — the
 * upstream {@code UiEpsilonValidatorExecutor} formats the always-empty {@code unexpected*}
 * sets and therefore reports "All constraints have been satisfied" for every failure; that
 * class is not used here (no upstream change).
 */
public final class UiCheck {

    /** Engine log (esm2ui/EVL), named outside hu.blackbelt.judo.cli so -v leaves it at INFO. */
    private static final Logger LOG = LoggerFactory.getLogger("judo.engine.esm2ui");

    /** One finding: stage (esm2ui | ui), severity (error | warning), constraint, element, message. */
    public record Finding(String stage, String severity, String constraint, String element, String message) {
        /** Output line: {@code error|warn <stage> <constraint> <element>: <message>}. */
        public String line() {
            return ("error".equals(severity) ? "error" : "warn") + " " + stage + " " + constraint + " " + element + ": " + message;
        }
    }

    private UiCheck() {
    }

    /** Runs esm2ui for every application of the given ESM state, then UI EVL. */
    public static List<Finding> run(Resource esmState) {
        try {
            return validateUi(transform(esmState, "cli-check"));
        } catch (Exception e) {
            return new ArrayList<>(List.of(new Finding("esm2ui", "error", "transformation", "-", rootMessage(e))));
        }
    }

    /**
     * esm2ui on a snapshot of the given ESM state; the live model is never touched. Runs the
     * build's own {@code Esm2UiWork}, so the engine (ZETA or ETL) is chosen exactly as in the
     * build: {@code judo.transformation.mode}, ZETA when unset (field report item 13).
     */
    public static UiModel transform(Resource esmState, String name) throws Exception {
        Resource copy = ModelSnapshots.copy(esmState);
        EsmModel esm = EsmModel.buildEsmModel()
            .resourceSet(copy.getResourceSet())
            .uri(copy.getURI())
            .build();
        UiModel ui = UiModel.buildUiModel().name(name).uri(URI.createURI("urn:" + name + "-ui.model")).build();
        TransformationContext context = new TransformationContext(name);
        context.put(esm);
        context.put(ui);
        context.put(Esm2UiWork.Esm2UiWorkParameter.esm2UiWorkParameter()
            .createTrace(false)
            .log(LOG)
            .build());
        new Esm2UiWork(context).execute();
        return ui;
    }

    public static String describe(Throwable e) {
        return rootMessage(e);
    }

    public static List<Finding> validateUi(UiModel ui) {
        List<Finding> findings = new ArrayList<>();
        ExecutionContext ctx = executionContextBuilder()
            .log(LOG)
            .resourceSet(ui.getResourceSet())
            .metaModels(List.of())
            .modelContexts(List.of(wrappedEmfModelContextBuilder()
                .log(LOG).name("UI").validateModel(false).useCache(true)
                .resource(ui.getResource()).build()))
            .injectContexts(Map.of("uiUtils", new UiUtils(), "ignoreRootElementValidation", false))
            .build();
        try {
            ctx.load();
            ctx.executeProgram(evlExecutionContextBuilder()
                .source(UriUtil.resolve("ui.evl", calculateUiValidationScriptURI()))
                .parallel(false)
                .build());
        } catch (EvlScriptExecutionException e) {
            add(findings, "error", e.getUnsatisfiedErrors());
            add(findings, "warning", e.getUnsatisfiedWarnings());
            if (findings.isEmpty()) {
                findings.add(new Finding("ui", "error", "evl", "-", rootMessage(e)));
            }
        } catch (Exception e) {
            findings.add(new Finding("ui", "error", "evl", "-", rootMessage(e)));
        } finally {
            try {
                ctx.commit();
                ctx.close();
            } catch (Exception ignored) {
                // closing the EVL context must not hide the findings
            }
        }
        return findings;
    }

    private static void add(List<Finding> out, String severity, List<UnsatisfiedConstraint> list) {
        if (list == null) return;
        for (UnsatisfiedConstraint u : list) {
            String constraint = u.getConstraint() != null ? u.getConstraint().getName() : "?";
            out.add(new Finding("ui", severity, constraint, element(u.getInstance()), u.getMessage()));
        }
    }

    /** UI elements carry the source ESM FQN in {@code fQName} / {@code name}; fall back to the URI fragment. */
    private static String element(Object instance) {
        if (!(instance instanceof EObject o)) return String.valueOf(instance);
        for (String f : List.of("fQName", "name")) {
            var feature = o.eClass().getEStructuralFeature(f);
            if (feature != null && o.eGet(feature) != null) return o.eClass().getName() + " " + o.eGet(feature);
        }
        return o.eClass().getName() + " " + (o.eResource() != null ? o.eResource().getURIFragment(o) : "?");
    }

    private static String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) c = c.getCause();
        String m = c.getMessage() != null ? c.getMessage() : c.getClass().getSimpleName();
        return m.lines().findFirst().orElse(m);
    }
}
