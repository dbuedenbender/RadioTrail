package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.stage.FileChooser;

/**
 * Common flow for all exports: save dialog with one or more formats, append the file extension,
 * write and report the result in the status line.
 */
public final class ExportDialog {

    /** Writes the data to the chosen file. */
    @FunctionalInterface
    public interface Writer {
        void write(Path file) throws IOException;
    }

    /** A file format; the writer stays private so callers cannot replace it after construction. */
    public static final class Format {
        private final String extension;
        private final String filterKey;
        private final Writer writer;

        private Format(String extension, String filterKey, Writer writer) {
            this.extension = extension;
            this.filterKey = filterKey;
            this.writer = writer;
        }

        public static Format gpx(Writer writer) {
            return new Format("gpx", "export.gpxFilter", writer);
        }

        public static Format csv(Writer writer) {
            return new Format("csv", "export.csvFilter", writer);
        }

        public String extension() {
            return extension;
        }

        public String filterKey() {
            return filterKey;
        }

        void write(Path file) throws IOException {
            writer.write(file);
        }
    }

    /** ISO date, plus the time without colons (not allowed in Windows file names) to the minute. */
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm");

    private ExportDialog() {
    }

    /**
     * @param anchor   any node in the window (for the dialog owner)
     * @param status   status line for success or error
     * @param titleKey title of the dialog
     * @param baseName file name without timestamp and extension
     * @param doneKey  message with {0} = count, {1} = file name
     * @param count    number of exported entries
     * @param formats  first format is preselected
     */
    public static void run(Node anchor, Label status, String titleKey, String baseName, String doneKey, int count,
            Format... formats) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t(titleKey));
        for (Format f : formats) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(I18n.t(f.filterKey()), "*." + f.extension()));
        }
        String stamp = stampedName(baseName, LocalDateTime.now());
        chooser.setInitialFileName(formats.length == 1 ? stamp + "." + formats[0].extension() : stamp);
        File file = chooser.showSaveDialog(anchor.getScene().getWindow());
        if (file == null) {
            return;
        }
        Format format = choose(file.getName(), chooser.getSelectedExtensionFilter(), formats);
        Target target = target(file.toPath(), format);
        String name = fileName(target.file());
        if (target.confirmOverwrite() && !confirmOverwrite(anchor, name)) {
            return;
        }
        try {
            write(format, target.file());
            status.setText(I18n.t(doneKey, Integer.toString(count), name));
        } catch (IOException e) {
            status.setText(failure(e, target.file()));
        }
    }

    static String stampedName(String baseName, LocalDateTime time) {
        return baseName + "_" + FILE_STAMP.format(time);
    }

    /**
     * Message for a failed export. The text of a {@link FileSystemException} consists of the paths, starting with
     * the temporary file; the user needs the name of the target and the likely cause instead.
     */
    static String failure(IOException e, Path target) {
        if (e instanceof FileSystemException) {
            return I18n.t(Files.exists(target) ? "export.locked" : "export.notWritable", fileName(target));
        }
        return I18n.t("export.failed", String.valueOf(e.getMessage()));
    }

    /**
     * File actually written.
     *
     * @param confirmOverwrite the extension was appended and that file exists: the save dialog did not ask about it
     */
    record Target(Path file, boolean confirmOverwrite) {
    }

    /** Appends the format's extension if it is missing. */
    static Target target(Path chosen, Format format) {
        String name = fileName(chosen);
        if (name.toLowerCase(Locale.ROOT).endsWith("." + format.extension())) {
            return new Target(chosen, false);
        }
        Path withExtension = chosen.resolveSibling(name + "." + format.extension());
        return new Target(withExtension, Files.exists(withExtension));
    }

    private static String fileName(Path file) {
        Path name = file.getFileName();
        return name != null ? name.toString() : file.toString();
    }

    private static boolean confirmOverwrite(Node anchor, String fileName) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, I18n.t("export.overwrite", fileName),
                ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(anchor.getScene().getWindow());
        alert.setHeaderText(null);
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    /**
     * Writes into a temporary file next to the target and only then replaces it: a failed export
     * (disk full, file locked by Excel) leaves neither a partial file nor a damaged older file behind.
     */
    static void write(Format format, Path target) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        if (dir == null) {
            throw new IOException("Export path has no parent directory: " + target);
        }
        Path tmp = Files.createTempFile(dir, ".radiotrail-export-", ".part");
        try {
            format.write(tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Format by the typed extension, otherwise by the selected filter, otherwise the first one. */
    public static Format choose(String fileName, FileChooser.ExtensionFilter selected, Format... formats) {
        String name = fileName.toLowerCase();
        for (Format f : formats) {
            if (name.endsWith("." + f.extension())) {
                return f;
            }
        }
        if (selected != null) {
            for (Format f : formats) {
                if (selected.getExtensions().contains("*." + f.extension())) {
                    return f;
                }
            }
        }
        return formats[0];
    }
}
