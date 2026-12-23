package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSample;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.App;
import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSnapshot;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.cellular.CellularSnapshot;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.map.MapService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.track.Motion;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;
import io.github.dbuedenbender.radiotrail.ui.model.RecordingModel;
import io.github.dbuedenbender.radiotrail.ui.present.RecordingTrack;
import io.github.dbuedenbender.radiotrail.ui.present.TrackColouring;
import io.github.dbuedenbender.radiotrail.ui.present.TrackPlaces;
import io.github.dbuedenbender.radiotrail.ui.widgets.WaypointDialog;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.layout.HBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

/**
 * Map (Leaflet in a WebView) with position, accuracy circle, track, waypoints and Bluetooth sighting locations.
 * An opened recording replaces the track and the waypoints of the running measurement.
 */
public class MapController implements ViewLifecycle {

    @FXML
    private WebView mapView;
    @FXML
    private Label positionLabel;
    @FXML
    private CheckBox bleToggle;
    @FXML
    private CheckBox cellToggle;
    @FXML
    private CheckBox followToggle;
    @FXML
    private RadioButton signalChoice;
    @FXML
    private Button waypointButton;
    @FXML
    private HBox recordingBar;
    @FXML
    private Label recordingLabel;
    @FXML
    private Label recordingHint;

    /** Content that the map shows or that is being prepared; opened is null for the live measurement. */
    private record Shown(Recording opened, Recording comparison, TrackColouring colouring) {
    }

    /** @param waypoints number of waypoints contained in the script */
    private record Prepared(String script, int waypoints) {
    }

    private final PositionModel service;
    private final ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth;
    private final ServiceModel<CellularSnapshot, CellularService.Sample, CellularService> cellular;
    private final MapService maps;
    private final RecordingModel recordings;
    private final ChangeListener<Fix> fixListener = (obs, oldFix, newFix) -> showFix(newFix);
    private final ChangeListener<Motion> motionListener = (obs, oldMotion, newMotion) -> showLiveTrack();
    private final ListChangeListener<Sample> historyListener = change -> showLiveTrack();
    private final ListChangeListener<Waypoint> waypointListener = change -> showLiveWaypoints();
    private final ChangeListener<Recording> recordingListener = (obs, oldRecording, newRecording) -> showContent();
    private final TrackPlaces coverage = new TrackPlaces(TrackColouring.SIGNAL);
    /** Sighting locations change with every Bluetooth pass (every 3 s). */
    private final ChangeListener<BluetoothSnapshot> bleListener = (obs, oldSnapshot, newSnapshot) -> showSightings();
    private final ChangeListener<CellularSnapshot> cellListener = (obs, oldSnapshot, newSnapshot) -> showCellSightings();
    private boolean mapReady;
    private boolean visible;
    /** Null while the map is empty. */
    private Shown shown;
    /** Recording to which the view was fitted. */
    private Recording fitted;
    private int shownTrackPoints = -1;
    private int shownGeneration;
    /** Last transferred place of the coverage. */
    private String shownPlace;
    private String shownWaypoints;
    /** Waypoints of the opened recording on the map, -1 while it is being prepared. */
    private int selectedWaypoints = -1;
    /** Last transferred track point; shows whether the track is still the same one. */
    private double[] shownTrackEnd;
    /** Last transferred sighting locations; if unchanged they are not redrawn. */
    private String shownBleSightings;
    private String shownCellSightings;

    public MapController(AppContext context) {
        this.service = context.position();
        this.bluetooth = context.bluetooth();
        this.cellular = context.cellular();
        this.maps = context.maps();
        this.recordings = context.recordings();
    }

    @FXML
    private void initialize() {
        positionLabel.setText(I18n.t("map.subtitle"));
        waypointButton.setTooltip(Ui.tooltip(I18n.t("shell.waypointShortcut", I18n.t("waypoint.add.tip"))));
        recordingBar.managedProperty().bind(recordingBar.visibleProperty());
        WebEngine engine = mapView.getEngine();
        String mapUrl = App.class.getResource("map.html").toExternalForm();
        lockToMap(engine, mapUrl);
        engine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
            if (newState == Worker.State.SUCCEEDED) {
                mapReady = true;
                shown = null;
                fitted = null;
                shownBleSightings = null;
                shownCellSightings = null;
                script("setFollow(" + followToggle.isSelected() + ")");
                script("setLabels({accuracy: " + MapBridge.literal(I18n.t("map.legend")) + ", signal: "
                        + MapBridge.literal(I18n.t("map.legend.signal")) + ", unknown: "
                        + MapBridge.literal(I18n.t("map.legend.unknown")) + ", notConnected: "
                        + MapBridge.literal(I18n.t("map.legend.notConnected")) + ", comparison: "
                        + MapBridge.literal(I18n.t("map.legend.comparison")) + ", altitude: "
                        + MapBridge.literal(I18n.t("map.altitude")) + ", offline: "
                        + MapBridge.literal(I18n.t("map.offline")) + "})");
                script("setTileSource(" + MapBridge.literal(maps.tileUrl()) + ", "
                        + MapBridge.literal(maps.attribution()) + ")");
                if (visible) {
                    showContent();
                    showFix(service.fixProperty().get());
                    showSightings();
                    showCellSightings();
                }
            }
        });
        engine.load(mapUrl);
    }

    /**
     * The map must not open other pages: no new windows, no context menu,
     * and any navigation away from map.html is cancelled and the map reloaded.
     * Links are additionally intercepted in map.html itself.
     */
    private void lockToMap(WebEngine engine, String mapUrl) {
        mapView.setContextMenuEnabled(false);
        engine.setCreatePopupHandler(features -> null);
        engine.locationProperty().addListener((obs, oldLocation, newLocation) -> {
            if (!isMapLocation(newLocation, mapUrl)) {
                Platform.runLater(() -> {
                    engine.getLoadWorker().cancel();
                    mapReady = false;
                    engine.load(mapUrl);
                });
            }
        });
    }

    /** Only map.html itself is allowed (also with #anchor). */
    static boolean isMapLocation(String location, String mapUrl) {
        if (location == null || location.isEmpty()) {
            return true;
        }
        String current = normalize(location);
        String map = normalize(mapUrl);
        return current.equals(map) || current.startsWith(map + "#");
    }

    /** WebView reports "file:///C:/...", Java returns "file:/C:/..." for the same file. */
    private static String normalize(String url) {
        return url.replace("file:///", "file:/");
    }

    @Override
    public void onShow() {
        visible = true;
        service.fixProperty().addListener(fixListener);
        service.motionProperty().addListener(motionListener);
        service.history().addListener(historyListener);
        service.waypoints().addListener(waypointListener);
        recordings.openedProperty().addListener(recordingListener);
        recordings.comparisonProperty().addListener(recordingListener);
        bluetooth.snapshotProperty().addListener(bleListener);
        cellular.snapshotProperty().addListener(cellListener);
        showRecordingBar();
        showContent();
        showFix(service.fixProperty().get());
        showSightings();
        showCellSightings();
    }

    @Override
    public void onHide() {
        visible = false;
        service.fixProperty().removeListener(fixListener);
        service.motionProperty().removeListener(motionListener);
        service.history().removeListener(historyListener);
        service.waypoints().removeListener(waypointListener);
        recordings.openedProperty().removeListener(recordingListener);
        recordings.comparisonProperty().removeListener(recordingListener);
        bluetooth.snapshotProperty().removeListener(bleListener);
        cellular.snapshotProperty().removeListener(cellListener);
    }

    @FXML
    private void toggleFollow() {
        if (mapReady) {
            script("setFollow(" + followToggle.isSelected() + ")");
        }
    }

    @FXML
    private void toggleBle() {
        showSightings();
        showCellSightings();
    }

    /** Sighting locations of the cellular cells; serving cells stronger than mere neighbour cells. */
    private void showCellSightings() {
        if (!mapReady) {
            return;
        }
        StringBuilder json = new StringBuilder("[");
        if (cellToggle.isSelected()) {
            for (Sighting s : cellular.query(service -> service.sightings().all())) {
                if (json.length() > 1) {
                    json.append(',');
                }
                String text = I18n.t(s.label()) + "<br>" + I18n.t("map.cell.best", I18n.format("%.0f", s.bestSignal()),
                        Ui.dateTime(s.bestTime(), "fmt.dateTime"));
                json.append(MapBridge.sightingPoint(s.latitude(), s.longitude(), s.flagged(), text));
            }
        }
        json.append(']');
        String data = json.toString();
        if (!data.equals(shownCellSightings) && script("setCellSightings(" + data + ")")) {
            shownCellSightings = data;
        }
    }

    /**
     * Transfers all sighting locations (at most a few thousand) or clears the layer when it is switched off.
     * Only on changes: a rebuild every 3 s would make the map stutter and close open tooltips.
     */
    private void showSightings() {
        if (!mapReady) {
            return;
        }
        StringBuilder json = new StringBuilder("[");
        if (bleToggle.isSelected()) {
            for (Sighting s : bluetooth.query(service -> service.sightings().all())) {
                if (json.length() > 1) {
                    json.append(',');
                }
                String text = I18n.t(s.label()) + "<br>" + s.key() + (s.kind() != null && !s.kind().equals(s.label())
                        ? "<br>" + I18n.t(s.kind()) : "") + "<br>" + I18n.t("map.ble.best", I18n.format("%.0f", s.bestSignal()),
                        Ui.dateTime(s.bestTime(), "fmt.dateTime"));
                json.append(MapBridge.sightingPoint(s.latitude(), s.longitude(), s.flagged(), text));
            }
        }
        json.append(']');
        String data = json.toString();
        if (!data.equals(shownBleSightings) && script("setBleSightings(" + data + ")")) {
            shownBleSightings = data;
        }
    }

    /** Track and waypoints: of the opened recording, otherwise of the running measurement. */
    private void showContent() {
        if (!mapReady) {
            return;
        }
        Recording opened = recordings.openedProperty().get();
        Recording comparison = recordings.comparisonProperty().get();
        TrackColouring colouring = signalChoice.isSelected() ? TrackColouring.SIGNAL : TrackColouring.ACCURACY;
        if (shown == null || shown.opened() != opened || shown.comparison() != comparison
                || shown.colouring() != colouring) {
            boolean other = shown == null || shown.opened() != opened;
            shown = new Shown(opened, comparison, colouring);
            shownTrackPoints = -1;
            shownWaypoints = null;
            selectedWaypoints = -1;
            showRecordingBar();
            if (opened == null) {
                fitted = null;
                script("showLive(" + (colouring == TrackColouring.SIGNAL) + ")");
            } else {
                if (other) {
                    script("openRecording()");
                }
                prepareRecording(shown, fitted != opened);
            }
        }
        showLiveTrack();
        showLiveWaypoints();
    }

    /** Large recordings take a moment, so everything is calculated in the background. */
    private void prepareRecording(Shown request, boolean fit) {
        CompletableFuture.supplyAsync(() -> prepare(request, fit)).whenComplete((prepared, error) ->
                Platform.runLater(() -> {
                    if (shown != request || !mapReady) {
                        return;
                    }
                    if (error != null) {
                        Diagnostics.error("Recording not shown on the map", error);
                        positionLabel.setText(I18n.t("map.error", String.valueOf(error.getMessage())));
                    } else if (script(prepared.script())) {
                        fitted = request.opened();
                        selectedWaypoints = prepared.waypoints();
                        showRecordingBar();
                    }
                }));
    }

    private static Prepared prepare(Shown request, boolean fit) {
        RecordingTrack track = RecordingTrack.of(request.opened(), request.colouring());
        Recording comparison = request.comparison();
        String script = "showRecording({signal: " + (request.colouring() == TrackColouring.SIGNAL)
                + ", track: " + MapBridge.trackPoints(track.points())
                + ", waypoints: " + MapBridge.waypoints(track.waypoints())
                + ", bounds: " + (fit ? MapBridge.bounds(track.bounds()) : "null")
                + ", comparison: " + (comparison == null ? "null" : "{name: " + MapBridge.literal(comparison.name())
                        + ", track: " + MapBridge.trackPoints(RecordingTrack.course(comparison)) + "}") + "})";
        return new Prepared(script, track.waypoints().size());
    }

    private void showRecordingBar() {
        Recording opened = recordings.openedProperty().get();
        recordingBar.setVisible(opened != null);
        followToggle.setDisable(opened != null);
        waypointButton.setDisable(opened != null);
        if (opened == null) {
            return;
        }
        Recording comparison = recordings.comparisonProperty().get();
        String text = comparison == null ? I18n.t("analysis.opened", opened.name())
                : I18n.t("map.recording.compared", opened.name(), comparison.name());
        int all = opened.waypoints().size();
        if (selectedWaypoints >= 0 && selectedWaypoints < all) {
            text += " · " + I18n.t("map.recording.waypoints", selectedWaypoints, all);
        }
        recordingLabel.setText(text);
        recordingLabel.getTooltip().setText(text);
        String hint = I18n.t("map.recording.noWaypoints");
        boolean noSignal = signalChoice.isSelected() && !TrackColouring.SIGNAL.knownIn(opened.samples());
        recordingHint.setText(noSignal ? I18n.t("map.recording.noSignal") + " " + hint : hint);
    }

    private boolean showsLive() {
        return mapReady && shown != null && shown.opened() == null;
    }

    private void showLiveTrack() {
        if (!showsLive()) {
            return;
        }
        if (shown.colouring() == TrackColouring.SIGNAL) {
            showCoverage();
        } else {
            showTrack(service.motionProperty().get());
        }
    }

    /** Transfers new places and again the last one shown, whose mean signal can have changed. */
    private void showCoverage() {
        coverage.update(service.history());
        List<double[]> places = coverage.points();
        int size = places.size();
        boolean full = shownTrackPoints < 0 || shownGeneration != coverage.generation();
        int from = full ? 0 : Math.max(0, shownTrackPoints - 1);
        String points = MapBridge.trackPoints(places.subList(from, size));
        if (!full && points.equals(shownPlace)) {
            return;
        }
        if (script("updateTrack(" + from + ", " + points + ")")) {
            shownTrackPoints = size;
            shownGeneration = coverage.generation();
            shownPlace = MapBridge.trackPoints(places.subList(Math.max(0, size - 1), size));
        }
    }

    private void showLiveWaypoints() {
        if (!showsLive()) {
            return;
        }
        String data = MapBridge.waypoints(service.waypoints());
        if (!data.equals(shownWaypoints) && script("setWaypoints(" + data + ")")) {
            shownWaypoints = data;
        }
    }

    @FXML
    private void changeColouring() {
        showContent();
    }

    @FXML
    private void addWaypoint() {
        WaypointDialog.run(mapView, service);
    }

    @FXML
    private void backToLive() {
        recordings.openedProperty().set(null);
    }

    /** Transfers only new track points; complete retransfer only the first time or after a reset. */
    private void showTrack(Motion motion) {
        if (motion == null) {
            return;
        }
        List<double[]> track = motion.track();
        int size = track.size();
        boolean full = !continuesTrack(track, shownTrackPoints, shownTrackEnd);
        if (!full && size == shownTrackPoints) {
            return;
        }
        int from = full ? 0 : shownTrackPoints;
        if (script("updateTrack(" + from + ", " + MapBridge.trackPoints(track.subList(from, size)) + ")")) {
            shownTrackPoints = size;
            shownTrackEnd = size == 0 ? null : track.get(size - 1);
        }
    }

    /**
     * true if {@code track} only extends the track already shown. The length alone is not enough: after
     * a reset or trimming while the map is hidden, the new track can be as long as the old one again.
     * The points are the same objects in every {@link Motion}, so comparing the last shown one is sufficient.
     */
    static boolean continuesTrack(List<double[]> track, int shownPoints, double[] shownEnd) {
        if (shownPoints < 0 || track.size() < shownPoints) {
            return false;
        }
        return shownPoints == 0 || track.get(shownPoints - 1) == shownEnd;
    }

    private void showFix(Fix fix) {
        if (!mapReady || fix == null) {
            return;
        }
        script(String.format(Locale.ROOT, "updatePosition(%.7f, %.7f, %s, %s)", fix.latitude(), fix.longitude(),
                MapBridge.number(fix.errorRadiusMeters()), MapBridge.number(fix.altitude())));
    }

    private boolean script(String code) {
        try {
            mapView.getEngine().executeScript(code);
            return true;
        } catch (RuntimeException e) {
            positionLabel.setText(I18n.t("map.error", String.valueOf(e.getMessage())));
            return false;
        }
    }

}
