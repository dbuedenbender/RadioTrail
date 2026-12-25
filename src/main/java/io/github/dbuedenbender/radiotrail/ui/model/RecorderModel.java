package io.github.dbuedenbender.radiotrail.ui.model;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.track.TrackRecorder;
import io.github.dbuedenbender.radiotrail.ui.present.RecordingState;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

/**
 * Exposes the {@link TrackRecorder} as JavaFX properties. Create once: the recorder keeps its listeners forever.
 * FX thread only.
 */
public final class RecorderModel {

    private final TrackRecorder recorder;
    private final ReadOnlyBooleanWrapper enabled = new ReadOnlyBooleanWrapper();
    private final ReadOnlyObjectWrapper<Path> file = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Text> error = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Text> gap = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<RecordingState> state = new ReadOnlyObjectWrapper<>(RecordingState.OFF);
    private final ReadOnlyObjectWrapper<Text> folderError = new ReadOnlyObjectWrapper<>();
    private boolean refreshPending;

    public RecorderModel(TrackRecorder recorder) {
        this.recorder = recorder;
        recorder.addListener(this::schedule);
        refresh();
    }

    private synchronized void schedule() {
        if (!refreshPending) {
            refreshPending = true;
            Platform.runLater(this::refresh);
        }
    }

    private void refresh() {
        synchronized (this) {
            refreshPending = false;
        }
        enabled.set(recorder.enabled());
        file.set(recorder.file());
        error.set(recorder.error());
        gap.set(recorder.gap());
        RecordingState before = state.get();
        state.set(RecordingState.of(enabled.get(), file.get() != null, error.get() != null));
        if (startedWriting(before, state.get())) {
            clearFolderError();
        }
    }

    /** From now on the recorder writes into the folder, so an earlier problem with it is outdated. */
    static boolean startedWriting(RecordingState before, RecordingState now) {
        return before != RecordingState.RECORDING && now == RecordingState.RECORDING;
    }

    public void setEnabled(boolean on) {
        recorder.setEnabled(on);
        refresh();
    }

    public ReadOnlyBooleanProperty enabledProperty() {
        return enabled.getReadOnlyProperty();
    }

    /** File being written, null while there is none. */
    public ReadOnlyObjectProperty<Path> fileProperty() {
        return file.getReadOnlyProperty();
    }

    /** See {@link TrackRecorder#error()}. */
    public ReadOnlyObjectProperty<Text> errorProperty() {
        return error.getReadOnlyProperty();
    }

    /** See {@link TrackRecorder#gap()}. */
    public ReadOnlyObjectProperty<Text> gapProperty() {
        return gap.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<RecordingState> stateProperty() {
        return state.getReadOnlyProperty();
    }

    public Path folder() {
        return recorder.folder();
    }

    /** Creates the folder if needed and opens it in the file manager; {@link #folderErrorProperty} tells if it fails. */
    public void openFolder() {
        clearFolderError();
        Thread.ofPlatform().daemon().name("open-recordings").start(() -> {
            try {
                if (!openInFileManager(folder())) {
                    showFolderError(Text.of("rec.folder.noExplorer"));
                }
            } catch (IOException | RuntimeException e) {
                Diagnostics.error("Recording folder not opened", e);
                showFolderError(reason(e));
            }
        });
    }

    /**
     * Creates the folder if needed and opens it; do not call on the FX thread.
     *
     * @return false if there is no file manager
     */
    public static boolean openInFileManager(Path folder) throws IOException {
        Files.createDirectories(folder);
        String program = "xdg-open";
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")) {
            Path explorer = explorer(System.getenv("SystemRoot"));
            if (explorer == null) {
                return false;
            }
            program = explorer.toString();
        }
        new ProcessBuilder(program, folder.toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        return true;
    }

    /**
     * Windows Explorer by its absolute path, null if it is not there: Windows looks for a bare program name in the
     * working directory first, where others may have placed a file of that name.
     */
    static Path explorer(String systemRoot) {
        if (systemRoot == null) {
            return null;
        }
        Path program = Path.of(systemRoot, "explorer.exe");
        return program.isAbsolute() && Files.isRegularFile(program) ? program : null;
    }

    private void showFolderError(Text reason) {
        Platform.runLater(() -> folderError.set(Text.of("rec.folder.error", reason)));
    }

    /** The message of a {@link FileSystemException} without a reason is only the path. */
    private Text reason(Exception e) {
        return e instanceof FileSystemException f && f.getReason() == null
                ? Text.of("recorder.noAccess", folder().toString()) : Text.literal(BackgroundService.describe(e));
    }

    /** Why the folder could not be opened, null if there is no problem. */
    public ReadOnlyObjectProperty<Text> folderErrorProperty() {
        return folderError.getReadOnlyProperty();
    }

    public void clearFolderError() {
        folderError.set(null);
    }
}
