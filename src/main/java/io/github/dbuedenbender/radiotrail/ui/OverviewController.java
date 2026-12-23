package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.EventModel;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecorderModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecordingModel;
import io.github.dbuedenbender.radiotrail.ui.present.AccuracyLimit;
import io.github.dbuedenbender.radiotrail.ui.present.PositionTexts;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.DopIndicator;
import io.github.dbuedenbender.radiotrail.ui.widgets.EventCell;
import io.github.dbuedenbender.radiotrail.ui.widgets.ResetDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.WaypointDialog;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.events.Event;
import io.github.dbuedenbender.radiotrail.events.EventSettings;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.Motion;
import java.nio.file.Path;
import java.time.Instant;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.util.Duration;
import javafx.util.StringConverter;

/** Overview: position, signal quality, movement, altitude and time, below that recording and events. */
public class OverviewController implements ViewLifecycle {

    @FXML
    private Label latitudeLabel;
    @FXML
    private Label longitudeLabel;
    @FXML
    private Label accuracyLabel;
    @FXML
    private Label altitudeLabel;
    @FXML
    private Label timestampLabel;
    @FXML
    private Label speedLabel;
    @FXML
    private Label headingLabel;
    @FXML
    private Label distanceLabel;
    @FXML
    private Label sourceLabel;
    @FXML
    private Label dopLabel;
    @FXML
    private DopIndicator dopIndicator;
    @FXML
    private Label statusLabel;
    @FXML
    private Button waypointButton;
    @FXML
    private Label waypointsLabel;
    @FXML
    private CheckBox recordBox;
    @FXML
    private Label recordHint;
    @FXML
    private Node recordFileRow;
    @FXML
    private Label recordFile;
    @FXML
    private Label recordError;
    @FXML
    private Label recordGap;
    @FXML
    private Label folderError;
    @FXML
    private CheckBox fixLostBox;
    @FXML
    private CheckBox accuracyBox;
    @FXML
    private Spinner<Integer> limitSpinner;
    @FXML
    private CheckBox wifiBox;
    @FXML
    private ListView<Event> eventList;

    private final PositionModel service;
    private final RecorderModel recorder;
    private final EventModel events;
    private final RecordingModel recordings;
    private final InvalidationListener recorderListener = observable -> updateRecording();
    private final InvalidationListener settingsListener = observable -> updateSettings();
    /** True while the controls take over the settings, so that this does not count as input. */
    private boolean updatingSettings;
    // fields keep the listeners alive as long as this controller exists (WeakChangeListener)
    private final ChangeListener<Fix> fixListener = (obs, oldFix, newFix) -> updateFixDependent(newFix);
    /** One-second tick so the age of the fix keeps counting even without a new position. */
    private final ObjectProperty<Instant> clock = new SimpleObjectProperty<>(Instant.now());
    private final Timeline ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> clock.set(Instant.now())));

    @Override
    public void onShow() {
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();
        recorder.enabledProperty().addListener(recorderListener);
        recorder.fileProperty().addListener(recorderListener);
        recorder.errorProperty().addListener(recorderListener);
        recorder.gapProperty().addListener(recorderListener);
        recorder.folderErrorProperty().addListener(recorderListener);
        updateRecording();
        events.settingsProperty().addListener(settingsListener);
        updateSettings();
        eventList.setItems(events.events());
    }

    @Override
    public void onHide() {
        ticker.stop();
        recorder.enabledProperty().removeListener(recorderListener);
        recorder.fileProperty().removeListener(recorderListener);
        recorder.errorProperty().removeListener(recorderListener);
        recorder.gapProperty().removeListener(recorderListener);
        recorder.folderErrorProperty().removeListener(recorderListener);
        events.settingsProperty().removeListener(settingsListener);
        eventList.setItems(null);
        recorder.clearFolderError();
    }

    public OverviewController(AppContext context) {
        this.service = context.position();
        this.recorder = context.recorderModel();
        this.events = context.eventModel();
        this.recordings = context.recordings();
    }

    @FXML
    private void initialize() {
        latitudeLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : I18n.format("%.6f°", service.fixProperty().get().latitude()),
                service.fixProperty()));
        longitudeLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : I18n.format("%.6f°", service.fixProperty().get().longitude()),
                service.fixProperty()));
        accuracyLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : I18n.format("± %.0f m", service.fixProperty().get().errorRadiusMeters()),
                service.fixProperty()));
        altitudeLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatAltitude(service.fixProperty().get()), service.fixProperty()));
        timestampLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatTimestamp(service.fixProperty().get(), clock.get()), service.fixProperty(), clock));
        speedLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatSpeed(service.fixProperty().get(), service.motionProperty().get()),
                service.fixProperty(), service.motionProperty()));
        headingLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatHeading(service.fixProperty().get(), service.motionProperty().get()),
                service.fixProperty(), service.motionProperty()));
        dopLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatDop(service.fixProperty().get()), service.fixProperty()));
        distanceLabel.textProperty().bind(Bindings.createStringBinding(
                () -> PositionTexts.formatDistance(service.motionProperty().get()), service.motionProperty()));
        statusLabel.textProperty().bind(Bindings.createStringBinding(
                () -> I18n.t(service.statusProperty().get()), service.statusProperty()));

        Ui.tip(dopIndicator, "primary.dopIndicator.tip");
        service.fixProperty().addListener(new WeakChangeListener<>(fixListener));
        updateFixDependent(service.fixProperty().get());

        waypointButton.setTooltip(Ui.tooltip(I18n.t("shell.waypointShortcut", I18n.t("waypoint.add.tip"))));
        waypointsLabel.textProperty().bind(Bindings.createStringBinding(
                () -> Integer.toString(service.waypoints().size()), service.waypoints()));
        recordHint.setText(I18n.t("rec.hint", recorder.folder().toString()));
        initializeLimit();
        eventList.setCellFactory(EventCell::new);
        Label placeholder = new Label(I18n.t("events.none"));
        placeholder.getStyleClass().add("hint");
        eventList.setPlaceholder(placeholder);
    }

    /** Source chip and DOP marker (PDOP, HDOP as fallback). */
    private void updateFixDependent(Fix fix) {
        sourceLabel.setText(fix == null || fix.positionSource() == null ? "-" : I18n.t(fix.positionSource().label()));
        Styles.exclusive(sourceLabel, "chip-" + Styles.sourceKind(fix == null ? null : fix.positionSource()),
                "chip-satellite", "chip-wifi", "chip-other");
        dopIndicator.setValue(PositionTexts.qualityDop(fix));
    }

    private void initializeLimit() {
        IntegerSpinnerValueFactory values = new IntegerSpinnerValueFactory(AccuracyLimit.MIN, AccuracyLimit.MAX);
        values.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer value) {
                return value == null ? "" : value.toString();
            }

            @Override
            public Integer fromString(String text) {
                return AccuracyLimit.parse(text, values.getValue());
            }
        });
        limitSpinner.setValueFactory(values);
        limitSpinner.getEditor().setTextFormatter(new TextFormatter<>(
                change -> change.getControlNewText().matches("\\d{0,6}") ? change : null));
        limitSpinner.disableProperty().bind(accuracyBox.selectedProperty().not());
        limitSpinner.valueProperty().addListener(o -> changeEvents());
        // An unusable or adjusted input may leave the value unchanged and would otherwise stay visible
        limitSpinner.focusedProperty().addListener((obs, was, focused) -> {
            if (!focused) {
                limitSpinner.getEditor().setText(values.getValue().toString());
            }
        });
    }

    private void updateRecording() {
        boolean on = recorder.enabledProperty().get();
        Path file = recorder.fileProperty().get();
        recordBox.setSelected(on);
        // Without a file, a problem is explained below; "none yet" would contradict it
        show(recordFileRow, file != null || on && recorder.errorProperty().get() == null);
        recordFile.setText(file == null ? I18n.t("rec.file.none") : String.valueOf(file.getFileName()));
        showProblem(recordError, recorder.errorProperty().get());
        showProblem(recordGap, recorder.gapProperty().get());
        showProblem(folderError, recorder.folderErrorProperty().get());
    }

    private static void showProblem(Label label, Text problem) {
        label.setText(problem == null ? "" : I18n.t(problem));
        show(label, problem != null);
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void updateSettings() {
        EventSettings settings = events.settingsProperty().get();
        updatingSettings = true;
        fixLostBox.setSelected(settings.fixLost());
        accuracyBox.setSelected(settings.accuracy());
        limitSpinner.getValueFactory().setValue(AccuracyLimit.of(settings.accuracyLimitMeters()));
        wifiBox.setSelected(settings.wifiChange());
        updatingSettings = false;
    }

    @FXML
    private void changeEvents() {
        if (!updatingSettings) {
            events.setSettings(new EventSettings(fixLostBox.isSelected(), accuracyBox.isSelected(),
                    limitSpinner.getValue(), wifiBox.isSelected()));
        }
    }

    @FXML
    private void toggleRecording() {
        recorder.setEnabled(recordBox.isSelected());
    }

    @FXML
    private void openRecordings() {
        recorder.openFolder();
    }

    @FXML
    private void addWaypoint() {
        WaypointDialog.run(waypointButton, service, recordings.openedProperty().get());
    }

    @FXML
    private void resetTrack() {
        ResetDialog.run(waypointButton, service);
    }
}
