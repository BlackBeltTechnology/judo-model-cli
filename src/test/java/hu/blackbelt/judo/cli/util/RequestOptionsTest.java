package hu.blackbelt.judo.cli.util;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** -q / --mermaid are per request: concurrent requests on the shared daemon never see each other's. */
class RequestOptionsTest {

    @Test
    void flagsComeFromTheRequestArgsAnywhere() {
        try (RequestOptions o = RequestOptions.open(List.of("graphql", "{ x }", "--mermaid", "-q"))) {
            assertTrue(RequestOptions.mermaid().orElseThrow());
            assertTrue(RequestOptions.quiet().orElseThrow());
        }
        try (RequestOptions o = RequestOptions.open(List.of("--quiet", "query", "esm", "X"))) {
            assertFalse(RequestOptions.mermaid().orElseThrow());
            assertTrue(RequestOptions.quiet().orElseThrow());
        }
    }

    @Test
    void outsideARequestThereIsNoValue() {
        assertTrue(RequestOptions.quiet().isEmpty());
        assertTrue(RequestOptions.mermaid().isEmpty());
    }

    @Test
    void concurrentRequestsKeepTheirOwnFlags() throws Exception {
        AtomicReference<String> a = new AtomicReference<>();
        AtomicReference<String> b = new AtomicReference<>();
        Thread ta = new Thread(() -> {
            try (RequestOptions o = RequestOptions.open(List.of("-q", "--mermaid", "graphql", "{ x }"))) {
                sleep(150); // b opens and closes meanwhile
                a.set(RequestOptions.quiet().orElseThrow() + "/" + RequestOptions.mermaid().orElseThrow());
            }
        });
        Thread tb = new Thread(() -> {
            sleep(50);
            try (RequestOptions o = RequestOptions.open(List.of("query", "esm", "X"))) {
                b.set(RequestOptions.quiet().orElseThrow() + "/" + RequestOptions.mermaid().orElseThrow());
            }
        });
        ta.start();
        tb.start();
        ta.join();
        tb.join();
        assertEquals("true/true", a.get());
        assertEquals("false/false", b.get());
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
