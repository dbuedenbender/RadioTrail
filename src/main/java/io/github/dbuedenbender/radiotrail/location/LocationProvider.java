package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** Common interface for the Windows location APIs. Always call from the same thread. */
public interface LocationProvider extends AutoCloseable {

    /** @return current position or null while none is available */
    Fix read() throws InterruptedException;

    /** Plain-text reason why no position is currently available. */
    Text statusText();

    /** true if the state requires intervention (e.g. access denied). */
    boolean hasError();

    String name();

    @Override
    void close();
}
