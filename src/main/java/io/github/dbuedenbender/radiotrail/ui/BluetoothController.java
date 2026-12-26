package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;
import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.BleExport;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothAdapter;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSample;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSnapshot;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactLog;
import io.github.dbuedenbender.radiotrail.bluetooth.PairedDevice;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.sightings.SightingExport;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.ui.model.BluetoothViewModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecorderModel;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.present.BluetoothPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.RadarLayout;
import io.github.dbuedenbender.radiotrail.ui.present.SeriesColors;
import io.github.dbuedenbender.radiotrail.ui.widgets.BleDetailPane;
import io.github.dbuedenbender.radiotrail.ui.widgets.CategoryBars;
import io.github.dbuedenbender.radiotrail.ui.widgets.ContactCard;
import io.github.dbuedenbender.radiotrail.ui.widgets.ContactNotice;
import io.github.dbuedenbender.radiotrail.ui.widgets.ContactRadar;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.SignalBars;
import io.github.dbuedenbender.radiotrail.ui.widgets.SignalHistoryChart;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Bluetooth: radar and list of the devices, live search for one of them, signal of all devices over time, log, and
 * the complete readings for experts. One selected device applies to all tabs.
 */
public class BluetoothController implements ViewLifecycle {

    @FXML
    private Label statusLabel;
    @FXML
    private CheckBox noticesBox;
    @FXML
    private CheckBox logBox;
    @FXML
    private TabPane tabs;
    @FXML
    private VBox noticePane;
    // radar
    @FXML
    private StackPane radarHolder;
    @FXML
    private ToggleGroup filterGroup;
    @FXML
    private TextField searchField;
    @FXML
    private Label contactSummary;
    @FXML
    private TableView<BleContact> contactTable;
    @FXML
    private VBox contactSide;
    // live search
    @FXML
    private Tab detailTab;
    @FXML
    private StackPane detailHolder;
    // signal of all devices
    @FXML
    private Tab signalTab;
    @FXML
    private ToggleGroup windowGroup;
    @FXML
    private StackPane signalHolder;
    @FXML
    private ListView<SignalHistoryChart.Series> signalLegend;
    // log
    @FXML
    private Label logStatus;
    @FXML
    private CheckBox logSelectedBox;
    @FXML
    private TableView<ContactEvent> logTable;
    // more data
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
    private LineChart<Number, Number> countChart;

    private final ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth;
    private final BluetoothViewModel view;
    private final CategoryBars kindBars = new CategoryBars(I18n.t("chart.bleKinds"));
    private final CategoryBars manufacturerBars = new CategoryBars(I18n.t("chart.bleManufacturers"));
    private final ChangeListener<BluetoothSnapshot> snapshotListener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);
    private final BleDetailPane detailPane = new BleDetailPane(this::readGatt);
    private final ContactRadar radar = new ContactRadar(this::select, this::find);
    private final SignalHistoryChart signalChart = new SignalHistoryChart(Duration.ofSeconds(30), this::select);
    private final SeriesColors colors = new SeriesColors();
    private final ContactCard contactCard = new ContactCard(new ContactCard.Actions() {
        @Override
        public void rename(int number, String name) {
            bluetooth.command(service -> service.rename(number, name));
            showContacts();
        }

        @Override
        public void watch(int number, boolean watched) {
            bluetooth.command(service -> service.watch(number, watched));
            showContacts();
            revealSelectedRow();
        }

        @Override
        public void find(int number) {
            BluetoothController.this.find(number);
        }
    });
    /** Live signal in the search tab, 4 times per second. */
    private final Timeline liveTicker = new Timeline(new KeyFrame(javafx.util.Duration.millis(250), e -> liveTick()));
    /** Hints also have to disappear between two scan passes. */
    private final Timeline noticeTicker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> showNotices()));
    private boolean refreshing;
    /** Shown in the search tab as long as no device is selected. */
    private Node noDevicePane;

    public BluetoothController(AppContext context) {
        this.bluetooth = context.bluetooth();
        this.view = context.bluetoothView();
    }

    @FXML
    private void initialize() {
        liveTicker.setCycleCount(Animation.INDEFINITE);
        noticeTicker.setCycleCount(Animation.INDEFINITE);
        noticesBox.setSelected(view.noticesEnabled());
        radarHolder.getChildren().setAll(radar);
        contactSide.getChildren().add(contactCard);
        noDevicePane = noDevicePane();
        signalHolder.getChildren().setAll(signalChart);
        initContactTable();
        initSignalLegend();
        initLogTable();
        initDeviceTables();
        for (ToggleGroup group : List.of(filterGroup, windowGroup)) {
            group.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
                if (newToggle == null) {
                    oldToggle.setSelected(true);
                } else {
                    showContacts();
                }
            });
        }
        searchField.textProperty().addListener(o -> showContacts());
        logSelectedBox.selectedProperty().addListener(o -> showLog());
        // hidden tabs are not kept up to date
        tabs.getSelectionModel().selectedItemProperty().addListener(o -> showContacts());
    }

    private Node noDevicePane() {
        Label title = new Label(I18n.t("ble.search.none"));
        title.getStyleClass().add("contact-title");
        Label hint = new Label(I18n.t("ble.search.noneHint"));
        hint.getStyleClass().add("hint");
        Button button = new Button(I18n.t("ble.search.toRadar"));
        button.getStyleClass().add("primary");
        button.setOnAction(e -> tabs.getSelectionModel().selectFirst());
        VBox box = new VBox(12, title, hint, button);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("card");
        return box;
    }

    private void initContactTable() {
        TableColumn<BleContact, Integer> rssi = Tables.column("col.bt.signal", c -> c.device().rssi(), 58);
        rssi.setCellFactory(column -> new SignalCell());
        TableColumn<BleContact, String> name = Tables.column("col.bt.device", ContactPresenter::label, 172);
        name.setCellFactory(column -> new ContactNameCell());
        contactTable.getColumns().setAll(List.of(
                name,
                rssi,
                Tables.styled("col.bt.distance", c -> c.device().estimatedDistanceMeters(), 62,
                        v -> I18n.t("ble.distance", I18n.format("%.1f", v)), null),
                Tables.column("col.bt.seen", c -> ContactPresenter.age(c.lastSeen(), Instant.now()), 62)));
        contactTable.getColumns().forEach(column -> column.setSortable(false));
        contactTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        contactTable.setPlaceholder(new Label(I18n.t("ble.contacts.empty")));
        contactTable.getSelectionModel().selectedItemProperty().addListener((obs, oldContact, newContact) -> {
            if (!refreshing && newContact != null) {
                select(newContact.number());
            }
        });
        contactTable.setRowFactory(table -> {
            TableRow<BleContact> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    find(row.getItem().number());
                }
            });
            return row;
        });
    }

    /** Signal bars; the exact value is in the tooltip. */
    private static final class SignalCell extends javafx.scene.control.TableCell<BleContact, Integer> {
        private final SignalBars bars = new SignalBars();

        @Override
        protected void updateItem(Integer rssi, boolean empty) {
            super.updateItem(rssi, empty);
            BleContact contact = empty || getTableRow() == null ? null : getTableRow().getItem();
            if (rssi == null || contact == null) {
                setGraphic(null);
                setTooltip(null);
                return;
            }
            bars.show(contact.visible() ? ContactPresenter.bars(rssi) : 0, Styles.rssiColor(rssi));
            setGraphic(bars);
            setTooltip(Ui.tooltip(rssi + " dBm"));
        }
    }

    /** Name with the marker colours of the radar. */
    private static final class ContactNameCell extends javafx.scene.control.TableCell<BleContact, String> {
        private final Region dot = new Region();

        ContactNameCell() {
            dot.getStyleClass().add("contact-dot");
        }

        @Override
        protected void updateItem(String label, boolean empty) {
            super.updateItem(label, empty);
            BleContact contact = empty || getTableRow() == null ? null : getTableRow().getItem();
            if (label == null || contact == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            setText(label);
            String status = switch (ContactPresenter.status(contact)) {
                case FRESH -> "fresh";
                case WATCHED -> "watched";
                case KNOWN -> "known";
                case OTHER -> null;
            };
            Styles.exclusive(dot, status, "fresh", "watched", "known");
            dot.setOpacity(contact.visible() ? 1 : 0.35);
            setGraphic(dot);
        }
    }

    private void initSignalLegend() {
        signalLegend.setPlaceholder(new Label(I18n.t("ble.contacts.empty")));
        signalLegend.setCellFactory(list -> new ListCell<>() {
            private final Region swatch = new Region();

            {
                swatch.getStyleClass().add("series-swatch");
                setPrefWidth(0); // long names are shortened instead of scrolled
            }

            @Override
            protected void updateItem(SignalHistoryChart.Series item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                swatch.setStyle("-fx-background-color: " + item.color() + ";");
                setGraphic(swatch);
                setText(item.label() + (item.signal().isEmpty() ? ""
                        : "  " + item.signal().getLast().rssi() + " dBm"));
            }
        });
        signalLegend.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, item) -> {
            if (!refreshing && item != null) {
                select(item.number());
            }
        });
    }

    private void initLogTable() {
        logTable.getColumns().setAll(List.of(
                Tables.column("col.log.time", e -> Ui.dateTime(e.time(), "fmt.dateTime"), 140),
                Tables.column("col.bt.device", ContactPresenter::label, 200),
                Tables.column("col.log.event", e -> I18n.t(e.type().label()), 130),
                Tables.column("col.log.detail", e -> e.detail() == null ? "" : I18n.t(e.detail()), 330),
                Tables.column("col.log.identity", e -> I18n.t(e.identity().label()), 130)));
        logTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        logTable.setPlaceholder(new Label(I18n.t("ble.log.empty")));
    }

    private void initDeviceTables() {
        for (CategoryBars bars : List.of(kindBars, manufacturerBars)) {
            HBox.setHgrow(bars, Priority.ALWAYS);
            bars.setMaxWidth(Double.MAX_VALUE);
            bars.setPrefWidth(0); // both halves equally wide
        }
        typesBox.getChildren().setAll(kindBars, manufacturerBars);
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
                if (e.getClickCount() == 2 && !row.isEmpty() && select(row.getItem())) {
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
        view.restartNotices(events());
        show(bluetooth.snapshotProperty().get());
        liveTicker.play();
        noticeTicker.play();
    }

    @Override
    public void onHide() {
        bluetooth.snapshotProperty().removeListener(snapshotListener);
        liveTicker.stop();
        noticeTicker.stop();
        noticePane.getChildren().clear();
    }

    private List<ContactEvent> events() {
        return bluetooth.query(BluetoothService::logEvents);
    }

    private void liveTick() {
        if (detailTab.isSelected()) {
            detailPane.tick(bluetooth.query(BluetoothService::trackSamples), Instant.now());
        }
    }

    /** The selection applies to radar, list, live search, chart and log. */
    private void select(int number) {
        view.select(number);
        bluetooth.command(service -> service.follow(number));
        showContacts();
        revealSelectedRow();
    }

    /** Scrolls only if the row is hidden: rows must not move under the mouse pointer. */
    private void revealSelectedRow() {
        int index = contactTable.getSelectionModel().getSelectedIndex();
        if (index < 0 || !(contactTable.lookup(".virtual-flow") instanceof VirtualFlow<?> flow)
                || flow.getFirstVisibleCell() == null || flow.getLastVisibleCell() == null) {
            return;
        }
        if (index < flow.getFirstVisibleCell().getIndex() || index > flow.getLastVisibleCell().getIndex()) {
            contactTable.scrollTo(Math.max(0, index - 2));
        }
    }

    /** @return false if the device cannot be followed because it sends no address */
    private boolean select(BleDevice device) {
        BleContact contact = bluetooth.query(service -> service.contactWithAddress(device.address()));
        if (contact == null) {
            statusLabel.setText(I18n.t("ble.select.anonymous"));
            return false;
        }
        select(contact.number());
        return true;
    }

    /** Selects a device and opens the live search. */
    private void find(int number) {
        select(number);
        tabs.getSelectionModel().select(detailTab);
    }

    private void show(BluetoothSnapshot snapshot) {
        if (snapshot == null) {
            statusLabel.setText(I18n.t("ble.waiting"));
            showContacts();
            return;
        }
        statusLabel.setText(snapshot.error() != null ? I18n.t(snapshot.error())
                : I18n.t("ble.lastUpdate", Ui.dateTime(snapshot.time(), "fmt.dateTime")));
        showContacts();
        showAdapter(snapshot.adapter(), snapshot.scanning());
        showDevices(snapshot);
        showHistory();
    }

    /** Everything that depends on the followed devices, the selection or the filter. */
    private void showContacts() {
        Instant now = Instant.now();
        List<BleContact> all = bluetooth.query(BluetoothService::contacts);
        int number = view.selected();
        BleContact selected = number == 0 ? null : bluetooth.query(service -> service.contact(number));
        // the contact can have been merged with an earlier one or be forgotten
        int current = selected == null ? 0 : selected.number();
        view.select(current);

        List<BleContact> shown = ContactPresenter.select(all, filter(), searchField.getText());
        contactSummary.setText(ContactPresenter.summary(all));
        refreshing = true;
        try {
            contactTable.getItems().setAll(shown);
            BleContact row = shown.stream().filter(c -> c.number() == current).findFirst().orElse(null);
            if (row == null) {
                contactTable.getSelectionModel().clearSelection();
            } else {
                contactTable.getSelectionModel().select(row);
            }
        } finally {
            refreshing = false;
        }
        radar.show(RadarLayout.layout(shown, now), current);
        contactCard.show(selected, number, bluetooth.query(BluetoothService::namesSaved), now);
        detailHolder.getChildren().setAll(selected == null ? noDevicePane : detailPane);
        if (selected == null) {
            detailPane.show(null);
        } else {
            detailPane.show(selected.device(), ContactPresenter.label(selected));
        }
        // isSelected() still has the old value while the selection model reports the change
        if (tabs.getSelectionModel().getSelectedItem() == signalTab) {
            showSignals(all, current, now);
        }
        showLog();
        showNotices();
    }

    private ContactPresenter.Filter filter() {
        return ContactPresenter.Filter.valueOf(filterGroup.getSelectedToggle().getUserData().toString());
    }

    private void showSignals(List<BleContact> all, int selected, Instant now) {
        int minutes = Integer.parseInt(windowGroup.getSelectedToggle().getUserData().toString());
        Instant oldest = now.minus(Duration.ofMinutes(minutes));
        List<BleContact> received = all.stream().filter(c -> c.lastSeen().isAfter(oldest)).toList();
        colors.update(received);
        List<SignalHistoryChart.Series> series = received.stream()
                .sorted(java.util.Comparator.comparing((BleContact c) -> SeriesColors.GREY.equals(colors.color(c.number())))
                        .thenComparing(BleContact::number))
                .map(c -> new SignalHistoryChart.Series(c.number(), ContactPresenter.label(c),
                        colors.color(c.number()), c.signal())).toList();
        signalChart.show(series, selected, minutes, now);
        refreshing = true;
        try {
            signalLegend.getItems().setAll(series);
            signalLegend.getSelectionModel().clearSelection();
            series.stream().filter(s -> s.number() == selected).findFirst()
                    .ifPresent(s -> signalLegend.getSelectionModel().select(s));
        } finally {
            refreshing = false;
        }
    }

    private void showLog() {
        ContactLog.Status log = bluetooth.query(BluetoothService::logStatus);
        boolean writing = log.enabled();
        logBox.setSelected(writing);
        Text error = log.error();
        Path file = log.file();
        logStatus.setText(error != null ? I18n.t(error) : !writing ? I18n.t("ble.log.off")
                : file == null ? I18n.t("ble.log.on") : I18n.t("ble.log.file", file.toString()));
        Styles.exclusive(logStatus, error == null ? null : "problem-text", "problem-text");
        List<ContactEvent> rows = selectedLog(events()).reversed();
        // unchanged rows stay, so that reading and scrolling are not disturbed
        if (!rows.equals(logTable.getItems())) {
            logTable.getItems().setAll(rows);
        }
    }

    /** Entries of the selected device if the user wants only those, including those before a change of address. */
    private List<ContactEvent> selectedLog(List<ContactEvent> events) {
        int selected = view.selected();
        if (!logSelectedBox.isSelected() || selected == 0) {
            return events;
        }
        return events.stream().filter(e -> e.number() == selected).toList();
    }

    private void showNotices() {
        List<ContactEvent> notices = view.notices(events(), Instant.now());
        List<Long> shown = noticePane.getChildren().stream().map(node -> (Long) node.getUserData()).toList();
        if (shown.equals(notices.stream().map(ContactEvent::sequence).toList())) {
            return;
        }
        noticePane.getChildren().setAll(notices.stream().map(this::notice).toList());
    }

    private Node notice(ContactEvent event) {
        ContactNotice notice = new ContactNotice(I18n.t("ble.notice.new", ContactPresenter.label(event)),
                () -> {
                    view.dismiss(event);
                    tabs.getSelectionModel().selectFirst();
                    select(event.number());
                }, () -> {
                    view.dismiss(event);
                    showNotices();
                });
        notice.setUserData(event.sequence());
        return notice;
    }

    private void showDevices(BluetoothSnapshot snapshot) {
        List<BleDevice> devices = snapshot.devices();
        int number = view.selected();
        BleContact contact = number == 0 ? null : bluetooth.query(service -> service.contact(number));
        refreshing = true;
        try {
            deviceTable.getItems().setAll(devices);
            deviceTable.sort();
            BleDevice selected = contact == null ? null : devices.stream()
                    .filter(d -> d.rawAddress() == contact.device().rawAddress()).findFirst().orElse(null);
            if (selected != null) {
                deviceTable.getSelectionModel().select(selected);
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
    private void toggleNotices() {
        view.setNoticesEnabled(noticesBox.isSelected(), events());
        showNotices();
    }

    @FXML
    private void toggleLog() {
        bluetooth.command(service -> service.setLogging(logBox.isSelected()));
        showLog();
    }

    @FXML
    private void openLogFolder() {
        Path folder = bluetooth.query(BluetoothService::logStatus).folder();
        Thread.ofPlatform().daemon().name("open-bluetooth-log").start(() -> {
            try {
                if (!RecorderModel.openInFileManager(folder)) {
                    Platform.runLater(() -> statusLabel.setText(I18n.t("rec.folder.noExplorer")));
                }
            } catch (IOException | RuntimeException e) {
                Diagnostics.error("Bluetooth log folder not opened", e);
                Platform.runLater(() -> statusLabel.setText(I18n.t("ble.log.folderError", folder.toString())));
            }
        });
    }

    @FXML
    private void exportLog() {
        List<ContactEvent> events = selectedLog(events());
        if (events.isEmpty()) {
            statusLabel.setText(I18n.t("ble.log.empty"));
            return;
        }
        ExportDialog.run(tabs, statusLabel, "ble.log.export.title", I18n.t("export.file.bleLog"), "ble.log.export.done",
                events.size(), ExportDialog.Format.csv(file -> ContactLog.writeCsv(file, events)));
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
        ExportDialog.run(tabs, statusLabel, "ble.sightings.title", I18n.t("export.file.bleSightings"), "ble.sightings.done",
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
        ExportDialog.run(tabs, statusLabel, "ble.export.title", "bluetooth", "ble.export.done", devices.size(),
                ExportDialog.Format.csv(file -> BleExport.writeDevicesCsv(file, devices)));
    }
}
