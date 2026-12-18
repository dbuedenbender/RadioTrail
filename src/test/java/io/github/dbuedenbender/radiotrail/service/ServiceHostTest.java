package io.github.dbuedenbender.radiotrail.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServiceHostTest {

    @Test
    void historyBufferKeepsNewestValuesAndReturnsCopies() {
        HistoryBuffer<Integer> history = new HistoryBuffer<>(3);
        history.add(1);
        history.add(2);
        history.add(3);
        history.add(4);
        List<Integer> snapshot = history.snapshot();
        assertEquals(List.of(2, 3, 4), snapshot);
        snapshot.add(5);
        assertEquals(List.of(2, 3, 4), history.snapshot(), "callers cannot mutate the buffer");
        history.clear();
        assertTrue(history.snapshot().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new HistoryBuffer<>(0));
    }

    @Test
    void startsEachServiceOnceAndStopsInReverseOrder() {
        List<String> events = new ArrayList<>();
        ServiceHost host = new ServiceHost();
        host.register("first", () -> events.add("start first"), () -> events.add("stop first"));
        host.register("second", new ManagedService() {
            @Override
            public void start() {
                events.add("start second");
            }

            @Override
            public void stop() {
                events.add("stop second");
            }
        });
        host.register("never-started-before", () -> { }, () -> events.add("stop never-started-before"));
        host.start("first");
        host.start("first");
        host.startAll();
        host.startAll();
        host.stopAll();
        host.stopAll();
        assertEquals(List.of("start first", "start second", "stop never-started-before",
                "stop second", "stop first"), events);
    }

    @Test
    void failedStartDoesNotBlockOtherServicesAndUnknownNameIsRejected() {
        List<String> events = new ArrayList<>();
        ServiceHost host = new ServiceHost()
                .register("broken", () -> {
                    throw new IllegalStateException("boom");
                }, () -> events.add("stop broken"))
                .register("ok", () -> events.add("start ok"), () -> events.add("stop ok"));
        host.startAll();
        host.stopAll();
        assertEquals(List.of("start ok", "stop ok", "stop broken"), events);
        assertThrows(IllegalArgumentException.class, () -> host.start("missing"));
    }
}
