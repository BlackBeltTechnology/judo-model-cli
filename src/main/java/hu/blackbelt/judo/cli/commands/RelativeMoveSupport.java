package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import org.slf4j.Logger;
import picocli.CommandLine.Model.CommandSpec;

/**
 * Shared execution support for {@link MoveUpCommand} and
 * {@link MoveDownCommand}. Encapsulates the GraphQL mutation construction,
 * server invocation, and exit-code handling so the two command classes stay
 * declarative.
 */
final class RelativeMoveSupport {

    private RelativeMoveSupport() {}

    /**
     * Executes a {@code moveUp} or {@code moveDown} mutation.
     *
     * @param spec       picocli command spec (for output stream)
     * @param fqn        FQN of the element to move
     * @param opName     {@code "moveUp"} or {@code "moveDown"}
     * @param brief      if true, only emit the resulting FQN on success
     * @param objectMapper used to parse the JSON response
     * @param log        logger of the calling command
     * @return picocli-style exit code (0 success, 1 failure)
     */
    static int execute(
        CommandSpec spec,
        String fqn,
        String opName,
        boolean brief,
        ObjectMapper objectMapper,
        Logger log
    ) {
        try {
            if (fqn == null || fqn.isBlank()) {
                log.error("FQN is required");
                return 1;
            }
            ModelSchemaRegistry registry = getSchemaRegistry();
            if (registry == null || !registry.hasSchema("esm")) {
                log.error("ESM model is not loaded.");
                return 1;
            }

            String mutation =
                "mutation { " +
                opName +
                "(fqn: \"" +
                escapeGraphQL(fqn) +
                "\") { success fqn type message index } }";

            if (!brief) {
                spec.commandLine().getOut().println("# GraphQL: " + mutation);
            }

            JudoModelServer server = getServer();
            CrossModelSchema schema = server.getCrossModelSchema();
            String result = schema.execute(mutation);

            if (brief) {
                var jsonResult = objectMapper.readTree(result);
                var data = jsonResult.get("data");
                if (data != null && data.has(opName)) {
                    var f = data.get(opName).get("fqn");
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
            if (data != null && data.has(opName)) {
                var success = data.get(opName).get("success");
                if (success != null && !success.asBoolean()) return 1;
            }
            return 0;
        } catch (Exception e) {
            log.error("{} failed: {}", opName, e.getMessage());
            log.debug("Stack trace:", e);
            return 1;
        }
    }
}
