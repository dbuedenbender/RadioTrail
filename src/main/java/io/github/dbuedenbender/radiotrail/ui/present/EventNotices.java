package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.events.Event;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The events currently shown as a hint, newest first. A new event replaces the hint of the same kind, because it
 * describes the newer state of the same thing; so there is never more than one hint per {@link Event.Kind}.
 * Time is passed in ({@link System#nanoTime()}). Not thread-safe.
 */
public final class EventNotices {

    static final Duration PROBLEM_DURATION = Duration.ofSeconds(15);
    static final Duration ALL_CLEAR_DURATION = Duration.ofSeconds(6);

    private record Notice(Event event, long shownNanos) {

        long remainingNanos(long nowNanos) {
            Duration duration = event.problem() ? PROBLEM_DURATION : ALL_CLEAR_DURATION;
            return duration.toNanos() - (nowNanos - shownNanos);
        }
    }

    private final List<Notice> notices = new ArrayList<>();

    public void add(Event event, long nowNanos) {
        notices.removeIf(notice -> notice.event().kind() == event.kind());
        notices.add(0, new Notice(event, nowNanos));
    }

    public void dismiss(Event event) {
        notices.removeIf(notice -> notice.event().equals(event));
    }

    /** Removes what has been shown long enough and returns the rest. */
    public List<Event> current(long nowNanos) {
        notices.removeIf(notice -> notice.remainingNanos(nowNanos) <= 0);
        return notices.stream().map(Notice::event).toList();
    }

    /** Time until the next hint expires, null if there is none. */
    public Duration nextExpiry(long nowNanos) {
        return notices.stream()
                .map(notice -> Duration.ofNanos(Math.max(0, notice.remainingNanos(nowNanos))))
                .min(Duration::compareTo).orElse(null);
    }
}
