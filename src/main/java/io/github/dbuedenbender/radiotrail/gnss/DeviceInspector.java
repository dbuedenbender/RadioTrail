package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.location.WinTime;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.ptr.IntByReference;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads device properties via the SetupAPI (setupapi.dll) using JNA, as also shown by
 * Device Manager. Property keys from devpkey.h.
 */
public final class DeviceInspector {

    public interface SetupApi extends Library {
        SetupApi INSTANCE = Native.load("setupapi", SetupApi.class);

        Pointer SetupDiGetClassDevsW(Pointer classGuid, WString enumerator, Pointer hwndParent, int flags);

        boolean SetupDiEnumDeviceInfo(Pointer deviceInfoSet, int memberIndex, Pointer deviceInfoData);

        boolean SetupDiGetDevicePropertyW(Pointer deviceInfoSet, Pointer deviceInfoData, Pointer propertyKey,
                IntByReference propertyType, Pointer propertyBuffer, int propertyBufferSize,
                IntByReference requiredSize, int flags);

        boolean SetupDiDestroyDeviceInfoList(Pointer deviceInfoSet);
    }

    private static final int DIGCF_PRESENT = 0x2;
    private static final int DIGCF_ALLCLASSES = 0x4;
    /** SP_DEVINFO_DATA: cbSize, ClassGuid, DevInst, ULONG_PTR Reserved. */
    private static final int SP_DEVINFO_DATA_SIZE = 4 + 16 + 4 + Native.POINTER_SIZE;

    private static final int TYPE_UINT32 = 0x7;
    private static final int TYPE_FILETIME = 0x10;
    private static final int TYPE_BOOLEAN = 0x11;
    private static final int TYPE_STRING = 0x12;
    private static final int TYPE_STRING_LIST = 0x2012;

    private static final String DEVICE = "{A45C254E-DF1C-4EFD-8020-67D146A850E0}";
    private static final String DRIVER = "{A8B865DD-2E3D-4094-AD97-E593A70C75D6}";
    private static final String NODE = "{4340A6C5-93FA-4706-972C-7B648008A5A7}";
    private static final String BUS = "{540B947E-8B40-45BC-A8A2-6A0B894CBDA2}";
    private static final String INSTALL = "{83DA6326-97A6-4088-9453-A1923F573B29}";

    private static final PropertyKey DEVICE_DESC = new PropertyKey(DEVICE, 2);
    private static final PropertyKey HARDWARE_IDS = new PropertyKey(DEVICE, 3);
    private static final PropertyKey CLASS = new PropertyKey(DEVICE, 9);
    private static final PropertyKey MANUFACTURER = new PropertyKey(DEVICE, 13);
    private static final PropertyKey FRIENDLY_NAME = new PropertyKey(DEVICE, 14);
    private static final PropertyKey LOCATION_INFO = new PropertyKey(DEVICE, 15);
    private static final PropertyKey ENUMERATOR = new PropertyKey(DEVICE, 24);
    private static final PropertyKey LOCATION_PATHS = new PropertyKey(DEVICE, 37);
    private static final PropertyKey INSTANCE_ID = new PropertyKey("{78C34FC8-104A-4ACA-9EA4-524D52996E57}", 256);
    private static final PropertyKey NODE_STATUS = new PropertyKey(NODE, 2);
    private static final PropertyKey PROBLEM_CODE = new PropertyKey(NODE, 3);
    private static final PropertyKey PARENT = new PropertyKey(NODE, 8);
    private static final PropertyKey BUS_DESC = new PropertyKey(BUS, 4);
    private static final PropertyKey DRIVER_DATE = new PropertyKey(DRIVER, 2);
    private static final PropertyKey DRIVER_VERSION = new PropertyKey(DRIVER, 3);
    private static final PropertyKey DRIVER_DESC = new PropertyKey(DRIVER, 4);
    private static final PropertyKey DRIVER_INF = new PropertyKey(DRIVER, 5);
    private static final PropertyKey DRIVER_PROVIDER = new PropertyKey(DRIVER, 9);
    private static final PropertyKey FIRST_INSTALL = new PropertyKey(INSTALL, 101);
    private static final PropertyKey LAST_ARRIVAL = new PropertyKey(INSTALL, 102);

    private static final int DN_STARTED = 0x8;

    private static final Pattern GNSS = Pattern.compile("(?i)gnss|gps|geolocation|nmea|location sensor|standortsensor");
    private static final Pattern MODEM = Pattern.compile("(?i)mobile broadband|mobilbreitband|wwan|\\b5g\\b|\\blte\\b");
    private static final Pattern VENDOR_ID = Pattern.compile("(?i)(?:VEN|VID)_([0-9A-F]{4})");
    private static final Map<String, String> VENDORS = Map.of(
            "14C3", "MediaTek", "17CB", "Qualcomm", "8086", "Intel", "105B", "Foxconn",
            "1EAC", "Quectel", "2CB7", "Fibocom", "1199", "Sierra Wireless", "1546", "u-blox");

    /** DEVPROPKEY: GUID + property ID, as native memory. */
    private record PropertyKey(String fmtid, int pid) {
        Memory memory() {
            Memory m = new Memory(20);
            m.write(0, nativeBytes(new GUID(fmtid)), 0, 16);
            m.setInt(16, pid);
            return m;
        }
    }

    /**
     * Search result including diagnostics.
     *
     * @param scanned     number of devices scanned
     * @param lastError   Win32 error code with which the enumeration ended (259 = no more items)
     * @param sensorNames names of all devices of class "Sensor" (for troubleshooting)
     */
    public record Result(List<DeviceInfo> devices, int scanned, int lastError, List<String> sensorNames) {
        public Result {
            devices = List.copyOf(devices);
            sensorNames = List.copyOf(sensorNames);
        }
    }

    private DeviceInspector() {
    }

    /**
     * GUID in Windows memory layout (Data1-3 little-endian).
     * Caution: {@code GUID.toByteArray()} returns the text order and is not suitable for this.
     */
    static byte[] nativeBytes(GUID guid) {
        guid.write();
        return guid.getPointer().getByteArray(0, 16);
    }

    /** Searches all present devices for GNSS modules and cellular modems. */
    public static Result findGnssDevices() {
        Pointer set = SetupApi.INSTANCE.SetupDiGetClassDevsW(null, null, null, DIGCF_PRESENT | DIGCF_ALLCLASSES);
        if (set == null || Pointer.nativeValue(set) == -1) {
            throw new IllegalStateException("SetupDiGetClassDevs: " + Native.getLastError());
        }
        try {
            List<DeviceInfo> result = new ArrayList<>();
            List<String> sensors = new ArrayList<>();
            Memory data = new Memory(SP_DEVINFO_DATA_SIZE);
            int scanned = 0;
            int lastError = 0;
            for (int i = 0; ; i++) {
                data.clear();
                data.setInt(0, SP_DEVINFO_DATA_SIZE);
                if (!SetupApi.INSTANCE.SetupDiEnumDeviceInfo(set, i, data)) {
                    lastError = Native.getLastError();
                    break;
                }
                scanned++;
                String name = string(set, data, FRIENDLY_NAME);
                if (name == null) {
                    name = string(set, data, DEVICE_DESC);
                }
                if (name == null) {
                    continue;
                }
                String deviceClass = string(set, data, CLASS);
                if ("Sensor".equalsIgnoreCase(deviceClass)) {
                    sensors.add(name);
                }
                boolean gnss;
                if (GNSS.matcher(name).find()) {
                    gnss = true;
                } else if (MODEM.matcher(name).find() && ("Net".equalsIgnoreCase(deviceClass)
                        || "Modem".equalsIgnoreCase(deviceClass) || "MobileBroadband".equalsIgnoreCase(deviceClass))) {
                    gnss = false;
                } else {
                    continue;
                }
                result.add(new DeviceInfo(name, gnss, describe(set, data, deviceClass)));
            }
            result.sort(Comparator.comparing(d -> d.gnss() ? 0 : 1));
            return new Result(result, scanned, lastError, sensors);
        } finally {
            SetupApi.INSTANCE.SetupDiDestroyDeviceInfoList(set);
        }
    }

    private static Map<String, Text> describe(Pointer set, Pointer data, String deviceClass) {
        Map<String, Text> p = new LinkedHashMap<>(); // key = translation key
        put(p, "dev.prop.status", status(set, data));
        put(p, "dev.prop.manufacturer", string(set, data, MANUFACTURER));
        List<String> hardwareIds = strings(set, data, HARDWARE_IDS);
        if (!hardwareIds.isEmpty()) {
            put(p, "dev.prop.chipVendor", chipVendor(hardwareIds.get(0)));
        }
        put(p, "dev.prop.busDesc", string(set, data, BUS_DESC));
        put(p, "dev.prop.class", deviceClass);
        put(p, "dev.prop.driver", string(set, data, DRIVER_DESC));
        put(p, "dev.prop.driverProvider", string(set, data, DRIVER_PROVIDER));
        put(p, "dev.prop.driverVersion", string(set, data, DRIVER_VERSION));
        Instant driverDate = filetime(set, data, DRIVER_DATE);
        put(p, "dev.prop.driverDate", driverDate == null ? null : Text.date(driverDate, "fmt.date", ZoneId.of("UTC")));
        put(p, "dev.prop.inf", string(set, data, DRIVER_INF));
        put(p, "dev.prop.enumerator", string(set, data, ENUMERATOR));
        put(p, "dev.prop.location", string(set, data, LOCATION_INFO));
        List<String> paths = strings(set, data, LOCATION_PATHS);
        put(p, "dev.prop.path", paths.isEmpty() ? null : paths.get(0));
        put(p, "dev.prop.instanceId", string(set, data, INSTANCE_ID));
        put(p, "dev.prop.parent", string(set, data, PARENT));
        put(p, "dev.prop.hardwareIds", hardwareIds.isEmpty() ? null : String.join("\n", hardwareIds));
        Instant firstInstall = filetime(set, data, FIRST_INSTALL);
        put(p, "dev.prop.firstInstall", firstInstall == null ? null : Text.date(firstInstall, "fmt.dateTimeShort", ZoneId.systemDefault()));
        Instant lastArrival = filetime(set, data, LAST_ARRIVAL);
        put(p, "dev.prop.lastArrival", lastArrival == null ? null : Text.date(lastArrival, "fmt.dateTimeShort", ZoneId.systemDefault()));
        return p;
    }

    /** Chip vendor from VEN_xxxx or VID_xxxx of the hardware ID, e.g. "MediaTek (14C3)"; null if no match. */
    static Text chipVendor(String hardwareId) {
        Matcher m = VENDOR_ID.matcher(hardwareId);
        if (!m.find()) {
            return null;
        }
        String id = m.group(1).toUpperCase();
        String vendor = VENDORS.get(id);
        return Text.join(" ", vendor != null ? Text.literal(vendor) : Text.of("common.unknown"),
                Text.literal("(" + id + ")"));
    }

    private static void put(Map<String, Text> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, Text.literal(value));
        }
    }

    private static void put(Map<String, Text> map, String key, Text value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static Text status(Pointer set, Pointer data) {
        Integer problem = uint32(set, data, PROBLEM_CODE);
        Integer node = uint32(set, data, NODE_STATUS);
        if (problem != null && problem != 0) {
            return Text.of("dev.status.problem", Integer.toString(problem),
                    Text.keyOr("dev.problem." + problem, "dev.problem.other"));
        }
        if (node != null) {
            return Text.of((node & DN_STARTED) != 0 ? "dev.status.started" : "dev.status.notStarted");
        }
        return null;
    }

    private static Memory property(Pointer set, Pointer data, PropertyKey key, IntByReference type) {
        Memory k = key.memory();
        IntByReference required = new IntByReference();
        SetupApi.INSTANCE.SetupDiGetDevicePropertyW(set, data, k, type, null, 0, required, 0);
        int size = required.getValue();
        if (size <= 0) {
            return null;
        }
        Memory buffer = new Memory(size);
        return SetupApi.INSTANCE.SetupDiGetDevicePropertyW(set, data, k, type, buffer, size, required, 0) ? buffer : null;
    }

    private static String string(Pointer set, Pointer data, PropertyKey key) {
        IntByReference type = new IntByReference();
        Memory m = property(set, data, key, type);
        return m != null && type.getValue() == TYPE_STRING ? m.getWideString(0) : null;
    }

    private static List<String> strings(Pointer set, Pointer data, PropertyKey key) {
        IntByReference type = new IntByReference();
        Memory m = property(set, data, key, type);
        List<String> result = new ArrayList<>();
        if (m == null || type.getValue() != TYPE_STRING_LIST) {
            return result;
        }
        long offset = 0;
        while (offset + 2 <= m.size()) {
            String s = m.getWideString(offset);
            if (s.isEmpty()) {
                break;
            }
            result.add(s);
            offset += (s.length() + 1) * 2L;
        }
        return result;
    }

    private static Integer uint32(Pointer set, Pointer data, PropertyKey key) {
        IntByReference type = new IntByReference();
        Memory m = property(set, data, key, type);
        return m != null && type.getValue() == TYPE_UINT32 ? m.getInt(0) : null;
    }

    private static Instant filetime(Pointer set, Pointer data, PropertyKey key) {
        IntByReference type = new IntByReference();
        Memory m = property(set, data, key, type);
        if (m == null || type.getValue() != TYPE_FILETIME) {
            return null;
        }
        return WinTime.fromFileTime(m.getLong(0));
    }
}
