package io.github.dbuedenbender.radiotrail.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BackgroundServiceTest {

    /** Throws in the first passes and returns "ok" afterwards. */
    private static final class Flaky extends BackgroundService<String, String> {

        private final int failures;
        private final boolean error;
        private final AtomicInteger runs = new AtomicInteger();
        private final CountDownLatch ok = new CountDownLatch(1);

        Flaky(int failures) {
            this(failures, false);
        }

        Flaky(int failures, boolean error) {
            super("test-service", 10);
            this.failures = failures;
            this.error = error;
        }

        @Override
        protected long retryMillis() {
            return 1;
        }

        @Override
        protected void work() throws InterruptedException {
            if (runs.incrementAndGet() <= failures) {
                if (error) {
                    throw new StackOverflowError();
                }
                throw new IllegalStateException("kaputt");
            }
            publish("ok");
            ok.countDown();
            Thread.sleep(Long.MAX_VALUE);
        }

        @Override
        protected String failure(String message) {
            return "Fehler: " + message;
        }
    }

    @Test
    void restartsWorkAfterAnUnexpectedError() throws Exception {
        Flaky service = new Flaky(2);
        List<String> results = new CopyOnWriteArrayList<>();
        service.addListener(results::add);
        service.start();
        try {
            assertTrue(service.ok.await(5, TimeUnit.SECONDS), "service runs again after the errors");
            assertEquals(List.of("Fehler: kaputt", "Fehler: kaputt", "ok"), results);
            assertEquals("ok", service.latest());
        } finally {
            service.stop();
        }
    }

    @Test
    void survivesAListenerThatThrows() throws Exception {
        Flaky service = new Flaky(1);
        service.addListener(result -> {
            if (result.startsWith("Fehler")) {
                throw new IllegalStateException("listener broken");
            }
        });
        service.start();
        try {
            assertTrue(service.ok.await(5, TimeUnit.SECONDS));
        } finally {
            service.stop();
        }
    }

    /** An Error must not end the thread silently: it is reported and the work restarted. */
    @Test
    void reportsErrorsAndRestarts() throws Exception {
        Flaky service = new Flaky(1, true);
        List<String> results = new CopyOnWriteArrayList<>();
        service.addListener(results::add);
        service.start();
        try {
            assertTrue(service.ok.await(5, TimeUnit.SECONDS), "service runs again after the error");
            assertEquals(List.of("Fehler: StackOverflowError", "ok"), results);
        } finally {
            service.stop();
        }
    }
}
