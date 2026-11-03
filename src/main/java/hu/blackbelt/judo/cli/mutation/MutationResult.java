package hu.blackbelt.judo.cli.mutation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Result of one mutation step, derived from an EMF Compare diff of the model state
 * before and after the step.
 *
 * <p>{@code exit} is 0 when the step was written (or would be, for a dry run) and
 * 2 when nothing was written.
 */
public final class MutationResult {

    /** One changed model element: change kind, FQN-like path and EClass (when known). */
    public record Change(String kind, String fqn, String eClass, String detail) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fqn", fqn);
            if (eClass != null) m.put("eClass", eClass);
            if (detail != null) m.put("detail", detail);
            return m;
        }
    }

    private final List<Change> created = new ArrayList<>();
    private final List<Change> changed = new ArrayList<>();
    private final List<Change> removed = new ArrayList<>();
    private final List<String> summary = new ArrayList<>();
    private final boolean dryRun;
    private final String comment;

    public MutationResult(String comment, boolean dryRun) {
        this.comment = comment;
        this.dryRun = dryRun;
    }

    /** Parses {@code EsmModelCompare.summarize} lines into created/changed/removed entries. */
    public static MutationResult fromSummary(String comment, boolean dryRun, List<String> lines) {
        MutationResult result = new MutationResult(comment, dryRun);
        for (String line : lines) {
            result.summary.add(line);
            String[] parts = line.split(" ", 3);
            String verb = parts[0];
            switch (verb) {
                case "created" -> result.created.add(entity("created", parts));
                case "deleted" -> result.removed.add(entity("removed", parts));
                default -> result.changed.add(new Change(verb, parts.length > 1 ? parts[1] : "",
                    null, parts.length > 2 ? parts[2] : null));
            }
        }
        return result;
    }

    private static Change entity(String kind, String[] parts) {
        String eClass = parts.length > 1 ? parts[1] : null;
        String rest = parts.length > 2 ? parts[2] : "";
        String fqn = rest;
        String detail = null;
        int paren = rest.indexOf(" (+");
        if (paren >= 0) {
            fqn = rest.substring(0, paren);
            detail = rest.substring(paren + 2, rest.length() - 1);
        }
        return new Change(kind, fqn, eClass, detail);
    }

    public boolean isEmpty() {
        return created.isEmpty() && changed.isEmpty() && removed.isEmpty();
    }

    public List<Change> getCreated() { return created; }
    public List<Change> getChanged() { return changed; }
    public List<Change> getRemoved() { return removed; }
    public List<String> getSummary() { return summary; }
    public boolean isDryRun() { return dryRun; }
    public String getComment() { return comment; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("comment", comment);
        m.put("dryRun", dryRun);
        m.put("created", created.stream().map(Change::toMap).toList());
        m.put("changed", changed.stream().map(Change::toMap).toList());
        m.put("removed", removed.stream().map(Change::toMap).toList());
        m.put("summary", summary);
        return m;
    }
}
