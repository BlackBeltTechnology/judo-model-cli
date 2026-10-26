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
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Command for updating existing ESM elements.
 */
@Command(
    name = "update",
    description = "Update an existing ESM element by FQN",
    mixinStandardHelpOptions = true
)
public class UpdateCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(
        UpdateCommand.class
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
        names = { "--set", "-s" },
        description = "Field to set (key=value). a,b replaces a list; \"\" is an empty string; null is rejected (use --unset)."
    )
    private List<String> attributes;

    @Option(
        names = { "--name", "-n" },
        description = "New name for the element (shorthand for --set name=...)"
    )
    private String newName;

    @Option(
        names = { "--description", "-d" },
        description = "New description for the element"
    )
    private String description;

    @Option(
        names = { "--unset", "-u" },
        description = "Fields to unset (EMF eUnset). Can be specified multiple times.",
        split = ","
    )
    private String[] unsetAttributes;

    @Option(names = { "--add" }, description = "Append to a list field (key=value[,value]); "
        + "`--add feature --feature a,b [--as role]` places features into a container.")
    private List<String> addValues;

    @Option(names = { "--feature" }, split = ",", paramLabel = "<name>",
        description = "With --add feature: short names of the container TO's attributes, relations or operations")
    private List<String> features;

    @Option(names = { "--as" }, paramLabel = "<role>",
        description = "With --add feature: column|filter (table attribute), rowAction|tableAction|bulkAction (table operation)")
    private String role;

    @Option(names = { "--remove" }, description = "Remove from a list field (key=value[,value]).")
    private List<String> removeValues;

    @Option(names = { "--clear" }, description = "Empty a list field.", split = ",")
    private String[] clearFields;

    @Option(names = { "--json" }, description = "Print the full JSON response")
    private boolean json;

    @Option(
        names = { "--dry-run" },
        description = "Run the update, report what it would change, then undo it"
    )
    private boolean dryRun;

    @Option(
        names = { "--brief" },
        description = "Only output the FQN of the updated element (or error)"
    )
    private boolean brief;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Option(names = { "--schema" }, arity = "0..1", fallbackValue = SchemaOption.ALL, paramLabel = "<field>",
        description = "Describe the fields (and with a context: valid values); --schema <field> prints one full list. Changes nothing.")
    private String schema;

    /** {@code update <container> --add feature --feature a,b [--as role]} (Slice 2, DECISIONS [39]). */
    private Integer placeFeatures(PrintWriter out, PrintWriter err) {
        if (addValues.size() > 1 || attributes != null || unsetAttributes != null || removeValues != null
                || clearFields != null) {
            err.println("error --add feature places features only; run other changes as a separate update");
            return FlatMutation.EXIT_REJECTED;
        }
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("features", features == null ? List.of() : features);
        variables.put("as", role);
        String document = "mutation($fqn: String!, $features: [String]!, $as: String) { place(fqn: $fqn, "
            + "features: $features, as: $as) { success fqn type message index } }";
        return FlatMutation.run(out, err, document, variables, "place", dryRun, json, brief);
    }

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        if (schema != null && fqn != null && !fqn.isBlank()) {
            return SchemaOption.forUpdate(out, err, fqn, schema, json);
        }
        if (fqn == null || fqn.isBlank()) {
            err.println("error <fqn> is required");
            err.println("fix update <fqn> ...");
            return FlatMutation.EXIT_REJECTED;
        }
        if (addValues != null && addValues.contains("feature")) {
            return placeFeatures(out, err);
        }
        Map<String, Object> slot = new LinkedHashMap<>();
        try {
            if (newName != null && !newName.isBlank()) slot.put("name", newName);
            if (description != null) slot.put("description", description);
            slot.putAll(FlatMutation.pairs(attributes));
            if (unsetAttributes != null && unsetAttributes.length > 0) slot.put("_unset", List.of(unsetAttributes));
            if (clearFields != null && clearFields.length > 0) slot.put("_clear", List.of(clearFields));
            if (addValues != null && !addValues.isEmpty()) slot.put("_add", FlatMutation.listOps(addValues));
            if (removeValues != null && !removeValues.isEmpty()) slot.put("_remove", FlatMutation.listOps(removeValues));
        } catch (IllegalArgumentException e) {
            for (String line : e.getMessage().split("\\n")) err.println(line.startsWith("error") || line.startsWith("fix") ? line : "error " + line);
            return FlatMutation.EXIT_REJECTED;
        }
        if (slot.isEmpty()) {
            err.println("error no change given\nfix use --set, --unset, --add, --remove, --clear or --name");
            return FlatMutation.EXIT_REJECTED;
        }
        String type;
        try {
            type = resolveTypeFromFqn();
        } catch (Exception e) {
            err.println("error " + e.getMessage());
            return FlatMutation.EXIT_REJECTED;
        }
        if (type == null) {
            err.println("error element not found: " + fqn);
            return FlatMutation.EXIT_REJECTED;
        }
        String document = "mutation($fqn: String!, $in: " + type + "UpdateInput!) { update(fqn: $fqn, input: { "
            + toCamelCase(type) + ": $in }) { success fqn type message index } }";
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("fqn", fqn);
        variables.put("in", FlatMutation.typed(SchemaOption.esmClass(type), slot));
        return FlatMutation.run(out, err, document, variables, "update", dryRun, json, brief);
    }

    /** Resolves the element's EClass name (accepts FQN, id:<xmi:id> or unique short name). */
    private String resolveTypeFromFqn() {
        return FlatMutation.resolveType(fqn);
    }

    private String toCamelCase(String pascalCase) {
        if (pascalCase == null || pascalCase.isEmpty()) return pascalCase;
        return (
            Character.toLowerCase(pascalCase.charAt(0)) + pascalCase.substring(1)
        );
    }

    /**
     * Gets the FQN of the element to update.
     *
     * @return the FQN
     */
    public String getFqn() {
        return fqn;
    }

    /**
     * Gets the new name.
     *
     * @return the new name, or null if not changing
     */
    public String getNewName() {
        return newName;
    }

    /**
     * Gets the additional attributes to set.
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
     * Gets the attributes to unset.
     *
     * @return the unset attributes array
     */
    public String[] getUnsetAttributes() {
        return unsetAttributes;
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
}
