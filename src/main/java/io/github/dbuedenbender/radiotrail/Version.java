package io.github.dbuedenbender.radiotrail;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Application version from the build. Maven fills {@code version.properties} from the project
 * version, so the label in the UI never drifts from {@code pom.xml}.
 */
public final class Version {

    /** Shown when the resource is missing, e.g. when running from an IDE without a Maven build. */
    private static final String FALLBACK = "dev";

    private static final String VERSION = load();

    private Version() {
    }

    /** Plain version, e.g. {@code 0.1.0}. */
    public static String text() {
        return VERSION;
    }

    /** Compact label for the UI, e.g. {@code v0.1.0}. */
    public static String label() {
        return FALLBACK.equals(VERSION) ? FALLBACK : "v" + VERSION;
    }

    private static String load() {
        try (InputStream in = Version.class.getResourceAsStream("version.properties")) {
            if (in == null) {
                return FALLBACK;
            }
            Properties properties = new Properties();
            properties.load(in);
            String version = properties.getProperty("version", "").trim();
            return version.isEmpty() ? FALLBACK : version;
        } catch (IOException e) {
            return FALLBACK;
        }
    }
}
