package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.CategoryBars;
import io.github.dbuedenbender.radiotrail.ui.widgets.SkyPlot;
import io.github.dbuedenbender.radiotrail.ui.present.SatellitePresenter;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.gnss.GnssService;
import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot;
import io.github.dbuedenbender.radiotrail.gnss.FixDetails;
import io.github.dbuedenbender.radiotrail.gnss.Orbit;
import io.github.dbuedenbender.radiotrail.gnss.Satellite;
import io.github.dbuedenbender.radiotrail.gnss.SatelliteTracker;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.time.SntpServer;
import io.github.dbuedenbender.radiotrail.track.TrackRecorder;
import io.github.dbuedenbender.radiotrail.admin.Elevation;
import io.github.dbuedenbender.radiotrail.admin.RestartArguments;
import io.github.dbuedenbender.radiotrail.admin.SessionStore;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSample;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSnapshot;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactLog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;

/** Satellites straight from the GNSS driver: sky plot, signal strengths, table and history. */
public class SatelliteController implements ViewLifecycle {

    @FXML
    private Label statusLabel;
    @FXML
    private Label hintLabel;
    @FXML
    private Button elevateButton;
    @FXML
    private StackPane skyHolder;
    @FXML
    private GridPane summaryGrid;
    @FXML
    private ScrollPane barsScroll;
    @FXML
    private TableView<Satellite> satelliteTable;
    @FXML
    private TableView<SatellitePresenter.SystemRow> systemTable;
    @FXML
    private CheckBox maskToggle;
    @FXML
    private GridPane timeGrid;
    @FXML
    private CheckBox ntpToggle;
    @FXML
    private TextField ntpPort;
    @FXML
    private Label ntpStatus;
    @FXML
    private LineChart<Number, Number> countChart;
    @FXML
    private LineChart<Number, Number> snrChart;

    private final ServiceModel<GnssSnapshot, GnssService.Sample, GnssService> gnss;
    private final SessionStore sessions;
    private boolean elevating;
    private final SkyPlot skyPlot = new SkyPlot();
    private final CategoryBars snrBars = new CategoryBars(I18n.t("gnss.card.snr"));
    private static final DateTimeFormatter UTC_MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneOffset.UTC);

    private final SntpServer timeServer;
    private final TrackRecorder recorder;
    private final ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth;
    private final Timeline timeTicker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> showTime()));
    private String ntpError;
    private Map<Integer, SatelliteTracker.Stats> stats = Map.of();
    private final ChangeListener<GnssSnapshot> listener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);

    public SatelliteController(AppContext context) {
        this.gnss = context.gnss();
        this.sessions = context.sessions();
        this.timeServer = context.timeServer();
        this.recorder = context.recorder();
        this.bluetooth = context.bluetooth();
    }

    @FXML
    private void initialize() {
        timeTicker.setCycleCount(Timeline.INDEFINITE);
        // after a language change the view is recreated, the service keeps running meanwhile
        SntpServer.Status ntp = timeServer.status();
        ntpToggle.setSelected(ntp.running());
        ntpPort.setText(Integer.toString(ntp.running() ? ntp.port() : SntpServer.DEFAULT_PORT));
        ntpPort.setDisable(ntp.running());
        skyHolder.getChildren().setAll(skyPlot);
        barsScroll.setContent(snrBars);
        showBars(List.of());
        boolean elevated = gnss.query(GnssService::isElevated);
        elevateButton.setVisible(!elevated);
        elevateButton.setManaged(!elevated);
        hintLabel.visibleProperty().bind(hintLabel.textProperty().isNotEmpty());
        hintLabel.managedProperty().bind(hintLabel.visibleProperty());
        TableColumn<Satellite, Double> snrColumn = Tables.styled("col.gnss.snr", Satellite::snr, 105,
                v -> v <= 0 ? "–" : I18n.format("%.0f", v), (s, v) -> v <= 0 ? null : Styles.snrColor(v));
        satelliteTable.getColumns().setAll(List.of(
                Tables.column("col.gnss.name", SatellitePresenter::shortName, 70),
                Tables.column("col.gnss.id", Satellite::id, 60),
                Tables.column("col.gnss.system", Satellite::constellation, 85),
                Tables.column("col.gnss.orbit", s -> Orbit.of(s) == Orbit.UNKNOWN ? "" : Orbit.of(s).name(), 65),
                Tables.styled("col.gnss.status", SatellitePresenter::status, 110,
                        status -> I18n.t(SatellitePresenter.statusKey(status)),
                        (s, status) -> status == SatellitePresenter.Status.NO_SIGNAL ? Styles.WEAK : null),
                Tables.column("col.gnss.elevation", s -> s.hasPosition() ? Math.round(s.elevation()) : null, 95),
                Tables.column("col.gnss.trend", s -> trend(stats(s).trend()), 80),
                Tables.column("col.gnss.azimuth", s -> s.hasPosition() ? Math.round(s.azimuth()) : null, 85),
                snrColumn,
                snrColumn("col.gnss.snrMean", s -> stats(s).meanSnr()),
                snrColumn("col.gnss.snrMin", s -> stats(s).minSnr())));
        snrColumn.setSortType(TableColumn.SortType.DESCENDING);
        satelliteTable.getSortOrder().setAll(List.of(snrColumn));
        satelliteTable.setPlaceholder(new Label(I18n.t("gnss.table.empty")));

        systemTable.getColumns().setAll(List.of(
                Tables.column("col.gnss.system", SatelliteController::systemName, 110),
                Tables.column("col.gnss.visible", SatellitePresenter.SystemRow::visible, 85),
                Tables.column("col.gnss.received", SatellitePresenter.SystemRow::received, 95),
                Tables.column("col.gnss.usedCount", SatellitePresenter.SystemRow::used, 85),
                snrColumn("col.gnss.snrSystem", SatellitePresenter.SystemRow::meanSnr)));
        // fixed order: the total row stays at the bottom
        systemTable.getColumns().forEach(column -> column.setSortable(false));
        systemTable.setPlaceholder(new Label(I18n.t("gnss.table.empty")));
    }

    /** SNR column for mean and minimum values: NaN = no signal in the period. */
    private static <S> TableColumn<S, Double> snrColumn(String key, Function<S, Double> value) {
        return Tables.styled(key, value, 105, v -> Double.isNaN(v) ? "–" : I18n.format("%.0f", v),
                (row, v) -> Double.isNaN(v) ? null : Styles.snrColor(v));
    }

    private SatelliteTracker.Stats stats(Satellite s) {
        return stats.getOrDefault(s.id(), SatelliteTracker.Stats.NONE);
    }

    private static String trend(SatelliteTracker.Trend trend) {
        return switch (trend) {
            case RISING -> I18n.t("gnss.trend.rising");
            case SETTING -> I18n.t("gnss.trend.setting");
            case STEADY -> I18n.t("gnss.trend.steady");
            case UNKNOWN -> "";
        };
    }

    private static String systemName(SatellitePresenter.SystemRow row) {
        if (row.system() == null) {
            return I18n.t("gnss.system.total");
        }
        return Satellite.OTHER.equals(row.system()) ? I18n.t("gnss.constellation.other") : row.system();
    }

    @FXML
    private void toggleMask() {
        skyPlot.showMask(maskToggle.isSelected() ? gnss.query(service -> service.tracker().mask()) : null);
    }

    @FXML
    private void resetMask() {
        gnss.command(service -> service.tracker().resetMask());
        toggleMask();
    }

    @Override
    public void onShow() {
        gnss.snapshotProperty().addListener(listener);
        show(gnss.snapshotProperty().get());
        showTime();
        timeTicker.play();
    }

    @Override
    public void onHide() {
        gnss.snapshotProperty().removeListener(listener);
        timeTicker.stop();
    }

    /** GNSS time next to the system time and the state of the NTP service; runs once per second. */
    private void showTime() {
        Instant system = Instant.now();
        Instant gnssNow = gnss.query(service -> service.clock().now(System.nanoTime()));
        Instant lastFix = gnss.query(service -> service.clock().lastFix());
        timeGrid.getChildren().clear();
        Ui.keyValueRow(timeGrid, "gnss.time.gnss", gnssNow == null ? I18n.t("gnss.time.none") : UTC_MILLIS.format(gnssNow));
        Ui.keyValueRow(timeGrid, "gnss.time.system", UTC_MILLIS.format(system));
        Ui.keyValueRow(timeGrid, "gnss.time.offset", gnssNow == null ? "–"
                : I18n.format("%+d ms", Duration.between(gnssNow, system).toMillis()));
        Ui.keyValueRow(timeGrid, "gnss.time.lastFix", lastFix == null ? "–" : UTC_MILLIS.format(lastFix));

        SntpServer.Status status = timeServer.status();
        if (!status.running()) {
            ntpStatus.setText(ntpError == null ? I18n.t("gnss.ntp.off") : I18n.t("gnss.ntp.failed", ntpError));
        } else {
            String running = I18n.t("gnss.ntp.running", Integer.toString(status.port()), Long.toString(status.requests()),
                    status.lastClient() == null ? "–" : status.lastClient());
            ntpStatus.setText(gnssNow == null ? running + "\n" + I18n.t("gnss.ntp.unsynced") : running);
        }
    }

    @FXML
    private void toggleNtp() {
        ntpError = null;
        if (ntpToggle.isSelected()) {
            try {
                int port = Integer.parseInt(ntpPort.getText().trim());
                if (port < 1 || port > 65_535) {
                    throw new NumberFormatException();
                }
                timeServer.start(port);
            } catch (NumberFormatException e) {
                ntpError = I18n.t("gnss.ntp.badPort");
            } catch (IOException e) {
                ntpError = String.valueOf(e.getMessage());
            }
        } else {
            timeServer.stop();
        }
        boolean running = timeServer.status().running();
        ntpToggle.setSelected(running);
        ntpPort.setDisable(running);
        showTime();
    }

    private void show(GnssSnapshot s) {
        if (s == null) {
            boolean elevated = gnss.query(GnssService::isElevated);
            statusLabel.setText(I18n.t(elevated ? "gnss.state.starting" : "gnss.state.notElevated"));
            String hint = elevated ? null : "gnss.hint.notElevated";
            hintLabel.setText(hint == null ? "" : I18n.t(hint));
            clearLiveViews();
            return;
        }
        statusLabel.setText(switch (s.state()) {
            case RUNNING -> I18n.t(SatellitePresenter.stateKey(s.state()),
                    Ui.dateTime(s.time(), "fmt.dateTime"), s.sessionType());
            case SESSION_REJECTED, ERROR -> I18n.t(SatellitePresenter.stateKey(s.state()), I18n.t(s.message()));
            default -> I18n.t(SatellitePresenter.stateKey(s.state()));
        });
        String hint = SatellitePresenter.hintKey(s);
        hintLabel.setText(hint == null ? "" : I18n.t(hint));
        if (!SatellitePresenter.hasLiveData(s)) {
            // waiting or failed: the last satellites are no longer current and must not look as if they were
            clearLiveViews();
            return;
        }
        stats = gnss.query(service -> service.tracker().stats());
        toggleMask();
        skyPlot.show(s.satellites());
        satelliteTable.getItems().setAll(s.satellites());
        satelliteTable.sort();
        systemTable.getItems().setAll(SatellitePresenter.systemRows(s.satellites()));
        showSummary(s);
        showBars(s.satellites());
        showHistory();
    }

    /** Removes every live value so stale satellites cannot look current while waiting or after an error. */
    private void clearLiveViews() {
        stats = Map.of();
        skyPlot.showMask(null);
        skyPlot.show(List.of());
        satelliteTable.getItems().clear();
        systemTable.getItems().clear();
        Ui.keyValueRows(summaryGrid, List.of());
        showBars(List.of());
    }

    private void showSummary(GnssSnapshot s) {
        List<Map.Entry<String, String>> rows = new ArrayList<>();
        BiConsumer<String, String> row = (key, value) -> rows.add(Map.entry(key, value));
        row.accept("gnss.sum.satellites", I18n.t("gnss.sum.satellitesValue",
                Integer.toString(s.satellites().size()), Long.toString(s.receivedCount()), Long.toString(s.usedCount())));
        row.accept("gnss.sum.systems", SatellitePresenter.systems(s.satellites()));
        row.accept("gnss.sum.topFour", Double.isNaN(s.topFourSnr()) ? "–"
                : I18n.format("%.1f dB-Hz", s.topFourSnr()) + "  ·  " + I18n.t(SatellitePresenter.snrRating(s.topFourSnr())));
        row.accept("gnss.sum.dop", I18n.t("gnss.sum.dopValue", dop(s.pdop()), dop(s.hdop()), dop(s.vdop())));
        row.accept("gnss.sum.fix", s.fixValid()
                ? I18n.format("%.6f°, %.6f°", s.latitude(), s.longitude())
                        + (Double.isNaN(s.accuracyMeters()) ? "" : I18n.format("  (± %.0f m)", s.accuracyMeters()))
                : I18n.t("gnss.sum.noFix"));
        FixDetails d = s.details();
        if (s.fixValid()) {
            row.accept("gnss.sum.altitude",
                    Double.isNaN(d.altitude()) ? "–" : I18n.format("%.0f m", d.altitude()));
            row.accept("gnss.sum.motion",
                    (Double.isNaN(d.speed()) ? "–" : I18n.format("%.1f m/s", d.speed())) + "  ·  "
                            + (Double.isNaN(d.heading()) ? "–" : I18n.format("%.0f°", d.heading())));
            row.accept("gnss.sum.ellipse", Double.isNaN(d.errorMajor()) || Double.isNaN(d.errorMinor())
                    ? "–" : I18n.t("gnss.sum.ellipseValue", I18n.format("%.0f", d.errorMajor()),
                            I18n.format("%.0f", d.errorMinor()), Double.isNaN(d.errorAngle()) ? "–"
                                    : I18n.format("%.0f", d.errorAngle())));
        }
        row.accept("gnss.sum.session", I18n.t(s.sessionType()));
        Ui.keyValueRows(summaryGrid, rows);
    }

    /** Bar per satellite: dark = used for the position, light = received only. Strongest at the top. */
    private void showBars(List<Satellite> satellites) {
        Map<String, int[]> bars = SatellitePresenter.bars(satellites);
        snrBars.show(bars, I18n.t("gnss.legend.used"), I18n.t("gnss.legend.visible"));
    }

    private void showHistory() {
        Instant now = Instant.now();
        XYChart.Series<Number, Number> visible = new XYChart.Series<>();
        visible.setName(I18n.t("series.gnssVisible"));
        XYChart.Series<Number, Number> received = new XYChart.Series<>();
        received.setName(I18n.t("series.gnssReceived"));
        XYChart.Series<Number, Number> used = new XYChart.Series<>();
        used.setName(I18n.t("series.gnssUsed"));
        XYChart.Series<Number, Number> snr = new XYChart.Series<>();
        for (GnssService.Sample sample : gnss.history()) {
            double minutes = -Duration.between(sample.time(), now).toMillis() / 60_000.0;
            if (minutes < -60) {
                continue;
            }
            visible.getData().add(new XYChart.Data<>(minutes, sample.visible()));
            received.getData().add(new XYChart.Data<>(minutes, sample.received()));
            used.getData().add(new XYChart.Data<>(minutes, sample.used()));
            if (!Double.isNaN(sample.topFourSnr())) {
                snr.getData().add(new XYChart.Data<>(minutes, sample.topFourSnr()));
            }
        }
        countChart.getData().setAll(List.of(visible, received, used));
        snrChart.getData().setAll(List.of(snr));
    }

    private static String dop(double value) {
        return Double.isNaN(value) ? "–" : I18n.format("%.1f", value);
    }

    /**
     * Saves the measurement data, restarts the app via "Run as administrator" and exits this instance
     * as soon as Windows has accepted the start. If the prompt is cancelled, everything continues normally.
     */
    @FXML
    private void elevate() {
        if (elevating) {
            return;
        }
        Path session;
        String sha256;
        try {
            session = sessions.save();
            sha256 = SessionStore.sha256(session);
        } catch (IOException e) {
            statusLabel.setText(I18n.t("gnss.elevate.saveFailed", String.valueOf(e.getMessage())));
            return;
        }
        Path recordings = recorder.enabled() ? recorder.folder() : null;
        ContactLog.Status bluetoothLog = bluetooth.query(BluetoothService::logStatus);
        elevating = true;
        statusLabel.setText(I18n.t("gnss.elevate.asking"));
        // ShellExecute only returns once the UAC prompt is answered; on the FX thread the window would freeze
        Thread.ofPlatform().daemon().name("elevate").start(() -> {
            boolean started = Elevation.relaunchElevated(
                    new RestartArguments("satellites", session, sha256, recordings, bluetoothLog.folder(),
                            bluetoothLog.enabled()).toList());
            Platform.runLater(() -> elevated(started, session));
        });
    }

    private void elevated(boolean started, Path session) {
        elevating = false;
        if (started) {
            Platform.exit();
            return;
        }
        try {
            Files.deleteIfExists(session);
        } catch (IOException ignored) {
            // temp file is left behind; Windows cleans up the temp folder
        }
        statusLabel.setText(I18n.t("gnss.elevate.cancelled"));
    }
}
