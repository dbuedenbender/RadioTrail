package io.github.dbuedenbender.radiotrail.events;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides which events an observation causes; remembers what was already reported. The time is passed in, so the rules
 * run without threads or waiting. Not thread-safe.
 */
final class EventRules {

    /** A position or accuracy change is reported only after it has lasted this long. */
    static final Duration HOLD = Duration.ofSeconds(5);
    /** The accuracy all-clear needs a value this much better than the limit. */
    static final double CLEAR_RATIO = 0.8;

    /** Two-state alarm that changes only after the opposite condition has held for {@link #HOLD}. */
    private static final class Alarm {
        private boolean raised;
        private boolean pending;
        private long pendingSinceNanos;

        /** Returns true if the alarm was raised or cleared just now. */
        boolean update(boolean problem, boolean clear, long nowNanos) {
            if (!(raised ? clear : problem)) {
                pending = false;
                return false;
            }
            if (!pending) {
                pending = true;
                pendingSinceNanos = nowNanos;
            }
            if (nowNanos - pendingSinceNanos < HOLD.toNanos()) {
                return false;
            }
            raised = !raised;
            pending = false;
            return true;
        }
    }

    private boolean hadFix;
    private Alarm fixAlarm = new Alarm();
    private Alarm accuracyAlarm = new Alarm();
    private boolean wifiKnown;
    /** Last observed connection, null if there was none; only meaningful if {@link #wifiKnown}. */
    private WifiConnection connection;

    void reset() {
        resetFix();
        resetAccuracy();
        resetWifi();
    }

    /** Forgets the state of every option that is switched off. */
    void resetDisabled(EventSettings settings) {
        if (!settings.fixLost()) {
            resetFix();
        }
        if (!settings.accuracy()) {
            resetAccuracy();
        }
        if (!settings.wifiChange()) {
            resetWifi();
        }
    }

    private void resetFix() {
        hadFix = false;
        fixAlarm = new Alarm();
    }

    private void resetAccuracy() {
        accuracyAlarm = new Alarm();
    }

    private void resetWifi() {
        wifiKnown = false;
        connection = null;
    }

    /**
     * Evaluates one observation.
     *
     * @param fix      current position, null while there is none
     * @param wifi     latest Wi-Fi scan, null before the first one
     * @param time     time of the reported events
     * @param nowNanos monotonic time for the minimum duration, unaffected by clock corrections
     */
    List<Event> check(EventSettings settings, Fix fix, WifiSnapshot wifi, Instant time, long nowNanos) {
        resetDisabled(settings);
        List<Event> events = new ArrayList<>();
        if (settings.fixLost()) {
            checkFix(fix, time, nowNanos, events);
        }
        if (settings.accuracy()) {
            checkAccuracy(settings.accuracyLimitMeters(), fix, time, nowNanos, events);
        }
        if (settings.wifiChange() && wifi != null && wifi.error() == null) {
            checkWifi(wifi.connection(), time, events);
        }
        return events;
    }

    private void checkFix(Fix fix, Instant time, long nowNanos, List<Event> events) {
        hadFix |= fix != null;
        if (fixAlarm.update(hadFix && fix == null, fix != null, nowNanos)) {
            events.add(new Event(time, Event.Kind.FIX, fixAlarm.raised,
                    fixAlarm.raised ? Text.of("event.fix.lost") : Text.of("event.fix.regained")));
        }
    }

    private void checkAccuracy(double limit, Fix fix, Instant time, long nowNanos, List<Event> events) {
        // NaN fails both comparisons: without a known accuracy the state stays as it is
        double accuracy = fix == null ? Double.NaN : fix.errorRadiusMeters();
        if (accuracyAlarm.update(accuracy > limit, accuracy <= limit * CLEAR_RATIO, nowNanos)) {
            // Rounded up, so that 10.04 m does not read as "10 m, worse than 10 m"
            double shown = Math.ceil(accuracy * 10) / 10;
            events.add(new Event(time, Event.Kind.ACCURACY, accuracyAlarm.raised, accuracyAlarm.raised
                    ? Text.of("event.accuracy.worse", shown, limit)
                    : Text.of("event.accuracy.better", shown, limit)));
        }
    }

    private void checkWifi(WifiConnection current, Instant time, List<Event> events) {
        WifiConnection previous = connection;
        connection = current;
        if (!wifiKnown) {
            wifiKnown = true;
            return;
        }
        if (previous == null && current != null) {
            events.add(wifiEvent(time, false, Text.of("event.wifi.connected", name(current))));
        } else if (previous != null && current == null) {
            events.add(wifiEvent(time, true, Text.of("event.wifi.disconnected", name(previous))));
        } else if (previous != null && !previous.ssid().equals(current.ssid())) {
            events.add(wifiEvent(time, false, Text.of("event.wifi.network", name(previous), name(current))));
        } else if (previous != null && !previous.bssid().equalsIgnoreCase(current.bssid())) {
            events.add(wifiEvent(time, false,
                    Text.of("event.wifi.roamed", name(current), previous.bssid(), current.bssid())));
        }
    }

    private static Event wifiEvent(Instant time, boolean problem, Text message) {
        return new Event(time, Event.Kind.WIFI, problem, message);
    }

    private static Text name(WifiConnection connection) {
        return connection.ssid().isEmpty() ? Text.of("wifi.hidden") : Text.literal(connection.ssid());
    }
}
