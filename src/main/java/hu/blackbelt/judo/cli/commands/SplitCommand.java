package hu.blackbelt.judo.cli.commands;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Splits a container in two Groups, like the Designer's "Split horizontally / vertically"
 * ({@code EsmUtils.splitContainer}).
 *
 * <pre>
 *   split app::svc::OrderView::OrderView_View_Edit --layout VERTICAL     # Top + Bottom
 *   split app::svc::OrderView::OrderView_View_Edit --layout HORIZONTAL   # Left + Right
 * </pre>
 */
@Command(
    name = "split",
    description = "Split a container in two Groups; existing components move into the first",
    mixinStandardHelpOptions = true
)
public class SplitCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Parameters(index = "0", description = "FQN, id:<xmi:id> or unique short name of the container")
    private String fqn;

    @Option(names = { "--layout" }, required = true,
        description = "VERTICAL (Top/Bottom) or HORIZONTAL (Left/Right)")
    private String layout;

    @Option(names = { "--dry-run" }, description = "Run the split, report it, then undo it")
    private boolean dryRun;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Override
    public Integer call() {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("layout", layout);
        String document = "mutation($fqn: String!, $layout: String!) { split(fqn: $fqn, layout: $layout) "
            + "{ success fqn type message index } }";
        return FlatMutation.run(spec.commandLine().getOut(), spec.commandLine().getErr(),
            document, variables, "split", dryRun, json, false);
    }
}
