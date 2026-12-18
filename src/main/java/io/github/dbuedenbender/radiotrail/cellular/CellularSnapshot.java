package io.github.dbuedenbender.radiotrail.cellular;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.List;

/**
 * Result of a cellular pass. {@code error} is null if the modem was reachable.
 *
 * @param cellsReported the modem delivered a cell list (even if it is empty)
 */
public record CellularSnapshot(Instant time, ModemInfo modem, NetworkInfo network, List<Cell> cells,
        boolean cellsReported, Text error) {

    public CellularSnapshot {
        cells = List.copyOf(cells);
    }

    static CellularSnapshot error(Text message) {
        return new CellularSnapshot(Instant.now(), null, null, List.of(), false, message);
    }

    /** First serving cell or null. */
    public Cell servingCell() {
        return cells.stream().filter(Cell::serving).findFirst().orElse(null);
    }
}
