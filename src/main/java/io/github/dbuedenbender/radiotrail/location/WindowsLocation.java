package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/**
 * Positioning via Windows: WinRT delivers more data (source, DOP, altitude reference), the Win32 Location API serves as
 * fallback. When WinRT is active, the Win32 API additionally registers permanently (RegisterForReport); WinRT only
 * makes individual requests, and only the permanent registration keeps the GNSS module active in the location service.
 * All calls from the thread that created the source.
 */
public final class WindowsLocation implements LocationProvider {

    private final LocationProvider primary;
    private final LocationProvider keepAlive;

    public WindowsLocation() {
        LocationProvider winRt;
        try {
            winRt = new WinRtLocation();
        } catch (RuntimeException | LinkageError e) {
            winRt = null;
        }
        primary = winRt != null ? winRt : new WinLocation();
        keepAlive = winRt != null ? trackingSession() : null;
    }

    private static LocationProvider trackingSession() {
        try {
            return new WinLocation();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    @Override
    public Fix read() throws InterruptedException {
        return primary.read();
    }

    @Override
    public Text statusText() {
        return primary.statusText();
    }

    @Override
    public boolean hasError() {
        return primary.hasError();
    }

    @Override
    public String name() {
        return primary.name();
    }

    @Override
    public void close() {
        try {
            if (keepAlive != null) {
                keepAlive.close();
            }
        } finally {
            primary.close();
        }
    }
}
