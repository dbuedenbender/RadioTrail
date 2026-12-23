package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.track.Recording;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** Files opened by the user, shared by map and analysis; survives a language change. FX thread only. */
public final class RecordingModel {

    private final ObjectProperty<Recording> opened = new SimpleObjectProperty<>();
    private final ObjectProperty<Recording> comparison = new SimpleObjectProperty<>();
    private final StringProperty status = new SimpleStringProperty("");
    private final BooleanProperty preparingExport = new SimpleBooleanProperty();

    /** Recording shown instead of the running measurement, null while the running one is shown. */
    public ObjectProperty<Recording> openedProperty() {
        return opened;
    }

    /** Second recording for the comparison, null if there is none. */
    public ObjectProperty<Recording> comparisonProperty() {
        return comparison;
    }

    /**
     * Result of the last opening or export, empty if there is none. Kept here, because either can still be running
     * when a language change replaces the page that started it.
     */
    public StringProperty statusProperty() {
        return status;
    }

    /** True while a large export is being prepared in the background. */
    public BooleanProperty preparingExportProperty() {
        return preparingExport;
    }
}
