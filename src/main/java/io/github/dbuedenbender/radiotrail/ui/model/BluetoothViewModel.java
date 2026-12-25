package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent;
import io.github.dbuedenbender.radiotrail.ui.present.ContactNotices;

import java.time.Instant;
import java.util.List;

/**
 * State of the Bluetooth page that survives a language change. Hints for new devices are deliberately not remembered:
 * they are off at every program start. FX thread only.
 */
public final class BluetoothViewModel {

    private boolean noticesEnabled;
    private int selected;
    private final ContactNotices notices = new ContactNotices();

    public boolean noticesEnabled() {
        return noticesEnabled;
    }

    /** Show a hint on the Bluetooth page for every new device from now on. */
    public void setNoticesEnabled(boolean on, List<ContactEvent> events) {
        noticesEnabled = on;
        restartNotices(events);
    }

    /** Number of the selected contact, 0 = none. */
    public int selected() {
        return selected;
    }

    public void select(int number) {
        selected = number;
    }

    /** Hints begin from here on: what happened while the page was hidden is not made up for. */
    public void restartNotices(List<ContactEvent> events) {
        notices.restart(events);
    }

    /** Hints to show right now, newest first; empty while they are switched off. */
    public List<ContactEvent> notices(List<ContactEvent> events, Instant now) {
        return noticesEnabled ? notices.current(events, now) : List.of();
    }

    public void dismiss(ContactEvent notice) {
        notices.dismiss(notice);
    }
}
