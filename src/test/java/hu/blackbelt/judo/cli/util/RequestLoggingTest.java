package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/** Per-request log routing in the daemon: -v/-q levels, LOG: prefix, no cross-request leaks. */
class RequestLoggingTest {

    private static final Logger CLI = LoggerFactory.getLogger("hu.blackbelt.judo.cli.Probe");
    private static final Logger LIB = LoggerFactory.getLogger("org.eclipse.probe.Lib");

    @Test
    void levelFromFlags() {
        assertEquals(Level.INFO, RequestLogging.levelFor(false, false));
        assertEquals(Level.DEBUG, RequestLogging.levelFor(true, false));
        assertEquals(Level.WARN, RequestLogging.levelFor(false, true));
    }

    @Test
    void processLevelKeepsLibrariesAtInfo() {
        ch.qos.logback.classic.Logger root =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ch.qos.logback.classic.Logger cli =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(RequestLogging.CLI_LOGGERS);
        Level rootBefore = root.getLevel();
        Level cliBefore = cli.getLevel();
        try {
            RequestLogging.applyProcessLevel(Level.DEBUG);
            assertEquals(Level.INFO, root.getLevel());
            assertEquals(Level.DEBUG, cli.getLevel());
            RequestLogging.applyProcessLevel(Level.WARN);
            assertEquals(Level.WARN, root.getLevel());
            assertEquals(Level.WARN, cli.getLevel());
        } finally {
            root.setLevel(rootBefore);
            cli.setLevel(cliBefore);
        }
    }

    @Test
    void flagsAnywhereAndConflict() {
        assertTrue(RequestLogging.verbose(List.of("query", "esm", "X", "-v")));
        assertTrue(RequestLogging.quiet(List.of("--quiet", "query")));
        assertNull(RequestLogging.conflict(List.of("query", "-v")));
        assertEquals("-v and -q exclude each other", RequestLogging.conflict(List.of("-v", "query", "-q")));
    }

    @Test
    void verboseShowsCliDebugButNotLibraryDebug() {
        StringWriter out = new StringWriter();
        try (RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.DEBUG)) {
            CLI.debug("cli-debug");
            LIB.debug("lib-debug");
            LIB.info("lib-info");
        }
        String s = out.toString();
        assertTrue(s.contains("LOG:[DEBUG] cli-debug"), s);
        assertFalse(s.contains("lib-debug"), s);
        assertTrue(s.contains("LOG:[INFO] lib-info"), s);
    }

    @Test
    void defaultHidesDebugAndQuietHidesInfo() {
        StringWriter out = new StringWriter();
        try (RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.INFO)) {
            CLI.debug("cli-debug");
            CLI.info("cli-info");
        }
        assertFalse(out.toString().contains("cli-debug"));
        assertTrue(out.toString().contains("LOG:[INFO] cli-info"));

        StringWriter q = new StringWriter();
        try (RequestLogging r = RequestLogging.open(new PrintWriter(q, true), Level.WARN)) {
            CLI.info("cli-info");
            CLI.warn("cli-warn");
        }
        assertFalse(q.toString().contains("cli-info"));
        assertTrue(q.toString().contains("LOG:[WARN] cli-warn"));
    }

    @Test
    void everyLineOfMultiLineMessageAndStackTraceIsPrefixed() {
        StringWriter out = new StringWriter();
        try (RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.INFO)) {
            CLI.warn("first\nsecond", new IllegalStateException("boom"));
        }
        for (String line : out.toString().split("\n")) {
            assertTrue(line.startsWith("LOG:"), "unprefixed: " + line);
        }
        assertTrue(out.toString().contains("boom"));
    }

    @Test
    void concurrentRequestsDoNotSeeEachOthersLines() throws Exception {
        StringWriter a = new StringWriter();
        StringWriter b = new StringWriter();
        Thread ta = new Thread(() -> {
            try (RequestLogging r = RequestLogging.open(new PrintWriter(a, true), Level.DEBUG)) {
                CLI.debug("from-a");
                sleep();
            }
        });
        Thread tb = new Thread(() -> {
            try (RequestLogging r = RequestLogging.open(new PrintWriter(b, true), Level.INFO)) {
                sleep();
                CLI.info("from-b");
                CLI.debug("b-debug");
            }
        });
        ta.start();
        tb.start();
        ta.join();
        tb.join();
        assertTrue(a.toString().contains("from-a"));
        assertFalse(a.toString().contains("from-b"), a.toString());
        assertTrue(b.toString().contains("from-b"));
        assertFalse(b.toString().contains("from-a"), b.toString());
        assertFalse(b.toString().contains("b-debug"), "a's -v must not raise b's level");
    }

    @Test
    void backgroundDaemonThreadsDoNotLeakButUntaggedWorkersDo() throws Exception {
        StringWriter out = new StringWriter();
        try (RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.INFO)) {
            Thread bg = new Thread(() -> CLI.warn("from-persistence"), "persistence-thread");
            Thread worker = new Thread(() -> LIB.warn("from-worker"), "pool-9-thread-1");
            bg.start();
            worker.start();
            bg.join();
            worker.join();
        }
        assertFalse(out.toString().contains("from-persistence"), out.toString());
        assertTrue(out.toString().contains("from-worker"), out.toString());
    }

    @Test
    void untaggedWorkerLinesFollowTheRequestLevel() throws Exception {
        StringWriter out = new StringWriter();
        ch.qos.logback.classic.Logger root =
            (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Level before = root.getLevel();
        root.setLevel(Level.INFO); // daemon started without -q
        try (RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.WARN)) {
            Thread worker = new Thread(() -> {
                LIB.info("worker-info");
                LIB.warn("worker-warn");
            }, "pool-9-thread-2");
            worker.start();
            worker.join();
        } finally {
            root.setLevel(before);
        }
        assertFalse(out.toString().contains("worker-info"), "-q must hide untagged INFO: " + out);
        assertTrue(out.toString().contains("worker-warn"));
    }

    @Test
    void closeDetachesAndClearsMdc() {
        StringWriter out = new StringWriter();
        RequestLogging r = RequestLogging.open(new PrintWriter(out, true), Level.INFO);
        r.close();
        CLI.warn("after-close");
        assertFalse(out.toString().contains("after-close"));
        assertNull(MDC.get(RequestLogging.MDC_KEY));
    }

    private static void sleep() {
        try {
            Thread.sleep(150);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
