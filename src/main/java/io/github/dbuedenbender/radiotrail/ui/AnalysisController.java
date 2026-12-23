package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.track.Motion;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.TrackExport;
import io.github.dbuedenbender.radiotrail.track.TrackRecorder;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecordingModel;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementSummary;
import io.github.dbuedenbender.radiotrail.ui.widgets.ComparisonPane;
import io.github.dbuedenbender.radiotrail.ui.widgets.ComparisonPane.Curves;
import io.github.dbuedenbender.radiotrail.ui.widgets.ExportDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.ResetDialog;
import io.github.dbuedenbender.radiotrail.ui.widgets.RecordingOpener;
import io.github.dbuedenbender.radiotrail.ui.widgets.ScatterPlot;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;

/** Analysis: scatter, timeline, profile and statistics of the recorded measurement points. */
public class AnalysisController implements ViewLifecycle {

    private static final double WINDOW_MINUTES = 10;
    /** The scatter plot draws every point again on each change of its size. */
    private static final int MAX_SCATTER_POINTS = 10_000;
    /** Up to this number of points, calculations and exports do not hold up the UI noticeably. */
    private static final int MAX_DIRECT = 10_000;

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
    @FXML
    private Label subtitle;
    @FXML
    private HBox recordingBar;
    @FXML
    private Label recordingName;
    @FXML
    private Label recordingHint;
    @FXML
    private HBox progressRow;
    @FXML
    private Label progressText;
    @FXML
    private Button openButton;
    @FXML
    private Button exportGpxButton;
    @FXML
    private Button exportCsvButton;
    @FXML
    private Button resetButton;
    @FXML
    private Tooltip historyTip;
    @FXML
    private ComparisonPane comparisonPane;

    private final PositionModel service;
    private final RecordingModel recordings;
    private final TrackRecorder recorder;
    private final ListChangeListener<Sample> historyListener = change -> liveChanged();
    private final InvalidationListener recordingListener = o -> recordingChanged();
    /** Key figures of the opened recordings; found by identity, because comparing long recordings takes long. */
    private final List<Analysed> analysed = new ArrayList<>();
    private boolean shown;

    /** @param summary null while it is being calculated */
    private record Analysed(Recording recording, MeasurementSummary summary, Curves curves) {
    }

    @FunctionalInterface
    private interface ExportFunction {
        void write(Path file, Recording recording) throws IOException;
    }

    public AnalysisController(AppContext context) {
        this.service = context.position();
        this.recordings = context.recordings();
        this.recorder = context.recorder();
    }

    @FXML
    private void initialize() {
        tabs.getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> refresh());
        // Also takes over what a page discarded by a language change still reports
        exportStatus.textProperty().bindBidirectional(recordings.statusProperty());
        exportStatus.managedProperty().bind(exportStatus.textProperty().isNotEmpty());
        BooleanProperty preparingExport = recordings.preparingExportProperty();
        BooleanBinding loading = RecordingOpener.loadingProperty().isNotEmpty();
        progressRow.visibleProperty().bind(loading.or(preparingExport));
        progressRow.managedProperty().bind(progressRow.visibleProperty());
        progressText.textProperty().bind(Bindings.createStringBinding(
                () -> preparingExport.get() ? I18n.t("analysis.exportPreparing")
                        : I18n.t("analysis.loading", RecordingOpener.loadingProperty().get()),
                preparingExport, RecordingOpener.loadingProperty()));
        openButton.disableProperty().bind(loading);
        exportGpxButton.disableProperty().bind(preparingExport);
        exportCsvButton.disableProperty().bind(preparingExport);
        comparisonPane.setActions(() -> openFile(I18n.t("compare.open.title"), recordings.comparisonProperty()),
                () -> recordings.comparisonProperty().set(null), loading);
    }

    @Override
    public void onShow() {
        shown = true;
        service.history().addListener(historyListener);
        recordings.openedProperty().addListener(recordingListener);
        recordings.comparisonProperty().addListener(recordingListener);
        recordingChanged();
    }

    @Override
    public void onHide() {
        shown = false;
        service.history().removeListener(historyListener);
        recordings.openedProperty().removeListener(recordingListener);
        recordings.comparisonProperty().removeListener(recordingListener);
    }

    private void liveChanged() {
        if (recordings.openedProperty().get() == null) {
            refresh();
        }
    }

    private void recordingChanged() {
        Recording opened = recordings.openedProperty().get();
        Recording comparison = recordings.comparisonProperty().get();
        analysed.removeIf(a -> a.recording() != opened && a.recording() != comparison);
        boolean live = opened == null;
        subtitle.setVisible(live);
        subtitle.setManaged(live);
        recordingBar.setVisible(!live);
        recordingBar.setManaged(!live);
        resetButton.setDisable(!live);
        historyTip.setText(I18n.t(live ? "analysis.tab.history.tip" : "analysis.history.opened.tip"));
        if (!live) {
            recordingName.setText(I18n.t("analysis.opened", opened.name()));
            recordingName.setTooltip(Ui.tooltip(opened.name()));
            recordingHint.setText(I18n.t(opened.samples().isEmpty() ? "analysis.opened.waypointsOnly"
                    : MeasurementSummary.hasTimes(opened.samples()) ? "analysis.opened.hint" : "analysis.opened.noTimes"));
        }
        refresh();
    }

    @FXML
    private void open() {
        openFile(I18n.t("analysis.open.title"), recordings.openedProperty());
    }

    private void openFile(String title, ObjectProperty<Recording> target) {
        RecordingOpener.open(tabs, title, recorder.folder(), recording -> {
            exportStatus.setText("");
            target.set(recording);
        }, exportStatus::setText);
    }

    @FXML
    private void backToLive() {
        exportStatus.setText("");
        recordings.openedProperty().set(null);
    }

    /** What the page shows: the opened recording or else the running measurement. */
    private Recording current() {
        Recording opened = recordings.openedProperty().get();
        return opened != null ? opened : new Recording("RadioTrail", service.history(), service.waypoints());
    }

    /** Refreshes only the visible tab. */
    private void refresh() {
        Recording recording = current();
        boolean live = recordings.openedProperty().get() == null;
        switch (tabs.getSelectionModel().getSelectedIndex()) {
            case 0 -> refreshScatter(recording.samples(), live);
            case 1 -> refreshTimeline(recording.samples(), live);
            case 2 -> refreshProfile(recording.samples(), live);
            case 3 -> refreshStatistics(recording, live);
            default -> refreshComparison(recording, live);
        }
    }

    private void refreshScatter(List<Sample> samples, boolean live) {
        int stride = MeasurementPresenter.stride(samples.size(), MAX_SCATTER_POINTS);
        scatterPlot.setSamples(MeasurementPresenter.everyNth(samples, stride));
        if (Double.isNaN(scatterPlot.meanLatitude())) {
            scatterInfo.setText(I18n.t("analysis.scatterTooFew"));
            return;
        }
        String latitude = I18n.format("%.7f", scatterPlot.meanLatitude());
        String longitude = I18n.format("%.7f", scatterPlot.meanLongitude());
        String info = live ? I18n.t("analysis.scatterInfo", latitude, longitude)
                : I18n.t("analysis.scatterInfo.opened", latitude, longitude);
        scatterInfo.setText(stride == 1 ? info : info + " " + I18n.t("analysis.scatterThinned",
                Integer.toString(stride), Integer.toString(samples.size())));
    }

    private void refreshTimeline(List<Sample> samples, boolean live) {
        List<Sample> visible;
        ToDoubleFunction<Sample> minutes;
        double duration = 0;
        if (live) {
            Instant now = Instant.now();
            visible = samples.stream()
                    .filter(s -> Duration.between(s.receivedAt(), now).toMillis() <= WINDOW_MINUTES * 60_000)
                    .toList();
            minutes = s -> -MeasurementPresenter.minutes(Duration.between(s.receivedAt(), now));
        } else if (MeasurementSummary.hasTimes(samples)) {
            visible = samples;
            minutes = MeasurementPresenter.minutesSince(samples.getFirst().receivedAt());
            duration = minutes.applyAsDouble(samples.getLast());
        } else {
            visible = List.of();
            minutes = s -> 0;
        }
        for (LineChart<Number, Number> chart : List.of(accuracyChart, dopChart, altitudeChart)) {
            NumberAxis axis = (NumberAxis) chart.getXAxis();
            axis.setLabel(I18n.t(live ? "chart.minutes" : "analysis.minutesSinceStart"));
            if (live) {
                axis.setLowerBound(-WINDOW_MINUTES);
                axis.setUpperBound(0);
                axis.setTickUnit(1);
            } else {
                ComparisonPane.setElapsedRange(axis, duration);
            }
        }
        accuracyChart.getData().setAll(List.of(series(I18n.t("series.accuracy"), visible, minutes, s -> s.fix().errorRadiusMeters())));
        dopChart.getData().setAll(List.of(
                series("PDOP", visible, minutes, s -> s.fix().pdop()),
                series("HDOP", visible, minutes, s -> s.fix().hdop()),
                series("VDOP", visible, minutes, s -> s.fix().vdop())));
        altitudeChart.getData().setAll(List.of(series(I18n.t("series.altitude"), visible, minutes, s -> s.fix().altitude())));
    }

    private void refreshProfile(List<Sample> samples, boolean live) {
        ToDoubleFunction<Sample> distance = live ? Sample::distanceMeters : MeasurementPresenter.metersSinceFirst(samples);
        altitudeProfileChart.getData().setAll(List.of(
                series(I18n.t("series.altitude"), samples, distance, s -> s.fix().altitude())));
        speedProfileChart.getData().setAll(List.of(
                series(I18n.t("series.speed"), samples, distance, Sample::speedKmh)));
    }

    private static XYChart.Series<Number, Number> series(String name, List<Sample> samples,
            ToDoubleFunction<Sample> x, ToDoubleFunction<Sample> y) {
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName(name);
        series.getData().setAll(ComparisonPane.data(MeasurementPresenter.points(samples, x, y)));
        return series;
    }

    private void refreshStatistics(Recording recording, boolean live) {
        Analysed result = analyse(recording, live);
        if (result.summary() == null) {
            statsGrid.getChildren().setAll(new Label(I18n.t("analysis.calculating")));
            return;
        }
        Instant started = service.startedAt();
        Motion motion = service.motionProperty().get();
        MeasurementPresenter.Live liveValues = !live ? null : new MeasurementPresenter.Live(started,
                started == null ? null : Duration.between(started, Instant.now()),
                service.timeToFirstFixProperty().get(), service.timeToFirstSatelliteFixProperty().get(),
                motion == null ? Double.NaN : motion.distanceMeters());
        Ui.keyValueRows(statsGrid, MeasurementPresenter.statistics(result.summary(), liveValues));
    }

    private void refreshComparison(Recording recording, boolean live) {
        Recording second = recordings.comparisonProperty().get();
        if (second == null) {
            comparisonPane.showWithoutSecond();
            return;
        }
        Analysed a = analyse(recording, live);
        Analysed b = analyse(second, false);
        if (a.summary() == null || b.summary() == null) {
            comparisonPane.showCalculating();
            return;
        }
        comparisonPane.show(live ? I18n.t("compare.live") : recording.name(), second.name(),
                MeasurementPresenter.comparison(a.summary(), b.summary()), a.curves(), b.curves());
    }

    /** Key figures at once for short measurements; long ones are calculated in the background, then the page refreshes. */
    private Analysed analyse(Recording recording, boolean live) {
        if (live) {
            return calculate(recording, true);
        }
        for (Analysed a : analysed) {
            if (a.recording() == recording) {
                return a;
            }
        }
        if (recording.samples().size() <= MAX_DIRECT) {
            Analysed result = calculate(recording, false);
            analysed.add(result);
            return result;
        }
        Analysed pending = new Analysed(recording, null, null);
        analysed.add(pending);
        inBackground("recording-analysis", () -> {
            Analysed result = calculate(recording, false);
            Platform.runLater(() -> {
                if (analysed.removeIf(a -> a == pending)) {
                    analysed.add(result);
                    if (shown) {
                        refresh();
                    }
                }
            });
        });
        return pending;
    }

    private static Analysed calculate(Recording recording, boolean live) {
        List<Sample> samples = recording.samples();
        return new Analysed(recording, MeasurementSummary.of(recording, live), new Curves(
                MeasurementPresenter.elapsed(samples, live, s -> s.fix().errorRadiusMeters()),
                MeasurementPresenter.elapsed(samples, live, Sample::wifiRssi)));
    }

    private static void inBackground(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void exportGpx() {
        export("gpx", ExportDialog.Format::gpx, TrackExport::writeGpx);
    }

    @FXML
    private void exportCsv() {
        export("csv", ExportDialog.Format::csv, TrackExport::writeCsv);
    }

    private void export(String extension, Function<ExportDialog.Writer, ExportDialog.Format> format,
            ExportFunction function) {
        Recording recording = current();
        int count = recording.samples().size() + recording.waypoints().size();
        if (count == 0) {
            exportStatus.setText(I18n.t("export.none"));
            return;
        }
        String baseName = recordings.openedProperty().get() == null ? "radiotrail" : baseName(recording.name());
        if (count <= MAX_DIRECT) {
            runExport(baseName, count, format.apply(file -> function.write(file, recording)));
            return;
        }
        // Formatting that many points takes seconds, but the dialog writes on the FX thread: it only copies the result
        recordings.preparingExportProperty().set(true);
        exportStatus.setText("");
        inBackground("export", () -> {
            Path prepared = null;
            IOException failure = null;
            try {
                prepared = Files.createTempFile("radiotrail-export-", "." + extension);
                function.write(prepared, recording);
            } catch (IOException e) {
                failure = e;
            } catch (RuntimeException e) {
                failure = new IOException(e);
            }
            Path source = prepared;
            IOException error = failure;
            Platform.runLater(() -> finishExport(baseName, count, format, source, error));
        });
    }

    private void finishExport(String baseName, int count, Function<ExportDialog.Writer, ExportDialog.Format> format,
            Path prepared, IOException error) {
        recordings.preparingExportProperty().set(false);
        try {
            if (error != null) {
                exportStatus.setText(I18n.t("export.failed", String.valueOf(error.getMessage())));
            } else if (tabs.getScene() == null) {
                exportStatus.setText(I18n.t("analysis.exportAborted"));
            } else {
                runExport(baseName, count, format.apply(
                        file -> Files.copy(prepared, file, StandardCopyOption.REPLACE_EXISTING)));
            }
        } finally {
            deleteQuietly(prepared);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            Diagnostics.log("Temporary export file not deleted: " + e);
        }
    }

    private void runExport(String baseName, int count, ExportDialog.Format format) {
        ExportDialog.run(tabs, exportStatus, "export.title", baseName, "export.done", count, format);
    }

    /** File name of a recording without its extension. */
    static String baseName(String fileName) {
        String name = fileName.replaceFirst("(?i)\\.(gpx|csv)$", "");
        return name.isBlank() ? "radiotrail" : name;
    }

    @FXML
    private void reset() {
        if (!ResetDialog.run(tabs, service)) {
            return;
        }
        exportStatus.setText("");
        refresh();
    }
}
