package io.github.dbuedenbender.radiotrail.admin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Command line arguments that the running instance passes on to the instance restarted with admin rights.
 *
 * @param view          view to open, null for the default
 * @param restoreFile   backup of the measurement data, null if none
 * @param restoreSha256 SHA-256 of the backup, see {@link SessionStore#restore}
 */
public record RestartArguments(String view, Path restoreFile, String restoreSha256) {

    private static final String VIEW = "--view=";
    private static final String RESTORE = "--restore=";
    private static final String RESTORE_SHA256 = "--restore-sha256=";

    /** Unknown arguments are ignored. */
    public static RestartArguments parse(List<String> arguments) {
        String view = null;
        Path restoreFile = null;
        String restoreSha256 = null;
        for (String arg : arguments) {
            if (arg.startsWith(VIEW)) {
                view = arg.substring(VIEW.length());
            } else if (arg.startsWith(RESTORE)) {
                restoreFile = Path.of(arg.substring(RESTORE.length()));
            } else if (arg.startsWith(RESTORE_SHA256)) {
                restoreSha256 = arg.substring(RESTORE_SHA256.length());
            }
        }
        return new RestartArguments(view, restoreFile, restoreSha256);
    }

    public List<String> toList() {
        List<String> arguments = new ArrayList<>();
        if (view != null) {
            arguments.add(VIEW + view);
        }
        if (restoreFile != null) {
            arguments.add(RESTORE + restoreFile);
            arguments.add(RESTORE_SHA256 + restoreSha256);
        }
        return arguments;
    }
}
