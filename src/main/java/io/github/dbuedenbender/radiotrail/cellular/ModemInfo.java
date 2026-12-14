package io.github.dbuedenbender.radiotrail.cellular;

import java.util.StringJoiner;

/**
 * Cellular modem and SIM card. Optional values are null.
 *
 * @param deviceStatus     NetworkDeviceStatus: 0 not ready, 1 ready, 2 no SIM, 3 SIM defective …
 * @param radioOn          radio switched on (false = airplane mode or cellular off)
 * @param supportedClasses DataClasses bit mask of the supported radio technologies
 * @param simIccId         serial number of the SIM card, null without SIM
 * @param simProvider      provider name according to the SIM (SPN)
 */
public record ModemInfo(
        String manufacturer,
        String model,
        String firmware,
        String imei,
        int deviceStatus,
        Boolean radioOn,
        int supportedClasses,
        String simIccId,
        String simProvider) {

    public static final int STATUS_READY = 1;
    public static final int STATUS_NO_SIM = 2;

    /** Radio technologies from the DataClasses bit mask, e.g. "UMTS, HSPA, LTE, 5G SA"; null if none is known. */
    public static String dataClasses(int mask) {
        StringJoiner j = new StringJoiner(", ");
        if ((mask & 0x3) != 0) {
            j.add((mask & 0x2) != 0 ? "EDGE" : "GPRS");
        }
        if ((mask & 0x4) != 0) {
            j.add("UMTS");
        }
        if ((mask & 0x18) != 0) {
            j.add((mask & 0x18) == 0x18 ? "HSPA" : (mask & 0x8) != 0 ? "HSDPA" : "HSUPA");
        }
        if ((mask & 0x20) != 0) {
            j.add("LTE");
        }
        if ((mask & 0x40) != 0) {
            j.add("5G NSA");
        }
        if ((mask & 0x80) != 0) {
            j.add("5G SA");
        }
        if ((mask & 0x7F_0000) != 0) {
            j.add("CDMA");
        }
        return j.length() == 0 ? null : j.toString();
    }
}
