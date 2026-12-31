package io.github.dbuedenbender.radiotrail;

import io.github.dbuedenbender.radiotrail.admin.Elevation;
import io.github.dbuedenbender.radiotrail.admin.RestartArguments;
import io.github.dbuedenbender.radiotrail.admin.SessionStore;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothScanner;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.GattReader;
import io.github.dbuedenbender.radiotrail.cellular.CellularScanner;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.events.EventMonitor;
import io.github.dbuedenbender.radiotrail.gnss.GnssService;
import io.github.dbuedenbender.radiotrail.gnss.WindowsSatelliteSource;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.WindowsLocation;
import io.github.dbuedenbender.radiotrail.map.MapService;
import io.github.dbuedenbender.radiotrail.service.ServiceHost;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.time.SntpServer;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.RadioContext;
import io.github.dbuedenbender.radiotrail.track.TrackRecorder;
import io.github.dbuedenbender.radiotrail.ui.AppContext;
import io.github.dbuedenbender.radiotrail.ui.Navigator;
import io.github.dbuedenbender.radiotrail.ui.model.BluetoothViewModel;
import io.github.dbuedenbender.radiotrail.ui.model.EventModel;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecorderModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecordingModel;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.model.WifiViewModel;
import io.github.dbuedenbender.radiotrail.ui.widgets.WaypointDialog;
import io.github.dbuedenbender.radiotrail.wifi.WifiScanner;
import io.github.dbuedenbender.radiotrail.wifi.WifiService;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * Entry point and composition root: creates the services with their Windows sources and the models for the UI,
 * builds the {@link Navigator} and hands everything to the controllers via the {@link AppContext}.
 */
public class App extends Application {

    private GeoPositionService position;
    private WifiService wifi;
    private BluetoothService bluetooth;
    private CellularService cellular;
    private GnssService gnss;
    private MapService maps;
    private SntpServer timeServer;
    private TrackRecorder recorder;
    private EventMonitor events;
    private ServiceHost services;
    private AppContext context;

    /** Created by JavaFX at startup. */
    public App() {
    }

    @Override
    public void start(Stage stage) throws IOException {
        Diagnostics.log("Starting UI");
        RestartArguments arguments = RestartArguments.parse(getParameters().getRaw());
        createServices(arguments);
        services.start("maps");

        Navigator navigator = new Navigator(stage, context);
        Scene scene = new Scene(navigator.loadShell(), 1180, 760);
        scene.getStylesheets().add(App.class.getResource("app.css").toExternalForm());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F1), () -> {
            try {
                navigator.setRoot("help");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        // On the scene, not in a view: works everywhere and survives the language change
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.M, KeyCombination.CONTROL_DOWN),
                () -> WaypointDialog.run(scene.getRoot(), context.position(),
                        context.recordings().openedProperty().get()));
        // After the restart with admin rights: restore the saved measurement data and open the requested view
        if (arguments.restoreFile() != null) {
            restoreSession(arguments.restoreFile(), arguments.restoreSha256());
        }
        navigator.showInitial("satellites".equals(arguments.view()) ? "satellites" : "overview");
        stage.setScene(scene);
        stage.setTitle(I18n.t("app.title"));
        for (String name : List.of("icon-32.png", "icon.png")) {
            var icon = App.class.getResource(name);
            if (icon != null) {
                stage.getIcons().add(new Image(icon.toExternalForm()));
            }
        }
        stage.setMinWidth(980);
        stage.setMinHeight(680);
        stage.show();
        services.startAll();
        Diagnostics.log("UI and services started");
    }

    /**
     * Services with the Windows sources; the models attach before the start so that no result is lost.
     *
     * @param arguments what the instance before the restart passed on
     */
    private void createServices(RestartArguments arguments) {
        Path recordings = arguments.recordings();
        position = new GeoPositionService(WindowsLocation::new, 1000);
        wifi = new WifiService(WifiScanner::new);
        bluetooth = bluetoothService(arguments);
        cellular = new CellularService(CellularScanner::new, position::currentFix);
        gnss = new GnssService(WindowsSatelliteSource::new, Elevation.isElevated());
        maps = new MapService();
        timeServer = new SntpServer(gnss.clock());
        // The own folder means the same account, whose setting is already on and should follow later changes
        recorder = recordings == null || recordings.equals(recordingFolder())
                ? new TrackRecorder(recordingFolder()) : TrackRecorder.forThisRun(recordings);
        events = new EventMonitor(position::currentFix, wifi::latest);
        position.addTrackListener(recorder);
        // The NTP server is opt-in from the satellite page; only its stop is managed here.
        services = new ServiceHost()
                .register("maps", maps)
                .register("time-server", () -> { }, timeServer::stop)
                .register("recorder", recorder)
                .register("position", position)
                .register("wifi", wifi)
                .register("bluetooth", bluetooth)
                .register("cellular", cellular)
                .register("gnss", gnss)
                .register("events", events);
        position.setRadioContext(() -> radioContext(wifi.latest()));
        context = new AppContext(new PositionModel(position), new ServiceModel<>(wifi), new ServiceModel<>(bluetooth),
                new ServiceModel<>(cellular), new ServiceModel<>(gnss), maps,
                new SessionStore(position, bluetooth, cellular), timeServer,
                recorder, events, new RecordingModel(),
                new RecorderModel(recorder), new EventModel(events), new BluetoothViewModel(),
                new WifiViewModel());
    }

    /** With the folder of another account, its names and log are continued for this run without changing own settings. */
    private BluetoothService bluetoothService(RestartArguments arguments) {
        Path own = dataFolder("bluetooth");
        boolean foreign = arguments.bluetooth() != null && !arguments.bluetooth().equals(own);
        BluetoothService service = new BluetoothService(BluetoothScanner::new, GattReader::read, position::currentFix,
                foreign ? arguments.bluetooth() : own,
                foreign ? null : Preferences.userNodeForPackage(BluetoothService.class));
        if (foreign) {
            service.setLogging(arguments.bluetoothLog());
        }
        return service;
    }

    private static Path recordingFolder() {
        return dataFolder("recordings");
    }

    private static Path dataFolder(String name) {
        String local = System.getenv("LOCALAPPDATA");
        return local != null ? Path.of(local, "RadioTrail", name)
                : Path.of(System.getProperty("user.home"), ".radiotrail", name);
    }

    @Override
    public void stop() {
        Diagnostics.log("Stopping services");
        services.stopAll();
    }

    /** Wi-Fi values for each sample: number of visible access points and RSSI of the connection. */
    static RadioContext radioContext(WifiSnapshot wifi) {
        int accessPoints = wifi == null || wifi.error() != null ? -1 : wifi.accessPoints().size();
        Integer connectionRssi = wifi != null && wifi.connection() != null ? wifi.connection().rssi() : null;
        double rssi = connectionRssi != null ? connectionRssi.doubleValue() : Double.NaN;
        return new RadioContext(accessPoints, rssi);
    }

    private void restoreSession(Path file, String sha256) {
        try {
            context.sessions().restore(file, sha256);
        } catch (IOException | RuntimeException e) {
            Diagnostics.error("Backup not restored", e);
            System.err.println("Backup not restored: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        Diagnostics.start();
        // Load map tiles through the proxy configured in Windows (corporate network)
        System.setProperty("java.net.useSystemProxies", "true");
        launch(args);
    }
}
