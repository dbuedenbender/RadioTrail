package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.present.PositionTexts;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.gnss.DeviceInfo;
import io.github.dbuedenbender.radiotrail.gnss.DeviceInspector;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.track.Sample;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TitledPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

/** Information about the GNSS module: runtime status of positioning plus hardware and driver data. */
public class DeviceController implements ViewLifecycle {

    @FXML
    private GridPane runtimeGrid;
    @FXML
    private VBox devicesBox;
    @FXML
    private Label statusLabel;

    private final PositionModel service;
    private final InvalidationListener runtimeListener = observable -> showRuntime();
    /** Translation key -> value. */
    private Map<String, String> runtime = Map.of();
    private List<DeviceInfo> devices;
    /** A scan takes a few seconds; while it runs, showing the view again or "Reload" does not start another one. */
    private boolean scanning;

    public DeviceController(AppContext context) {
        this.service = context.position();
    }

    @Override
    public void onShow() {
        service.fixProperty().addListener(runtimeListener);
        service.statusProperty().addListener(runtimeListener);
        showRuntime();
        if (devices == null && !scanning) {
            reloadDevices();
        }
    }

    @Override
    public void onHide() {
        service.fixProperty().removeListener(runtimeListener);
        service.statusProperty().removeListener(runtimeListener);
    }

    private void showRuntime() {
        Map<String, String> r = new LinkedHashMap<>();
        r.put("rt.status", I18n.t(service.statusProperty().get()));
        Fix fix = service.fixProperty().get();
        if (fix != null) {
            r.put("rt.source", fix.positionSource() == null ? I18n.t("rt.sourceUnknown") : I18n.t(fix.positionSource().label()));
            r.put("rt.lastFix", Ui.dateTime(fix.timestamp(), "fmt.dateTime"));
            r.put("rt.accuracy", String.format("± %.0f m", fix.errorRadiusMeters()));
            if (!Double.isNaN(fix.pdop()) || !Double.isNaN(fix.hdop())) {
                r.put("rt.dop", PositionTexts.formatDop(fix));
            }
            if (fix.hasAltitude()) {
                r.put("rt.altitude", PositionTexts.formatAltitude(fix));
            }
        }
        r.put("stats.firstFix", Ui.duration(service.timeToFirstFixProperty().get()));
        Duration ttff = service.timeToFirstSatelliteFixProperty().get();
        r.put("stats.ttff", ttff == null ? I18n.t("stats.noSatFix") : Ui.duration(ttff));
        List<Sample> history = service.history();
        if (!history.isEmpty()) {
            long satellite = history.stream().filter(s -> s.fix().positionSource() == PositionSource.SATELLITE).count();
            r.put("rt.satShare", I18n.t("rt.satShareValue",
                    String.format("%.0f", 100.0 * satellite / history.size()), Integer.toString(history.size())));
        }
        runtime = r;
        fillGrid(runtimeGrid, r);
    }

    @FXML
    private void reloadDevices() {
        statusLabel.setText(I18n.t("device.reading"));
        if (scanning) {
            return;
        }
        scanning = true;
        Thread worker = new Thread(() -> {
            try {
                DeviceInspector.Result found = DeviceInspector.findGnssDevices();
                Platform.runLater(() -> {
                    scanning = false;
                    showDevices(found);
                });
            } catch (RuntimeException | LinkageError e) {
                Platform.runLater(() -> {
                    scanning = false;
                    statusLabel.setText(I18n.t("device.readError", String.valueOf(e.getMessage())));
                });
            }
        }, "device-inspector");
        worker.setDaemon(true);
        worker.start();
    }

    private void showDevices(DeviceInspector.Result result) {
        devices = result.devices();
        devicesBox.getChildren().clear();
        if (devices.isEmpty()) {
            Label diagnosis = new Label(I18n.t("device.notFound", Integer.toString(result.scanned()),
                    Integer.toString(result.lastError()),
                    result.sensorNames().isEmpty() ? I18n.t("device.none") : String.join(", ", result.sensorNames())));
            diagnosis.setWrapText(true);
            devicesBox.getChildren().add(diagnosis);
        }
        for (DeviceInfo device : devices) {
            GridPane grid = new GridPane();
            grid.setHgap(24);
            grid.setVgap(6);
            fillGrid(grid, device.properties());
            TitledPane pane = new TitledPane(I18n.t(device.category()) + ":  " + device.name(), grid);
            pane.setExpanded(device.gnss());
            devicesBox.getChildren().add(pane);
        }
        statusLabel.setText(I18n.t("device.found", Integer.toString(devices.size()), Integer.toString(result.scanned())));
    }

    private static void fillGrid(GridPane grid, Map<String, ?> values) {
        grid.getChildren().clear();
        values.forEach((key, value) -> Ui.keyValueRow(grid, key, text(value)));
    }

    /** Value for display: texts are translated, everything else stays as it is. */
    private static String text(Object value) {
        return value instanceof io.github.dbuedenbender.radiotrail.i18n.Text t ? I18n.t(t) : String.valueOf(value);
    }

    @FXML
    private void copyToClipboard() {
        StringBuilder sb = new StringBuilder(I18n.t("device.card.runtime")).append('\n');
        runtime.forEach((k, v) -> sb.append("  ").append(I18n.t(k)).append(": ").append(v).append('\n'));
        if (devices != null) {
            for (DeviceInfo d : devices) {
                sb.append('\n').append(I18n.t(d.category())).append(": ").append(d.name()).append('\n');
                d.properties().forEach((k, v) -> sb.append("  ").append(I18n.t(k)).append(": ")
                        .append(I18n.t(v).replace("\n", "\n    ")).append('\n'));
            }
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(sb.toString());
        Clipboard.getSystemClipboard().setContent(content);
        statusLabel.setText(I18n.t("device.copied"));
    }
}
