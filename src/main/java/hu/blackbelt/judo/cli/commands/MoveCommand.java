package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for reordering an ESM element within its current parent's
 * containment list. Same-parent only; for moving an element to a different
 * parent use a delete+create sequence.
 *
 * <p>Exactly one of {@code --index}, {@code --before}, {@code --after} must
 * be supplied. The server validates this and returns a structured error if
 * more than one is given.
 *
 * <p>Examples:
 * <pre>
 *   judo move --fqn "demo::Form::field1" --index 2
 *   judo move --fqn "demo::Form::field1" --before "demo::Form::field3"
 *   judo move --fqn "demo::Form::field1" --after  "demo::Form::field3"
 * </pre>
 */
@Command(
    name = "move",
    description = "Move an ESM element to a new position within its parent",
    mixinStandardHelpOptions = true
)
public class MoveCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(MoveCommand.class);

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--fqn", "-f" },
        required = true,
        description = "Fully Qualified Name of the element to move"
    )
    private String fqn;

    /** Mutually-exclusive target position. */
    static class PositionGroup {
        @Option(
            names = { "--index" },
            description = "0-based target index in the parent's containment list"
        )
        Integer index;

        @Option(
            names = { "--before" },
            description = "FQN of an existing sibling; move immediately before it"
        )
        String before;

        @Option(
            names = { "--after" },
            description = "FQN of an existing sibling; move immediately after it"
        )
        String after;
    }

    @ArgGroup(exclusive = true, multiplicity = "1")
    PositionGroup position;

    @Option(
        names = { "--brief" },
        description = "Only output the resulting FQN (or error)"
    )
    private boolean brief;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        try {
            if (fqn == null || fqn.isBlank()) {
                LOG.error("FQN is required");
                return 1;
            }
            ModelSchemaRegistry registry = getSchemaRegistry();
            if (registry == null || !registry.hasSchema("esm")) {
                LOG.error("ESM model is not loaded.");
                return 1;
            }

            String mutation = buildMutation();
            if (!brief) {
                spec.commandLine().getOut().println("# GraphQL: " + mutation);
            }

            JudoModelServer server = getServer();
            CrossModelSchema schema = server.getCrossModelSchema();
            String result = schema.execute(mutation);

            if (brief) {
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has("move")) {
                    var f = data.get("move").get("fqn");
                    if (f != null) {
                        spec.commandLine().getOut().println(f.asText());
                    }
                }
            } else {
                spec.commandLine().getOut().println(result);
            }

            var jsonResult = objectMapper.readTree(result);
            if (jsonResult.has("errors")) return 1;
            var data = jsonResult.get("data");
            if (data != null && data.has("move")) {
                var success = data.get("move").get("success");
                if (success != null && !success.asBoolean()) return 1;
            }
            return 0;
        } catch (Exception e) {
            LOG.error("Move failed: {}", e.getMessage());
            LOG.debug("Stack trace:", e);
            return 1;
        }
    }

    private String buildMutation() {
        StringBuilder mutation = new StringBuilder();
        mutation.append("mutation { move(fqn: \"").append(escapeGraphQL(fqn)).append("\", input: { ");
        if (position.index != null) {
            mutation.append("index: ").append(position.index);
        } else if (position.before != null && !position.before.isBlank()) {
            mutation.append("before: \"").append(escapeGraphQL(position.before)).append("\"");
        } else if (position.after != null && !position.after.isBlank()) {
            mutation.append("after: \"").append(escapeGraphQL(position.after)).append("\"");
        }
        mutation.append(" }) { success fqn type message index } }");
        return mutation.toString();
    }
}
