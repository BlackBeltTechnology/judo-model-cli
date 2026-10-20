package hu.blackbelt.judo.cli.commands;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Creates a transfer object's pages and populates them from its members, like the
 * Designer ({@code EsmUtils.addAllPages} + {@code addFeaturesToRepresentations}).
 * Idempotent: members already placed are not duplicated.
 *
 * <pre>
 *   fill app::svc::Order
 *   fill app::svc::OrderInput --pages form
 * </pre>
 */
@Command(
    name = "fill",
    description = "Create and populate a transfer object's view/form/table from its members",
    mixinStandardHelpOptions = true
)
public class FillCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Parameters(index = "0", description = "FQN, id:<xmi:id> or unique short name of the transfer object")
    private String fqn;

    @Option(names = { "--pages" }, split = ",", description = "Subset of view,form,table (default: all)")
    private List<String> pages;

    @Option(names = { "--dry-run" }, description = "Run the fill, report it, then undo it")
    private boolean dryRun;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Override
    public Integer call() {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("pages", pages);
        String document = "mutation($fqn: String!, $pages: [String]) { fill(fqn: $fqn, pages: $pages) "
            + "{ success fqn type message index } }";
        return FlatMutation.run(spec.commandLine().getOut(), spec.commandLine().getErr(),
            document, variables, "fill", dryRun, json, false);
    }
}
