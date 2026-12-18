package io.github.dbuedenbender.radiotrail.cellular;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.winrt.WinRt;
import io.github.dbuedenbender.radiotrail.winrt.ComPtr;

import com.sun.jna.platform.win32.Guid.IID;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Reads modem, SIM, network registration and cell list via Windows.Networking.NetworkOperators (WinRT) using JNA.
 * vtable slots according to Windows.Networking.winmd. All calls on the thread that created the object.
 */
public final class CellularScanner implements CellSource {

    private static final String CLASS_MODEM = "Windows.Networking.NetworkOperators.MobileBroadbandModem";
    private static final IID IID_IModemStatics = new IID("{F99ED637-D6F1-4A78-8CBC-6421A65063C8}");
    private static final IID IID_IDeviceInformation3 = new IID("{E08BB4BD-5D30-4B5A-92CC-D54DF881D49E}");
    private static final IID IID_INetwork3 = new IID("{33670A8A-C7EF-444C-AB6C-DF7EF7A390FE}");
    private static final IID IID_ICellsInfo2 = new IID("{66205912-B89F-4E12-BBB6-D5CF09A820CA}");

    private static final int STATICS_GET_DEFAULT = 8;
    private static final int MODEM_DEVICE_INFORMATION = 7;
    private static final int MODEM_CURRENT_NETWORK = 15;
    private static final int INFO_DEVICE_STATUS = 6;
    private static final int INFO_MANUFACTURER = 7;
    private static final int INFO_MODEL = 8;
    private static final int INFO_FIRMWARE = 9;
    private static final int INFO_DATA_CLASSES = 11;
    private static final int INFO_EQUIPMENT_ID = 13;
    private static final int INFO_SIM_ICCID = 16;
    private static final int INFO_RADIO_STATE = 19;
    private static final int INFO3_SIM_SPN = 6;
    private static final int NETWORK_REGISTRATION_STATE = 7;
    private static final int NETWORK_REGISTRATION_ERROR = 8;
    private static final int NETWORK_APN = 11;
    private static final int NETWORK_DATA_CLASS = 12;
    private static final int NETWORK_PROVIDER_ID = 13;
    private static final int NETWORK_PROVIDER_NAME = 14;
    private static final int NETWORK3_CELLS_INFO_ASYNC = 6;
    private static final int CELLS_NEIGHBOR_CDMA = 6;
    private static final int CELLS_NEIGHBOR_GSM = 7;
    private static final int CELLS_NEIGHBOR_LTE = 8;
    private static final int CELLS_NEIGHBOR_TDSCDMA = 9;
    private static final int CELLS_NEIGHBOR_UMTS = 10;
    private static final int CELLS_SERVING_CDMA = 11;
    private static final int CELLS_SERVING_GSM = 12;
    private static final int CELLS_SERVING_LTE = 13;
    private static final int CELLS_SERVING_TDSCDMA = 14;
    private static final int CELLS_SERVING_UMTS = 15;
    private static final int CELLS2_NEIGHBOR_NR = 6;
    private static final int CELLS2_SERVING_NR = 7;

    /** Without a network, GetCellsInfoAsync often doesn't answer at all; then only ask occasionally. */
    private static final long CELLS_TIMEOUT_MS = 8_000;
    private static final int CELLS_BACKOFF_CYCLES = 6;

    private final boolean uninitialize;
    private final ComPtr statics;
    private int skipCells;

    public CellularScanner() {
        uninitialize = WinRt.initialize();
        statics = WinRt.factory(CLASS_MODEM, IID_IModemStatics);
        if (statics == null) {
            if (uninitialize) {
                WinRt.uninitialize();
            }
            throw new IllegalStateException("MobileBroadbandModem statics not available");
        }
    }

    @Override
    public CellularSnapshot scan() throws InterruptedException {
        ComPtr modem = WinRt.object(statics, STATICS_GET_DEFAULT);
        if (modem == null) {
            return CellularSnapshot.error(Text.of("cell.err.noModem"));
        }
        try {
            ModemInfo info = readModem(modem);
            ComPtr network = WinRt.object(modem, MODEM_CURRENT_NETWORK);
            if (network == null) {
                return new CellularSnapshot(Instant.now(), info, null, List.of(), false, null);
            }
            try {
                NetworkInfo net = readNetwork(network);
                List<Cell> cells = new ArrayList<>();
                boolean reported = false;
                if (skipCells > 0) {
                    skipCells--;
                } else {
                    reported = readCells(network, cells);
                    if (!reported) {
                        skipCells = CELLS_BACKOFF_CYCLES;
                    }
                }
                return new CellularSnapshot(Instant.now(), info, net, List.copyOf(cells), reported, null);
            } finally {
                network.Release();
            }
        } finally {
            modem.Release();
        }
    }

    /** Query the cell list again right away on the next pass. */
    @Override
    public void resetBackoff() {
        skipCells = 0;
    }

    private static ModemInfo readModem(ComPtr modem) {
        ComPtr info = WinRt.object(modem, MODEM_DEVICE_INFORMATION);
        if (info == null) {
            return null;
        }
        try {
            String spn = null;
            ComPtr info3 = WinRt.query(info, IID_IDeviceInformation3);
            if (info3 != null) {
                spn = blankToNull(WinRt.string(info3, INFO3_SIM_SPN));
                info3.Release();
            }
            Integer radio = WinRt.int32(info, INFO_RADIO_STATE);
            Integer status = WinRt.int32(info, INFO_DEVICE_STATUS);
            Integer classes = WinRt.int32(info, INFO_DATA_CLASSES);
            return new ModemInfo(
                    blankToNull(WinRt.string(info, INFO_MANUFACTURER)),
                    blankToNull(WinRt.string(info, INFO_MODEL)),
                    firmware(WinRt.string(info, INFO_FIRMWARE)),
                    blankToNull(WinRt.string(info, INFO_EQUIPMENT_ID)),
                    status == null ? -1 : status,
                    radio == null ? null : radio == 1,
                    classes == null ? 0 : classes,
                    blankToNull(WinRt.string(info, INFO_SIM_ICCID)),
                    spn);
        } finally {
            info.Release();
        }
    }

    private static NetworkInfo readNetwork(ComPtr network) {
        Integer state = WinRt.int32(network, NETWORK_REGISTRATION_STATE);
        Integer dataClass = WinRt.int32(network, NETWORK_DATA_CLASS);
        Integer error = WinRt.int32(network, NETWORK_REGISTRATION_ERROR);
        return new NetworkInfo(state == null ? 0 : state,
                blankToNull(WinRt.string(network, NETWORK_PROVIDER_ID)),
                blankToNull(WinRt.string(network, NETWORK_PROVIDER_NAME)),
                dataClass == null ? 0 : dataClass,
                blankToNull(WinRt.string(network, NETWORK_APN)),
                error == null ? 0 : error);
    }

    /** @return true if the modem delivered a cell list */
    private static boolean readCells(ComPtr network, List<Cell> cells) throws InterruptedException {
        ComPtr network3 = WinRt.query(network, IID_INetwork3);
        if (network3 == null) {
            return false;
        }
        try {
            ComPtr info = WinRt.await(network3, NETWORK3_CELLS_INFO_ASYNC, CELLS_TIMEOUT_MS);
            if (info == null) {
                return false;
            }
            try {
                add(cells, info, CELLS_SERVING_LTE, c -> lte(c, true));
                add(cells, info, CELLS_SERVING_UMTS, c -> umts(c, true));
                add(cells, info, CELLS_SERVING_GSM, c -> gsm(c, true));
                add(cells, info, CELLS_SERVING_TDSCDMA, c -> tdscdma(c, true));
                add(cells, info, CELLS_SERVING_CDMA, c -> cdma(c, true));
                add(cells, info, CELLS_NEIGHBOR_LTE, c -> lte(c, false));
                add(cells, info, CELLS_NEIGHBOR_UMTS, c -> umts(c, false));
                add(cells, info, CELLS_NEIGHBOR_GSM, c -> gsm(c, false));
                add(cells, info, CELLS_NEIGHBOR_TDSCDMA, c -> tdscdma(c, false));
                add(cells, info, CELLS_NEIGHBOR_CDMA, c -> cdma(c, false));
                ComPtr info2 = WinRt.query(info, IID_ICellsInfo2);
                if (info2 != null) {
                    // 5G first: with NSA the LTE cell is the anchor, the NR cell delivers the data
                    List<Cell> nr = new ArrayList<>();
                    add(nr, info2, CELLS2_SERVING_NR, c -> nr(c, true));
                    add(nr, info2, CELLS2_NEIGHBOR_NR, c -> nr(c, false));
                    cells.addAll(0, nr);
                    info2.Release();
                }
                return true;
            } finally {
                info.Release();
            }
        } finally {
            network3.Release();
        }
    }

    private static void add(List<Cell> cells, ComPtr owner, int slot, Function<ComPtr, Cell> reader) {
        WinRt.forEach(owner, slot, c -> cells.add(CellMath.plausible(reader.apply(c))));
    }

    // Slots per cell type according to the IMobileBroadbandCell* interfaces

    private static Cell lte(ComPtr c, boolean serving) {
        Integer id = WinRt.refInt(c, 6);
        return new Cell(serving, Cell.LTE, provider(c, 9), id == null ? null : (long) id, WinRt.refInt(c, 13),
                WinRt.refInt(c, 8), WinRt.refInt(c, 7), WinRt.refDouble(c, 10), WinRt.refDouble(c, 11), null,
                WinRt.refInt(c, 12), null, null);
    }

    private static Cell nr(ComPtr c, boolean serving) {
        return new Cell(serving, Cell.NR, provider(c, 9), WinRt.refLong(c, 6), WinRt.refInt(c, 13),
                WinRt.refInt(c, 8), WinRt.refInt(c, 7), WinRt.refDouble(c, 10), WinRt.refDouble(c, 11),
                WinRt.refDouble(c, 14), WinRt.refInt(c, 12), null, null);
    }

    private static Cell umts(ComPtr c, boolean serving) {
        Integer id = WinRt.refInt(c, 6);
        return new Cell(serving, Cell.UMTS, provider(c, 11), id == null ? null : (long) id, WinRt.refInt(c, 8),
                WinRt.refInt(c, 10), WinRt.refInt(c, 7), WinRt.refDouble(c, 12), null, WinRt.refDouble(c, 13),
                null, null, null);
    }

    private static Cell gsm(ComPtr c, boolean serving) {
        Integer id = WinRt.refInt(c, 7);
        return new Cell(serving, Cell.GSM, provider(c, 10), id == null ? null : (long) id, WinRt.refInt(c, 9),
                WinRt.refInt(c, 6), WinRt.refInt(c, 8), WinRt.refDouble(c, 11), null, null, WinRt.refInt(c, 12),
                null, null);
    }

    private static Cell tdscdma(ComPtr c, boolean serving) {
        Integer id = WinRt.refInt(c, 6);
        return new Cell(serving, Cell.TDSCDMA, provider(c, 11), id == null ? null : (long) id, WinRt.refInt(c, 9),
                WinRt.refInt(c, 7), WinRt.refInt(c, 8), WinRt.refDouble(c, 12), null, null, WinRt.refInt(c, 13),
                null, null);
    }

    private static Cell cdma(ComPtr c, boolean serving) {
        Integer id = WinRt.refInt(c, 6);
        Integer system = WinRt.refInt(c, 13);
        return new Cell(serving, Cell.CDMA, system == null ? null : system.toString(), id == null ? null : (long) id,
                WinRt.refInt(c, 11), WinRt.refInt(c, 7), null, WinRt.refDouble(c, 12), null, null, null,
                WinRt.refDouble(c, 8), WinRt.refDouble(c, 9));
    }

    private static String provider(ComPtr c, int slot) {
        return blankToNull(WinRt.string(c, slot));
    }

    /** The firmware reports several lines (version and configuration); combine them for display. */
    private static String firmware(String raw) {
        String s = blankToNull(raw);
        return s == null ? null : String.join(" · ", s.strip().split("\\s*[\\r\\n]+\\s*"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    @Override
    public void close() {
        statics.Release();
        if (uninitialize) {
            WinRt.uninitialize();
        }
    }
}
