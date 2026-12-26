package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.model.WifiViewModel;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.SeriesColors;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Entry;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Scope;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.SignalBars;
import io.github.dbuedenbender.radiotrail.ui.widgets.SignalHistoryChart;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.Tables;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.WifiCard;
import io.github.dbuedenbender.radiotrail.ui.widgets.WifiChannelPane;
import io.github.dbuedenbender.radiotrail.ui.widgets.WifiCheckPane;
import io.github.dbuedenbender.radiotrail.ui.widgets.WifiRadar;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiExport;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiService;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Wi-Fi: radar and list of the networks, rating of the user's own connection, channels, signal over time, and the
 * complete values for experts. One selected access point applies to all tabs.
 */
public class WifiController implements ViewLifecycle {

    @FXML
    private Label statusLabel;
    @FXML
    private TabPane tabs;
    // radar
    @FXML
    private Tab radarTab;
    @FXML
    private StackPane radarHolder;
    @FXML
    private ToggleGroup scopeGroup;
    @FXML
    private TextField searchField;
    @FXML
    private Label networkSummary;
    @FXML
    private TableView<Entry> networkTable;
    @FXML
    private VBox networkSide;
    // own connection and channels
    @FXML
    private Tab checkTab;
    @FXML
    private StackPane checkHolder;
    @FXML
    private Tab channelTab;
    @FXML
    private StackPane channelHolder;
    // signal of all access points
    @FXML
    private Tab signalTab;
    @FXML
    private ToggleGroup windowGroup;
    @FXML
    private StackPane signalHolder;
    @FXML
    private ListView<SignalHistoryChart.Series> signalLegend;
    // more data
    @FXML
    private Tab moreTab;
    @FXML
    private Label summaryLabel;
    @FXML
    private TableView<AccessPoint> apTable;
    @FXML
    private LineChart<Number, Number> apCountChart;

    private final ServiceModel<WifiSnapshot, WifiSample, WifiService> wifi;
    private final WifiViewModel view;
    private final ChangeListener<WifiSnapshot> snapshotListener = (obs, oldSnapshot, newSnapshot) -> show(newSnapshot);
    private final WifiRadar radar = new WifiRadar(this::select, this::find);
    private final WifiCard card = new WifiCard(() -> find(view().selected()), this::endSearch);
    private final WifiCheckPane checkPane = new WifiCheckPane();
    private final WifiChannelPane channelPane = new WifiChannelPane(this::select);
    private final SignalHistoryChart signalChart = new SignalHistoryChart(Duration.ofMinutes(1), this::select);
    private final SeriesColors colors = new SeriesColors();
    /** The age of the latest value keeps counting between two scans. */
    private final Timeline searchTicker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> {
        if (view().searchStart() != null && current() == radarTab) {
            showCard();
        }
    }));
    private boolean refreshing;

    public WifiController(AppContext context) {
        this.wifi = context.wifi();
        this.view = context.wifiView();
    }

    private WifiViewModel view() {
        return view;
    }

    @FXML
    private void initialize() {
        searchTicker.setCycleCount(Animation.INDEFINITE);
        radarHolder.getChildren().setAll(radar);
        networkSide.getChildren().add(card);
        checkHolder.getChildren().setAll(checkPane);
        channelHolder.getChildren().setAll(channelPane);
        signalHolder.getChildren().setAll(signalChart);
        initNetworkTable();
        initSignalLegend();
        initApTable();
        choose(scopeGroup, view.scope());
        choose(windowGroup, view.window());
        searchField.setText(view.filter());
        tabs.getSelectionModel().select(view.tab());
        for (ToggleGroup group : List.of(scopeGroup, windowGroup)) {
            group.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
                if (newToggle == null) {
                    oldToggle.setSelected(true);
                } else {
                    showTab();
                }
            });
        }
        searchField.textProperty().addListener(o -> showTab());
        // hidden tabs are not kept up to date
        tabs.getSelectionModel().selectedItemProperty().addListener(o -> showTab());
    }

    private static void choose(ToggleGroup group, String value) {
        group.getToggles().stream().filter(t -> value.equals(t.getUserData())).forEach(t -> t.setSelected(true));
    }

    private static String chosen(ToggleGroup group) {
        return group.getSelectedToggle().getUserData().toString();
    }

    private void initNetworkTable() {
        TableColumn<Entry, String> name = Tables.column("wifi.page.col.name",
                e -> WifiPresenter.label(e.contact().accessPoint()), 168);
        name.setCellFactory(column -> new NameCell());
        TableColumn<Entry, Integer> signal = Tables.column("wifi.page.col.signal",
                e -> WifiPresenter.signal(e.contact()), 56);
        signal.setCellFactory(column -> new SignalCell());
        networkTable.getColumns().setAll(List.of(name, signal,
                Tables.column("wifi.page.col.band", e -> WifiPresenter.band(e.contact().accessPoint()), 64),
                Tables.column("wifi.page.col.distance",
                        e -> WifiPresenter.distance(e.contact().distanceMeters()), 86)));
        networkTable.getColumns().forEach(column -> column.setSortable(false));
        // the name gets the room that the others do not need
        name.setPrefWidth(168);
        signal.setPrefWidth(56);
        networkTable.getColumns().get(2).setPrefWidth(62);
        networkTable.getColumns().get(3).setPrefWidth(86);
        networkTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        Label empty = new Label();
        empty.setWrapText(true);
        empty.setPadding(new Insets(8, 14, 8, 14));
        networkTable.setPlaceholder(empty);
        networkTable.getSelectionModel().selectedItemProperty().addListener((obs, oldEntry, entry) -> {
            if (!refreshing && entry != null) {
                select(entry.contact().number());
            }
        });
        networkTable.setRowFactory(table -> {
            TableRow<Entry> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (row.isEmpty()) {
                    return;
                }
                int number = row.getItem().contact().number();
                if (e.getClickCount() == 2) {
                    find(number);
                } else if (number != view.selected()) {
                    select(number); // the row was already highlighted for another access point of the network
                }
            });
            return row;
        });
    }

    /** Name with the marker colour of the radar; the own network is bold as well. */
    private static final class NameCell extends TableCell<Entry, String> {
        private final Region dot = new Region();
        private final Label name = new Label();
        private final Label mark = new Label();
        private final HBox box = new HBox(6, dot, name, mark);

        NameCell() {
            dot.getStyleClass().add("contact-dot");
            mark.getStyleClass().add("hint");
            mark.setMinWidth(Region.USE_PREF_SIZE);
            box.setAlignment(Pos.CENTER_LEFT);
            setPrefWidth(0); // long names are shortened, the mark stays
        }

        @Override
        protected void updateItem(String label, boolean empty) {
            super.updateItem(label, empty);
            Entry entry = empty || getTableRow() == null ? null : getTableRow().getItem();
            if (label == null || entry == null) {
                setGraphic(null);
                setTooltip(null);
                return;
            }
            name.setText(label);
            mark.setText(entry.mark());
            Styles.exclusive(dot, switch (entry.status()) {
                case CONNECTED -> "connected";
                case OWN_NETWORK -> "own";
                case OTHER -> null;
            }, "connected", "own");
            name.setStyle(entry.status() == Status.OTHER ? "" : "-fx-font-weight: bold;");
            setGraphic(box);
            setTooltip(Ui.tooltip(WifiPresenter.tooltip(entry)));
        }
    }

    /** Signal bars; the exact value is in the tooltip. */
    private static final class SignalCell extends TableCell<Entry, Integer> {
        private final SignalBars bars = new SignalBars();

        @Override
        protected void updateItem(Integer rssi, boolean empty) {
            super.updateItem(rssi, empty);
            if (empty || rssi == null) {
                setGraphic(null);
                setTooltip(null);
                return;
            }
            bars.show(ContactPresenter.bars(rssi), Styles.rssiColor(rssi));
            setGraphic(bars);
            setTooltip(Ui.tooltip(I18n.t(WifiPresenter.quality(rssi)) + "  ·  " + rssi + " dBm"));
        }
    }

    private void initSignalLegend() {
        signalLegend.setPlaceholder(new Label(I18n.t("wifi.summary.none")));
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
                    setTooltip(null);
                    return;
                }
                swatch.setStyle("-fx-background-color: " + item.color() + ";");
                setGraphic(swatch);
                setText(item.signal().getLast().rssi() + " dBm  " + item.label());
                setTooltip(Ui.tooltip(item.label()));
            }
        });
        signalLegend.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, item) -> {
            if (!refreshing && item != null) {
                select(item.number());
            }
        });
    }

    private void initApTable() {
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
                Tables.column("col.mac",
                        ap -> I18n.t(ap.locallyAdministered() ? "wifi.mac.local" : "wifi.mac.global"), 60)));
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
        apTable.getSelectionModel().selectedItemProperty().addListener((obs, oldAp, ap) -> {
            if (!refreshing && ap != null) {
                contacts().stream().filter(c -> c.accessPoint().bssid().equals(ap.bssid())).findFirst()
                        .ifPresent(c -> select(c.number()));
            }
        });
    }

    @Override
    public void onShow() {
        wifi.snapshotProperty().addListener(snapshotListener);
        show(snapshot());
        searchTicker.play();
    }

    @Override
    public void onHide() {
        wifi.snapshotProperty().removeListener(snapshotListener);
        searchTicker.stop();
    }

    private WifiSnapshot snapshot() {
        return wifi.snapshotProperty().get();
    }

    private WifiConnection connection() {
        return snapshot() == null ? null : snapshot().connection();
    }

    private List<WifiContact> contacts() {
        return wifi.query(WifiService::contacts);
    }

    /** {@code Tab.isSelected()} still has the old value while the selection model reports the change. */
    private Tab current() {
        return tabs.getSelectionModel().getSelectedItem();
    }

    /** The selection applies to all tabs. */
    private void select(int number) {
        view.select(number);
        showTab();
        revealSelectedRow();
    }

    /** Selects an access point and starts "warmer/colder" in its card. */
    private void find(int number) {
        view.search(number, Instant.now());
        showTab();
    }

    private void endSearch() {
        view.endSearch();
        showCard();
    }

    /** Scrolls only if the row is hidden: rows must not move under the mouse pointer. */
    private void revealSelectedRow() {
        int index = networkTable.getSelectionModel().getSelectedIndex();
        if (index < 0 || !(networkTable.lookup(".virtual-flow") instanceof VirtualFlow<?> flow)
                || flow.getFirstVisibleCell() == null || flow.getLastVisibleCell() == null) {
            return;
        }
        if (index < flow.getFirstVisibleCell().getIndex() || index > flow.getLastVisibleCell().getIndex()) {
            networkTable.scrollTo(Math.max(0, index - 2));
        }
    }

    private void show(WifiSnapshot snapshot) {
        statusLabel.setText(snapshot == null ? I18n.t("wifi.waiting")
                : snapshot.error() != null ? I18n.t(snapshot.error())
                : I18n.t("wifi.lastScan", Ui.dateTime(snapshot.time(), "fmt.dateTime"))
                        + (snapshot.adapter() != null ? "  ·  " + snapshot.adapter() : ""));
        // an error must be readable completely, the name of the adapter may be cut off
        statusLabel.setMinHeight(snapshot != null && snapshot.error() != null ? Region.USE_PREF_SIZE
                : Region.USE_COMPUTED_SIZE);
        showTab();
    }

    /** Updates the visible tab. */
    private void showTab() {
        view.show(tabs.getSelectionModel().getSelectedIndex(), chosen(scopeGroup), searchField.getText(),
                chosen(windowGroup));
        Instant now = Instant.now();
        List<WifiContact> contacts = contacts();
        if (contacts.stream().noneMatch(c -> c.number() == view.selected())) {
            view.select(0); // not seen for an hour
        }
        Tab tab = current();
        if (tab == radarTab) {
            showRadar(contacts, now);
        } else if (tab == checkTab) {
            checkPane.show(snapshot(), contacts, wifi.history(), now);
        } else if (tab == channelTab) {
            channelPane.show(snapshot(), contacts, view.selected());
        } else if (tab == signalTab) {
            showSignals(contacts, now);
        } else if (tab == moreTab) {
            showAccessPoints(contacts);
            showHistory(now);
        }
    }

    private void showRadar(List<WifiContact> contacts, Instant now) {
        Scope scope = Scope.valueOf(chosen(scopeGroup));
        List<Entry> entries = WifiPresenter.select(contacts, connection(), scope, searchField.getText());
        Entry selected = entries.stream().filter(e -> e.numbers().contains(view.selected())).findFirst().orElse(null);
        if (selected != null && view.searchStart() == null) {
            // the network may be represented by another access point than at the last scan
            view.select(selected.contact().number());
        }
        networkSummary.setText(WifiPresenter.radarSummary(contacts));
        ((Label) networkTable.getPlaceholder()).setText(
                WifiPresenter.emptyList(snapshot(), scope, searchField.getText()));
        refreshing = true;
        try {
            networkTable.getItems().setAll(entries);
            if (selected == null) {
                networkTable.getSelectionModel().clearSelection();
            } else {
                networkTable.getSelectionModel().select(selected);
            }
        } finally {
            refreshing = false;
        }
        radar.show(entries.stream().map(Entry::contact).toList(), connection(),
                selected == null ? 0 : selected.contact().number(), now);
        showCard();
    }

    private void showCard() {
        List<WifiContact> contacts = contacts();
        card.show(contacts.stream().filter(c -> c.number() == view.selected()).findFirst().orElse(null), contacts,
                connection(), view.searchStart(), Instant.now());
    }

    private void showSignals(List<WifiContact> contacts, Instant now) {
        int minutes = Integer.parseInt(chosen(windowGroup));
        Instant oldest = now.minus(Duration.ofMinutes(minutes));
        List<WifiContact> received = contacts.stream().filter(c -> c.lastSeen().isAfter(oldest)).toList();
        List<Integer> order = WifiPresenter.byImportance(received, connection());
        colors.assign(order, received.stream()
                .filter(c -> WifiPresenter.status(c.accessPoint(), connection()) == Status.CONNECTED)
                .mapToInt(WifiContact::number).findFirst().orElse(0));
        List<SignalHistoryChart.Series> series = received.stream()
                .sorted(Comparator.comparing((WifiContact c) -> SeriesColors.GREY.equals(colors.color(c.number())))
                        .thenComparing(WifiContact::number))
                .map(c -> new SignalHistoryChart.Series(c.number(), WifiPresenter.uniqueLabel(c, received),
                        colors.color(c.number()), c.signal())).toList();
        signalChart.show(series, view.selected(), minutes, now);
        refreshing = true;
        try {
            signalLegend.getItems().setAll(series);
            signalLegend.getSelectionModel().clearSelection();
            series.stream().filter(s -> s.number() == view.selected()).findFirst()
                    .ifPresent(s -> signalLegend.getSelectionModel().select(s));
        } finally {
            refreshing = false;
        }
    }

    private void showAccessPoints(List<WifiContact> contacts) {
        List<AccessPoint> accessPoints = snapshot() == null ? List.of() : snapshot().accessPoints();
        String selected = contacts.stream().filter(c -> c.number() == view.selected()).findFirst()
                .map(c -> c.accessPoint().bssid()).orElse(null);
        refreshing = true;
        try {
            apTable.getItems().setAll(accessPoints);
            apTable.sort();
            apTable.getSelectionModel().clearSelection();
            accessPoints.stream().filter(ap -> ap.bssid().equals(selected)).findFirst()
                    .ifPresent(ap -> apTable.getSelectionModel().select(ap));
        } finally {
            refreshing = false;
        }
        summaryLabel.setText(WifiPresenter.summary(accessPoints));
    }

    private void showHistory(Instant now) {
        XYChart.Series<Number, Number> count = new XYChart.Series<>();
        for (WifiSample sample : wifi.history()) {
            double minutes = -Duration.between(sample.time(), now).toMillis() / 60_000.0;
            if (minutes >= -60) {
                count.getData().add(new XYChart.Data<>(minutes, sample.accessPointCount()));
            }
        }
        apCountChart.getData().setAll(List.of(count));
    }

    @FXML
    private void scanNow() {
        wifi.command(WifiService::scanNow);
        statusLabel.setText(I18n.t("wifi.scanStarted"));
    }

    /** Exports the latest scan completely, regardless of the tab and the filter of the list. */
    @FXML
    private void exportCsv() {
        List<AccessPoint> aps = snapshot() == null ? List.of() : snapshot().accessPoints().stream()
                .sorted(Comparator.comparingInt(AccessPoint::rssi).reversed()).toList();
        if (aps.isEmpty()) {
            statusLabel.setText(I18n.t("wifi.export.none"));
            return;
        }
        ExportDialog.run(tabs, statusLabel, "wifi.export.title", I18n.t("export.file.wifi"), "wifi.export.done",
                aps.size(), ExportDialog.Format.csv(file -> WifiExport.writeAccessPointsCsv(file, aps)));
    }
}
