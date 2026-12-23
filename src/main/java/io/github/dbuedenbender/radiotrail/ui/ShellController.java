package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.EventModel;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecorderModel;
import io.github.dbuedenbender.radiotrail.ui.present.RecordingState;
import io.github.dbuedenbender.radiotrail.ui.widgets.EventNotice;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.Version;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Application frame: sidebar with navigation and language selection, content area, status bar. */
public class ShellController {

    /** Material symbols as SVG paths (24x24). */
    private static final Map<String, String> ICONS = Map.of(
            "overview", "M3 3h8v8H3z M13 3h8v8h-8z M3 13h8v8H3z M13 13h8v8h-8z",
            "map", "M12 2C8.1 2 5 5.1 5 9c0 5.2 7 13 7 13s7-7.8 7-13c0-3.9-3.1-7-7-7zm0 9.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5z",
            "analysis", "M3 21h18v-2H3v2zM5 17h3V9H5v8zm5 0h3V5h-3v12zm5 0h3v-6h-3v6z",
            "wifi", "M12 21l3.6-4.8C14.6 15.4 13.4 15 12 15s-2.6.4-3.6 1.2L12 21zM12 3C7.9 3 4.2 4.4 1.2 6.6L3 9c2.5-1.9 5.6-3 9-3s6.5 1.1 9 3l1.8-2.4C19.8 4.4 16.1 3 12 3zm0 6c-2.7 0-5.2.9-7.2 2.4L6.6 13.8C8.1 12.7 10 12 12 12s3.9.7 5.4 1.8l1.8-2.4C17.2 9.9 14.7 9 12 9z",
            "bluetooth", "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.59V5.83zm1.88 10.46L13 18.17v-3.76l1.88 1.88z",
            "cellular", "M7.8 6.8L6.4 5.4C4.6 7.2 3.5 9.7 3.5 12.5s1.1 5.3 2.9 7.1l1.4-1.4C6.4 16.8 5.5 14.7 5.5 12.5s.9-4.3 2.3-5.7zm8.4 0c1.4 1.4 2.3 3.5 2.3 5.7s-.9 4.3-2.3 5.7l1.4 1.4c1.8-1.8 2.9-4.3 2.9-7.1s-1.1-5.3-2.9-7.1l-1.4 1.4zM10.6 9.6L9.2 8.2c-1.1 1.1-1.7 2.6-1.7 4.3s.7 3.2 1.7 4.3l1.4-1.4c-.7-.7-1.1-1.8-1.1-2.9s.4-2.2 1.1-2.9zm2.8 0c.7.7 1.1 1.8 1.1 2.9s-.4 2.2-1.1 2.9l1.4 1.4c1.1-1.1 1.7-2.6 1.7-4.3s-.7-3.2-1.7-4.3l-1.4 1.4zM12 11a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3zM11 15h2v7h-2z",
            "satellites", "M15.4 1.6l-3.2 3.2c-.8.8-.8 2 0 2.8l1.2 1.2-.7.7-1.2-1.2c-.8-.8-2-.8-2.8 0L7.3 9.7c-.8.8-.8 2 0 2.8l1.2 1.2-.7.7-1.2-1.2c-.8-.8-2-.8-2.8 0l-3.2 3.2c-.8.8-.8 2 0 2.8l3.5 3.5c.8.8 2 .8 2.8 0l3.2-3.2c.8-.8.8-2 0-2.8l-1.2-1.2.7-.7 1.2 1.2c.8.8 2 .8 2.8 0l1.4-1.4c.8-.8.8-2 0-2.8l-1.2-1.2.7-.7 1.2 1.2c.8.8 2 .8 2.8 0l3.2-3.2c.8-.8.8-2 0-2.8l-3.5-3.5c-.8-.8-2-.8-2.8 0z",
            "device", "M7 2h10v2h3v3h2v2h-2v6h2v2h-2v3h-3v2H7v-2H4v-3H2v-2h2V9H2V7h2V4h3V2zM6 6v12h12V6H6zm3 3h6v6H9V9z",
            "help", "M11 18h2v-2h-2v2zm1-16C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm0-14c-2.21 0-4 1.79-4 4h2c0-1.1.9-2 2-2s2 .9 2 2c0 2-3 1.75-3 5h2c0-2.25 3-2.5 3-5 0-2.21-1.79-4-4-4z");

    @FXML
    private ToggleGroup navigation;
    @FXML
    private ToggleGroup languages;
    @FXML
    private ToggleButton navOverview;
    @FXML
    private ToggleButton navMap;
    @FXML
    private ToggleButton navAnalysis;
    @FXML
    private ToggleButton navWifi;
    @FXML
    private ToggleButton navBluetooth;
    @FXML
    private ToggleButton navCellular;
    @FXML
    private ToggleButton navSatellites;
    @FXML
    private ToggleButton navDevice;
    @FXML
    private ToggleButton navHelp;
    @FXML
    private ToggleButton langDe;
    @FXML
    private ToggleButton langEn;
    @FXML
    private StackPane content;
    @FXML
    private Region brandIcon;
    @FXML
    private Region statusDot;
    @FXML
    private Label statusText;
    @FXML
    private Label fixInfo;
    @FXML
    private Label providerLabel;
    @FXML
    private Label versionLabel;
    @FXML
    private VBox noticeBox;
    @FXML
    private Button recordingIndicator;
    @FXML
    private Region recordingDot;

    private final PositionModel service;
    private final RecorderModel recorder;
    private final EventModel events;
    private final Navigator navigator;
    private final InvalidationListener statusListener = observable -> updateStatus();
    private final InvalidationListener recordingListener = observable -> updateRecording();
    private final InvalidationListener noticeListener = observable -> updateNotices();
    private final Timeline ticker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> updateStatus()));

    public ShellController(AppContext context, Navigator navigator) {
        this.service = context.position();
        this.recorder = context.recorderModel();
        this.events = context.eventModel();
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        shape(brandIcon, "map");
        icon(navOverview, "overview");
        icon(navMap, "map");
        icon(navAnalysis, "analysis");
        icon(navWifi, "wifi");
        icon(navBluetooth, "bluetooth");
        icon(navCellular, "cellular");
        icon(navSatellites, "satellites");
        icon(navDevice, "device");
        icon(navHelp, "help");
        keepSelection(navigation);
        keepSelection(languages);
        (Locale.GERMAN.getLanguage().equals(I18n.locale().getLanguage()) ? langDe : langEn).setSelected(true);
        versionLabel.setText(Version.label());
        Ui.tip(statusDot, "shell.statusDot.tip");

        service.statusProperty().addListener(statusListener);
        service.errorProperty().addListener(statusListener);
        service.fixProperty().addListener(statusListener);
        service.providerProperty().addListener(statusListener);
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();
        updateStatus();
        recorder.stateProperty().addListener(recordingListener);
        recorder.errorProperty().addListener(recordingListener);
        updateRecording();
        events.notices().addListener(noticeListener);
        updateNotices();
    }

    /** Before reloading the UI (language change): stop listeners and the tick. */
    public void dispose() {
        ticker.stop();
        service.statusProperty().removeListener(statusListener);
        service.errorProperty().removeListener(statusListener);
        service.fixProperty().removeListener(statusListener);
        service.providerProperty().removeListener(statusListener);
        recorder.stateProperty().removeListener(recordingListener);
        recorder.errorProperty().removeListener(recordingListener);
        events.notices().removeListener(noticeListener);
    }

    private void updateRecording() {
        RecordingState state = recorder.stateProperty().get();
        recordingIndicator.setVisible(state != RecordingState.OFF);
        recordingIndicator.setManaged(state != RecordingState.OFF);
        recordingIndicator.setText(I18n.t(state.label()));
        recordingIndicator.getTooltip().setText(I18n.t(state.explanation(recorder.errorProperty().get())));
        Styles.exclusive(recordingDot, state == RecordingState.RECORDING ? null : "idle", "idle");
    }

    private void updateNotices() {
        noticeBox.getChildren().setAll(events.notices().stream()
                .map(event -> new EventNotice(event, () -> events.dismiss(event))).toList());
    }

    private static void keepSelection(ToggleGroup group) {
        group.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null && oldToggle != null) {
                oldToggle.setSelected(true);
            }
        });
    }

    private static void icon(ToggleButton button, String name) {
        Region icon = new Region();
        icon.getStyleClass().add("nav-icon");
        shape(icon, name);
        button.setGraphic(icon);
    }

    private static void shape(Region icon, String name) {
        icon.setStyle("-fx-shape: \"" + ICONS.get(name) + "\";");
    }

    /** Called by {@link App} when the view changes. */
    public void show(Node view, String name) {
        content.getChildren().setAll(view);
        ToggleButton button = switch (name) {
            case "map" -> navMap;
            case "analysis" -> navAnalysis;
            case "wifi" -> navWifi;
            case "bluetooth" -> navBluetooth;
            case "cellular" -> navCellular;
            case "satellites" -> navSatellites;
            case "device" -> navDevice;
            case "help" -> navHelp;
            default -> navOverview;
        };
        button.setSelected(true);
    }

    private void updateStatus() {
        statusText.setText(I18n.t(service.statusProperty().get()));
        String provider = service.providerProperty().get();
        providerLabel.setText(provider == null ? "" : I18n.t("shell.provider", provider));

        Fix fix = service.fixProperty().get();
        String kind = service.errorProperty().get() ? "error"
                : fix == null ? null : Styles.sourceKind(fix.positionSource());
        Styles.exclusive(statusDot, "other".equals(kind) ? null : kind, "satellite", "wifi", "error");

        if (fix == null) {
            fixInfo.setText(I18n.t("shell.noFix"));
            return;
        }
        String source = fix.positionSource() == null ? "-" : I18n.t(fix.positionSource().label());
        String age = "";
        if (fix.timestamp() != null) {
            long seconds = Math.max(0, Duration.between(fix.timestamp(), Instant.now()).getSeconds());
            age = seconds <= 1 ? I18n.t("shell.current") : I18n.t("shell.ago", Long.toString(seconds));
        }
        fixInfo.setText(I18n.t("shell.fixInfo", source, I18n.format("%.0f", fix.errorRadiusMeters()), age));
    }

    @FXML
    private void switchLanguage(ActionEvent event) {
        Toggle source = (Toggle) event.getSource();
        Locale target = "en".equals(source.getUserData()) ? Locale.ENGLISH : Locale.GERMAN;
        if (target.getLanguage().equals(I18n.locale().getLanguage())) {
            return;
        }
        I18n.select(target);
        // reload after the click has completed, because this button gets replaced in the process
        Platform.runLater(navigator::reloadUi);
    }

    @FXML
    private void showOverview() {
        navigate("overview");
    }

    @FXML
    private void showMap() {
        navigate("map");
    }

    @FXML
    private void showAnalysis() {
        navigate("analysis");
    }

    @FXML
    private void showWifi() {
        navigate("wifi");
    }

    @FXML
    private void showBluetooth() {
        navigate("bluetooth");
    }

    @FXML
    private void showCellular() {
        navigate("cellular");
    }

    @FXML
    private void showSatellites() {
        navigate("satellites");
    }

    @FXML
    private void showDevice() {
        navigate("device");
    }

    @FXML
    private void showHelp() {
        navigate("help");
    }

    private void navigate(String view) {
        navigator.navigate(view);
    }
}
