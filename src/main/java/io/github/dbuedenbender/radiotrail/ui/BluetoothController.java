package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.present.BluetoothPresenter;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.CategoryBars;
import io.github.dbuedenbender.radiotrail.ui.widgets.BleDetailPane;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothAdapter;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSample;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSnapshot;
import io.github.dbuedenbender.radiotrail.bluetooth.PairedDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.BleExport;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.sightings.SightingExport;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javafx.animation.Animation;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;

/** Bluetooth: adapter, visible BLE devices with details and live search, paired devices, types and history. */
public class BluetoothController implements ViewLifecycle {

    @FXML
    private GridPane adapterGrid;
    @FXML
    private Label summaryLabel;
    @FXML
    private TableView<BleDevice> deviceTable;
    @FXML
    private TableView<PairedDevice> pairedTable;
    @FXML
    private HBox typesBox;
    @FXML
    private TabPane tabs;
    @FXML
    private Tab detailTab;
    @FXML
    private StackPane detailHolder;
    @FXML
    private LineChart<Number, Number> countChart;
    @FXML
    private Label statusLabel;

    private final ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth;
    private final CategoryBars kindBars = new CategoryBars(I18n.t("chart.bleKinds"));
    private final CategoryBars manufacturerBars = new CategoryBars(I18n.t("chart.bleManufacturers"));
    private final ChangeListener<BluetoothSnapshot> snapshotListener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);
    private final BleDetailPane detailPane = new BleDetailPane(this::readGatt);
    /** Live signal in the detail tab, 4 times per second. */
    private final Timeline liveTicker = new Timeline(new KeyFrame(javafx.util.Duration.millis(250), e -> liveTick()));
    /** Selected device; kept when the table is rebuilt. */
    private String selectedAddress;
    private boolean refreshing;

    public BluetoothController(AppContext context) {
        this.bluetooth = context.bluetooth();
    }

    @FXML
    private void initialize() {
        for (CategoryBars bars : List.of(kindBars, manufacturerBars)) {
            HBox.setHgrow(bars, Priority.ALWAYS);
            bars.setMaxWidth(Double.MAX_VALUE);
            bars.setPrefWidth(0); // both halves equally wide
        }
        typesBox.getChildren().setAll(kindBars, manufacturerBars);
        detailHolder.getChildren().setAll(detailPane);
        liveTicker.setCycleCount(Animation.INDEFINITE);
        TableColumn<BleDevice, Integer> rssiColumn = Tables.styled("col.rssi", BleDevice::rssi, 90,
                Object::toString, (d, rssi) -> Styles.rssiColor(rssi));
        String yes = I18n.t("common.yes");
        deviceTable.getColumns().setAll(List.of(
                Tables.column("col.bt.name", BleDevice::name, 150),
                Tables.column("col.bt.address", BleDevice::address, 130),
                rssiColumn,
                Tables.decimal("col.distance", BleDevice::estimatedDistanceMeters, 85),
                Tables.column("col.bt.kind", BleDevice::kind, 160),
                Tables.column("col.bt.manufacturer", BleDevice::manufacturer, 110),
                Tables.column("col.bt.addressType", BleDevice::addressType, 175),
                Tables.column("col.bt.connectable", d -> d.connectable() ? yes : "", 80),
                Tables.column("col.bt.txPower", BleDevice::txPower, 75),
                Tables.column("col.bt.readings", BleDevice::readingsSummary, 220),
                Tables.column("col.bt.services", BleDevice::services, 160),
                Tables.column("col.bt.packets", BleDevice::advertisements, 75),
                Tables.column("col.bt.lastSeen", d -> Math.max(0, Duration.between(d.lastSeen(), Instant.now()).getSeconds()), 80)));
        rssiColumn.setSortType(TableColumn.SortType.DESCENDING);
        deviceTable.getSortOrder().setAll(List.of(rssiColumn));
        deviceTable.setPlaceholder(new Label(I18n.t("ble.table.empty")));
        deviceTable.getSelectionModel().selectedItemProperty().addListener((obs, oldDevice, newDevice) -> {
            if (!refreshing && newDevice != null) {
                select(newDevice);
            }
        });
        deviceTable.setRowFactory(table -> {
            TableRow<BleDevice> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    select(row.getItem());
                    tabs.getSelectionModel().select(detailTab);
                }
            });
            return row;
        });

        pairedTable.getColumns().setAll(List.of(
                Tables.column("col.bt.name", PairedDevice::name, 200),
                Tables.column("col.bt.address", PairedDevice::address, 130),
                Tables.column("col.bt.class", PairedDevice::deviceClass, 120),
                Tables.column("col.bt.connected", d -> d.connected() ? yes : "", 80),
                Tables.column("col.bt.authenticated", d -> d.authenticated() ? yes : "", 80),
                Tables.column("col.bt.lastSeenDate", d -> Ui.dateTime(d.lastSeen(), "fmt.dateTime"), 150),
                Tables.column("col.bt.lastUsed", d -> Ui.dateTime(d.lastUsed(), "fmt.dateTime"), 150)));
        pairedTable.setPlaceholder(new Label(I18n.t("ble.paired.empty")));
    }

    @Override
    public void onShow() {
        bluetooth.snapshotProperty().addListener(snapshotListener);
        show(bluetooth.snapshotProperty().get());
        liveTicker.play();
    }

    @Override
    public void onHide() {
        bluetooth.snapshotProperty().removeListener(snapshotListener);
        liveTicker.stop();
    }

    private void liveTick() {
        if (detailTab.isSelected()) {
            detailPane.tick(bluetooth.query(BluetoothService::trackSamples), Instant.now());
        }
    }

    /** Selects a device for the detail tab and live search. */
    private void select(BleDevice device) {
        selectedAddress = device.address();
        bluetooth.command(service -> service.track(device.rawAddress()));
        detailPane.show(device);
    }

    private void show(BluetoothSnapshot snapshot) {
        if (snapshot == null) {
            statusLabel.setText(I18n.t("ble.waiting"));
            return;
        }
        String info = I18n.t("ble.lastUpdate", Ui.dateTime(snapshot.time(), "fmt.dateTime"),
                Long.toString(BluetoothService.VISIBLE_FOR.getSeconds()));
        statusLabel.setText(snapshot.error() != null ? I18n.t(snapshot.error()) : info);
        showAdapter(snapshot.adapter(), snapshot.scanning());
        List<BleDevice> devices = snapshot.devices();
        refreshing = true;
        try {
            deviceTable.getItems().setAll(devices);
            deviceTable.sort();
            BleDevice selected = devices.stream().filter(d -> d.address().equals(selectedAddress)).findFirst().orElse(null);
            if (selected != null) {
                deviceTable.getSelectionModel().select(selected);
                detailPane.show(selected);
            } else {
                deviceTable.getSelectionModel().clearSelection();
            }
        } finally {
            refreshing = false;
        }
        pairedTable.getItems().setAll(snapshot.paired());
        pairedTable.sort();
        summaryLabel.setText(BluetoothPresenter.summary(devices,
                bluetooth.query(service -> service.sightings().size())));
        String strong = I18n.t("series.strong", Integer.toString(BluetoothPresenter.STRONG_SIGNAL_DBM));
        kindBars.show(BluetoothPresenter.byKind(devices), strong, I18n.t("series.weak"));
        manufacturerBars.show(BluetoothPresenter.byManufacturer(devices), strong, I18n.t("series.weak"));
        showHistory();
    }

    private void showAdapter(BluetoothAdapter adapter, boolean scanning) {
        adapterGrid.getChildren().clear();
        if (adapter == null) {
            Ui.keyValueRow(adapterGrid, "ble.adapter.name", I18n.t("ble.adapter.none"));
            return;
        }
        Ui.keyValueRow(adapterGrid, "ble.adapter.name", adapter.name());
        Ui.keyValueRow(adapterGrid, "ble.adapter.address", adapter.address());
        Ui.keyValueRow(adapterGrid, "ble.adapter.manufacturer", adapter.manufacturer());
        Ui.keyValueRow(adapterGrid, "ble.adapter.scan", I18n.t(scanning ? "ble.scan.active" : "ble.scan.stopped"));
    }

    /** Reads GATT in the background; the result goes to the detail view on the FX thread. */
    private void readGatt(BleDevice device) {
        bluetooth.query(service -> service.readGatt(device)).thenAccept(info ->
                Platform.runLater(() -> detailPane.gattResult(device.address(), info)));
    }

    private void showHistory() {
        Instant now = Instant.now();
        XYChart.Series<Number, Number> all = new XYChart.Series<>();
        all.setName(I18n.t("series.bleDevices"));
        XYChart.Series<Number, Number> beacons = new XYChart.Series<>();
        beacons.setName(I18n.t("series.bleBeacons"));
        for (BluetoothSample sample : bluetooth.history()) {
            double minutes = -Duration.between(sample.time(), now).toMillis() / 60_000.0;
            if (minutes < -60) {
                continue;
            }
            all.getData().add(new XYChart.Data<>(minutes, sample.deviceCount()));
            beacons.getData().add(new XYChart.Data<>(minutes, sample.beaconCount()));
        }
        countChart.getData().setAll(List.of(all, beacons));
    }

    @FXML
    private void rescan() {
        bluetooth.command(BluetoothService::rescan);
        statusLabel.setText(I18n.t("ble.rescanStarted"));
    }

    @FXML
    private void exportSightings() {
        List<Sighting> sightings = bluetooth.query(service -> service.sightings().all());
        if (sightings.isEmpty()) {
            statusLabel.setText(I18n.t("ble.sightings.none"));
            return;
        }
        ExportDialog.run(deviceTable, statusLabel, "ble.sightings.title", I18n.t("export.file.bleSightings"), "ble.sightings.done",
                sightings.size(),
                ExportDialog.Format.gpx(file -> SightingExport.writeGpx(file, sightings, "Beacon", "Bluetooth")),
                ExportDialog.Format.csv(file -> SightingExport.writeCsv(file, sightings, "sightings.flag.beacon")));
    }

    @FXML
    private void exportCsv() {
        List<BleDevice> devices = List.copyOf(deviceTable.getItems());
        if (devices.isEmpty()) {
            statusLabel.setText(I18n.t("ble.export.none"));
            return;
        }
        ExportDialog.run(deviceTable, statusLabel, "ble.export.title", "bluetooth", "ble.export.done", devices.size(),
                ExportDialog.Format.csv(file -> BleExport.writeDevicesCsv(file, devices)));
    }
}
