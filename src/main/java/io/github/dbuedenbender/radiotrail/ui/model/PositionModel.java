package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.Motion;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Exposes the positioning service as JavaFX properties. Changes of the service arrive batched on the FX thread;
 * the history is only copied when new measurement points have been added.
 */
public final class PositionModel {

    private final GeoPositionService service;
    private final ReadOnlyObjectWrapper<Fix> fix = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Motion> motion = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Text> status = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyBooleanWrapper error = new ReadOnlyBooleanWrapper();
    private final ReadOnlyStringWrapper provider = new ReadOnlyStringWrapper();
    private final ReadOnlyObjectWrapper<Duration> timeToFirstFix = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Duration> timeToFirstSatelliteFix = new ReadOnlyObjectWrapper<>();
    private final ObservableList<Sample> history = FXCollections.observableArrayList();
    private final ObservableList<Sample> historyView = FXCollections.unmodifiableObservableList(history);
    private final ObservableList<Waypoint> waypoints = FXCollections.observableArrayList();
    private final ObservableList<Waypoint> waypointsView = FXCollections.unmodifiableObservableList(waypoints);
    private boolean refreshPending;

    public PositionModel(GeoPositionService service) {
        this.service = service;
        service.addListener(this::schedule);
        refresh();
    }

    /** Coalesces several changes until the next FX pulse. */
    private synchronized void schedule() {
        if (!refreshPending) {
            refreshPending = true;
            Platform.runLater(this::refresh);
        }
    }

    private void refresh() {
        synchronized (this) {
            refreshPending = false;
        }
        fix.set(service.fix());
        motion.set(service.motion());
        status.set(service.status());
        error.set(service.error());
        provider.set(service.provider());
        timeToFirstFix.set(service.timeToFirstFix());
        timeToFirstSatelliteFix.set(service.timeToFirstSatelliteFix());
        List<Sample> samples = service.history();
        boolean same = samples.size() == history.size() && (samples.isEmpty()
                || Objects.equals(samples.get(samples.size() - 1), history.get(history.size() - 1)));
        if (!same) {
            history.setAll(samples);
        }
        List<Waypoint> marked = service.waypoints();
        if (!marked.equals(waypoints)) {
            waypoints.setAll(marked);
        }
    }

    /** See {@link GeoPositionService#currentFix()}. */
    public Fix currentFix() {
        return service.currentFix();
    }

    /** See {@link GeoPositionService#addWaypoint}. */
    public void addWaypoint(Fix here, Instant time, String note) {
        service.addWaypoint(here, time, note);
        refresh();
    }

    /** Waypoints; use only on the FX thread. */
    public ObservableList<Waypoint> waypoints() {
        return waypointsView;
    }

    /** Resets distance, track, measurement points and waypoints. */
    public void resetTrack() {
        service.resetTrack();
        refresh();
    }

    public ReadOnlyObjectProperty<Fix> fixProperty() {
        return fix.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Motion> motionProperty() {
        return motion.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Text> statusProperty() {
        return status.getReadOnlyProperty();
    }

    public ReadOnlyBooleanProperty errorProperty() {
        return error.getReadOnlyProperty();
    }

    public ReadOnlyStringProperty providerProperty() {
        return provider.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Duration> timeToFirstFixProperty() {
        return timeToFirstFix.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Duration> timeToFirstSatelliteFixProperty() {
        return timeToFirstSatelliteFix.getReadOnlyProperty();
    }

    public Instant startedAt() {
        return service.startedAt();
    }

    /** Measurement points; use only on the FX thread. */
    public ObservableList<Sample> history() {
        return historyView;
    }
}
