package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Selects the log entries that are pointed out as new devices. Not thread-safe. */
public final class ContactNotices {

    static final Duration SHOW_FOR = Duration.ofSeconds(12);
    /** More would cover the page; the others are in the list and in the log. */
    static final int MAX_NOTICES = 3;

    private long seenSequence;
    private final Set<Long> dismissed = new HashSet<>();

    /** Entries up to now are not pointed out any more. */
    public void restart(List<ContactEvent> events) {
        seenSequence = events.isEmpty() ? seenSequence : events.getLast().sequence();
        dismissed.clear();
    }

    public void dismiss(ContactEvent event) {
        dismissed.add(event.sequence());
    }

    /** @param events log, oldest first */
    public List<ContactEvent> current(List<ContactEvent> events, Instant now) {
        return events.reversed().stream()
                .takeWhile(e -> e.sequence() > seenSequence)
                .filter(e -> e.newDevice() && !dismissed.contains(e.sequence())
                        && e.time().isAfter(now.minus(SHOW_FOR)))
                .limit(MAX_NOTICES).toList();
    }
}
