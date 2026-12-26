package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.LiveSignal.Trend;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.WifiSearch;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.SecurityLevel;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;

import java.time.Instant;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The selected access point in plain words, or the search for it. */
public final class WifiCard extends VBox {

    private static final double HEIGHT = 178;

    private final Label title = new Label();
    private final Tooltip titleTip = Ui.tooltip("");
    private final Label relation = line();
    private final SignalBars bars = new SignalBars();
    private final Label signal = line();
    private final HBox signalRow = new HBox(8, bars, signal);
    private final Label channel = line();
    private final Label security = line();
    private final Tooltip securityTip = Ui.tooltip("");
    private final Label maker = line();
    private final Tooltip makerTip = Ui.tooltip("");
    private final Label gone = line();
    private final Label noneHint = line();
    private final Label trend = new Label();
    private final Label best = line();
    private final Label searchHint = line();
    private final Button find = new Button(I18n.t("wifi.page.find"));
    private final Button stop = new Button(I18n.t("wifi.page.find.stop"));

    /**
     * @param onFind the user wants to find the shown access point
     * @param onStop the user ends the search
     */
    public WifiCard(Runnable onFind, Runnable onStop) {
        getStyleClass().addAll("card", "wifi-card");
        title.getStyleClass().add("contact-title");
        title.setTooltip(titleTip);
        trend.getStyleClass().addAll("live-trend", "wifi-trend");
        security.setTooltip(securityTip);
        // one line with the whole text in the tooltip: the card has a constant height
        maker.setWrapText(false);
        maker.setTooltip(makerTip);
        signalRow.setAlignment(Pos.CENTER_LEFT);
        find.getStyleClass().add("primary");
        find.setMinWidth(USE_PREF_SIZE);
        find.setOnAction(e -> onFind.run());
        Ui.tip(find, "wifi.page.find.tip");
        stop.setMinWidth(USE_PREF_SIZE);
        stop.setOnAction(e -> onStop.run());
        noneHint.setText(I18n.t("wifi.page.none.hint"));
        searchHint.setText(I18n.t("wifi.page.find.hint"));
        // constant height: otherwise the list above would jump
        setMinHeight(HEIGHT);
        setPrefHeight(HEIGHT);
        setMaxHeight(HEIGHT);
    }

    private static Label line() {
        Label label = new Label();
        label.getStyleClass().add("wifi-fact");
        label.setWrapText(true);
        label.setMinHeight(USE_PREF_SIZE);
        return label;
    }

    /**
     * @param c           null = nothing selected
     * @param contacts    all access points of the last hour
     * @param connection  null without a connection
     * @param searchStart null = no search
     */
    public void show(WifiContact c, List<WifiContact> contacts, WifiConnection connection, Instant searchStart,
            Instant now) {
        if (c == null) {
            title.setText(I18n.t("wifi.page.none"));
            titleTip.setText(I18n.t("wifi.page.none"));
            use(title, noneHint);
            return;
        }
        AccessPoint ap = c.accessPoint();
        String name = WifiPresenter.label(ap);
        titleTip.setText(I18n.t("wifi.page.title.tip", name, ap.bssid(), Ui.dateTime(c.firstSeen(), "fmt.time")));
        int rssi = WifiPresenter.signal(c);
        bars.show(c.visible() ? ContactPresenter.bars(rssi) : 0, Styles.rssiColor(rssi));
        signal.setText(I18n.t("wifi.page.signal", I18n.t(WifiPresenter.quality(rssi)), Integer.toString(rssi),
                WifiPresenter.distance(c.distanceMeters())));
        if (searchStart != null) {
            showSearch(c, WifiPresenter.uniqueLabel(c, contacts), searchStart, now);
            return;
        }
        title.setText(name);
        relation.setText(WifiPresenter.relation(c, contacts, connection));
        channel.setText(WifiPresenter.channel(ap));
        security.setText(WifiPresenter.security(ap));
        securityTip.setText(WifiPresenter.securityHint(ap));
        Styles.exclusive(security, SecurityLevel.of(ap.security()) == SecurityLevel.SECURE ? null : "problem-text",
                "problem-text");
        maker.setText(WifiPresenter.maker(ap));
        makerTip.setText(maker.getText());
        if (!c.visible()) {
            gone.setText(I18n.t("wifi.page.gone", ContactPresenter.age(c.lastSeen(), now)));
            use(titleRow(find), relation, gone, channel, security, maker);
            return;
        }
        use(titleRow(find), relation, signalRow, channel, security, maker);
    }

    private void showSearch(WifiContact c, String name, Instant searchStart, Instant now) {
        WifiSearch.State state = WifiSearch.evaluate(c.signal(), searchStart, now);
        title.setText(I18n.t("wifi.page.find.title", name));
        String diff = I18n.format("%+.0f", state.diffDb());
        trend.setText(state.lost() ? I18n.t("wifi.page.find.lost", Long.toString(state.ageSeconds()))
                : switch (state.trend()) {
                    case WARMER -> I18n.t("wifi.page.find.warmer", diff);
                    case COLDER -> I18n.t("wifi.page.find.colder", diff);
                    case SAME -> I18n.t("wifi.page.find.same");
                    case UNKNOWN -> I18n.t("wifi.page.find.wait");
                });
        Styles.exclusive(trend, state.trend() == Trend.WARMER ? "warmer" : state.trend() == Trend.COLDER ? "colder"
                : null, "warmer", "colder");
        best.setText(state.best() == null ? I18n.t("wifi.page.find.noBest")
                : state.bestNow() ? I18n.t("wifi.page.find.bestNow")
                : I18n.t("wifi.page.find.best", Integer.toString(state.best().rssi()),
                        Ui.dateTime(state.best().time(), "fmt.time")));
        if (state.lost()) {
            use(titleRow(stop), trend, best, searchHint);
        } else {
            use(titleRow(stop), trend, signalRow, best, searchHint);
        }
    }

    private HBox titleRow(Button button) {
        if (title.getParent() instanceof HBox row && row.getChildren().contains(button)) {
            return row;
        }
        title.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(title, Priority.ALWAYS);
        HBox row = new HBox(10, title, button);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** The button keeps the focus as long as the content is of the same kind. */
    private void use(Node... nodes) {
        if (!getChildren().equals(List.of(nodes))) {
            getChildren().setAll(nodes);
        }
    }
}
