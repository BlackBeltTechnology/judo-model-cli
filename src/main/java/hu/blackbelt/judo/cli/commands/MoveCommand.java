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
 * Reorders an ESM element within its current parent's containment list
 * ({@code EsmUtils.move}). To change the parent use {@code relocate}.
 *
 * <pre>
 *   move -f demo::Form::field1 --index 2
 *   move -f demo::Form::field1 --before demo::Form::field3
 * </pre>
 */
@Command(
    name = "move",
    description = "Reorder an ESM element within its parent (use relocate to change the parent)",
    mixinStandardHelpOptions = true
)
public class MoveCommand implements Callable<Integer> {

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

    /** Mutually-exclusive target position. */
    static class PositionGroup {
        @Option(names = { "--index" }, description = "0-based target index in the parent's containment list")
        Integer index;

        @Option(names = { "--before" }, description = "FQN of an existing sibling; move immediately before it")
        String before;

        @Option(names = { "--after" }, description = "FQN of an existing sibling; move immediately after it")
        String after;
    }

    @ArgGroup(exclusive = true, multiplicity = "1")
    PositionGroup position;

    @Option(names = { "--dry-run" }, description = "Run the move, report it, then undo it")
    private boolean dryRun;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Option(names = { "--brief" }, description = "Only output the resulting FQN (or error)")
    private boolean brief;

    @Override
    public Integer call() {
        if (fqn == null || fqn.isBlank()) {
            spec.commandLine().getErr().println("error <fqn> is required");
            spec.commandLine().getErr().println("fix move <fqn> --index <n>");
            return FlatMutation.EXIT_REJECTED;
        }
        Map<String, Object> input = positionInput(position.index, position.before, position.after);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("in", input);
        String document = "mutation($fqn: String!, $in: MoveInput!) { move(fqn: $fqn, input: $in) "
            + "{ success fqn type message index fromIndex } }";
        return FlatMutation.run(spec.commandLine().getOut(), spec.commandLine().getErr(),
            document, variables, "move", dryRun, json, brief);
    }

    static Map<String, Object> positionInput(Integer index, String before, String after) {
        Map<String, Object> input = new LinkedHashMap<>();
        if (index != null) input.put("index", index);
        else if (before != null && !before.isBlank()) input.put("before", before);
        else if (after != null && !after.isBlank()) input.put("after", after);
        return input;
    }
}
