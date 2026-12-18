package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.service.BackgroundService;

import java.util.function.Consumer;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Bridge between a background service and JavaFX: every result of the service appears on the FX thread as a
 * property, the history as an ObservableList. Here and only here does the thread switch take place.
 *
 * @param <S> result of one pass
 * @param <H> history value
 * @param <T> the service (for its commands such as "Scan now")
 */
public final class ServiceModel<S, H, T extends BackgroundService<S, H>> {

    private final T service;
    private final ReadOnlyObjectWrapper<S> snapshot = new ReadOnlyObjectWrapper<>();
    private final ObservableList<H> history = FXCollections.observableArrayList();
    private final ObservableList<H> historyView = FXCollections.unmodifiableObservableList(history);
    private final Consumer<S> listener = result -> schedule();
    private boolean refreshPending;

    public ServiceModel(T service) {
        this.service = service;
        service.addListener(listener);
        S current = service.latest();
        if (current != null) {
            update(current);
        }
    }

    /** Coalesces several service results until the next FX pulse, like {@link PositionModel}. */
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
        update(service.latest());
    }

    private void update(S result) {
        history.setAll(service.history());
        snapshot.set(result);
    }

    /** Runs a command on the service (e.g. "Scan now") without exposing the service itself. */
    public void command(Consumer<T> action) {
        action.accept(service);
    }

    /** Reads a value from the service without exposing the service itself. */
    public <R> R query(Function<T, R> query) {
        return query.apply(service);
    }

    /** Latest result; read only on the FX thread. */
    public ReadOnlyObjectProperty<S> snapshotProperty() {
        return snapshot.getReadOnlyProperty();
    }

    /** History; use only on the FX thread. */
    public ObservableList<H> history() {
        return historyView;
    }
}
