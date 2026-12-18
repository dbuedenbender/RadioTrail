package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.present.CellularPresenter;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.cellular.Cell;
import io.github.dbuedenbender.radiotrail.cellular.CellMath;
import io.github.dbuedenbender.radiotrail.cellular.CellExport;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.cellular.CellularSnapshot;
import io.github.dbuedenbender.radiotrail.cellular.ModemInfo;
import io.github.dbuedenbender.radiotrail.cellular.NetworkInfo;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.sightings.SightingExport;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;

/** Cellular: modem, SIM, network registration, serving and neighbouring cells, history. */
public class CellularController implements ViewLifecycle {

    @FXML
    private Label statusLabel;
    @FXML
    private GridPane modemGrid;
    @FXML
    private GridPane networkGrid;
    @FXML
    private Label summaryLabel;
    @FXML
    private TableView<Cell> cellTable;
    @FXML
    private LineChart<Number, Number> signalChart;
    @FXML
    private LineChart<Number, Number> cellCountChart;

    private final ServiceModel<CellularSnapshot, CellularService.Sample, CellularService> cellular;
    private final ChangeListener<CellularSnapshot> listener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);

    public CellularController(AppContext context) {
        this.cellular = context.cellular();
    }

    @FXML
    private void initialize() {
        cellTable.getColumns().setAll(List.of(
                Tables.column("col.cell.role", c -> I18n.t(c.serving() ? "cell.role.serving" : "cell.role.neighbor"), 95),
                Tables.column("col.cell.technology", Cell::technology, 75),
                Tables.column("col.cell.operator", c -> CellMath.operator(c.providerId()), 130),
                Tables.column("col.cell.band", Cell::band, 110),
                Tables.column("col.cell.channel", Cell::channel, 80),
                Tables.column("col.cell.id", Cell::cellId, 110),
                Tables.column("col.cell.site", Cell::site, 105),
                Tables.column("col.cell.area", Cell::areaCode, 75),
                Tables.column("col.cell.pci", Cell::physicalId, 60),
                Tables.styled("col.cell.signal", Cell::signalDbm, 95, v -> I18n.format("%.0f", v),
                        (c, v) -> Styles.levelColor(CellularPresenter.ratingLevel(c))),
                Tables.decimal("col.cell.quality", Cell::qualityDb, 80),
                Tables.decimal("col.cell.snr", Cell::snrDb, 75),
                Tables.column("col.cell.ta", c -> Double.isNaN(c.distanceMeters()) ? null : Math.round(c.distanceMeters()), 95)));
        cellTable.setPlaceholder(new Label(I18n.t("cell.table.empty")));
        cellTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(Cell cell, boolean empty) {
                super.updateItem(cell, empty);
                setStyle(!empty && cell != null && cell.serving() ? "-fx-font-weight: bold;" : "");
            }
        });
    }

    @Override
    public void onShow() {
        cellular.snapshotProperty().addListener(listener);
        show(cellular.snapshotProperty().get());
    }

    @Override
    public void onHide() {
        cellular.snapshotProperty().removeListener(listener);
    }

    private void show(CellularSnapshot s) {
        if (s == null) {
            statusLabel.setText(I18n.t("cell.waiting"));
            return;
        }
        statusLabel.setText(s.error() != null ? I18n.t(s.error())
                : I18n.t("cell.lastUpdate", Ui.dateTime(s.time(), "fmt.dateTime")));
        showModem(s.modem());
        showNetwork(s.network(), s.servingCell());
        cellTable.getItems().setAll(s.cells());
        cellTable.sort();
        summaryLabel.setText(CellularPresenter.summary(s, cellular.query(service -> service.sightings().size())));
        showHistory();
    }

    private void showModem(ModemInfo m) {
        modemGrid.getChildren().clear();
        if (m == null) {
            Ui.keyValueRow(modemGrid, "cell.modem.model", I18n.t("cell.err.noModem"));
            return;
        }
        Ui.keyValueRow(modemGrid, "cell.modem.model", join(m.manufacturer(), m.model()));
        Ui.keyValueRow(modemGrid, "cell.modem.firmware", orDash(m.firmware()));
        Ui.keyValueRow(modemGrid, "cell.modem.imei", orDash(m.imei()));
        Ui.keyValueRow(modemGrid, "cell.modem.technologies", CellularPresenter.technologies(m.supportedClasses()));
        Ui.keyValueRow(modemGrid, "cell.modem.radio", m.radioOn() == null ? "–"
                : I18n.t(m.radioOn() ? "cell.radio.on" : "cell.radio.off"));
        Ui.keyValueRow(modemGrid, "cell.modem.status", CellularPresenter.modemStatus(m.deviceStatus()));
        Ui.keyValueRow(modemGrid, "cell.modem.sim", m.simIccId() == null ? I18n.t("cell.sim.none")
                : m.simProvider() != null ? m.simProvider() + "  ·  " + m.simIccId() : m.simIccId());
    }

    private void showNetwork(NetworkInfo n, Cell serving) {
        networkGrid.getChildren().clear();
        if (n == null) {
            Ui.keyValueRow(networkGrid, "cell.net.state", "–");
            return;
        }
        Ui.keyValueRow(networkGrid, "cell.net.state", CellularPresenter.registration(n.registrationState())
                + (n.registrationError() != 0 ? I18n.t("cell.net.error", I18n.format("0x%08X", n.registrationError())) : ""));
        String operator = n.providerName() != null ? n.providerName() : CellMath.operator(n.providerId());
        Ui.keyValueRow(networkGrid, "cell.net.operator", operator == null ? "–"
                : n.providerId() != null ? operator + "  (" + n.providerId() + ")" : operator);
        Ui.keyValueRow(networkGrid, "cell.net.technology", n.dataClass() == 0 ? "–" : CellularPresenter.technologies(n.dataClass()));
        Ui.keyValueRow(networkGrid, "cell.net.apn", orDash(n.accessPointName()));
        if (serving == null) {
            Ui.keyValueRow(networkGrid, "cell.net.signal", "–");
            return;
        }
        Ui.keyValueRow(networkGrid, "cell.net.cell", I18n.t(CellularService.label(serving)));
        StringBuilder signal = new StringBuilder();
        if (serving.signalDbm() != null) {
            signal.append(I18n.format("%.0f dBm (%s)", serving.signalDbm(), CellularPresenter.signalName(serving.technology())));
        }
        if (serving.qualityDb() != null) {
            signal.append(I18n.format("  ·  RSRQ %.1f dB", serving.qualityDb()));
        }
        if (serving.snrDb() != null) {
            signal.append(I18n.format("  ·  SNR %.1f dB", serving.snrDb()));
        }
        Ui.keyValueRow(networkGrid, "cell.net.signal", signal.length() == 0 ? "–"
                : signal + "  ·  " + I18n.t(CellularPresenter.rating(serving)));
        if (!Double.isNaN(serving.distanceMeters())) {
            Ui.keyValueRow(networkGrid, "cell.net.distance", I18n.t("cell.net.distanceValue",
                    I18n.format("%.0f", serving.distanceMeters())));
        }
    }

    private void showHistory() {
        Instant now = Instant.now();
        XYChart.Series<Number, Number> signal = new XYChart.Series<>();
        signal.setName(I18n.t("series.cellSignal"));
        XYChart.Series<Number, Number> quality = new XYChart.Series<>();
        quality.setName(I18n.t("series.cellQuality"));
        XYChart.Series<Number, Number> count = new XYChart.Series<>();
        for (CellularService.Sample sample : cellular.history()) {
            double minutes = -Duration.between(sample.time(), now).toMillis() / 60_000.0;
            if (minutes < -60) {
                continue;
            }
            if (!Double.isNaN(sample.servingSignalDbm())) {
                signal.getData().add(new XYChart.Data<>(minutes, sample.servingSignalDbm()));
            }
            if (!Double.isNaN(sample.servingQualityDb())) {
                quality.getData().add(new XYChart.Data<>(minutes, sample.servingQualityDb()));
            }
            count.getData().add(new XYChart.Data<>(minutes, sample.cellCount()));
        }
        signalChart.getData().setAll(List.of(signal, quality));
        cellCountChart.getData().setAll(List.of(count));
    }

    @FXML
    private void refresh() {
        cellular.command(CellularService::refresh);
        statusLabel.setText(I18n.t("cell.refreshing"));
    }

    @FXML
    private void exportCells() {
        List<Cell> cells = List.copyOf(cellTable.getItems());
        if (cells.isEmpty()) {
            statusLabel.setText(I18n.t("cell.export.none"));
            return;
        }
        ExportDialog.run(cellTable, statusLabel, "cell.export.title", I18n.t("export.file.cells"), "cell.export.done", cells.size(),
                ExportDialog.Format.csv(file -> CellExport.writeCellsCsv(file, cells)));
    }

    @FXML
    private void exportSightings() {
        List<Sighting> sightings = cellular.query(service -> service.sightings().all());
        if (sightings.isEmpty()) {
            statusLabel.setText(I18n.t("cell.sightings.none"));
            return;
        }
        ExportDialog.run(cellTable, statusLabel, "cell.sightings.title", I18n.t("export.file.cellSightings"), "cell.sightings.done",
                sightings.size(),
                ExportDialog.Format.gpx(file -> SightingExport.writeGpx(file, sightings, null, null)),
                ExportDialog.Format.csv(file -> SightingExport.writeCsv(file, sightings, "sightings.flag.serving")));
    }

    private static String join(String a, String b) {
        return a == null ? orDash(b) : b == null ? a : a + " " + b;
    }

    private static String orDash(String s) {
        return s == null ? "–" : s;
    }
}
