package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dbuedenbender.radiotrail.events.Event;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventNoticesTest {

    private static final Event LOST = event(Event.Kind.FIX, true, "lost");
    private static final Event REGAINED = event(Event.Kind.FIX, false, "regained");
    private static final Event WORSE = event(Event.Kind.ACCURACY, true, "worse");
    private static final Event CONNECTED = event(Event.Kind.WIFI, false, "connected");

    private final EventNotices notices = new EventNotices();

    private static Event event(Event.Kind kind, boolean problem, String text) {
        return new Event(Instant.parse("2026-01-01T12:00:00Z"), kind, problem, Text.literal(text));
    }

    private static long seconds(double seconds) {
        return Math.round(seconds * 1e9);
    }

    @Test
    void showsNewestFirst() {
        notices.add(LOST, 0);
        notices.add(WORSE, 1);
        assertEquals(List.of(WORSE, LOST), notices.current(2));
    }

    @Test
    void allClearReplacesTheProblemOfTheSameKind() {
        notices.add(LOST, 0);
        notices.add(WORSE, 1);
        notices.add(REGAINED, 2);
        assertEquals(List.of(REGAINED, WORSE), notices.current(3));
    }

    @Test
    void manyEventsNeverStackBeyondOnePerKind() {
        for (int i = 0; i < 100; i++) {
            notices.add(i % 2 == 0 ? LOST : REGAINED, i);
            notices.add(event(Event.Kind.WIFI, false, "access point " + i), i);
        }
        assertEquals(2, notices.current(100).size());
    }

    @Test
    void problemsStayLongerThanAllClears() {
        notices.add(CONNECTED, 0);
        notices.add(LOST, 0);
        assertEquals(Duration.ofSeconds(6), notices.nextExpiry(0));
        assertEquals(List.of(LOST, CONNECTED), notices.current(seconds(5.9)));
        assertEquals(List.of(LOST), notices.current(seconds(6)));
        assertEquals(Duration.ofSeconds(9), notices.nextExpiry(seconds(6)));
        assertEquals(List.of(), notices.current(seconds(15)));
        assertNull(notices.nextExpiry(seconds(15)));
    }

    @Test
    void worksWhenTheMonotonicClockOverflows() {
        long start = Long.MAX_VALUE - seconds(1);
        notices.add(LOST, start);
        assertEquals(List.of(LOST), notices.current(start + seconds(5)));
        assertEquals(List.of(), notices.current(start + seconds(16)));
    }

    @Test
    void dismissRemovesOnlyThatEvent() {
        notices.add(LOST, 0);
        notices.add(WORSE, 0);
        notices.dismiss(LOST);
        assertEquals(List.of(WORSE), notices.current(1));
    }
}
