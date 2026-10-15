package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Command for deleting ESM elements.
 */
@Command(
    name = "delete",
    description = "Delete an ESM element by FQN",
    mixinStandardHelpOptions = true
)
public class DeleteCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        DeleteCommand.class
    );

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

    @Option(
        names = { "--cascade", "--force" },
        description = "Delete even if referenced; removes the inbound references (--force is a deprecated alias)"
    )
    private boolean force;

    @Option(names = { "--empty-pages" },
        description = "Remove the empty view/form/table of <fqn> (a TO, or every TO in a package/model); keeps <fqn>")
    private boolean emptyPages;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Option(
        names = { "--dry-run" },
        description = "Run the delete, report what it would remove, then undo it"
    )
    private boolean dryRun;

    @Option(
        names = { "--brief" },
        description = "Only output success/failure (no details)"
    )
    private boolean brief;

    @Option(names = { "--yes", "-y" }, description = "Deprecated; deletes no longer need confirmation (use --dry-run to preview)")
    private boolean skipConfirmation;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        java.io.PrintWriter out = spec.commandLine().getOut();
        java.io.PrintWriter err = spec.commandLine().getErr();
        if (fqn == null || fqn.isBlank()) {
            err.println("error <fqn> is required");
            err.println("fix delete <fqn> ...");
            return FlatMutation.EXIT_REJECTED;
        }
        String document = "mutation($fqn: String!, $cascade: Boolean, $emptyPages: Boolean) { delete(fqn: $fqn, "
            + "cascade: $cascade, emptyPages: $emptyPages) { success deletedFqn message } }";
        java.util.Map<String, Object> variables = new java.util.LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("cascade", force);
        variables.put("emptyPages", emptyPages);
        return FlatMutation.run(out, err, document, variables, "delete", dryRun, json, brief);
    }

    public String getFqn() {
        return fqn;
    }

    /**
     * Checks if force mode is enabled.
     *
     * @return true if force deletion is enabled
     */
    public boolean isForce() {
        return force;
    }

    /**
     * Checks if dry run mode is enabled.
     *
     * @return true if dry run
     */
    public boolean isDryRun() {
        return dryRun;
    }

    /**
     * Checks if quiet mode is enabled.
     *
     * @return true if brief
     */
    public boolean isBrief() {
        return brief;
    }

    /**
     * Checks if confirmation should be skipped.
     *
     * @return true if confirmation should be skipped
     */
    public boolean isSkipConfirmation() {
        return skipConfirmation;
    }
}
