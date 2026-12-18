package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.winrt.ComPtr;
import io.github.dbuedenbender.radiotrail.winrt.WinRt;

import com.sun.jna.Memory;
import com.sun.jna.platform.win32.Guid.IID;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Connects to a BLE device via GATT and reads public standard characteristics
 * (Device Information 0x180A, Battery 0x180F) as well as the list of services.
 * Windows.Devices.Bluetooth.BluetoothLEDevice (WinRT) using JNA; vtable slots according to Windows.Devices.winmd.
 * Every call to {@link #read} runs entirely on the calling thread.
 */
public final class GattReader {

    /**
     * @param name     name according to Windows, null if unknown
     * @param values   values read (label → value)
     * @param services GATT services found
     * @param error    error text, null if the connection worked
     */
    public record GattInfo(String name, Map<Text, Text> values, List<String> services, Text error) {
        public GattInfo {
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
            services = List.copyOf(services);
        }
    }

    private static final String CLASS_DEVICE = "Windows.Devices.Bluetooth.BluetoothLEDevice";
    private static final IID IID_IDeviceStatics2 = new IID("{5F12C06B-3BAC-43E8-AD16-563271BD41C2}");
    private static final IID IID_IDevice3 = new IID("{AEE9E493-44AC-40DC-AF33-B2C13C01CA46}");
    private static final IID IID_IService3 = new IID("{B293A950-0C53-437C-A9B3-5C3210C6E569}");

    // IInspectable occupies vtable slots 0-5
    private static final int STATICS2_FROM_ADDRESS_ASYNC = 12;
    private static final int DEVICE_NAME = 7;
    private static final int DEVICE3_SERVICES_ASYNC_MODE = 9;
    private static final int DEVICE3_SERVICES_FOR_UUID_ASYNC_MODE = 11;
    private static final int SERVICES_RESULT_STATUS = 6;
    private static final int SERVICES_RESULT_SERVICES = 8;
    private static final int SERVICE_UUID = 9;
    private static final int SERVICE3_CHARACTERISTICS_FOR_UUID_ASYNC_MODE = 14;
    private static final int CHARS_RESULT_STATUS = 6;
    private static final int CHARS_RESULT_CHARACTERISTICS = 8;
    private static final int CHARACTERISTIC_READ_ASYNC_MODE = 15;
    private static final int READ_RESULT_STATUS = 6;
    private static final int READ_RESULT_VALUE = 7;

    private static final int ADDRESS_PUBLIC = 0;
    private static final int ADDRESS_RANDOM = 1;
    private static final int CACHE_CACHED = 0;
    private static final int CACHE_UNCACHED = 1;
    private static final int STATUS_SUCCESS = 0;
    private static final long TIMEOUT_MS = 15_000;

    private static final int SERVICE_DEVICE_INFORMATION = 0x180A;
    private static final int SERVICE_BATTERY = 0x180F;
    /** Characteristic → label (key); in display order. */
    private static final Map<Integer, String> DEVICE_INFORMATION = new LinkedHashMap<>();

    static {
        DEVICE_INFORMATION.put(0x2A29, "gatt.manufacturer");
        DEVICE_INFORMATION.put(0x2A24, "gatt.model");
        DEVICE_INFORMATION.put(0x2A25, "gatt.serial");
        DEVICE_INFORMATION.put(0x2A27, "gatt.hardware");
        DEVICE_INFORMATION.put(0x2A26, "gatt.firmware");
        DEVICE_INFORMATION.put(0x2A28, "gatt.software");
        DEVICE_INFORMATION.put(0x2A50, "gatt.pnp");
    }

    private GattReader() {
    }

    public static GattInfo read(long address, boolean random) throws InterruptedException {
        boolean uninitialize;
        try {
            uninitialize = WinRt.initialize();
        } catch (IllegalStateException e) {
            return failed(Text.of("ble.err.call", "RoInitialize", String.valueOf(e.getMessage())));
        }
        try {
            ComPtr statics = WinRt.factory(CLASS_DEVICE, IID_IDeviceStatics2);
            if (statics == null) {
                return failed(Text.of("gatt.err.unavailable"));
            }
            ComPtr device;
            try {
                device = WinRt.await(statics, STATICS2_FROM_ADDRESS_ASYNC, TIMEOUT_MS, address,
                        random ? ADDRESS_RANDOM : ADDRESS_PUBLIC);
            } finally {
                statics.Release();
            }
            if (device == null) {
                return failed(Text.of("gatt.err.notFound"));
            }
            try {
                return readDevice(device);
            } finally {
                WinRt.close(device);
                device.Release();
            }
        } finally {
            if (uninitialize) {
                WinRt.uninitialize();
            }
        }
    }

    private static GattInfo readDevice(ComPtr device) throws InterruptedException {
        String name = WinRt.string(device, DEVICE_NAME);
        name = name == null || name.isBlank() ? null : name;
        ComPtr device3 = WinRt.query(device, IID_IDevice3);
        if (device3 == null) {
            return new GattInfo(name, Map.of(), List.of(), Text.of("gatt.err.unavailable"));
        }
        try {
            // Uncached forces the connection; otherwise Windows only returns what it already knows
            ComPtr result = WinRt.await(device3, DEVICE3_SERVICES_ASYNC_MODE, TIMEOUT_MS, CACHE_UNCACHED);
            if (!succeeded(result, SERVICES_RESULT_STATUS)) {
                return new GattInfo(name, Map.of(), List.of(), Text.of("gatt.err.unreachable"));
            }
            List<String> services = new ArrayList<>();
            try {
                WinRt.forEach(result, SERVICES_RESULT_SERVICES, service -> {
                    services.add(uuidName(WinRt.guid(service, SERVICE_UUID)));
                    WinRt.close(service);
                });
            } finally {
                result.Release();
            }

            Map<Text, Text> values = new LinkedHashMap<>();
            for (Map.Entry<Integer, String> c : DEVICE_INFORMATION.entrySet()) {
                byte[] value = readCharacteristic(device3, SERVICE_DEVICE_INFORMATION, c.getKey());
                if (value != null && value.length > 0) {
                    values.put(Text.of(c.getValue()), c.getKey() == 0x2A50 ? pnpId(value) : Text.literal(text(value)));
                }
            }
            byte[] battery = readCharacteristic(device3, SERVICE_BATTERY, 0x2A19);
            if (battery != null && battery.length >= 1) {
                values.put(Text.of("ble.read.battery"), Text.literal((battery[0] & 0xFF) + " %"));
            }
            return new GattInfo(name, values, List.copyOf(services), null);
        } finally {
            device3.Release();
        }
    }

    /** Reads a characteristic of a service; null if it doesn't exist or reading fails. */
    private static byte[] readCharacteristic(ComPtr device3, int serviceUuid, int characteristicUuid)
            throws InterruptedException {
        ComPtr result = WinRt.await(device3, DEVICE3_SERVICES_FOR_UUID_ASYNC_MODE, TIMEOUT_MS, guid16(serviceUuid),
                CACHE_CACHED);
        if (!succeeded(result, SERVICES_RESULT_STATUS)) {
            return null;
        }
        List<ComPtr> services = new ArrayList<>();
        try {
            WinRt.forEach(result, SERVICES_RESULT_SERVICES, service -> {
                service.AddRef(); // survives the forEach, released below
                services.add(service);
            });
        } finally {
            result.Release();
        }
        byte[] value = null;
        try {
            for (ComPtr service : services) {
                if (value == null) {
                    value = readFromService(service, characteristicUuid);
                }
            }
        } finally {
            for (ComPtr service : services) {
                WinRt.close(service);
                service.Release();
            }
        }
        return value;
    }

    private static byte[] readFromService(ComPtr service, int characteristicUuid) throws InterruptedException {
        ComPtr service3 = WinRt.query(service, IID_IService3);
        if (service3 == null) {
            return null;
        }
        try {
            ComPtr result = WinRt.await(service3, SERVICE3_CHARACTERISTICS_FOR_UUID_ASYNC_MODE, TIMEOUT_MS,
                    guid16(characteristicUuid), CACHE_CACHED);
            if (!succeeded(result, CHARS_RESULT_STATUS)) {
                return null;
            }
            List<ComPtr> characteristics = new ArrayList<>();
            try {
                WinRt.forEach(result, CHARS_RESULT_CHARACTERISTICS, c -> {
                    c.AddRef();
                    characteristics.add(c);
                });
            } finally {
                result.Release();
            }
            byte[] value = null;
            try {
                for (ComPtr characteristic : characteristics) {
                    if (value == null) {
                        ComPtr read = WinRt.await(characteristic, CHARACTERISTIC_READ_ASYNC_MODE, TIMEOUT_MS,
                                CACHE_UNCACHED);
                        // succeeded() already releases a failed result, so only release on success
                        if (succeeded(read, READ_RESULT_STATUS)) {
                            try {
                                value = WinRt.bytes(read, READ_RESULT_VALUE);
                            } finally {
                                read.Release();
                            }
                        }
                    }
                }
            } finally {
                characteristics.forEach(ComPtr::Release);
            }
            return value;
        } finally {
            service3.Release();
        }
    }

    /** true if the result is present and its Status property reports success; otherwise it is released. */
    private static boolean succeeded(ComPtr result, int statusSlot) {
        if (result == null) {
            return false;
        }
        Integer status = WinRt.int32(result, statusSlot);
        if (status != null && status == STATUS_SUCCESS) {
            return true;
        }
        result.Release();
        return false;
    }

    /** Bluetooth base UUID 0000xxxx-0000-1000-8000-00805F9B34FB; passed by pointer (16-byte struct by value, x64). */
    static Memory guid16(int uuid) {
        Memory guid = new Memory(16);
        guid.setInt(0, uuid);
        guid.setShort(4, (short) 0);
        guid.setShort(6, (short) 0x1000);
        guid.write(8, new byte[] {(byte) 0x80, 0x00, 0x00, (byte) 0x80, 0x5F, (byte) 0x9B, 0x34, (byte) 0xFB}, 0, 8);
        return guid;
    }

    /** Short name for standard UUIDs, otherwise the full UUID. */
    static String uuidName(byte[] g) {
        long data1 = (g[0] & 0xFFL) | (g[1] & 0xFFL) << 8 | (g[2] & 0xFFL) << 16 | (g[3] & 0xFFL) << 24;
        int data2 = (g[4] & 0xFF) | (g[5] & 0xFF) << 8;
        int data3 = (g[6] & 0xFF) | (g[7] & 0xFF) << 8;
        byte[] base = {(byte) 0x80, 0x00, 0x00, (byte) 0x80, 0x5F, (byte) 0x9B, 0x34, (byte) 0xFB};
        boolean standard = data1 <= 0xFFFF && data2 == 0 && data3 == 0x1000;
        for (int i = 0; standard && i < 8; i++) {
            standard = g[8 + i] == base[i];
        }
        if (standard) {
            return Advertisement.uuid16((int) data1);
        }
        StringBuilder sb = new StringBuilder(String.format("%08x-%04x-%04x-", data1, data2, data3));
        for (int i = 8; i < 16; i++) {
            if (i == 10) {
                sb.append('-');
            }
            sb.append(String.format("%02x", g[i] & 0xFF));
        }
        return sb.toString();
    }

    /** PnP ID (0x2A50): source, vendor ID, product ID, version. */
    static Text pnpId(byte[] v) {
        if (v.length < 7) {
            return Text.literal(text(v));
        }
        int vendor = (v[1] & 0xFF) | (v[2] & 0xFF) << 8;
        int product = (v[3] & 0xFF) | (v[4] & 0xFF) << 8;
        int version = (v[5] & 0xFF) | (v[6] & 0xFF) << 8;
        String vendorName = v[0] == 1 ? Advertisement.company(vendor) : String.format("USB 0x%04X", vendor);
        return Text.of("gatt.pnpValue", vendorName, String.format("0x%04X", product), String.format("0x%04X", version));
    }

    private static String text(byte[] v) {
        String s = new String(v, StandardCharsets.UTF_8).replace("\0", "").trim();
        if (!s.isEmpty() && s.chars().allMatch(c -> c >= 0x20)) {
            return s;
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : v) {
            hex.append(String.format("%02X ", b & 0xFF));
        }
        return hex.toString().trim();
    }

    private static GattInfo failed(Text message) {
        return new GattInfo(null, Map.of(), List.of(), message);
    }
}
