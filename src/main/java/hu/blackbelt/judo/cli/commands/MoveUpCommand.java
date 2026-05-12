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
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for moving an ESM element one position toward index 0 in its
 * parent's containment list. No-op at index 0 (returns success with the
 * unchanged index).
 *
 * <p>When the element's EClass declares a native {@code moveUp()} EOperation
 * (Component, Column, Filter, MenuItem, DataFeature, RelationFeature,
 * Operation \u2014 see esm.genmodel), the server invokes it via {@code eInvoke}
 * preserving non-obvious side effects such as the {@code MenuItem}
 * cross-group jump.
 */
@Command(
    name = "moveUp",
    aliases = { "move-up" },
    description = "Move an ESM element one position toward index 0",
    mixinStandardHelpOptions = true
)
public class MoveUpCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(MoveUpCommand.class);

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--fqn", "-f" },
        required = true,
        description = "Fully Qualified Name of the element to move up"
    )
    private String fqn;

    @Option(
        names = { "--brief" },
        description = "Only output the resulting FQN (or error)"
    )
    private boolean brief;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        return RelativeMoveSupport.execute(
            spec,
            fqn,
            "moveUp",
            brief,
            objectMapper,
            LOG
        );
    }
}
