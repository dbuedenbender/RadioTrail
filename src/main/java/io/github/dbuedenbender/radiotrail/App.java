package io.github.dbuedenbender.radiotrail;

import io.github.dbuedenbender.radiotrail.admin.Elevation;
import io.github.dbuedenbender.radiotrail.admin.SessionStore;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothScanner;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.GattReader;
import io.github.dbuedenbender.radiotrail.cellular.CellularScanner;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.gnss.GnssService;
import io.github.dbuedenbender.radiotrail.gnss.WindowsSatelliteSource;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.WindowsLocation;
import io.github.dbuedenbender.radiotrail.map.MapService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.time.SntpServer;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.RadioContext;
import io.github.dbuedenbender.radiotrail.ui.AppContext;
import io.github.dbuedenbender.radiotrail.ui.ControllerFactory;
import io.github.dbuedenbender.radiotrail.ui.ShellController;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.wifi.WifiScanner;
import io.github.dbuedenbender.radiotrail.wifi.WifiService;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Entry point and wiring: creates the services with their Windows sources and the models for the UI,
 * and hands everything to the controllers via the {@link AppContext}.
 */
public class App extends Application {

    private static Stage stage;
    private static ShellController shell;
    private static AppContext context;
    /** Views loaded once; switching does not reload anything (important for the map). */
    private static final Map<String, FXMLLoader> VIEWS = new HashMap<>();
    private static String currentView;

    private GeoPositionService position;
    private WifiService wifi;
    private BluetoothService bluetooth;
    private CellularService cellular;
    private GnssService gnss;
    private MapService maps;
    private SntpServer timeServer;

    /** Created by JavaFX at startup. */
    public App() {
    }

    @Override
    public void start(Stage stage) throws IOException {
        App.stage = stage;
        Diagnostics.log("Starting UI");
        createServices();
        maps.start();

        Scene scene = new Scene(loadShell(), 1180, 760);
        scene.getStylesheets().add(App.class.getResource("app.css").toExternalForm());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F1), () -> {
            try {
                setRoot("help");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        // After the restart with admin rights: restore the saved measurement data and open the requested view
        String startView = "overview";
        Path restoreFile = null;
        String restoreSha256 = null;
        for (String arg : getParameters().getRaw()) {
            if (arg.startsWith("--restore=")) {
                restoreFile = Path.of(arg.substring("--restore=".length()));
            } else if (arg.startsWith("--restore-sha256=")) {
                restoreSha256 = arg.substring("--restore-sha256=".length());
            } else if (arg.equals("--view=satellites")) {
                startView = "satellites";
            }
        }
        if (restoreFile != null) {
            restoreSession(restoreFile, restoreSha256);
        }
        setRoot(startView);
        stage.setScene(scene);
        stage.setTitle(I18n.t("app.title"));
        var icon = App.class.getResource("icon.png");
        if (icon != null) {
            stage.getIcons().add(new Image(icon.toExternalForm()));
        }
        stage.setMinWidth(980);
        stage.setMinHeight(640);
        stage.show();
        position.start();
        wifi.start();
        bluetooth.start();
        cellular.start();
        gnss.start();
        Diagnostics.log("UI and services started");
    }

    /** Services with the Windows sources; the models attach before the start so that no result is lost. */
    private void createServices() {
        position = new GeoPositionService(WindowsLocation::new, 1000);
        wifi = new WifiService(WifiScanner::new);
        bluetooth = new BluetoothService(BluetoothScanner::new, GattReader::read, position::currentFix);
        cellular = new CellularService(CellularScanner::new, position::currentFix);
        gnss = new GnssService(WindowsSatelliteSource::new, Elevation.isElevated());
        maps = new MapService();
        timeServer = new SntpServer(gnss.clock());
        position.setRadioContext(() -> radioContext(wifi.latest()));
        context = new AppContext(new PositionModel(position), new ServiceModel<>(wifi), new ServiceModel<>(bluetooth),
                new ServiceModel<>(cellular), new ServiceModel<>(gnss), maps,
                new SessionStore(position, bluetooth, cellular), timeServer);
    }

    @Override
    public void stop() {
        Diagnostics.log("Stopping services");
        position.stop();
        wifi.stop();
        bluetooth.stop();
        cellular.stop();
        gnss.stop();
        maps.stop();
        timeServer.stop();
    }

    /** Wi-Fi values for each sample: number of visible access points and RSSI of the connection. */
    static RadioContext radioContext(WifiSnapshot wifi) {
        int accessPoints = wifi == null || wifi.error() != null ? -1 : wifi.accessPoints().size();
        double rssi = wifi != null && wifi.connection() != null && wifi.connection().rssi() != null
                ? wifi.connection().rssi() : Double.NaN;
        return new RadioContext(accessPoints, rssi);
    }

    private static void restoreSession(Path file, String sha256) {
        try {
            context.sessions().restore(file, sha256);
        } catch (IOException | RuntimeException e) {
            Diagnostics.error("Backup not restored", e);
            System.err.println("Backup not restored: " + e.getMessage());
        }
    }

    public static void setRoot(String fxml) throws IOException {
        if (fxml.equals(currentView)) {
            return;
        }
        Parent root = view(fxml).getRoot();
        notifyView(currentView, false);
        shell.show(root, fxml);
        currentView = fxml;
        notifyView(currentView, true);
    }

    private static FXMLLoader loader(String fxml) {
        FXMLLoader loader = new FXMLLoader(App.class.getResource(fxml + ".fxml"), I18n.bundle());
        loader.setControllerFactory(new ControllerFactory(context));
        return loader;
    }

    private static Parent loadShell() throws IOException {
        FXMLLoader loader = loader("shell");
        Parent root = loader.load();
        shell = loader.getController();
        return root;
    }

    /**
     * Rebuilds the UI after a language change. The services keep running,
     * so samples, track and sightings are preserved.
     */
    public static void reloadUi() {
        Diagnostics.log("Reloading UI after language change");
        try {
            String view = currentView == null ? "overview" : currentView;
            notifyView(currentView, false);
            shell.dispose();
            VIEWS.clear();
            currentView = null;
            stage.getScene().setRoot(loadShell());
            setRoot(view);
            stage.setTitle(I18n.t("app.title"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FXMLLoader view(String fxml) throws IOException {
        FXMLLoader loader = VIEWS.get(fxml);
        if (loader == null) {
            loader = loader(fxml);
            loader.load();
            VIEWS.put(fxml, loader);
        }
        return loader;
    }

    private static void notifyView(String fxml, boolean shown) {
        FXMLLoader loader = fxml == null ? null : VIEWS.get(fxml);
        if (loader != null && loader.getController() instanceof ViewLifecycle lifecycle) {
            if (shown) {
                lifecycle.onShow();
            } else {
                lifecycle.onHide();
            }
        }
    }

    public static void main(String[] args) {
        Diagnostics.start();
        // Load map tiles through the proxy configured in Windows (corporate network)
        System.setProperty("java.net.useSystemProxies", "true");
        launch(args);
    }
}
