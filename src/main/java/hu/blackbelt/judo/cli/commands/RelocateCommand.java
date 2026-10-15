package hu.blackbelt.judo.cli.commands;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Moves an ESM element to a different parent (cut + paste through {@code EsmUtils.relocate}).
 * The element keeps its xmi:id and the references pointing at it; its FQN changes.
 *
 * <pre>
 *   relocate -f app::svc::Order::Order_Form::total --to app::svc::Order::Order_Form::Totals
 * </pre>
 */
@Command(
    name = "relocate",
    description = "Move an ESM element to a different parent (keeps its identity and inbound references)",
    mixinStandardHelpOptions = true
)
public class RelocateCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    /** Element to edit; positional (spec) or the deprecated hidden {@code -f/--fqn} alias. */
    private String fqn;

    @Parameters(index = "0", arity = "0..1", paramLabel = "<fqn>",
        description = "FQN, id:<xmi:id> or unique short name of the element")
    private void setFqn(String value) {
        this.fqn = value;
    }

    @Option(names = { "--fqn", "-f" }, hidden = true)
    private void setFqnOption(String value) {
        this.fqn = value;
    }

    @Option(names = { "--to" }, required = true, description = "FQN or id:<xmi:id> of the new parent")
    private String parent;

    @Option(names = { "--containment" }, description = "Containment of the new parent, if several accept the element")
    private String containment;

    static class PositionGroup {
        @Option(names = { "--index" }, description = "0-based index in the new parent's list (default: append)")
        Integer index;

        @Option(names = { "--before" }, description = "FQN of a sibling in the new parent; insert before it")
        String before;

        @Option(names = { "--after" }, description = "FQN of a sibling in the new parent; insert after it")
        String after;
    }

    @ArgGroup(exclusive = true, multiplicity = "0..1")
    PositionGroup position;

    @Option(names = { "--dry-run" }, description = "Run the relocate, report it, then undo it")
    private boolean dryRun;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Option(names = { "--brief" }, description = "Only output the new FQN (or error)")
    private boolean brief;

    @Override
    public Integer call() {
        if (fqn == null || fqn.isBlank()) {
            spec.commandLine().getErr().println("error <fqn> is required");
            spec.commandLine().getErr().println("fix relocate <fqn> --to <parent>");
            return FlatMutation.EXIT_REJECTED;
        }
        Map<String, Object> input = position == null ? new LinkedHashMap<>()
            : MoveCommand.positionInput(position.index, position.before, position.after);
        input.put("parent", parent);
        if (containment != null && !containment.isBlank()) input.put("containment", containment);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("in", input);
        String document = "mutation($fqn: String!, $in: RelocateInput!) { relocate(fqn: $fqn, input: $in) "
            + "{ success fqn type message index } }";
        return FlatMutation.run(spec.commandLine().getOut(), spec.commandLine().getErr(),
            document, variables, "relocate", dryRun, json, brief);
    }
}
