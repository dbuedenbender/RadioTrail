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
import io.github.dbuedenbender.radiotrail.track.Motion;
import java.util.List;
import java.util.Locale;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

/** Map (Leaflet in a WebView) with position, accuracy circle, track and Bluetooth sighting locations. */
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

    private final PositionModel service;
    private final ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth;
    private final ServiceModel<CellularSnapshot, CellularService.Sample, CellularService> cellular;
    private final MapService maps;
    private final ChangeListener<Fix> fixListener = (obs, oldFix, newFix) -> showFix(newFix);
    private final ChangeListener<Motion> motionListener = (obs, oldMotion, newMotion) -> showTrack(newMotion);
    /** Sighting locations change with every Bluetooth pass (every 3 s). */
    private final ChangeListener<BluetoothSnapshot> bleListener = (obs, oldSnapshot, newSnapshot) -> showSightings();
    private final ChangeListener<CellularSnapshot> cellListener = (obs, oldSnapshot, newSnapshot) -> showCellSightings();
    private boolean mapReady;
    private boolean visible;
    private int shownTrackPoints = -1;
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
    }

    @FXML
    private void initialize() {
        positionLabel.setText(I18n.t("map.subtitle"));
        WebEngine engine = mapView.getEngine();
        String mapUrl = App.class.getResource("map.html").toExternalForm();
        lockToMap(engine, mapUrl);
        engine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
            if (newState == Worker.State.SUCCEEDED) {
                mapReady = true;
                shownTrackPoints = -1;
                shownBleSightings = null;
                shownCellSightings = null;
                script("setFollow(" + followToggle.isSelected() + ")");
                script("setLabels({legend: " + js(I18n.t("map.legend")) + ", altitude: " + js(I18n.t("map.altitude"))
                        + ", offline: " + js(I18n.t("map.offline")) + "})");
                script("setTileSource(" + js(maps.tileUrl()) + ", " + js(maps.attribution()) + ")");
                if (visible) {
                    showFix(service.fixProperty().get());
                    showTrack(service.motionProperty().get());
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
                    shownTrackPoints = -1;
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
        bluetooth.snapshotProperty().addListener(bleListener);
        cellular.snapshotProperty().addListener(cellListener);
        showFix(service.fixProperty().get());
        showTrack(service.motionProperty().get());
        showSightings();
        showCellSightings();
    }

    @Override
    public void onHide() {
        visible = false;
        service.fixProperty().removeListener(fixListener);
        service.motionProperty().removeListener(motionListener);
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
            for (Sighting s : cellular.service().sightings().all()) {
                if (json.length() > 1) {
                    json.append(',');
                }
                String text = I18n.t(s.label()) + "<br>" + I18n.t("map.cell.best", String.format("%.0f", s.bestSignal()),
                        Ui.dateTime(s.bestTime(), "fmt.dateTime"));
                json.append(String.format(Locale.ROOT, "[%.7f,%.7f,%s,%s]", s.latitude(), s.longitude(),
                        s.flagged() ? "true" : "false", js(html(text))));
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
            for (Sighting s : bluetooth.service().sightings().all()) {
                if (json.length() > 1) {
                    json.append(',');
                }
                String text = I18n.t(s.label()) + "<br>" + s.key() + (s.kind() != null && !s.kind().equals(s.label())
                        ? "<br>" + I18n.t(s.kind()) : "") + "<br>" + I18n.t("map.ble.best", String.format("%.0f", s.bestSignal()),
                        Ui.dateTime(s.bestTime(), "fmt.dateTime"));
                json.append(String.format(Locale.ROOT, "[%.7f,%.7f,%s,%s]", s.latitude(), s.longitude(),
                        s.flagged() ? "true" : "false", js(html(text))));
            }
        }
        json.append(']');
        String data = json.toString();
        if (!data.equals(shownBleSightings) && script("setBleSightings(" + data + ")")) {
            shownBleSightings = data;
        }
    }

    /** Device names come from foreign radio packets and must not inject HTML; line breaks are kept. */
    private static String html(String text) {
        return text.replace('\n', ' ').replace('\r', ' ').replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("&lt;br&gt;", "<br>");
    }

    /** Transfers only new track points; complete retransfer only the first time or after a reset. */
    private void showTrack(Motion motion) {
        if (!mapReady || motion == null) {
            return;
        }
        List<double[]> track = motion.track();
        int size = track.size();
        boolean full = !continuesTrack(track, shownTrackPoints, shownTrackEnd);
        if (!full && size == shownTrackPoints) {
            return;
        }
        List<double[]> points = full ? track : track.subList(shownTrackPoints, size);
        StringBuilder json = new StringBuilder("[");
        for (double[] p : points) {
            if (json.length() > 1) {
                json.append(',');
            }
            json.append(String.format(Locale.ROOT, "[%.7f,%.7f,%.1f]", p[0], p[1], p[2]));
        }
        json.append(']');
        if (script((full ? "setTrack(" : "appendTrack(") + json + ")")) {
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
        String altitude = fix.hasAltitude() ? String.format(Locale.ROOT, "%.1f", fix.altitude()) : "null";
        script(String.format(Locale.ROOT, "updatePosition(%.7f, %.7f, %.1f, %s)",
                fix.latitude(), fix.longitude(), fix.errorRadiusMeters(), altitude));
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

    private static String js(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }
}
