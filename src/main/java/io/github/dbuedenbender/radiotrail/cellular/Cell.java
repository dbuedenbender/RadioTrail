package io.github.dbuedenbender.radiotrail.cellular;

/**
 * A cell from the modem's cell list. Optional values are null.
 *
 * @param serving       serving cell (otherwise neighbor cell)
 * @param technology    GSM, UMTS, TD-SCDMA, LTE, 5G NR or CDMA
 * @param providerId    MCC and MNC, e.g. "26201"
 * @param cellId        cell identity (LTE: ECI, NR: NCI)
 * @param areaCode      TAC (LTE/NR) or LAC (GSM/UMTS)
 * @param physicalId    PCI (LTE/NR), scrambling code (UMTS), Cell Parameter ID (TD-SCDMA)
 * @param channel       channel number: ARFCN, UARFCN, EARFCN, NR-ARFCN
 * @param signalDbm     RSRP (LTE/NR), RSCP (UMTS/TD-SCDMA), RSSI (GSM), pilot strength (CDMA)
 * @param qualityDb     RSRQ (LTE/NR)
 * @param snrDb         SINR (NR), Ec/No (UMTS)
 * @param timingAdvance timing advance in the modem's unit (see {@link CellMath#timingAdvanceMeters})
 * @param latitude      CDMA only: position sent by the base station
 */
public record Cell(
        boolean serving,
        String technology,
        String providerId,
        Long cellId,
        Integer areaCode,
        Integer physicalId,
        Integer channel,
        Double signalDbm,
        Double qualityDb,
        Double snrDb,
        Integer timingAdvance,
        Double latitude,
        Double longitude) {

    public static final String GSM = "GSM";
    public static final String UMTS = "UMTS";
    public static final String TDSCDMA = "TD-SCDMA";
    public static final String LTE = "LTE";
    public static final String NR = "5G NR";
    public static final String CDMA = "CDMA";

    /** Key by which the cell is recognized again; null if it reports no identity. */
    public String key() {
        if (cellId == null) {
            return physicalId == null || channel == null ? null
                    : technology + "/" + channel + "/" + physicalId; // neighbor cells often report only PCI + channel
        }
        return technology + "/" + (providerId == null ? "" : providerId) + "/"
                + (areaCode == null ? "" : areaCode) + "/" + cellId;
    }

    /** Frequency band as text, e.g. "B20 (800 MHz)"; null if unknown. */
    public String band() {
        return CellMath.band(technology, channel);
    }

    /** Downlink frequency in MHz or NaN. */
    public double downlinkMHz() {
        return CellMath.downlinkMHz(technology, channel);
    }

    /** Distance to the base station from the timing advance in meters or NaN. */
    public double distanceMeters() {
        return CellMath.timingAdvanceMeters(technology, timingAdvance);
    }

    /** LTE: base station (eNodeB) ID and sector, e.g. "123456-1"; otherwise null. */
    public String site() {
        return LTE.equals(technology) && cellId != null ? (cellId >> 8) + "-" + (cellId & 0xFF) : null;
    }
}
