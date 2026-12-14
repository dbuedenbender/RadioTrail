package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.present.PositionTexts;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.DopIndicator;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.Motion;
import java.time.Instant;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.util.Duration;

/** Overview: position, signal quality, movement, altitude and time. */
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

    private final PositionModel service;
    // fields keep the listeners alive as long as this controller exists (WeakChangeListener)
    private final ChangeListener<Fix> fixListener = (obs, oldFix, newFix) -> updateFixDependent(newFix);
    /** One-second tick so the age of the fix keeps counting even without a new position. */
    private final ObjectProperty<Instant> clock = new SimpleObjectProperty<>(Instant.now());
    private final Timeline ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> clock.set(Instant.now())));

    @Override
    public void onShow() {
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();
    }

    @Override
    public void onHide() {
        ticker.stop();
    }

    public OverviewController(AppContext context) {
        this.service = context.position();
    }

    @FXML
    private void initialize() {
        latitudeLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : String.format("%.6f°", service.fixProperty().get().latitude()),
                service.fixProperty()));
        longitudeLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : String.format("%.6f°", service.fixProperty().get().longitude()),
                service.fixProperty()));
        accuracyLabel.textProperty().bind(Bindings.createStringBinding(
                () -> service.fixProperty().get() == null ? "-" : String.format("± %.0f m", service.fixProperty().get().errorRadiusMeters()),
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
    }

    /** Source chip and DOP marker (PDOP, HDOP as fallback). */
    private void updateFixDependent(Fix fix) {
        sourceLabel.setText(fix == null || fix.positionSource() == null ? "-" : I18n.t(fix.positionSource().label()));
        Styles.exclusive(sourceLabel, "chip-" + Styles.sourceKind(fix == null ? null : fix.positionSource()),
                "chip-satellite", "chip-wifi", "chip-other");
        dopIndicator.setValue(PositionTexts.qualityDop(fix));
    }

    @FXML
    private void resetTrack() {
        service.resetTrack();
    }
}
