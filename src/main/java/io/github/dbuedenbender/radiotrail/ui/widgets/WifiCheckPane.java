package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Rates the user's own connection in plain words and says what would improve it. */
public final class WifiCheckPane extends VBox {

    /** From this width on, chart and details are beside the findings. */
    private static final double TWO_COLUMNS_WIDTH = 860;
    private static final double SIDE_WIDTH = 350;
    private static final double SPACING = 14;

    private final Label network = new Label();
    private final Label verdict = new Label();
    private final SignalBars bars = new SignalBars();
    private final Group largeBars;
    private final Label signal = new Label();
    private final Label findingsTitle = new Label(I18n.t("wifi.check.card.findings"));
    private final VBox findings = new VBox(12);
    private final Label unrated = text("hint");
    private final SignalQualityChart chart = new SignalQualityChart();
    private final GridPane details = new GridPane(18, 6);
    private final VBox chartCard;
    private final VBox detailsCard;
    private final VBox main;
    private final VBox side;
    private final HBox columns = new HBox(SPACING);
    private final VBox content;
    private WifiCheck.Result shown;

    public WifiCheckPane() {
        network.getStyleClass().add("contact-title");
        verdict.getStyleClass().add("big-value");
        verdict.setWrapText(true);
        signal.getStyleClass().add("hint");
        bars.setScaleX(1.9);
        bars.setScaleY(1.9);
        largeBars = new Group(bars);
        HBox rating = new HBox(SPACING, largeBars, new VBox(verdict, signal));
        rating.setAlignment(Pos.CENTER_LEFT);
        VBox header = card(null, network, rating);
        findingsTitle.getStyleClass().add("card-title");
        VBox findingsCard = card(null, findingsTitle, findings, unrated);
        chartCard = card("wifi.check.card.chart", chart);
        detailsCard = card("wifi.check.card.details", details);
        main = new VBox(SPACING, header, findingsCard);
        side = new VBox(SPACING, chartCard, detailsCard);
        HBox.setHgrow(main, Priority.ALWAYS);
        content = new VBox(SPACING, main, side);
        // room for the shadow of the cards
        content.setStyle("-fx-padding: 2 6 10 4;");
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("plain-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().add(scroll);
        widthProperty().addListener(o -> arrange());
        show(null, List.of(), List.of(), Instant.now());
    }

    private static VBox card(String titleKey, Node... children) {
        VBox card = new VBox(10);
        card.getStyleClass().add("card");
        if (titleKey != null) {
            Label title = new Label(I18n.t(titleKey));
            title.getStyleClass().add("card-title");
            card.getChildren().add(title);
        }
        card.getChildren().addAll(children);
        return card;
    }

    private static Label text(String style) {
        Label label = new Label();
        label.getStyleClass().add(style);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private void arrange() {
        boolean two = getWidth() >= TWO_COLUMNS_WIDTH;
        if (two == (main.getParent() == columns)) {
            return;
        }
        content.getChildren().clear();
        columns.getChildren().clear();
        side.setMinWidth(two ? SIDE_WIDTH : Region.USE_COMPUTED_SIZE);
        side.setMaxWidth(two ? SIDE_WIDTH : Double.MAX_VALUE);
        side.setPrefWidth(two ? SIDE_WIDTH : Region.USE_COMPUTED_SIZE);
        if (two) {
            columns.getChildren().addAll(main, side);
            content.getChildren().add(columns);
        } else {
            content.getChildren().addAll(main, side);
        }
    }

    /**
     * @param snapshot latest scan, may contain an error or no connection
     * @param contacts access points of the last hour
     * @param history  oldest first
     */
    public void show(WifiSnapshot snapshot, List<WifiContact> contacts, List<WifiSample> history, Instant now) {
        WifiCheck.Result result = WifiCheck.check(snapshot, contacts, history, now);
        if (!result.equals(shown)) {
            showResult(result);
            shown = result;
        }
        visible(chartCard, history.stream().anyMatch(sample -> !Double.isNaN(sample.rssi())));
        chart.show(history, now);
        WifiConnection connection = snapshot == null ? null : snapshot.connection();
        visible(detailsCard, connection != null);
        visible(side, chartCard.isVisible() || detailsCard.isVisible());
        if (connection != null) {
            Ui.keyValueRows(details, WifiCheck.details(connection, contacts));
        }
    }

    private void showResult(WifiCheck.Result result) {
        boolean connected = result.state() == WifiCheck.State.CONNECTED;
        visible(network, connected);
        visible(largeBars, connected);
        visible(signal, connected);
        visible(findingsTitle, connected);
        verdict.setText(I18n.t(result.verdict()));
        if (connected) {
            network.setText(I18n.t(result.network()));
            bars.show(ContactPresenter.bars(result.rssi()), Styles.rssiColor(result.rssi()));
            signal.setText(I18n.t("wifi.check.signal", WifiPresenter.quality(result.rssi()),
                    Integer.toString(result.rssi())));
        }
        while (findings.getChildren().size() > result.findings().size()) {
            findings.getChildren().removeLast();
        }
        while (findings.getChildren().size() < result.findings().size()) {
            findings.getChildren().add(new FindingRow());
        }
        for (int i = 0; i < result.findings().size(); i++) {
            ((FindingRow) findings.getChildren().get(i)).show(result.findings().get(i));
        }
        visible(unrated, !result.unrated().isEmpty());
        unrated.setText(I18n.t("wifi.check.unrated",
                result.unrated().stream().map(I18n::t).collect(Collectors.joining(", "))));
    }

    private static void visible(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    /** One finding: level in words and colour, then title, explanation and tip. */
    private static final class FindingRow extends HBox {

        private final Label level = new Label();
        private final Label title = text("kv-value");
        private final Label explanation = text("wifi-check-text");
        private final Label tip = text("wifi-check-tip");

        FindingRow() {
            super(12);
            level.getStyleClass().addAll("chip", "wifi-check-level");
            VBox texts = new VBox(2, title, explanation, tip);
            HBox.setHgrow(texts, Priority.ALWAYS);
            getChildren().addAll(level, texts);
        }

        void show(WifiCheck.Finding finding) {
            level.setText(I18n.t(switch (finding.level()) {
                case PROBLEM -> "wifi.check.level.problem";
                case NOTICE -> "wifi.check.level.notice";
                case GOOD -> "wifi.check.level.good";
            }));
            Styles.exclusive(level, switch (finding.level()) {
                case PROBLEM -> "problem";
                case NOTICE -> "notice";
                case GOOD -> "good";
            }, "problem", "notice", "good");
            title.setText(I18n.t(finding.title()));
            // a state is already the headline of the pane
            boolean rated = finding.topic() != WifiCheck.Topic.STATE;
            visible(level, rated);
            visible(title, rated);
            explanation.setText(I18n.t(finding.explanation()));
            Text hint = finding.tip();
            visible(tip, hint != null);
            tip.setText(hint == null ? "" : I18n.t("wifi.check.tip", hint));
        }
    }
}
