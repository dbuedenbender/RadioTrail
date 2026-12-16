package io.github.dbuedenbender.radiotrail.admin;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin rights: checks whether the app runs elevated and, if needed, restarts it via "Run as administrator"
 * (ShellExecute with verb "runas"). Windows shows the User Account Control prompt for this.
 */
public final class Elevation {

    public interface Shell32 extends StdCallLibrary {
        Shell32 INSTANCE = Native.load("shell32", Shell32.class);

        boolean IsUserAnAdmin();

        Pointer ShellExecuteW(Pointer hwnd, WString verb, WString file, WString parameters, WString directory, int show);
    }

    private static final int SW_SHOWNORMAL = 1;
    /** ShellExecute reports success with a value greater than 32. */
    private static final long SHELL_EXECUTE_OK = 32;
    private static final String MAIN_MODULE = "io.github.dbuedenbender.radiotrail";
    private static final String MAIN_CLASS = "io.github.dbuedenbender.radiotrail.App";

    private Elevation() {
    }

    public static boolean isElevated() {
        try {
            return Shell32.INSTANCE.IsUserAnAdmin();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /**
     * Restarts the app with admin rights. Returns immediately; the running instance must then exit by itself.
     *
     * @param appArguments arguments for the new instance (e.g. --view=satellites)
     * @return true if Windows accepted the launch (prompt confirmed); false on cancellation or error
     */
    public static boolean relaunchElevated(List<String> appArguments) {
        List<String> command = relaunchCommand(appArguments);
        String file = command.getFirst();
        String parameters = joinArguments(command.subList(1, command.size()));
        Pointer result = Shell32.INSTANCE.ShellExecuteW(null, new WString("runas"), new WString(file),
                new WString(parameters), new WString(System.getProperty("user.dir")), SW_SHOWNORMAL);
        return Pointer.nativeValue(result) > SHELL_EXECUTE_OK;
    }

    /**
     * Command for the restart: in the installed package the app's own EXE (jpackage sets "jpackage.app-path"),
     * during development javaw with the module path and main module of the running JVM.
     */
    static List<String> relaunchCommand(List<String> appArguments) {
        List<String> command = new ArrayList<>();
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            command.add(appPath);
        } else {
            command.add(Path.of(System.getProperty("java.home"), "bin", "javaw.exe").toString());
            command.add("--enable-native-access=javafx.graphics,javafx.web,com.sun.jna");
            command.add("--sun-misc-unsafe-memory-access=allow");
            String modulePath = System.getProperty("jdk.module.path");
            if (modulePath != null && !modulePath.isBlank()) {
                command.add("--module-path");
                command.add(modulePath);
                command.add("--module");
                command.add(MAIN_MODULE + "/" + MAIN_CLASS);
            } else {
                command.add("-cp");
                command.add(System.getProperty("java.class.path"));
                command.add(MAIN_CLASS);
            }
        }
        command.addAll(appArguments);
        return command;
    }

    /** Windows command line: arguments containing spaces or quotes are enclosed in quotes. */
    static String joinArguments(List<String> arguments) {
        StringBuilder sb = new StringBuilder();
        for (String a : arguments) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            if (!a.isEmpty() && a.chars().noneMatch(c -> c == ' ' || c == '\t' || c == '"')) {
                sb.append(a);
                continue;
            }
            sb.append('"');
            int backslashes = 0;
            for (char c : a.toCharArray()) {
                if (c == '\\') {
                    backslashes++;
                } else if (c == '"') {
                    sb.repeat("\\", 2 * backslashes + 1).append('"');
                    backslashes = 0;
                } else {
                    sb.repeat("\\", backslashes).append(c);
                    backslashes = 0;
                }
            }
            sb.repeat("\\", 2 * backslashes).append('"');
        }
        return sb.toString();
    }
}
