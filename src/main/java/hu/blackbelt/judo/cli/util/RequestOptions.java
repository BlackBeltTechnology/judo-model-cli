package hu.blackbelt.judo.cli.util;

import java.util.List;
import java.util.Optional;

/**
 * Options of the request running on this thread ({@code -q}, {@code --mermaid}, {@code --no-check}).
 *
 * <p>The daemon parses every request into one shared {@code JudoModelServer} object, so its
 * picocli fields are overwritten by concurrent requests. Commands read these per-request values
 * instead; outside a request (no {@link #open}) there is no value and the caller falls back.
 */
public final class RequestOptions implements AutoCloseable {

    private record Flags(boolean quiet, boolean mermaid, boolean noCheck) {
    }

    private static final ThreadLocal<Flags> CURRENT = new ThreadLocal<>();

    private RequestOptions() {
    }

    /** Binds the flags of {@code args} (anywhere in the line) to the current thread. */
    public static RequestOptions open(List<String> args) {
        CURRENT.set(new Flags(RequestLogging.quiet(args), args.contains("--mermaid"), args.contains("--no-check")));
        return new RequestOptions();
    }

    public static Optional<Boolean> quiet() {
        return Optional.ofNullable(CURRENT.get()).map(Flags::quiet);
    }

    public static Optional<Boolean> mermaid() {
        return Optional.ofNullable(CURRENT.get()).map(Flags::mermaid);
    }

    /** {@code --no-check}: skip the post-edit validation (bulk edits; run {@code validate} at the end). */
    public static boolean noCheck() {
        return Optional.ofNullable(CURRENT.get()).map(Flags::noCheck).orElse(false);
    }

    @Override
    public void close() {
        CURRENT.remove();
    }
}
