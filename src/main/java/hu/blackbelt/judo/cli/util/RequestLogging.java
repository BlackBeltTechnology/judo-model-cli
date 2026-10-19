package hu.blackbelt.judo.cli.util;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.core.spi.FilterReply;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.Marker;

/**
 * Routes the daemon's log lines to the client that asked for them.
 *
 * <p>Each request gets an MDC id, its own level and its own appender. Nothing touches the shared
 * root level, so concurrent requests keep their own verbosity and never see each other's lines.
 * {@code -v} lowers only {@code hu.blackbelt.judo.cli} loggers to DEBUG; libraries (EMF, Epsilon,
 * transforms) stay at INFO. Every log line is prefixed {@value #PREFIX}; the client prints those
 * to stderr, so stdout carries only the command result.
 *
 * <p>Library worker threads carry no MDC id; their lines go to every open request (never to a
 * request from a known background daemon thread).
 */
public final class RequestLogging implements AutoCloseable {

    public static final String MDC_KEY = "judoRequest";
    public static final String PREFIX = "LOG:";
    public static final String CLI_LOGGERS = "hu.blackbelt.judo.cli";

    /** Daemon-owned threads whose lines belong in the server log only. */
    private static final Set<String> BACKGROUND_PREFIXES =
        Set.of("persistence-thread", "derived-model-watcher", "file-watcher-");

    private static final Map<String, Level> LEVELS = new ConcurrentHashMap<>();
    private static volatile boolean installed;

    private final String id;
    private final RequestAppender appender;
    private final Logger root;

    private RequestLogging(String id, RequestAppender appender, Logger root) {
        this.id = id;
        this.appender = appender;
        this.root = root;
    }

    /** INFO by default, DEBUG with -v, WARN with -q. */
    public static Level levelFor(boolean verbose, boolean quiet) {
        return quiet ? Level.WARN : verbose ? Level.DEBUG : Level.INFO;
    }

    /**
     * Process-wide level (client JVM, daemon start): CLI loggers get {@code level}, everything else
     * never goes below INFO, so -v does not turn on EMF/Epsilon/transform debug.
     */
    public static void applyProcessLevel(Level level) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)
            .setLevel(level.isGreaterOrEqual(Level.INFO) ? level : Level.INFO);
        context.getLogger(CLI_LOGGERS).setLevel(level);
    }

    public static boolean verbose(List<String> args) {
        return args.contains("-v") || args.contains("--verbose");
    }

    public static boolean quiet(List<String> args) {
        return args.contains("-q") || args.contains("--quiet");
    }

    /** The error text when -v and -q are both given, else null. */
    public static String conflict(List<String> args) {
        return verbose(args) && quiet(args) ? "-v and -q exclude each other" : null;
    }

    /**
     * Starts a request on the current thread: tags it, applies {@code level}, and copies its log
     * lines (and untagged worker lines) to {@code out} as {@code LOG:[LEVEL] msg}.
     */
    public static RequestLogging open(PrintWriter out, Level level) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        install(context);
        String id = UUID.randomUUID().toString();
        LEVELS.put(id, level);
        MDC.put(MDC_KEY, id);
        RequestAppender appender = new RequestAppender(id, level, out);
        appender.setContext(context);
        appender.setName("request-" + id);
        appender.start();
        Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.addAppender(appender);
        return new RequestLogging(id, appender, root);
    }

    @Override
    public void close() {
        root.detachAppender(appender);
        appender.stop();
        LEVELS.remove(id);
        MDC.remove(MDC_KEY);
    }

    /** CLI loggers get the requested level; libraries never go below INFO. */
    private static Level threshold(Level requested, String loggerName) {
        return loggerName.startsWith(CLI_LOGGERS) || requested.isGreaterOrEqual(Level.INFO)
            ? requested : Level.INFO;
    }

    private static synchronized void install(LoggerContext context) {
        if (installed) {
            return;
        }
        TurboFilter filter = new RequestLevelFilter();
        filter.setContext(context);
        filter.start();
        context.addTurboFilter(filter);
        installed = true;
    }

    /** Applies the tagged request's level; untagged events fall through to the configured levels. */
    private static final class RequestLevelFilter extends TurboFilter {
        @Override
        public FilterReply decide(Marker marker, Logger logger, Level level, String format,
                                  Object[] params, Throwable t) {
            String id = MDC.get(MDC_KEY);
            Level requested = id == null ? null : LEVELS.get(id);
            if (requested == null || level == null) {
                return FilterReply.NEUTRAL;
            }
            return level.isGreaterOrEqual(threshold(requested, logger.getName()))
                ? FilterReply.ACCEPT : FilterReply.DENY;
        }
    }

    private static final class RequestAppender extends AppenderBase<ILoggingEvent> {
        private final String id;
        private final Level level;
        private final PrintWriter out;

        RequestAppender(String id, Level level, PrintWriter out) {
            this.id = id;
            this.level = level;
            this.out = out;
        }

        @Override
        protected void append(ILoggingEvent event) {
            String owner = event.getMDCPropertyMap().get(MDC_KEY);
            if (owner != null ? !owner.equals(id) : isBackground(event.getThreadName())) {
                return;
            }
            // Untagged (library worker) lines passed the daemon's level, not this request's
            if (owner == null && !event.getLevel().isGreaterOrEqual(threshold(level, event.getLoggerName()))) {
                return;
            }
            StringBuilder text = new StringBuilder("[").append(event.getLevel()).append("] ")
                .append(event.getFormattedMessage());
            if (event.getThrowableProxy() != null) {
                text.append('\n').append(ThrowableProxyUtil.asString(event.getThrowableProxy()));
            }
            synchronized (out) {
                for (String line : text.toString().split("\\R")) {
                    out.println(PREFIX + line);
                }
                out.flush();
            }
        }

        private static boolean isBackground(String thread) {
            return thread != null && BACKGROUND_PREFIXES.stream().anyMatch(thread::startsWith);
        }
    }
}
