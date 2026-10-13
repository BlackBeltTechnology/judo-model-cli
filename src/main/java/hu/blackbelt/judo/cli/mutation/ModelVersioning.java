package hu.blackbelt.judo.cli.mutation;

import hu.blackbelt.judo.meta.esm.runtime.EsmModelCompare;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Git-backed model versions (DECISIONS [51]). Git commits are the durable versions;
 * the commit message has an intent section (editing-session comments) and a change
 * section ({@link EsmModelCompare#summarize}). No transaction journal is persisted.
 */
public final class ModelVersioning {

    /** Result of a git invocation. */
    public record GitResult(int exit, String out) {
        public boolean ok() {
            return exit == 0;
        }
    }

    private ModelVersioning() {}

    /** Builds the commit message: subject, intent section, change section. */
    public static String commitMessage(List<String> intent, List<String> changes) {
        StringBuilder msg = new StringBuilder();
        String subject = intent.isEmpty() ? "Update ESM model" : firstLine(intent.get(0));
        if (intent.size() > 1) subject += " (+" + (intent.size() - 1) + " more)";
        msg.append(truncate(subject, 72)).append("\n\n");
        msg.append("Intent:\n");
        if (intent.isEmpty()) msg.append("- (no recorded steps)\n");
        for (String line : intent) {
            msg.append(line.startsWith("  - ") ? line : "- " + line).append('\n');
        }
        msg.append("\nChanges:\n");
        if (changes.isEmpty()) msg.append("- (no model changes)\n");
        for (String line : changes) msg.append("- ").append(line).append('\n');
        return msg.toString();
    }

    /** Diff of the last committed state of {@code modelFile} against {@code working}. */
    public static List<String> changesSinceHead(Path modelFile, Resource working) throws IOException {
        Optional<byte[]> head = headBytes(modelFile);
        if (head.isEmpty()) {
            return List.of("created model " + modelFile.getFileName());
        }
        Resource previous = ModelSnapshots.load(head.get(), working.getURI());
        return EsmModelCompare.summarize(EsmModelCompare.diff(previous, working));
    }

    /** Whether {@code modelFile} is inside a git work tree. */
    public static boolean inGitRepo(Path modelFile) {
        return git(dir(modelFile), "rev-parse", "--is-inside-work-tree").ok();
    }

    /** Stages and commits only {@code modelFile} with {@code message}. */
    public static GitResult commit(Path modelFile, String message) throws IOException {
        Path dir = dir(modelFile);
        GitResult add = git(dir, "add", "--", modelFile.toAbsolutePath().toString());
        if (!add.ok()) return add;
        Path msgFile = Files.createTempFile("judo-commit", ".txt");
        try {
            Files.writeString(msgFile, message, StandardCharsets.UTF_8);
            return git(dir, "commit", "-F", msgFile.toString(), "--only", "--",
                modelFile.toAbsolutePath().toString());
        } finally {
            Files.deleteIfExists(msgFile);
        }
    }

    private static Optional<byte[]> headBytes(Path modelFile) {
        Path dir = dir(modelFile);
        GitResult top = git(dir, "rev-parse", "--show-toplevel");
        if (!top.ok()) return Optional.empty();
        String rel;
        try {
            // real paths: the git top-level is canonical (e.g. /private/var on macOS)
            Path root = Path.of(top.out().trim()).toRealPath();
            rel = root.relativize(modelFile.toRealPath()).toString().replace('\\', '/');
        } catch (IOException e) {
            return Optional.empty();
        }
        try {
            Process p = new ProcessBuilder("git", "show", "HEAD:" + rel).directory(dir.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[] bytes;
            try (InputStream in = p.getInputStream()) {
                bytes = in.readAllBytes();
            }
            return p.waitFor() == 0 ? Optional.of(bytes) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    static GitResult git(Path dir, String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        cmd.addAll(List.of(args));
        try {
            Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                in.transferTo(out);
            }
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return new GitResult(124, "git timed out");
            }
            return new GitResult(p.exitValue(), out.toString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new GitResult(127, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new GitResult(130, "interrupted");
        }
    }

    private static Path dir(Path modelFile) {
        Path parent = modelFile.toAbsolutePath().getParent();
        return parent != null ? parent : Path.of(".").toAbsolutePath();
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    /** Loads a model state file as an independent resource (merge inputs). */
    public static Resource loadFile(Path file, URI uri) throws IOException {
        return ModelSnapshots.load(Files.readAllBytes(file), uri);
    }
}
