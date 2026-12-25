package io.github.dbuedenbender.radiotrail.admin;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Command line arguments that the running instance passes on to the instance restarted with admin rights.
 *
 * @param view          view to open, null for the default
 * @param restoreFile   backup of the measurement data, null if none
 * @param restoreSha256 SHA-256 of the backup, see {@link SessionStore#restore}
 * @param recordings    folder in which the new instance continues recording, null if recording is off; needed because
 *                      Windows may start the new instance with another account that has its own settings and folders
 * @param bluetooth     folder with the Bluetooth names and log of the running instance, null if none; for the same reason
 * @param bluetoothLog  the Bluetooth log is being saved
 */
public record RestartArguments(String view, Path restoreFile, String restoreSha256, Path recordings, Path bluetooth,
        boolean bluetoothLog) {

    private static final String VIEW = "--view=";
    private static final String RESTORE = "--restore=";
    private static final String RESTORE_SHA256 = "--restore-sha256=";
    private static final String RECORDINGS = "--recordings=";
    private static final String BLUETOOTH = "--bluetooth=";
    private static final String BLUETOOTH_LOG = "--bluetooth-log";

    /** Unknown arguments are ignored. */
    public static RestartArguments parse(List<String> arguments) {
        String view = null;
        Path restoreFile = null;
        String restoreSha256 = null;
        Path recordings = null;
        Path bluetooth = null;
        boolean bluetoothLog = false;
        for (String arg : arguments) {
            if (arg.startsWith(VIEW)) {
                view = arg.substring(VIEW.length());
            } else if (arg.startsWith(RESTORE)) {
                restoreFile = Path.of(arg.substring(RESTORE.length()));
            } else if (arg.startsWith(RESTORE_SHA256)) {
                restoreSha256 = arg.substring(RESTORE_SHA256.length());
            } else if (arg.startsWith(RECORDINGS)) {
                recordings = absolute(arg.substring(RECORDINGS.length()));
            } else if (arg.startsWith(BLUETOOTH)) {
                bluetooth = absolute(arg.substring(BLUETOOTH.length()));
            } else if (arg.equals(BLUETOOTH_LOG)) {
                bluetoothLog = true;
            }
        }
        return new RestartArguments(view, restoreFile, restoreSha256, recordings, bluetooth, bluetoothLog);
    }

    /** Null if invalid; a relative path would depend on the working directory of the elevated instance. */
    private static Path absolute(String folder) {
        try {
            Path path = Path.of(folder);
            if (path.isAbsolute()) {
                return path.normalize();
            }
        } catch (InvalidPathException e) {
            // logged below
        }
        Diagnostics.log("Folder in the arguments is invalid and ignored");
        return null;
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
        if (recordings != null) {
            arguments.add(RECORDINGS + recordings);
        }
        if (bluetooth != null) {
            arguments.add(BLUETOOTH + bluetooth);
        }
        if (bluetoothLog) {
            arguments.add(BLUETOOTH_LOG);
        }
        return arguments;
    }
}
