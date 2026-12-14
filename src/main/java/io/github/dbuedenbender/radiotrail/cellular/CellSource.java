package io.github.dbuedenbender.radiotrail.cellular;

/** Source for modem, network and cell data. The Windows implementation is {@link CellularScanner}. */
public interface CellSource extends AutoCloseable {

    CellularSnapshot scan() throws InterruptedException;

    /** Query the cell list again right away on the next pass, even if it is currently paused. */
    void resetBackoff();

    @Override
    void close();
}
