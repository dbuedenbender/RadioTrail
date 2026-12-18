package io.github.dbuedenbender.radiotrail.winrt;

/** Try-with-resources scope for WinRT initialization; uninitializes only when this call initialized the apartment. */
public final class WinRtScope implements AutoCloseable {

    private final boolean uninitialize;

    private WinRtScope(boolean uninitialize) {
        this.uninitialize = uninitialize;
    }

    public static WinRtScope open() {
        return new WinRtScope(WinRt.initialize());
    }

    @Override
    public void close() {
        if (uninitialize) {
            WinRt.uninitialize();
        }
    }
}
