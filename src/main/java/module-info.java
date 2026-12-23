module io.github.dbuedenbender.radiotrail {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.web;
    requires java.prefs;
    requires java.xml;
    requires java.net.http;
    requires jdk.httpserver;
    requires com.sun.jna;
    requires com.sun.jna.platform;

    // Only JavaFX needs to instantiate the Application class; the module is not a library for others
    exports io.github.dbuedenbender.radiotrail to javafx.graphics;
    opens io.github.dbuedenbender.radiotrail.ui to javafx.fxml;
    opens io.github.dbuedenbender.radiotrail.ui.widgets to javafx.fxml;
    opens io.github.dbuedenbender.radiotrail.location to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.wifi to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.bluetooth to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.cellular to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.winrt to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.gnss to com.sun.jna;
    opens io.github.dbuedenbender.radiotrail.admin to com.sun.jna;
}
