package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService.RssiSample;
import io.github.dbuedenbender.radiotrail.bluetooth.GattReader.GattInfo;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.BluetoothPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.LiveSignal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Detail view of a BLE device: all details and readings, live signal for tracking it down
 * ("warmer/colder") and reading device information via GATT.
 * Does not query any service: the data comes from the controller ({@link #show}, {@link #tick}, {@link #gattResult}).
 */
public final class BleDetailPane extends HBox {

    private static final Duration CHART_WINDOW = Duration.ofSeconds(60);

    private final Consumer<BleDevice> gattRequest;
    private final Label title = new Label();
    private final Label subtitle = new Label();
    private final GridPane infoGrid = new GridPane();
    private final GridPane gattGrid = new GridPane();
    private final Label gattStatus = new Label();
    private final Button gattButton = new Button(I18n.t("ble.gatt.read"));
    private final Label liveRssi = new Label("–");
    private final Label liveTrend = new Label();
    private final Label liveInfo = new Label();
    private final LiveSignalChart liveChart;
    private final Map<String, GattInfo> gattResults = new HashMap<>();
    private BleDevice device;
    private String readingAddress;

    /** @param gattRequest called on a click on "Read"; the result arrives via {@link #gattResult}. */
    public BleDetailPane(Consumer<BleDevice> gattRequest) {
        this.gattRequest = gattRequest;
        setSpacing(16);

        title.getStyleClass().add("view-title");
        subtitle.getStyleClass().add("view-subtitle");
        subtitle.setWrapText(true);
        infoGrid.setHgap(24);
        infoGrid.setVgap(6);
        gattGrid.setHgap(24);
        gattGrid.setVgap(6);
        gattStatus.getStyleClass().add("hint");
        gattStatus.setWrapText(true);
        gattButton.setTooltip(Ui.tooltip(I18n.t("ble.gatt.read.tip")));
        gattButton.setOnAction(e -> readGatt());

        VBox infoCard = card("ble.card.device", infoGrid);
        VBox gattCard = card("ble.card.gatt", gattButton, gattStatus, gattGrid);
        VBox left = new VBox(12, title, subtitle, infoCard, gattCard);
        ScrollPane leftScroll = new ScrollPane(left);
        leftScroll.setFitToWidth(true);
        leftScroll.getStyleClass().add("plain-scroll");
        leftScroll.setPrefWidth(0);
        HBox.setHgrow(leftScroll, Priority.ALWAYS);

        liveRssi.getStyleClass().add("live-rssi");
        liveTrend.getStyleClass().add("live-trend");
        liveInfo.getStyleClass().add("hint");
        liveInfo.setWrapText(true);
        // fixed scale (-100 to -20 dBm) so a level jump while walking around stays visible
        liveChart = new LiveSignalChart(CHART_WINDOW.getSeconds());
        VBox.setVgrow(liveChart, Priority.ALWAYS);
        Label hint = new Label(I18n.t("ble.live.hint"));
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        hint.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        HBox big = new HBox(16, liveRssi, liveTrend);
        big.setAlignment(Pos.BASELINE_LEFT);
        VBox liveCard = card("ble.card.live", big, liveInfo, liveChart, hint);
        VBox.setVgrow(liveChart, Priority.ALWAYS);
        liveCard.setPrefWidth(0);
        HBox.setHgrow(liveCard, Priority.ALWAYS);

        getChildren().addAll(leftScroll, liveCard);
        show(null);
    }

    private static VBox card(String titleKey, javafx.scene.Node... content) {
        Label heading = new Label(I18n.t(titleKey));
        heading.getStyleClass().add("card-title");
        VBox card = new VBox(10, heading);
        card.getChildren().addAll(content);
        card.getStyleClass().add("card");
        return card;
    }

    /** Shows the device details under the given name. */
    public void show(BleDevice d, String name) {
        show(d);
        title.setText(name);
    }

    /** Shows the device details; null = nothing selected. */
    public void show(BleDevice d) {
        device = d;
        infoGrid.getChildren().clear();
        if (d == null) {
            title.setText(I18n.t("ble.detail.none"));
            subtitle.setText(I18n.t("ble.detail.noneHint"));
            gattButton.setDisable(true);
            showGatt();
            return;
        }
        title.setText(BluetoothPresenter.label(d));
        subtitle.setText(d.address() + "  ·  " + I18n.t(d.addressType()));
        row(infoGrid, I18n.t("col.bt.kind"), orDash(I18n.t(d.kind())));
        row(infoGrid, I18n.t("col.bt.manufacturer"), orDash(d.manufacturer()));
        row(infoGrid, I18n.t("col.rssi"), Integer.toString(d.rssi()));
        row(infoGrid, I18n.t("col.distance"), I18n.format("%.1f", d.estimatedDistanceMeters()));
        row(infoGrid, I18n.t("col.bt.txPower"), d.txPower() == null ? "–" : d.txPower().toString());
        row(infoGrid, I18n.t("col.bt.connectable"), I18n.t(d.connectable() ? "common.yes" : "common.no"));
        row(infoGrid, I18n.t("col.bt.services"), orDash(d.services()));
        row(infoGrid, I18n.t("col.bt.packets"), Integer.toString(d.advertisements()));
        row(infoGrid, I18n.t("ble.detail.firstSeen"), Ui.dateTime(d.firstSeen(), "fmt.dateTime"));
        d.readings().forEach((key, value) -> row(infoGrid, I18n.t(key), I18n.t(value)));
        gattButton.setDisable(!d.connectable() || readingAddress != null);
        showGatt();
    }

    private void showGatt() {
        gattGrid.getChildren().clear();
        if (device == null) {
            gattStatus.setText("");
            return;
        }
        if (device.address().equals(readingAddress)) {
            gattStatus.setText(I18n.t("ble.gatt.reading"));
            return;
        }
        GattInfo info = gattResults.get(device.address());
        if (info == null) {
            gattStatus.setText(I18n.t(device.connectable() ? "ble.gatt.notRead" : "ble.gatt.notConnectable"));
            return;
        }
        gattStatus.setText(info.error() != null ? I18n.t(info.error())
                : info.values().isEmpty() ? I18n.t("ble.gatt.nothing") : "");
        if (info.name() != null) {
            row(gattGrid, I18n.t("col.bt.name"), info.name());
        }
        info.values().forEach((key, value) -> row(gattGrid, I18n.t(key), I18n.t(value)));
        if (!info.services().isEmpty()) {
            row(gattGrid, I18n.t("ble.gatt.services"), String.join(", ", info.services()));
        }
    }

    private void readGatt() {
        if (device == null || readingAddress != null) {
            return;
        }
        readingAddress = device.address();
        gattButton.setDisable(true);
        showGatt();
        gattRequest.accept(device);
    }

    /** Result of a GATT query; call on the FX thread. */
    public void gattResult(String address, GattInfo info) {
        gattResults.put(address, info);
        if (address.equals(readingAddress)) {
            readingAddress = null;
        }
        if (device != null) {
            gattButton.setDisable(!device.connectable() || readingAddress != null);
        }
        showGatt();
    }

    /** Live display from the single values of the tracked device; called several times per second. */
    public void tick(List<RssiSample> samples, Instant now) {
        if (device == null) {
            liveRssi.setText("–");
            liveTrend.setText("");
            liveInfo.setText("");
            liveChart.clear();
            return;
        }
        long window = CHART_WINDOW.getSeconds();
        liveChart.setData(LiveSignal.points(samples, now, window), LiveSignal.smoothed(samples, now, window));

        LiveSignal.State state = LiveSignal.evaluate(samples, now, device.rssi(), device.estimatedDistanceMeters());
        if (state.lostSeconds() != null) {
            liveRssi.setText("–");
            liveTrend.setText("");
            liveInfo.setText(state.lostSeconds() < 0 ? I18n.t("ble.live.waiting")
                    : I18n.t("ble.live.lost", Long.toString(state.lostSeconds())));
            Styles.exclusive(liveTrend, null, "warmer", "colder");
            return;
        }
        liveRssi.setText(I18n.t("ble.live.distance", I18n.format("%.1f", state.distance())));
        String kind = switch (state.trend()) {
            case WARMER -> "warmer";
            case COLDER -> "colder";
            default -> null;
        };
        liveTrend.setText(state.trend() == LiveSignal.Trend.UNKNOWN ? ""
                : I18n.t(kind == null ? "ble.live.same" : "ble.live." + kind, I18n.format("%+.0f", state.diffDb())));
        Styles.exclusive(liveTrend, kind, "warmer", "colder");
        liveInfo.setText(I18n.t("ble.live.info", I18n.format("%.0f", state.rssi()),
                I18n.format("%.1f", state.perSecond())));
    }

    private static void row(GridPane grid, String name, String value) {
        Label key = new Label(name);
        key.getStyleClass().add("kv-key");
        key.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        Label text = new Label(value);
        text.getStyleClass().add("kv-value");
        text.setWrapText(true);
        grid.addRow(grid.getRowCount(), key, text);
    }

    private static String orDash(String s) {
        return s == null ? "–" : s;
    }
}
