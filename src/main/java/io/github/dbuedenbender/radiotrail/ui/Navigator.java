package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ViewLifecycle;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.stage.Stage;

/**
 * Loads and switches the FXML views, caches them and notifies their {@link ViewLifecycle} controllers.
 * Instance-based so the application has no static UI state; controllers that navigate receive this object
 * through the {@link ControllerFactory}.
 */
public final class Navigator {

    private final Stage stage;
    private final AppContext context;
    /** Views loaded once; switching does not reload anything (important for the map). */
    private final Map<String, FXMLLoader> views = new HashMap<>();
    private ShellController shell;
    private String currentView;

    public Navigator(Stage stage, AppContext context) {
        this.stage = stage;
        this.context = context;
    }

    /** Loads the application frame and stores its controller. */
    public Parent loadShell() throws IOException {
        FXMLLoader loader = loader("shell");
        Parent root = loader.load();
        shell = loader.getController();
        return root;
    }

    /** Opens the view at startup, before listeners of the shell are active. */
    public void showInitial(String view) throws IOException {
        setRoot(view);
    }

    public void setRoot(String fxml) throws IOException {
        if (fxml.equals(currentView)) {
            return;
        }
        Parent root = view(fxml).getRoot();
        notifyView(currentView, false);
        shell.show(root, fxml);
        currentView = fxml;
        notifyView(currentView, true);
    }

    /** Navigates, wrapping a loading error for FXML action handlers. */
    public void navigate(String view) {
        try {
            setRoot(view);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Rebuilds the UI after a language change. The services keep running,
     * so samples, track and sightings are preserved.
     */
    public void reloadUi() {
        Diagnostics.log("Reloading UI after language change");
        try {
            String view = currentView == null ? "overview" : currentView;
            notifyView(currentView, false);
            shell.dispose();
            views.clear();
            currentView = null;
            stage.getScene().setRoot(loadShell());
            setRoot(view);
            stage.setTitle(I18n.t("app.title"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private FXMLLoader loader(String fxml) {
        FXMLLoader loader = new FXMLLoader(Navigator.class.getResource("/io/github/dbuedenbender/radiotrail/" + fxml + ".fxml"),
                I18n.bundle());
        loader.setControllerFactory(new ControllerFactory(context, this));
        return loader;
    }

    private FXMLLoader view(String fxml) throws IOException {
        FXMLLoader loader = views.get(fxml);
        if (loader == null) {
            loader = loader(fxml);
            loader.load();
            views.put(fxml, loader);
        }
        return loader;
    }

    private void notifyView(String fxml, boolean shown) {
        FXMLLoader loader = fxml == null ? null : views.get(fxml);
        if (loader != null && loader.getController() instanceof ViewLifecycle lifecycle) {
            if (shown) {
                lifecycle.onShow();
            } else {
                lifecycle.onHide();
            }
        }
    }
}
