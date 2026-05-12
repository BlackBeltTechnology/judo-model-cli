package hu.blackbelt.judo.cli.commands;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for moving an ESM element one position toward the end of its
 * parent's containment list. No-op at the last index. See {@link MoveUpCommand}
 * for shared semantics.
 */
@Command(
    name = "moveDown",
    aliases = { "move-down" },
    description = "Move an ESM element one position toward the end of the parent's list",
    mixinStandardHelpOptions = true
)
public class MoveDownCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(MoveDownCommand.class);

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--fqn", "-f" },
        required = true,
        description = "Fully Qualified Name of the element to move down"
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
            "moveDown",
            brief,
            objectMapper,
            LOG
        );
    }
}
