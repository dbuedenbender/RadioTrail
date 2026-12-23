package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter.Better;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter.Row;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementSummary;

import java.util.ArrayList;
import java.util.List;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Two measurements side by side: table with the key figures and charts with both curves over the elapsed time. */
public final class ComparisonPane extends VBox {

    private static final PseudoClass BETTER = PseudoClass.getPseudoClass("better");
    private static final double CHART_HEIGHT = 230;

    /** Points {minutes since the start, value} of one side. */
    public record Curves(List<double[]> accuracy, List<double[]> signal) {

        public Curves {
            accuracy = List.copyOf(accuracy);
            signal = List.copyOf(signal);
        }
    }

    private record RowLabels(Label a, Label b, Label difference) {
    }

    private final Button open = new Button();
    private final Button remove = new Button(I18n.t("compare.remove"));
    private final Label hint = new Label();
    private final GridPane table = new GridPane();
    private final Label nameA = new Label();
    private final Label nameB = new Label();
    private final List<RowLabels> rows = new ArrayList<>();
    private final Label scatterHint = hintLabel(I18n.t("compare.scatterHint",
            I18n.format("%.0f", MeasurementSummary.STATIONARY_METERS)));
    private final LineChart<Number, Number> accuracyChart = chart(I18n.t("compare.chart.accuracy"), true);
    private final LineChart<Number, Number> signalChart = chart(I18n.t("compare.chart.signal"), false);
    private Curves curvesB;

    public ComparisonPane() {
        getStyleClass().add("tab-content");
        Ui.tip(open, "compare.open.tip");
        Ui.tip(remove, "compare.remove.tip");
        open.setMinWidth(Region.USE_PREF_SIZE);
        remove.setMinWidth(Region.USE_PREF_SIZE);
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        HBox.setHgrow(hint, Priority.ALWAYS);
        HBox actions = new HBox(12, open, remove, hint);
        actions.setAlignment(Pos.CENTER_LEFT);

        table.getStyleClass().addAll("card", "comparison");
        table.setHgap(16);
        table.setVgap(7);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setMinWidth(Region.USE_PREF_SIZE);
        table.getColumnConstraints().addAll(labels, valueColumn(36), valueColumn(36), valueColumn(28));
        Label difference = new Label(I18n.t("compare.difference"));
        Ui.tip(difference, "compare.difference.tip");
        for (Label heading : List.of(nameA, nameB, difference)) {
            heading.getStyleClass().add("card-title");
        }
        table.addRow(0, new Label(), nameA, nameB, difference);
        getChildren().addAll(actions, table, scatterHint, accuracyChart, signalChart);
        showWithoutSecond();
    }

    private static ColumnConstraints valueColumn(double share) {
        ColumnConstraints column = new ColumnConstraints(0, share * 5, Double.MAX_VALUE);
        column.setHgrow(Priority.ALWAYS);
        return column;
    }

    private static Label hintLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("hint");
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private static LineChart<Number, Number> chart(String title, boolean fromZero) {
        NumberAxis x = new NumberAxis(0, 1, 0.1);
        x.setLabel(I18n.t("compare.elapsed"));
        NumberAxis y = new NumberAxis();
        y.setForceZeroInRange(fromZero);
        LineChart<Number, Number> chart = new LineChart<>(x, y);
        chart.setTitle(title);
        chart.setAnimated(false);
        chart.setCreateSymbols(false);
        chart.setMinHeight(CHART_HEIGHT);
        chart.setPrefHeight(CHART_HEIGHT);
        chart.getStyleClass().addAll("card", "comparison-chart");
        chart.getData().add(new XYChart.Series<>("A", FXCollections.observableArrayList()));
        chart.getData().add(new XYChart.Series<>("B", FXCollections.observableArrayList()));
        return chart;
    }

    /** @param loading true while a file is being read; no other one can be opened then */
    public void setActions(Runnable onOpen, Runnable onRemove, ObservableValue<Boolean> loading) {
        open.setOnAction(e -> onOpen.run());
        remove.setOnAction(e -> onRemove.run());
        open.disableProperty().bind(loading);
    }

    /** Only the choice of the second measurement. */
    public void showWithoutSecond() {
        setState("compare.open", I18n.t("compare.hint"), false, false);
        curvesB = null;
    }

    /** The key figures of a long recording are still being calculated. */
    public void showCalculating() {
        setState("compare.openOther", I18n.t("analysis.calculating"), true, false);
    }

    private void setState(String openKey, String hintText, boolean removable, boolean results) {
        open.setText(I18n.t(openKey));
        hint.setText(hintText);
        show(remove, removable);
        for (Node node : List.of(table, scatterHint, accuracyChart, signalChart)) {
            show(node, results);
        }
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    /** @param b unchanged object as long as the second measurement is the same; its curves are then kept */
    public void show(String titleA, String titleB, List<Row> values, Curves a, Curves b) {
        setState("compare.openOther", "", true, true);
        title(nameA, "A: " + titleA);
        title(nameB, "B: " + titleB);
        if (rows.isEmpty()) {
            values.forEach(this::addRow);
        }
        for (int i = 0; i < values.size(); i++) {
            Row value = values.get(i);
            RowLabels labels = rows.get(i);
            labels.a().setText(value.a());
            labels.b().setText(value.b());
            labels.difference().setText(value.difference());
            labels.a().pseudoClassStateChanged(BETTER, value.better() == Better.A);
            labels.b().pseudoClassStateChanged(BETTER, value.better() == Better.B);
        }
        fill(accuracyChart, 0, a.accuracy());
        fill(signalChart, 0, a.signal());
        if (b != curvesB) {
            curvesB = b;
            fill(accuracyChart, 1, b.accuracy());
            fill(signalChart, 1, b.signal());
        }
        finish(accuracyChart, a.accuracy(), b.accuracy());
        finish(signalChart, a.signal(), b.signal());
    }

    private static void title(Label label, String text) {
        if (!text.equals(label.getText())) {
            label.setText(text);
            label.setTooltip(Ui.tooltip(text));
        }
    }

    private void addRow(Row row) {
        Label key = new Label(I18n.t(row.key()));
        key.getStyleClass().add("kv-key");
        Ui.tip(key, row.key() + ".tip");
        RowLabels labels = new RowLabels(new Label(), new Label(), new Label());
        for (Label label : List.of(labels.a(), labels.b(), labels.difference())) {
            label.setWrapText(true);
            label.setMinHeight(Region.USE_PREF_SIZE);
        }
        labels.a().getStyleClass().add("kv-value");
        labels.b().getStyleClass().add("kv-value");
        rows.add(labels);
        table.addRow(rows.size(), key, labels.a(), labels.b(), labels.difference());
    }

    private static void fill(LineChart<Number, Number> chart, int series, List<double[]> points) {
        chart.getData().get(series).getData().setAll(data(points));
    }

    /** Chart data of {x, y} points. */
    public static List<XYChart.Data<Number, Number>> data(List<double[]> points) {
        List<XYChart.Data<Number, Number>> data = new ArrayList<>(points.size());
        for (double[] p : points) {
            data.add(new XYChart.Data<>(p[0], p[1]));
        }
        return data;
    }

    private static void finish(LineChart<Number, Number> chart, List<double[]> a, List<double[]> b) {
        show(chart, !a.isEmpty() || !b.isEmpty());
        double end = Math.max(a.isEmpty() ? 0 : a.getLast()[0], b.isEmpty() ? 0 : b.getLast()[0]);
        setElapsedRange((NumberAxis) chart.getXAxis(), end);
    }

    /** Axis from 0 to the first tick after the end of the measurement. */
    public static void setElapsedRange(NumberAxis axis, double endMinutes) {
        double end = endMinutes > 0 ? endMinutes : 1;
        double tick = MeasurementPresenter.tickUnit(end);
        axis.setAutoRanging(false);
        axis.setLowerBound(0);
        axis.setUpperBound(Math.ceil(end / tick) * tick);
        axis.setTickUnit(tick);
    }
}
