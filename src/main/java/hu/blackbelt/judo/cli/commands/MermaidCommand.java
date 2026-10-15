package hu.blackbelt.judo.cli.commands;

import hu.blackbelt.judo.cli.GenericModelSchema;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.util.EsmClassDiagram;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Diagram;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Kind;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Members;
import hu.blackbelt.judo.cli.util.EsmClassDiagram.Split;
import hu.blackbelt.judo.cli.util.MermaidFormatter;
import hu.blackbelt.judo.meta.esm.namespace.Namespace;
import hu.blackbelt.judo.meta.esm.namespace.NamedElement;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Mermaid classDiagrams of the model (change add-mermaid-model-diagrams).
 * {@code mermaid model} draws the in-memory ESM; {@code mermaid from} converts saved
 * query/graphql JSON (run locally by the client, no daemon).
 */
@Command(
    name = "mermaid",
    description = "Draw the model as Mermaid classDiagrams",
    mixinStandardHelpOptions = true,
    subcommands = { MermaidCommand.Model.class, MermaidCommand.From.class }
)
public class MermaidCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getOut());
        return 0;
    }

    /** Mermaid render limits (defaults of mermaid.js): beyond these a renderer refuses the diagram. */
    static final int MAX_EDGES = 500;
    static final int MAX_TEXT = 50_000;

    @Command(
        name = "model",
        description = "Draw the in-memory ESM model (unsaved edits included). Prints to stdout.",
        mixinStandardHelpOptions = true,
        footer = {
            "",
            "Examples:",
            "  mermaid model                                    # one diagram per aggregate (markdown)",
            "  mermaid model --scope app::entities::Order --depth 1",
            "  mermaid model --split package --members none --md > diagrams.md",
            "  mermaid model --kinds entity,enum,transfer,actor,operation"
        }
    )
    public static class Model implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Option(names = "--scope", description = "Model, package or element: FQN, id:<xmi:id> or unique short name (default: whole model)")
        String scope;

        @Option(names = "--depth", description = "With an element scope: also draw elements up to n relations away (default: ${DEFAULT-VALUE})", defaultValue = "0")
        int depth;

        @Option(names = "--split", description = "aggregate | package | none (default: ${DEFAULT-VALUE})", defaultValue = "aggregate")
        String split;

        @Option(names = "--kinds", description = "Comma list of entity, enum, transfer, actor, operation (default: ${DEFAULT-VALUE})", defaultValue = "entity,enum")
        String kinds;

        @Option(names = "--members", description = "types | names | none (default: ${DEFAULT-VALUE})", defaultValue = "types")
        String members;

        @Option(names = "--md", description = "Markdown: a heading and a mermaid block per diagram (always on for more than one diagram)")
        boolean md;

        @Override
        public Integer call() {
            PrintWriter out = spec.commandLine().getOut();
            PrintWriter err = spec.commandLine().getErr();
            Split sp = parse(Split.class, split, "split", err);
            Members mb = parse(Members.class, members, "members", err);
            Set<Kind> ks = parseKinds(kinds, err);
            if (sp == null || mb == null || ks == null) return 2;
            if (depth < 0) {
                err.println("error --depth: must be 0 or more");
                return 2;
            }
            JudoModelServer server = JudoModelServer.getInstance();
            if (server == null || server.getLoadedEsmModel() == null) {
                err.println("error ESM model is not loaded");
                return 2;
            }
            server.getModelLock().lock();
            try {
                GenericModelSchema esm = server.getModelSchemaRegistry().getOrThrow("esm");
                Resource resource = server.getLoadedEsmModel().getResource();
                if (resource.getContents().isEmpty()) {
                    err.println("error the ESM model is empty");
                    return 2;
                }
                EObject root = resource.getContents().get(0);
                EsmClassDiagram gen = new EsmClassDiagram(o -> esm.getFqn(o).orElse(EsmClassDiagramName.of(o)));
                EObject target = root;
                if (scope != null) {
                    List<EObject> found = resolve(esm, resource, scope);
                    if (found.size() != 1) {
                        err.println(found.isEmpty() ? "error --scope: '" + scope + "' not found"
                            : "error --scope: '" + scope + "' is ambiguous");
                        if (!found.isEmpty()) {
                            err.println("valid " + found.stream().map(o -> esm.getFqn(o).orElse("?")).collect(Collectors.joining(" · ")));
                        } else {
                            err.println("fix use a FQN (query esm Package --select fqn), id:<xmi:id> or a unique short name");
                        }
                        return 2;
                    }
                    target = found.get(0);
                }
                List<Diagram> diagrams;
                if (target instanceof Namespace) {
                    List<EObject> elements = gen.collect(target, ks);
                    if (elements.isEmpty()) {
                        err.println("error nothing to draw in " + esm.getFqn(target).orElse("model") + " for --kinds " + kinds);
                        err.println("fix --kinds entity,enum,transfer,actor");
                        return 2;
                    }
                    diagrams = gen.split(elements, sp, ks, mb);
                } else {
                    Set<Kind> withSelf = EnumSet.copyOf(ks);
                    Kind own = EsmClassDiagram.kindOf(target);
                    if (own == null) {
                        err.println("error --scope: " + esm.getFqn(target).orElse(scope) + " is a "
                            + target.eClass().getName() + ", not a package or a drawable element");
                        err.println("valid a Model, Package, EntityType, TransferObjectType, EnumerationType or ActorType");
                        return 2;
                    }
                    withSelf.add(own);
                    Set<EObject> near = gen.neighbourhood(root, target, depth, withSelf);
                    diagrams = List.of(gen.draw(EsmClassDiagramName.of(target), near, ks, mb));
                }
                for (Diagram d : diagrams) {
                    if (d.edges() > MAX_EDGES || d.text().length() > MAX_TEXT) {
                        err.println("warn diagram " + d.title() + " has " + d.classes() + " classes / " + d.edges()
                            + " edges (Mermaid renders up to " + MAX_EDGES + " edges / " + MAX_TEXT + " chars)");
                        err.println("fix narrow it: --scope <package or element>, --split aggregate, or --members none");
                    }
                }
                if (diagrams.size() == 1 && !md) {
                    out.print(diagrams.get(0).text());
                } else {
                    out.println("# Mermaid diagrams: " + (scope == null ? "model" : scope));
                    out.println();
                    for (Diagram d : diagrams) {
                        out.println("## " + d.title());
                        out.println();
                        out.println("```mermaid");
                        out.print(d.text());
                        out.println("```");
                        out.println();
                    }
                }
                out.flush();
                return 0;
            } finally {
                server.getModelLock().unlock();
            }
        }

        static List<EObject> resolve(GenericModelSchema esm, Resource resource, String ref) {
            if (ref.startsWith("id:")) {
                EObject o = resource.getEObject(ref.substring(3));
                return o == null ? List.of() : List.of(o);
            }
            var byFqn = esm.resolve(ref);
            if (byFqn.isPresent()) return List.of(byFqn.get());
            if (ref.contains("::")) return List.of();
            return esm.resolveAll(ref);
        }

        private static <E extends Enum<E>> E parse(Class<E> type, String value, String option, PrintWriter err) {
            try {
                return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                err.println("error --" + option + ": '" + value + "' is not valid");
                err.println("valid " + Arrays.stream(type.getEnumConstants()).map(c -> c.name().toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(" · ")));
                return null;
            }
        }

        private static Set<Kind> parseKinds(String value, PrintWriter err) {
            Set<Kind> out = EnumSet.noneOf(Kind.class);
            for (String k : value.split(",")) {
                if (k.isBlank()) continue;
                Kind kind = parse(Kind.class, k, "kinds", err);
                if (kind == null) return null;
                out.add(kind);
            }
            if (out.isEmpty()) {
                err.println("error --kinds: empty");
                err.println("valid entity · enum · transfer · actor · operation");
                return null;
            }
            return out;
        }
    }

    @Command(
        name = "from",
        description = "Convert saved query/graphql JSON output (file, or - for stdin) to a Mermaid classDiagram. Runs without the daemon.",
        mixinStandardHelpOptions = true
    )
    public static class From implements Callable<Integer> {

        @Spec
        CommandSpec spec;

        @Parameters(index = "0", paramLabel = "<file|->", description = "JSON produced by query or graphql; - reads stdin")
        String input;

        InputStream stdin = System.in;

        @Override
        public Integer call() {
            PrintWriter out = spec.commandLine().getOut();
            PrintWriter err = spec.commandLine().getErr();
            String json;
            try {
                json = "-".equals(input)
                    ? new String(stdin.readAllBytes(), StandardCharsets.UTF_8)
                    : Files.readString(Path.of(input), StandardCharsets.UTF_8);
            } catch (Exception e) {
                err.println("error cannot read " + input + ": " + e.getMessage());
                return 2;
            }
            List<String> errors = MermaidFormatter.errors(json);
            if (!errors.isEmpty()) {
                errors.forEach(m -> err.println("error " + m));
                return 2;
            }
            out.println(MermaidFormatter.toMermaid(json));
            out.flush();
            return 0;
        }
    }

    /** Simple name of a named element (for titles and the FQN fallback). */
    static final class EsmClassDiagramName {
        static String of(EObject o) {
            return o instanceof NamedElement n && n.getName() != null ? n.getName() : o.eClass().getName();
        }
    }
}
