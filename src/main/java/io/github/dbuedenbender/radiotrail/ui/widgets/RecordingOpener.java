package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.TrackImport;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.Node;
import javafx.stage.FileChooser;

/**
 * Open dialog for recordings; the file is read in the background. Folder and progress are shared by all views and
 * survive a language change, therefore static. FX thread only.
 */
public final class RecordingOpener {

    private static final ReadOnlyStringWrapper LOADING = new ReadOnlyStringWrapper("");
    private static Path lastFolder;
    private static boolean busy;

    private RecordingOpener() {
    }

    /** Name of the file being read, empty if there is none. */
    public static ReadOnlyStringProperty loadingProperty() {
        return LOADING.getReadOnlyProperty();
    }

    /**
     * Does nothing while another file is being chosen or read.
     *
     * @param anchor        any node in the window (for the dialog owner)
     * @param title         title of the dialog
     * @param defaultFolder folder shown until a file has been opened; may not exist
     * @param opened        receives the recording on the FX thread
     * @param failed        receives the translated error message on the FX thread
     */
    public static void open(Node anchor, String title, Path defaultFolder, Consumer<Recording> opened,
            Consumer<String> failed) {
        if (busy) {
            return;
        }
        busy = true;
        File file = null;
        try {
            file = choose(anchor, title, defaultFolder);
        } finally {
            busy = file != null;
        }
        if (file == null) {
            return;
        }
        Path path = file.toPath();
        lastFolder = path.toAbsolutePath().getParent();
        LOADING.set(file.getName());
        Thread reader = new Thread(() -> read(path, opened, failed), "recording-reader");
        reader.setDaemon(true);
        reader.start();
    }

    private static File choose(Node anchor, String title, Path defaultFolder) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(I18n.t("analysis.open.filter"), "*.gpx", "*.csv"));
        Path folder = lastFolder != null && Files.isDirectory(lastFolder) ? lastFolder : defaultFolder;
        if (folder != null && Files.isDirectory(folder)) {
            chooser.setInitialDirectory(folder.toFile());
        }
        return chooser.showOpenDialog(anchor.getScene().getWindow());
    }

    private static void read(Path path, Consumer<Recording> opened, Consumer<String> failed) {
        Runnable result;
        try {
            Recording recording = TrackImport.read(path);
            result = () -> opened.accept(recording);
        } catch (IOException e) {
            result = () -> failed.accept(e.getMessage());
        } catch (RuntimeException | OutOfMemoryError e) {
            Diagnostics.log("Reading a recording failed: " + e);
            result = () -> failed.accept(I18n.t("import.error.notReadable", String.valueOf(path.getFileName())));
        }
        Runnable report = result;
        Platform.runLater(() -> {
            busy = false;
            LOADING.set("");
            report.run();
        });
    }
}
