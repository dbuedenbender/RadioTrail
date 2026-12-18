package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.WifiExport;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiService;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.StackedBarChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;

/** Wi-Fi: connection, visible access points, channel occupancy and history. */
public class WifiController implements ViewLifecycle {

    @FXML
    private GridPane connectionGrid;
    @FXML
    private Label summaryLabel;
    @FXML
    private TableView<AccessPoint> apTable;
    @FXML
    private StackedBarChart<String, Number> channels24Chart;
    @FXML
    private StackedBarChart<String, Number> channels56Chart;
    @FXML
    private LineChart<Number, Number> rssiChart;
    @FXML
    private LineChart<Number, Number> apCountChart;
    @FXML
    private Label statusLabel;

    private final ServiceModel<WifiSnapshot, WifiSample, WifiService> wifi;
    private final ChangeListener<WifiSnapshot> snapshotListener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);

    public WifiController(AppContext context) {
        this.wifi = context.wifi();
    }

    @FXML
    private void initialize() {
        TableColumn<AccessPoint, Integer> rssiColumn = Tables.styled("col.rssi", AccessPoint::rssi, 90,
                Object::toString, (ap, rssi) -> Styles.rssiColor(rssi));
        apTable.getColumns().setAll(List.of(
                Tables.column("col.ssid", ap -> I18n.t(ap.name()), 150),
                Tables.column("col.bssid", AccessPoint::bssid, 130),
                rssiColumn,
                Tables.column("col.apVendor", AccessPoint::vendor, 150),
                Tables.column("col.apName", AccessPoint::deviceName, 130),
                Tables.column("col.quality", AccessPoint::linkQuality, 80),
                Tables.column("col.distance", AccessPoint::estimatedDistanceMeters, 85),
                Tables.column("col.band", AccessPoint::band, 65),
                Tables.column("col.channel", AccessPoint::channel, 60),
                Tables.column("col.width", AccessPoint::channelWidthMHz, 80),
                Tables.column("col.standard", ap -> I18n.t(ap.standard()), 100),
                Tables.column("col.security", ap -> I18n.t(ap.security()), 150),
                Tables.column("col.clients", AccessPoint::stations, 60),
                Tables.column("col.utilization", AccessPoint::utilizationPercent, 95),
                Tables.column("col.roaming", AccessPoint::roaming, 70),
                Tables.column("col.ftm", ap -> ap.ftm() ? I18n.t("common.yes") : "", 65),
                Tables.column("col.country", AccessPoint::country, 55),
                Tables.column("col.beacon", AccessPoint::beaconIntervalMs, 80),
                Tables.column("col.mac", ap -> I18n.t(ap.locallyAdministered() ? "wifi.mac.local" : "wifi.mac.global"), 60)));
        rssiColumn.setSortType(TableColumn.SortType.DESCENDING);
        apTable.getSortOrder().setAll(List.of(rssiColumn));
        apTable.setPlaceholder(new Label(I18n.t("wifi.table.empty")));
        apTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(AccessPoint ap, boolean empty) {
                super.updateItem(ap, empty);
                setStyle(!empty && ap != null && ap.connected() ? "-fx-font-weight: bold;" : "");
            }
        });
    }

    @Override
    public void onShow() {
        wifi.snapshotProperty().addListener(snapshotListener);
        show(wifi.snapshotProperty().get());
    }

    @Override
    public void onHide() {
        wifi.snapshotProperty().removeListener(snapshotListener);
    }

    private void show(WifiSnapshot snapshot) {
        if (snapshot == null) {
            statusLabel.setText(I18n.t("wifi.waiting"));
            return;
        }
        String scanInfo = I18n.t("wifi.lastScan", Ui.dateTime(snapshot.time(), "fmt.dateTime"))
                + (snapshot.adapter() != null ? "  ·  " + snapshot.adapter() : "");
        statusLabel.setText(snapshot.error() != null ? I18n.t(snapshot.error()) : scanInfo);
        List<AccessPoint> accessPoints = snapshot.accessPoints();
        showConnection(snapshot.connection(), snapshot.adapter(), accessPoints);
        apTable.getItems().setAll(accessPoints);
        apTable.sort();
        summaryLabel.setText(WifiPresenter.summary(accessPoints));
        showChannels(accessPoints);
        showHistory();
    }

    private void showConnection(WifiConnection c, String adapter, List<AccessPoint> accessPoints) {
        connectionGrid.getChildren().clear();
        if (c == null) {
            Ui.keyValueRow(connectionGrid, "wifi.conn.connection",
                    I18n.t(adapter == null ? "wifi.conn.noAdapter" : "wifi.conn.notConnected"));
            return;
        }
        Ui.keyValueRow(connectionGrid, "wifi.conn.ssid",
                c.profile().equals(c.ssid()) ? c.ssid() : I18n.t("wifi.conn.profile", c.ssid(), c.profile()));
        Ui.keyValueRow(connectionGrid, "wifi.conn.bssid", c.bssid());
        String device = accessPoints.stream().filter(AccessPoint::connected).findFirst()
                .map(WifiPresenter::device).orElse("");
        if (!device.isEmpty()) {
            Ui.keyValueRow(connectionGrid, "wifi.conn.device", device);
        }
        Ui.keyValueRow(connectionGrid, "wifi.conn.standard",
                c.channel() != null ? I18n.t("wifi.conn.channel", c.standard(), Integer.toString(c.channel())) : I18n.t(c.standard()));
        Ui.keyValueRow(connectionGrid, "wifi.conn.signal",
                (c.rssi() != null ? c.rssi() + " dBm  ·  " : "") + c.signalQuality() + " %");
        Ui.keyValueRow(connectionGrid, "wifi.conn.rate",
                I18n.t("wifi.conn.rateValue", I18n.format("%.0f", c.rxMbps()), I18n.format("%.0f", c.txMbps())));
        Ui.keyValueRow(connectionGrid, "wifi.conn.security", I18n.t(c.security()));
    }

    private void showChannels(List<AccessPoint> aps) {
        fillChannelChart(channels24Chart, WifiPresenter.channels24(aps));
        fillChannelChart(channels56Chart, WifiPresenter.channels56(aps));
    }

    private static void fillChannelChart(StackedBarChart<String, Number> chart, Map<String, int[]> counts) {
        chart.getData().clear();
        ((CategoryAxis) chart.getXAxis()).setCategories(FXCollections.observableArrayList(counts.keySet()));
        XYChart.Series<String, Number> strong = new XYChart.Series<>();
        strong.setName(I18n.t("series.strong", Integer.toString(WifiPresenter.STRONG_SIGNAL_DBM)));
        XYChart.Series<String, Number> weak = new XYChart.Series<>();
        weak.setName(I18n.t("series.weak"));
        counts.forEach((channel, values) -> {
            strong.getData().add(new XYChart.Data<>(channel, values[0]));
            weak.getData().add(new XYChart.Data<>(channel, values[1]));
        });
        chart.getData().setAll(List.of(strong, weak));
    }

    private void showHistory() {
        Instant now = Instant.now();
        XYChart.Series<Number, Number> rssi = new XYChart.Series<>();
        XYChart.Series<Number, Number> count = new XYChart.Series<>();
        for (WifiSample sample : wifi.history()) {
            double minutes = -Duration.between(sample.time(), now).toMillis() / 60_000.0;
            if (minutes < -60) {
                continue;
            }
            if (!Double.isNaN(sample.rssi())) {
                rssi.getData().add(new XYChart.Data<>(minutes, sample.rssi()));
            }
            count.getData().add(new XYChart.Data<>(minutes, sample.accessPointCount()));
        }
        rssiChart.getData().setAll(List.of(rssi));
        apCountChart.getData().setAll(List.of(count));
    }

    @FXML
    private void scanNow() {
        wifi.command(WifiService::scanNow);
        statusLabel.setText(I18n.t("wifi.scanStarted"));
    }

    @FXML
    private void exportCsv() {
        List<AccessPoint> aps = List.copyOf(apTable.getItems());
        if (aps.isEmpty()) {
            statusLabel.setText(I18n.t("wifi.export.none"));
            return;
        }
        ExportDialog.run(apTable, statusLabel, "wifi.export.title", I18n.t("export.file.wifi"), "wifi.export.done", aps.size(),
                ExportDialog.Format.csv(file -> WifiExport.writeAccessPointsCsv(file, aps)));
    }
}
