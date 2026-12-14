package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.ScatterPlot;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.track.TrackExport;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.track.Sample;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;

/** Analysis: scatter, timeline, profile and statistics of the recorded measurement points. */
public class AnalysisController implements ViewLifecycle {

    private static final int MAX_POINTS = 600;
    private static final double WINDOW_MINUTES = 10;

    @FXML
    private TabPane tabs;
    @FXML
    private ScatterPlot scatterPlot;
    @FXML
    private Label scatterInfo;
    @FXML
    private LineChart<Number, Number> accuracyChart;
    @FXML
    private LineChart<Number, Number> dopChart;
    @FXML
    private LineChart<Number, Number> altitudeChart;
    @FXML
    private LineChart<Number, Number> altitudeProfileChart;
    @FXML
    private LineChart<Number, Number> speedProfileChart;
    @FXML
    private GridPane statsGrid;
    @FXML
    private Label exportStatus;

    private final PositionModel service;
    private final ListChangeListener<Sample> historyListener = change -> refresh();

    @FunctionalInterface
    private interface ExportFunction {
        void write(Path file, List<Sample> samples) throws IOException;
    }

    public AnalysisController(AppContext context) {
        this.service = context.position();
    }

    @FXML
    private void initialize() {
        tabs.getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> refresh());
        exportStatus.managedProperty().bind(exportStatus.textProperty().isNotEmpty());
    }

    @Override
    public void onShow() {
        service.history().addListener(historyListener);
        refresh();
    }

    @Override
    public void onHide() {
        service.history().removeListener(historyListener);
    }

    /** Refreshes only the visible tab. */
    private void refresh() {
        List<Sample> samples = List.copyOf(service.history());
        switch (tabs.getSelectionModel().getSelectedIndex()) {
            case 0 -> refreshScatter(samples);
            case 1 -> refreshTimeline(samples);
            case 2 -> refreshProfile(samples);
            default -> refreshStatistics(samples);
        }
    }

    private void refreshScatter(List<Sample> samples) {
        scatterPlot.setSamples(samples);
        scatterInfo.setText(Double.isNaN(scatterPlot.meanLatitude()) ? I18n.t("analysis.scatterTooFew")
                : I18n.t("analysis.scatterInfo", String.format("%.7f", scatterPlot.meanLatitude()),
                        String.format("%.7f", scatterPlot.meanLongitude())));
    }

    private void refreshTimeline(List<Sample> samples) {
        Instant now = Instant.now();
        List<Sample> recent = samples.stream()
                .filter(s -> Duration.between(s.receivedAt(), now).toMillis() <= WINDOW_MINUTES * 60_000)
                .toList();
        ToDoubleFunction<Sample> minutesAgo = s -> -Duration.between(s.receivedAt(), now).toMillis() / 60_000.0;
        accuracyChart.getData().setAll(List.of(series(I18n.t("series.accuracy"), recent, minutesAgo, s -> s.fix().errorRadiusMeters())));
        dopChart.getData().setAll(List.of(
                series("PDOP", recent, minutesAgo, s -> s.fix().pdop()),
                series("HDOP", recent, minutesAgo, s -> s.fix().hdop()),
                series("VDOP", recent, minutesAgo, s -> s.fix().vdop())));
        altitudeChart.getData().setAll(List.of(series(I18n.t("series.altitude"), recent, minutesAgo, s -> s.fix().altitude())));
    }

    private void refreshProfile(List<Sample> samples) {
        altitudeProfileChart.getData().setAll(List.of(
                series(I18n.t("series.altitude"), samples, Sample::distanceMeters, s -> s.fix().altitude())));
        speedProfileChart.getData().setAll(List.of(
                series(I18n.t("series.speed"), samples, Sample::distanceMeters, Sample::speedKmh)));
    }

    private static XYChart.Series<Number, Number> series(String name, List<Sample> samples,
            ToDoubleFunction<Sample> x, ToDoubleFunction<Sample> y) {
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName(name);
        int stride = Math.max(1, samples.size() / MAX_POINTS);
        List<XYChart.Data<Number, Number>> data = new ArrayList<>();
        for (int i = 0; i < samples.size(); i += stride) {
            double yValue = y.applyAsDouble(samples.get(i));
            if (!Double.isNaN(yValue)) {
                data.add(new XYChart.Data<>(x.applyAsDouble(samples.get(i)), yValue));
            }
        }
        series.getData().setAll(data);
        return series;
    }

    private void refreshStatistics(List<Sample> samples) {
        statsGrid.getChildren().clear();
        Instant started = service.startedAt();
        Ui.keyValueRow(statsGrid, "stats.start", Ui.dateTime(started, "fmt.dateTime"));
        Ui.keyValueRow(statsGrid, "stats.runtime", started == null ? "-" : Ui.duration(Duration.between(started, Instant.now())));
        Ui.keyValueRow(statsGrid, "stats.firstFix", Ui.duration(service.timeToFirstFixProperty().get()));
        Duration ttff = service.timeToFirstSatelliteFixProperty().get();
        Ui.keyValueRow(statsGrid, "stats.ttff", ttff == null ? I18n.t("stats.noSatFix") : Ui.duration(ttff));
        Ui.keyValueRow(statsGrid, "stats.points", Integer.toString(samples.size()));
        if (samples.isEmpty()) {
            return;
        }
        Map<String, Integer> sources = new TreeMap<>();
        for (Sample s : samples) {
            String source = s.fix().positionSource() == null ? I18n.t("common.unknown") : I18n.t(s.fix().positionSource().label());
            sources.merge(source, 1, Integer::sum);
        }
        StringBuilder sourceText = new StringBuilder();
        sources.forEach((name, count) -> sourceText.append(sourceText.length() == 0 ? "" : "  ·  ")
                .append(String.format("%s %.0f %%", name, 100.0 * count / samples.size())));
        Ui.keyValueRow(statsGrid, "stats.sources", sourceText.toString());
        Ui.keyValueRow(statsGrid, "stats.accuracy", stats(samples, s -> s.fix().errorRadiusMeters(), "m"));
        Ui.keyValueRow(statsGrid, "stats.hdop", stats(samples, s -> s.fix().hdop(), ""));
        Ui.keyValueRow(statsGrid, "stats.pdop", stats(samples, s -> s.fix().pdop(), ""));
        Ui.keyValueRow(statsGrid, "stats.altitude", stats(samples, s -> s.fix().altitude(), "m"));
        double distance = samples.get(samples.size() - 1).distanceMeters();
        Ui.keyValueRow(statsGrid, "stats.distance",
                distance < 1000 ? String.format("%.0f m", distance) : String.format("%.2f km", distance / 1000));
        double maxSpeed = samples.stream().mapToDouble(Sample::speedKmh).filter(v -> !Double.isNaN(v)).max().orElse(Double.NaN);
        double avgMoving = samples.stream().mapToDouble(Sample::speedKmh)
                .filter(v -> !Double.isNaN(v) && v >= 1.0).average().orElse(Double.NaN);
        Ui.keyValueRow(statsGrid, "stats.speed", String.format("%s / %s km/h", number(avgMoving), number(maxSpeed)));
    }

    private static String stats(List<Sample> samples, ToDoubleFunction<Sample> value, String unit) {
        var summary = samples.stream().mapToDouble(value).filter(v -> !Double.isNaN(v)).summaryStatistics();
        if (summary.getCount() == 0) {
            return "-";
        }
        return String.format("%s / %s / %s%s", number(summary.getAverage()), number(summary.getMin()),
                number(summary.getMax()), unit.isEmpty() ? "" : " " + unit);
    }

    private static String number(double value) {
        return Double.isNaN(value) ? "-" : String.format("%.1f", value);
    }

    @FXML
    private void exportGpx() {
        export(ExportDialog.Format::gpx, TrackExport::writeGpx);
    }

    @FXML
    private void exportCsv() {
        export(ExportDialog.Format::csv, TrackExport::writeCsv);
    }

    private void export(java.util.function.Function<ExportDialog.Writer, ExportDialog.Format> format,
            ExportFunction function) {
        List<Sample> samples = List.copyOf(service.history());
        if (samples.isEmpty()) {
            exportStatus.setText(I18n.t("export.none"));
            return;
        }
        ExportDialog.run(tabs, exportStatus, "export.title", "radiotrail", "export.done", samples.size(),
                format.apply(file -> function.write(file, samples)));
    }

    @FXML
    private void reset() {
        service.resetTrack();
        exportStatus.setText("");
        refresh();
    }
}
