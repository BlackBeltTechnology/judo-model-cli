package hu.blackbelt.judo.cli.commands;

import static hu.blackbelt.judo.cli.util.CommandUtils.escapeGraphQL;
import static hu.blackbelt.judo.cli.util.CommandUtils.getSchemaRegistry;
import static hu.blackbelt.judo.cli.util.CommandUtils.getServer;
import static hu.blackbelt.judo.cli.util.CommandUtils.parseAttributeValue;

import com.fasterxml.jackson.databind.ObjectMapper;
import hu.blackbelt.judo.cli.JudoModelServer;
import hu.blackbelt.judo.cli.graphql.CrossModelSchema;
import hu.blackbelt.judo.cli.graphql.ModelSchemaRegistry;
import hu.blackbelt.judo.cli.util.MermaidFormatter;
import java.io.PrintWriter;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Command for creating new ESM elements.
 */
@Command(
    name = "create",
    description = "Create a new ESM element",
    mixinStandardHelpOptions = true
)
public class CreateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        CreateCommand.class
    );

    @Spec
    CommandSpec spec;

    @Option(
        names = { "--type", "-t" },
        required = true,
        description = "Type of element to create (e.g., EntityType, DataMember, EnumType)"
    )
    private String type;

    @Option(
        names = { "--name", "-n" },
        description = "Name of the new element (default: a unique name chosen like the Designer)"
    )
    private String name;

    @Option(
        names = { "--namespace", "--ns" },
        description = "Namespace FQN where the element will be created (e.g., demo::types)"
    )
    private String namespace;

    @Option(
        names = { "--set", "-s" },
        description = "Field to set (format: key=value; a,b replaces a list). Can be specified multiple times."
    )
    private List<String> attributes;

    @Option(
        names = { "--description", "-d" },
        description = "Description for the new element"
    )
    private String description;

    /**
     * Optional positional placement — mutually exclusive group. When none
     * are supplied the element is appended to the end of the parent's
     * containment list (legacy behavior).
     */
    static class PositionGroup {
        @Option(
            names = { "--index" },
            description = "0-based insertion index in the parent's containment list. Mutually exclusive with --before/--after."
        )
        Integer index;

        @Option(
            names = { "--before" },
            description = "FQN of an existing sibling; insert the new element immediately before it. Mutually exclusive with --index/--after."
        )
        String before;

        @Option(
            names = { "--after" },
            description = "FQN of an existing sibling; insert the new element immediately after it. Mutually exclusive with --index/--before."
        )
        String after;
    }

    @picocli.CommandLine.ArgGroup(exclusive = true, multiplicity = "0..1")
    PositionGroup position;

    @Option(
        names = { "--dry-run" },
        description = "Run the create, report what it would change, then undo it"
    )
    private boolean dryRun;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Option(
        names = { "--brief" },
        description = "Only output the FQN of the created element (or error)"
    )
    private boolean brief;

    @Option(names = { "--schema" }, arity = "0..1", fallbackValue = SchemaOption.ALL, paramLabel = "<field>",
        description = "Describe the fields (and with a context: valid values); --schema <field> prints one full list. Changes nothing.")
    private String schema;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        if (schema != null) {
            return SchemaOption.forCreate(out, err, type, namespace, schema, json);
        }
        if (type == null || type.isBlank() || namespace == null || namespace.isBlank()) {
            err.println("error -t <Type> and --ns <parentFqn> are required");
            return FlatMutation.EXIT_REJECTED;
        }
        Map<String, Object> slot = new LinkedHashMap<>();
        slot.put("container", namespace);
        if (name != null && !name.isBlank()) slot.put("name", name);
        if (description != null && !description.isBlank()) slot.put("description", description);
        if (position != null) {
            if (position.index != null) slot.put("index", position.index);
            else if (position.before != null) slot.put("before", position.before);
            else if (position.after != null) slot.put("after", position.after);
        }
        try {
            slot.putAll(FlatMutation.typed(SchemaOption.esmClass(type), FlatMutation.pairs(attributes)));
        } catch (IllegalArgumentException e) {
            for (String line : e.getMessage().split("\n")) err.println(line);
            return FlatMutation.EXIT_REJECTED;
        }
        String slotName = toCamelCase(type);
        String inputType = type + "CreateInput";
        String document = "mutation($in: " + inputType + "!) { create(input: { " + slotName
            + ": $in }) { success fqn type message index } }";
        return FlatMutation.run(out, err, document, Map.of("in", slot), "create", dryRun, json, brief);
    }

    /**
     * Converts a PascalCase type name to camelCase slot name.
     * Example: "EntityType" -> "entityType"
     */
    private String toCamelCase(String pascalCase) {
        if (pascalCase == null || pascalCase.isEmpty()) {
            return pascalCase;
        }
        return (
            Character.toLowerCase(pascalCase.charAt(0)) +
            pascalCase.substring(1)
        );
    }

    /**
     * Gets the element type.
     *
     * @return the type
     */
    public String getType() {
        return type;
    }

    /**
     * Gets the element name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the namespace.
     *
     * @return the namespace FQN
     */
    public String getNamespace() {
        return namespace;
    }

    /**
     * Gets the additional attributes.
     *
     * @return the attributes map
     */
    public List<String> getAttributes() {
        return attributes;
    }

    /**
     * Gets the description.
     *
     * @return the description
     */
    public String getDescription() {
        return description;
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
     * Checks if brief mode is enabled.
     *
     * @return true if brief
     */
    public boolean isBrief() {
        return brief;
    }
}
