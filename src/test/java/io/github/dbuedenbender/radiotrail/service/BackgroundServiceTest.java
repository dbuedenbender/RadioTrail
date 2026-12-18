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

        private final List<String> messages;
        private final List<String> logged = new CopyOnWriteArrayList<>();
        private final AtomicInteger runs = new AtomicInteger();
        private final CountDownLatch ok = new CountDownLatch(1);
        private final boolean error;

        Flaky(int failures) {
            this(failures, false);
        }

        Flaky(int failures, boolean error) {
            this(java.util.Collections.nCopies(failures, "kaputt"), error);
        }

        /** One failure per message, in this order. */
        Flaky(List<String> messages, boolean error) {
            super("test-service", 10);
            this.messages = messages;
            this.error = error;
        }

        @Override
        protected void logFailure(String message, Throwable e) {
            logged.add(BackgroundService.describe(e));
        }

        @Override
        protected long retryMillis() {
            return 1;
        }

        @Override
        protected void work() throws InterruptedException {
            int run = runs.incrementAndGet();
            if (run <= messages.size()) {
                if (error) {
                    throw new StackOverflowError();
                }
                throw new IllegalStateException(messages.get(run - 1));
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

    /** A failure that repeats on every retry would otherwise fill the log every 10 s. */
    @Test
    void sameFailureIsLoggedOnce() throws Exception {
        Flaky service = new Flaky(List.of("no adapter", "no adapter", "no adapter", "access denied", "no adapter"), false);
        List<String> results = new CopyOnWriteArrayList<>();
        service.addListener(results::add);
        service.start();
        try {
            assertTrue(service.ok.await(5, TimeUnit.SECONDS));
            assertEquals(List.of("no adapter", "access denied", "no adapter"), service.logged);
            assertEquals(6, results.size(), "every failure is still shown");
        } finally {
            service.stop();
        }
    }
}
