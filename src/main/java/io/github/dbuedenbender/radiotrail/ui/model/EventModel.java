package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.events.Event;
import io.github.dbuedenbender.radiotrail.events.EventMonitor;
import io.github.dbuedenbender.radiotrail.events.EventSettings;
import io.github.dbuedenbender.radiotrail.ui.present.EventNotices;

import java.time.Duration;
import java.util.List;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Exposes the {@link EventMonitor} as JavaFX properties and keeps the hints for new events, so that both survive a
 * language change. Create once: the monitor keeps its listeners forever. FX thread only.
 */
public final class EventModel {

    private final EventMonitor monitor;
    private final ReadOnlyObjectWrapper<EventSettings> settings = new ReadOnlyObjectWrapper<>();
    private final ObservableList<Event> events = FXCollections.observableArrayList();
    private final ObservableList<Event> eventsView = FXCollections.unmodifiableObservableList(events);
    private final EventNotices pendingNotices = new EventNotices();
    private final ObservableList<Event> notices = FXCollections.observableArrayList();
    private final ObservableList<Event> noticesView = FXCollections.unmodifiableObservableList(notices);
    private final PauseTransition expiry = new PauseTransition();

    public EventModel(EventMonitor monitor) {
        this.monitor = monitor;
        settings.set(monitor.settings());
        events.setAll(monitor.events().reversed());
        expiry.setOnFinished(e -> refreshNotices());
        monitor.addListener(event -> Platform.runLater(() -> add(event)));
    }

    private void add(Event event) {
        events.setAll(monitor.events().reversed());
        pendingNotices.add(event, System.nanoTime());
        refreshNotices();
    }

    private void refreshNotices() {
        long now = System.nanoTime();
        List<Event> current = pendingNotices.current(now);
        if (!current.equals(notices)) {
            notices.setAll(current);
        }
        Duration next = pendingNotices.nextExpiry(now);
        expiry.stop();
        if (next != null) {
            expiry.setDuration(javafx.util.Duration.millis(next.toMillis() + 1.0));
            expiry.playFromStart();
        }
    }

    public ReadOnlyObjectProperty<EventSettings> settingsProperty() {
        return settings.getReadOnlyProperty();
    }

    /** The monitor may adjust the settings; {@link #settingsProperty} then has the adjusted ones. */
    public void setSettings(EventSettings changed) {
        monitor.setSettings(changed);
        settings.set(monitor.settings());
    }

    /** Latest events, newest first; bounded. */
    public ObservableList<Event> events() {
        return eventsView;
    }

    /** Events to point out right now, newest first; they disappear by themselves. */
    public ObservableList<Event> notices() {
        return noticesView;
    }

    public void dismiss(Event event) {
        pendingNotices.dismiss(event);
        refreshNotices();
    }
}
